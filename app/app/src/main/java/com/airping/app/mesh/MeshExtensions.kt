package com.airping.app.mesh

import com.airping.app.protocol.Ext
import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshPriority
import com.airping.app.protocol.MeshType
import com.airping.app.protocol.meshKey
import java.util.UUID

/**
 * Location, group chat and meeting traffic on [MeshType.EXTENSION]. The router hands it
 * every EXTENSION packet addressed to this phone or flooded to everyone, and relays the rest
 * like chat. It never sees chat, receipts or SOS. Call serially, like the router.
 */
class MeshExtensions internal constructor(
    private val self: UUID,
    private val store: MeshStore,
    private val now: () -> Long,
    private val nextId: () -> UUID,
    private val saveLocal: suspend (MeshPacket) -> Unit,
    private val relay: suspend (UUID, MeshPacket) -> ReceiveResult
) {
    /** A new broadcast reached this phone. */
    var onBroadcast: ((MeshPacket) -> Unit)? = null

    /** An answer to our [requestLocation]. The body parses with LocationFix. */
    var onLocationUpdate: ((MeshPacket) -> Unit)? = null

    /** This phone's LocationFix text, or null without a fix. Used to answer location requests. */
    var locationProvider: (() -> String?)? = null

    /** Group and meeting packets addressed to this phone. GROUP_ACK arrives here too. */
    var onApp: ((Ext, MeshPacket) -> Unit)? = null

    private val seen = LinkedHashSet<String>()

    private fun firstSeen(key: String): Boolean {
        if (!seen.add(key)) return false
        if (seen.size > SEEN_LIMIT) seen.iterator().apply { next(); remove() }
        return true
    }

    // ─── Sending ──────────────────────────────────────────────────────────────────────

    /**
     * Queues one EXTENSION packet. [id] lets a group message use one id for every member.
     * Returns the packet id, or null when it is invalid or the local queue is full.
     */
    suspend fun send(
        kind: Ext,
        recipient: UUID,
        body: String,
        reference: UUID? = null,
        id: UUID = nextId(),
        maxHops: Int = MeshCodec.DEFAULT_HOPS,
        lifetime: Long = MeshCodec.DEFAULT_LIFETIME_MS,
        priority: MeshPriority = MeshPriority.NORMAL
    ): UUID? {
        val time = now()
        if (lifetime !in 1..MeshCodec.MAX_LIFETIME_MS) return null
        val packet = MeshPacket(
            MeshType.EXTENSION, id, self, recipient, time, time + lifetime,
            maxHops = maxHops, priority = priority, acknowledgement = reference, payload = Ext.payload(kind, body)
        )
        if (MeshCodec.encode(packet) == null) return null
        return store.transaction {
            if (store.count(QueueKind.LOCAL) >= QueueKind.LOCAL.capacity) null
            else { saveLocal(packet); packet.id }
        }
    }

    suspend fun broadcast(body: String, maxHops: Int = MeshCodec.DEFAULT_HOPS): UUID? =
        send(Ext.BROADCAST, MeshCodec.NIL, body, maxHops = maxHops)

    suspend fun requestLocation(target: UUID, maxHops: Int = MeshCodec.DEFAULT_HOPS): UUID? =
        send(Ext.LOCATION_REQUEST, target, "", maxHops = maxHops, lifetime = LOCATION_LIFETIME_MS)

    // ─── Receiving ────────────────────────────────────────────────────────────────────

    /** Called by the router inside its transaction. */
    internal suspend fun receive(neighbor: UUID, packet: MeshPacket): ReceiveResult {
        val kind = Ext.of(packet) ?: return ReceiveResult.INVALID
        if (kind.broadcast) {
            if (!firstSeen(packet.key)) return ReceiveResult.DUPLICATE
            onBroadcast?.invoke(packet)
            if (packet.hopCount >= packet.maxHops) return ReceiveResult.RECEIVED
            return relay(neighbor, packet)
        }
        if (packet.recipient != self) return ReceiveResult.INVALID
        if (!firstSeen(packet.key)) return ReceiveResult.DUPLICATE
        return when (kind) {
            Ext.BROADCAST -> ReceiveResult.INVALID
            Ext.LOCATION_REQUEST -> answerLocation(packet)
            Ext.LOCATION_UPDATE -> acceptAnswer(packet, Ext.LOCATION_REQUEST) { onLocationUpdate?.invoke(it) }
            Ext.GROUP_MESSAGE -> receiveGroupMessage(packet)
            Ext.GROUP_ACK -> receiveGroupAck(packet)
            else -> { onApp?.invoke(kind, packet); ReceiveResult.RECEIVED }
        }
    }

    private suspend fun reply(to: MeshPacket, kind: Ext, body: String, lifetime: Long): Boolean {
        if (store.count(QueueKind.LOCAL) >= QueueKind.LOCAL.capacity) return false
        val time = now()
        val packet = MeshPacket(
            MeshType.EXTENSION, nextId(), self, to.sender, time, time + lifetime,
            maxHops = to.maxHops, priority = to.priority, acknowledgement = to.id, payload = Ext.payload(kind, body)
        )
        if (MeshCodec.encode(packet) == null) return false
        saveLocal(packet)
        return true
    }

    private suspend fun answerLocation(packet: MeshPacket): ReceiveResult {
        // Always answer, so the requester can tell "no fix" from "out of range".
        val fix = locationProvider?.invoke() ?: LocationFix.UNAVAILABLE
        return if (reply(packet, Ext.LOCATION_UPDATE, fix, LOCATION_LIFETIME_MS)) ReceiveResult.RECEIVED
        else ReceiveResult.QUEUE_FULL
    }

    /** Accepts an answer only from the device we asked, to a request still outstanding. */
    private suspend fun acceptAnswer(packet: MeshPacket, asked: Ext, deliver: (MeshPacket) -> Unit): ReceiveResult {
        val request = outstanding(packet, asked) ?: return ReceiveResult.DUPLICATE
        store.remove(request.key)
        deliver(packet)
        return ReceiveResult.DELIVERED
    }

    private suspend fun outstanding(packet: MeshPacket, asked: Ext): MeshPacket? {
        val requestId = packet.acknowledgement ?: return null
        val request = store.packet(meshKey(MeshType.EXTENSION, self, requestId, packet.sender)) ?: return null
        return request.takeIf { it.recipient == packet.sender && Ext.of(it) == asked }
    }

    private suspend fun receiveGroupMessage(packet: MeshPacket): ReceiveResult {
        onApp?.invoke(Ext.GROUP_MESSAGE, packet)
        val groupId = Ext.body(packet).substringBefore('|')
        // The receipt names the message, like a chat receipt.
        reply(packet, Ext.GROUP_ACK, groupId, MeshCodec.DEFAULT_LIFETIME_MS)
        return ReceiveResult.RECEIVED
    }

    private suspend fun receiveGroupAck(packet: MeshPacket): ReceiveResult {
        val messageId = packet.acknowledgement ?: return ReceiveResult.INVALID
        store.remove(meshKey(MeshType.EXTENSION, self, messageId, packet.sender))
        onApp?.invoke(Ext.GROUP_ACK, packet)
        return ReceiveResult.DELIVERED
    }

    companion object {
        const val LOCATION_LIFETIME_MS = 60_000L
        private const val SEEN_LIMIT = 2_048
    }
}
