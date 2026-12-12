package com.airping.app.transport

interface PeerTransport {
    fun start(username: String, onEvent: (TransportEvent) -> Unit)
    fun stop()

    /** Stops scanning while a link is being set up, so the radio is free for the connection. */
    fun pauseDiscovery() = Unit

    /** Starts a fresh scan. Existing links and advertising are left untouched. */
    fun restartDiscovery() = Unit
    fun request(endpointId: String)
    fun accept(endpointId: String)
    fun reject(endpointId: String)
    fun disconnect(endpointId: String)
    fun send(endpointId: String, bytes: ByteArray, messageId: String? = null)
}

enum class Operation { ADVERTISE, DISCOVER, REQUEST, ACCEPT, REJECT, DISCONNECT, SEND }

sealed interface TransportEvent {
    data class Started(val operation: Operation) : TransportEvent
    data class Found(val endpointId: String, val name: String) : TransportEvent
    data class Lost(val endpointId: String) : TransportEvent
    data class Verification(
        val endpointId: String,
        val name: String,
        val digits: String,
        val incoming: Boolean
    ) : TransportEvent
    data class ConnectionResult(val endpointId: String, val success: Boolean, val status: Int) :
        TransportEvent
    data class Disconnected(val endpointId: String) : TransportEvent
    data class Packet(val endpointId: String, val bytes: ByteArray?) : TransportEvent
    data class SendAccepted(val endpointId: String, val messageId: String) : TransportEvent
    data class Transfer(val endpointId: String, val status: Int) :
        TransportEvent
    data class Failure(
        val operation: Operation,
        val reason: String,
        val endpointId: String? = null,
        val messageId: String? = null,
        val status: Int? = null
    ) : TransportEvent
}
