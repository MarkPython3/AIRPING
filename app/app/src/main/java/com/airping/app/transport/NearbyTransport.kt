package com.airping.app.transport

import android.content.Context
import com.airping.app.diagnostics.logLine
import com.airping.app.network.NearbyPermissions
import com.airping.app.protocol.MeshCodec
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.google.android.gms.tasks.Task

class NearbyTransport(
    context: Context,
    private val log: ((String) -> Unit)? = null
) : PeerTransport {
    private val appContext = context.applicationContext
    private var active: Session? = null

    override fun start(username: String, onEvent: (TransportEvent) -> Unit) {
        check(active == null)
        fun failStartup(reason: String) {
            log?.invoke(logLine("nearby_start_blocked", "reason" to reason))
            onEvent(TransportEvent.Failure(Operation.ADVERTISE, reason))
            onEvent(TransportEvent.Failure(Operation.DISCOVER, reason))
        }

        val client = try {
            val missing = NearbyPermissions.status(appContext).filterNot { it.granted }
            if (missing.isNotEmpty()) {
                failStartup("Permission required · ${missing.joinToString { it.label }}")
                return
            }
            val services = GoogleApiAvailabilityLight.getInstance()
            val availability = services.isGooglePlayServicesAvailable(appContext)
            if (availability != 0) {
                failStartup("Google Play services $availability (${services.getErrorString(availability)})")
                return
            }
            Nearby.getConnectionsClient(appContext)
        } catch (error: RuntimeException) {
            failStartup(failureReason(error))
            return
        }

        val session = Session(username, client, onEvent)
        active = session
        log?.invoke(logLine("nearby_start", "nameChars" to username.length))
        session.task(Operation.ADVERTISE) {
            client.startAdvertising(
                username, MeshCodec.SERVICE_ID, session.lifecycle,
                AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
            )
        }
        session.startDiscovery()
    }

    override fun pauseDiscovery() {
        val session = active ?: return
        log?.invoke(logLine("nearby_discovery_pause"))
        session.stopDiscovery()
    }

    override fun restartDiscovery() {
        val session = active ?: return
        log?.invoke(logLine("nearby_discovery_restart"))
        session.stopDiscovery()
        session.startDiscovery()
    }

    override fun stop() {
        val client = active?.client ?: return
        active = null
        log?.invoke(logLine("nearby_stop"))
        // Try each cleanup even if a grant was revoked or the service is unavailable.
        for (operation in listOf(client::stopDiscovery, client::stopAdvertising, client::stopAllEndpoints)) {
            try {
                operation()
            } catch (_: RuntimeException) {
                // The next start creates a fresh session and checks service availability again.
            }
        }
    }

    override fun request(endpointId: String) {
        val session = active ?: return
        session.task(Operation.REQUEST, endpointId) {
            session.client.requestConnection(session.username, endpointId, session.lifecycle)
        }
    }

    override fun accept(endpointId: String) {
        val session = active ?: return
        session.task(Operation.ACCEPT, endpointId) {
            session.client.acceptConnection(endpointId, session.payloads)
        }
    }

    override fun reject(endpointId: String) {
        val session = active ?: return
        session.task(Operation.REJECT, endpointId) { session.client.rejectConnection(endpointId) }
    }

    override fun disconnect(endpointId: String) {
        val session = active ?: return
        log?.invoke(logLine("nearby_disconnect_call", "endpoint" to endpointId))
        try {
            session.client.disconnectFromEndpoint(endpointId)
        } catch (error: RuntimeException) {
            session.emit(TransportEvent.Failure(Operation.DISCONNECT, failureReason(error), endpointId))
        }
    }

    override fun send(endpointId: String, bytes: ByteArray, messageId: String?) {
        val session = active ?: return
        session.task(Operation.SEND, endpointId, messageId) {
            val payload = Payload.fromBytes(bytes)
            log?.invoke(logLine(
                "nearby_send_call", "endpoint" to endpointId, "payload" to payload.id,
                "bytes" to bytes.size, "key" to messageId
            ))
            session.client.sendPayload(endpointId, payload)
        }
    }

    private inner class Session(
        val username: String,
        val client: ConnectionsClient,
        private val onEvent: (TransportEvent) -> Unit
    ) {
        fun emit(event: TransportEvent) {
            if (active === this) onEvent(event)
        }

        private var scanEpoch = 0

        fun stopDiscovery() {
            scanEpoch++
            try {
                client.stopDiscovery()
            } catch (error: RuntimeException) {
                log?.invoke(logLine("nearby_discovery_stop_failed", "reason" to failureReason(error)))
            }
        }

        fun startDiscovery() {
            val epoch = ++scanEpoch
            task(Operation.DISCOVER, isCurrent = { scanEpoch == epoch }) {
                client.startDiscovery(
                    MeshCodec.SERVICE_ID, discovery(epoch),
                    DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
                )
            }
        }

        private fun fail(operation: Operation, error: Exception, endpointId: String?, messageId: String?) {
            val code = (error as? ApiException)?.statusCode
            val reason = failureReason(error)
            log?.invoke(logLine(
                "nearby_call_failed", "op" to operation, "endpoint" to endpointId,
                "key" to messageId, "reason" to reason
            ))
            emit(TransportEvent.Failure(operation, reason, endpointId, messageId, code))
        }

        fun task(
            operation: Operation,
            endpointId: String? = null,
            messageId: String? = null,
            isCurrent: () -> Boolean = { true },
            call: () -> Task<Void>
        ) {
            try {
                call().addOnSuccessListener {
                    if (active !== this || !isCurrent()) return@addOnSuccessListener
                    log?.invoke(logLine("nearby_call_ok", "op" to operation, "endpoint" to endpointId, "key" to messageId))
                    if (operation == Operation.ADVERTISE || operation == Operation.DISCOVER) {
                        emit(TransportEvent.Started(operation))
                    } else if (operation == Operation.SEND && messageId != null && endpointId != null) {
                        emit(TransportEvent.SendAccepted(endpointId, messageId))
                    }
                }.addOnFailureListener {
                    if (active === this && isCurrent()) fail(operation, it, endpointId, messageId)
                }.addOnCanceledListener {
                    if (active !== this || !isCurrent()) return@addOnCanceledListener
                    log?.invoke(logLine("nearby_call_canceled", "op" to operation, "endpoint" to endpointId))
                    emit(TransportEvent.Failure(operation, "Nearby operation canceled", endpointId, messageId))
                }
            } catch (error: RuntimeException) {
                if (active === this && isCurrent()) fail(operation, error, endpointId, messageId)
            }
        }

        private fun discovery(epoch: Int) = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                if (active !== this@Session || scanEpoch != epoch || info.serviceId != MeshCodec.SERVICE_ID) return
                log?.invoke(logLine(
                    "nearby_endpoint_found", "endpoint" to endpointId,
                    "serviceMatch" to (info.serviceId == MeshCodec.SERVICE_ID),
                    "nameChars" to info.endpointName.orEmpty().length
                ))
                emit(TransportEvent.Found(endpointId, info.endpointName.orEmpty()))
            }

            override fun onEndpointLost(endpointId: String) {
                if (active !== this@Session || scanEpoch != epoch) return
                log?.invoke(logLine("nearby_endpoint_lost", "endpoint" to endpointId))
                emit(TransportEvent.Lost(endpointId))
            }
        }

        val lifecycle = object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                log?.invoke(logLine(
                    "nearby_connection_initiated", "endpoint" to endpointId,
                    "incoming" to info.isIncomingConnection
                ))
                emit(TransportEvent.Verification(
                    endpointId, info.endpointName.orEmpty(), info.authenticationDigits.orEmpty(),
                    info.isIncomingConnection
                ))
            }

            override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                log?.invoke(logLine(
                    "nearby_connection_result", "endpoint" to endpointId, "success" to result.status.isSuccess,
                    "status" to nearbyStatusMessage(result.status.statusCode)
                ))
                emit(TransportEvent.ConnectionResult(
                    endpointId, result.status.isSuccess, result.status.statusCode
                ))
            }

            override fun onDisconnected(endpointId: String) {
                log?.invoke(logLine("nearby_disconnected", "endpoint" to endpointId))
                emit(TransportEvent.Disconnected(endpointId))
            }
        }

        val payloads = object : PayloadCallback() {
            override fun onPayloadReceived(endpointId: String, payload: Payload) {
                if (active !== this@Session) return
                log?.invoke(logLine(
                    "nearby_payload_received", "endpoint" to endpointId, "payload" to payload.id,
                    "bytes" to payload.asBytes()?.size
                ))
                val bytes = payload.asBytes()?.takeIf { it.size <= MeshCodec.MAX_PACKET_BYTES }
                if (bytes == null) {
                    try {
                        client.cancelPayload(payload.id)
                    } catch (_: SecurityException) {
                        // The runtime permission may have been revoked.
                    }
                    emit(TransportEvent.Packet(endpointId, null))
                    return
                }
                emit(TransportEvent.Packet(endpointId, bytes))
            }

            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
                if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) return
                log?.invoke(logLine(
                    "nearby_payload_transfer", "endpoint" to endpointId, "payload" to update.payloadId,
                    "status" to update.status
                ))
                if (update.status == PayloadTransferUpdate.Status.SUCCESS) return
                emit(TransportEvent.Transfer(endpointId, update.status))
            }
        }
    }
}

internal fun nearbyStatusMessage(status: Int): String {
    val meaning = when (status) {
        ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_WIFI_STATE -> "MISSING_PERMISSION_ACCESS_WIFI_STATE"
        ConnectionsStatusCodes.MISSING_PERMISSION_CHANGE_WIFI_STATE -> "MISSING_PERMISSION_CHANGE_WIFI_STATE"
        else -> ConnectionsStatusCodes.getStatusCodeString(status)
    }
    return "Nearby status $status ($meaning)"
}

private fun failureReason(error: Exception): String = when (error) {
    is ApiException -> nearbyStatusMessage(error.statusCode)
    is SecurityException -> "Nearby permission denied"
    else -> "Nearby operation failed (${error.javaClass.simpleName})"
}
