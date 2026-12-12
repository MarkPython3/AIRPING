package com.airping.app.sos

import android.content.Context
import androidx.room.withTransaction
import com.airping.app.data.MessageDatabase
import com.airping.app.data.UserIdentity
import com.airping.app.mesh.MeshStore
import com.airping.app.mesh.QueueKind
import com.airping.app.mesh.ReceiveResult
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID

internal class SosService(
    context: Context,
    private val database: MessageDatabase,
    private val mesh: MeshStore,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val settings = context.getSharedPreferences("airping_sos", Context.MODE_PRIVATE)
    private val dao = database.sos()
    private val setupState = MutableStateFlow(settings.getString("provisioning", null)?.let {
        runCatching { SosCrypto.parse(it, SosProvisioning::class.java) }.getOrNull()
    })
    val setup = setupState.asStateFlow()
    val recent = dao.observeRecent()

    suspend fun provision(json: String, localId: UUID) = withContext(Dispatchers.IO) {
        val configuration = SosCrypto.parse(json, SosProvisioning::class.java)
        configuration.validate(localId)
        require(setup.value?.sameTrust(configuration) != false)
        if (configuration.isGateway) SosGatewayApi(configuration)
        check(settings.edit().putString("provisioning", json).commit())
        setupState.value = configuration
    }

    suspend fun activate(identity: UserIdentity, category: SosCategory, battery: Int?): Boolean =
        database.withTransaction {
            if (dao.latest()?.state?.terminal == false) return@withTransaction false
            val time = now()
            val id = UUID.randomUUID().toString()
            val alert = SosAlert(
                id, identity.deviceId.toString(), identity.username.ifBlank { "AirPing participant" },
                category, time, time + MeshCodec.MAX_LIFETIME_MS, battery?.takeIf { it in 0..100 }, SosCrypto.secret()
            )
            dao.pruneParticipant(time - RETENTION)
            dao.save(ParticipantSos(id, time, alert.expiresAt, SosCrypto.json(alert)))
            true
        }

    suspend fun cancel(id: String): Boolean = database.withTransaction {
        val row = dao.participant(id) ?: return@withTransaction false
        if (row.cancelAt != null || row.state == SosState.RESOLVED || row.state == SosState.CANCELLED) {
            return@withTransaction false
        }
        dao.save(row.copy(cancelAt = now()))
        true
    }

    /** Called only by the mesh router for a packet addressed to this device inside its Room transaction. */
    suspend fun receive(packet: MeshPacket): ReceiveResult {
        val config = setup.value ?: return ReceiveResult.INVALID
        return when (packet.type) {
            MeshType.SOS_ALERT, MeshType.SOS_CANCEL, MeshType.SOS_CONFIRM -> receiveAtGateway(config, packet)
            else -> receiveAtParticipant(config, packet)
        }
    }

    private inline fun <T> authenticated(action: () -> T): T? = try {
        action()
    } catch (_: java.security.GeneralSecurityException) {
        null
    } catch (_: java.nio.charset.CharacterCodingException) {
        null
    } catch (_: com.google.gson.JsonParseException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: NullPointerException) {
        null
    }

    private suspend fun receiveAtGateway(config: SosProvisioning, packet: MeshPacket): ReceiveResult {
        if (!config.isGateway || packet.recipient.toString() != config.gatewayId) return ReceiveResult.INVALID
        val id = packet.acknowledgement.toString()
        val cached = dao.gateway(id)
        val time = now()
        if (cached == null && packet.type == MeshType.SOS_CONFIRM) return ReceiveResult.INVALID
        if (cached == null && dao.gatewayRecent(time - 60_000) >= GATEWAY_PER_MINUTE) return ReceiveResult.QUEUE_FULL
        val data = authenticated {
            SosCrypto.openAtGateway(packet, SosCrypto.privateKey(requireNotNull(config.encryptionPrivate)))
        } ?: return ReceiveResult.INVALID
        if (packet.type == MeshType.SOS_CONFIRM) {
            val row = cached ?: return ReceiveResult.INVALID
            val alert = decodeAlert(row.alert)
            val confirmation = authenticated {
                SosCrypto.parse(data, SosConfirmation::class.java).takeIf {
                    packet.sender.toString() == alert.participantId && it.revision in 1..row.backendRevision &&
                        SosCrypto.sameSecret(alert.secret, it.secret)
                }
            } ?: return ReceiveResult.INVALID
            if (row.deliveredRevision >= confirmation.revision) return ReceiveResult.DUPLICATE
            if (row.replyRevision == confirmation.revision) row.replyKey?.let { mesh.remove(it) }
            dao.save(row.copy(deliveredRevision = confirmation.revision))
            return ReceiveResult.DELIVERED
        }
        val revision = if (packet.type == MeshType.SOS_CANCEL) 1 else 0
        val alert = authenticated {
            val submission = SosCrypto.parse(data, SosSubmission::class.java)
            submission.alert.takeIf {
                submission.revision == revision && it.valid(packet, time) &&
                    (revision == 1 || (it.createdAt == packet.createdAt && it.expiresAt == packet.expiresAt))
            }
        } ?: return ReceiveResult.INVALID
        if (cached != null) {
            if (decodeAlert(cached.alert) != alert) return ReceiveResult.INVALID
            if (cached.requestRevision >= revision) return ReceiveResult.DUPLICATE
            dao.save(cached.copy(requestRevision = revision, nextUploadAt = 0, uploadFailures = 0))
        } else {
            if (alert.expiresAt <= time) return ReceiveResult.EXPIRED
            dao.pruneGateway(time - RETENTION)
            if (dao.gatewayTotal() >= GATEWAY_CAPACITY) return ReceiveResult.QUEUE_FULL
            dao.save(GatewaySos(alert.id, time, SosCrypto.json(alert), revision))
        }
        return ReceiveResult.RECEIVED
    }

    private suspend fun receiveAtParticipant(config: SosProvisioning, packet: MeshPacket): ReceiveResult {
        if (config.isGateway || packet.sender.toString() != config.gatewayId) return ReceiveResult.INVALID
        val row = dao.participant(packet.acknowledgement.toString()) ?: return ReceiveResult.INVALID
        if (row.gatewayId != config.gatewayId) return ReceiveResult.INVALID
        val alert = decodeAlert(row.alert)
        val snapshot = authenticated {
            SosCrypto.openReply(packet, alert.secret, SosCrypto.publicKey(config.signingPublic)).takeIf {
                it.valid(row.id, alert.participantId) && it.type == packet.type &&
                    (it.revision == 0 || SosCrypto.verifyBackend(it, SosCrypto.publicKey(config.backendSigningPublic)))
            }
        } ?: return ReceiveResult.INVALID

        val newest = snapshot.revision > row.backendRevision ||
            (snapshot.revision == 0 && row.state in setOf(SosState.QUEUED, SosState.DELIVERY_UNCONFIRMED))
        val current = if (newest) row.copy(
            state = snapshot.status, backendRevision = snapshot.revision, acknowledgedAt = snapshot.acknowledgedAt
        ) else row
        val cancelDelivered = current.cancelDelivered || (row.cancelAt != null &&
            (snapshot.requestRevision == 1 || snapshot.cancellationRevision == 1))
        val cancelReviewed = current.cancelReviewed || (newest && row.cancelAt != null && snapshot.cancellationRevision == 1 &&
            !snapshot.cancellationRequested)
        if (row.requestKey != null) mesh.remove(row.requestKey)
        if (cancelDelivered) row.cancelKey?.let { mesh.remove(it) }
        var result = current.copy(cancelDelivered = cancelDelivered, cancelReviewed = cancelReviewed)
        if (result.backendRevision > 0 && (newest || result.confirmationKey?.let { mesh.packet(it) } == null)) {
            val confirmation = SosConfirmation(alert.secret, result.backendRevision)
            val time = now()
            val response = SosCrypto.packet(MeshType.SOS_CONFIRM, alert.id, alert.participantId, config.gatewayId,
                time, time + MeshCodec.MAX_LIFETIME_MS)
            val sealed = SosCrypto.sealToGateway(response, confirmation, SosCrypto.publicKey(config.encryptionPublic))
            result = result.copy(confirmationKey = replacePacket(sealed, row.confirmationKey))
        }
        if (result != row) dao.save(result)
        return if (newest) ReceiveResult.DELIVERED else ReceiveResult.DUPLICATE
    }

    suspend fun maintain(localId: UUID) = database.withTransaction {
        val config = setup.value
        val time = now()
        val work = dao.participantWork(time - MeshCodec.MAX_LIFETIME_MS)
        for (row in work) {
            maintainParticipant(localId, config, row, time)
        }
        if (config?.isGateway == true && config.gatewayId == localId.toString()) {
            for (row in dao.gatewayReplies(time, time - RETENTION)) {
                if (!maintainGatewayReply(config, row, time)) break
            }
        }
    }

    private suspend fun maintainParticipant(localId: UUID, config: SosProvisioning?, row: ParticipantSos, time: Long) {
        var current = row
        if (row.backendRevision == 0 && time >= row.expiresAt && row.state != SosState.EXPIRED) {
            current = row.copy(state = SosState.EXPIRED)
        } else if (row.state == SosState.QUEUED && time >= row.createdAt + UNCONFIRMED_AFTER) {
            current = row.copy(state = SosState.DELIVERY_UNCONFIRMED)
        }
        val sendAlert = time < row.expiresAt && row.requestKey == null && row.backendRevision == 0
        val cancelAt = row.cancelAt
        val sendCancellation = cancelAt != null && time < cancelAt + MeshCodec.MAX_LIFETIME_MS &&
            row.cancelKey == null && row.state != SosState.RESOLVED && row.state != SosState.CANCELLED
        if ((sendAlert || sendCancellation) && config != null && !config.isGateway &&
            (row.gatewayId == null || row.gatewayId == config.gatewayId)) {
            val alert = decodeAlert(row.alert)
            if (alert.participantId == localId.toString()) {
                if (sendAlert) {
                    val packet = submission(config, alert, 0, alert.createdAt, alert.expiresAt)
                    val key = replacePacket(packet, null)
                    if (key != null) current = current.copy(gatewayId = config.gatewayId, requestKey = key)
                }
                if (sendCancellation) {
                    val packet = submission(config, alert, 1, cancelAt, cancelAt + MeshCodec.MAX_LIFETIME_MS)
                    val key = replacePacket(packet, null)
                    if (key != null) current = current.copy(gatewayId = config.gatewayId, cancelKey = key)
                }
            }
        }
        if (row != current) dao.save(current)
    }

    private fun submission(setup: SosProvisioning, alert: SosAlert, revision: Int, time: Long, end: Long): MeshPacket {
        val type = if (revision == 0) MeshType.SOS_ALERT else MeshType.SOS_CANCEL
        val packet = SosCrypto.packet(type, alert.id, alert.participantId, setup.gatewayId, time, end)
        return SosCrypto.sealToGateway(packet, SosSubmission(alert, revision), SosCrypto.publicKey(setup.encryptionPublic))
    }

    private suspend fun maintainGatewayReply(config: SosProvisioning, row: GatewaySos, time: Long): Boolean {
        val alert = decodeAlert(row.alert)
        val snapshot = (row.snapshot?.let { SosCrypto.parse(it, SosSnapshot::class.java) }
            ?: SosSnapshot(alert.id, alert.participantId, SosState.GATEWAY_RECEIVED, 0, null, false, 0))
            .copy(requestRevision = row.requestRevision)
        val expires = time + MeshCodec.MAX_LIFETIME_MS
        val packet = SosCrypto.packet(snapshot.type, row.id, config.gatewayId, alert.participantId, time, expires)
        val sealed = SosCrypto.sealReply(packet, snapshot, alert.secret,
            SosCrypto.privateKey(requireNotNull(config.signingPrivate)))
        val key = replacePacket(sealed, row.replyKey) ?: return false
        dao.save(row.copy(
            replyKey = key, replyRevision = snapshot.revision, replyRequestRevision = row.requestRevision,
            replyExpiresAt = expires
        ))
        return true
    }

    private suspend fun replacePacket(packet: MeshPacket, oldKey: String?): String? {
        checkNotNull(MeshCodec.encode(packet))
        val queue = QueueKind.SOS_LOCAL
        val old = oldKey?.let { mesh.packet(it) }
        if (old == null && mesh.count(queue) >= queue.capacity) return null
        if (old != null) mesh.remove(old.key)
        mesh.put(packet, queue)
        return packet.key
    }

    suspend fun synchronize(config: SosProvisioning, api: SosGatewayApi): Boolean = withContext(Dispatchers.IO) {
        if (setup.value != config) return@withContext false
        var online = true
        for (row in dao.pendingUploads(now())) {
            try {
                val snapshot = api.upload(decodeAlert(row.alert), row)
                recordSnapshot(config, snapshot, row)
            } catch (error: GatewayRequestFailure) {
                delayUpload(row)
                if (error.status == 401 || error.status >= 500) throw error
                online = false
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                delayUpload(row)
                throw error
            }
        }
        for (row in dao.pendingReports()) {
            api.report(row.id, row.backendRevision)
            database.withTransaction {
                val current = dao.gateway(row.id) ?: return@withTransaction
                dao.save(current.copy(reportedRevision = maxOf(current.reportedRevision, row.backendRevision)))
            }
        }
        for (snapshot in api.updates()) {
            recordSnapshot(config, snapshot)
        }
        online
    }

    private suspend fun delayUpload(sent: GatewaySos) = database.withTransaction {
        val current = dao.gateway(sent.id) ?: return@withTransaction
        if (current.requestRevision != sent.requestRevision) return@withTransaction
        val failures = minOf(current.uploadFailures + 1, 6)
        dao.save(current.copy(uploadFailures = failures, nextUploadAt = now() + (1_000L shl failures)))
    }

    private suspend fun recordSnapshot(config: SosProvisioning, snapshot: SosSnapshot, uploaded: GatewaySos? = null) =
        database.withTransaction {
            val row = dao.gateway(snapshot.id) ?: return@withTransaction
            val alert = decodeAlert(row.alert)
            require(snapshot.valid(row.id, alert.participantId) && snapshot.revision > 0 &&
                SosCrypto.verifyBackend(snapshot, SosCrypto.publicKey(config.backendSigningPublic)))
            var current = row
            if (uploaded != null) {
                current = current.copy(uploadedRevision = maxOf(row.uploadedRevision, uploaded.requestRevision),
                    nextUploadAt = 0, uploadFailures = 0)
            }
            if (snapshot.revision > row.backendRevision) {
                current = current.copy(backendRevision = snapshot.revision, snapshot = SosCrypto.json(snapshot))
            }
            if (current != row) dao.save(current)
        }

    private fun decodeAlert(value: String) = SosCrypto.parse(value, SosAlert::class.java)

    private companion object {
        const val UNCONFIRMED_AFTER = 120_000L
        const val GATEWAY_CAPACITY = 512
        const val GATEWAY_PER_MINUTE = 30
        const val RETENTION = 7 * 24 * 60 * 60_000L
    }
}
