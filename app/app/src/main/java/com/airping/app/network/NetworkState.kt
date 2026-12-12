package com.airping.app.network

import com.airping.app.mesh.MeshDiagnostics

enum class RadioStatus { OFF, STARTING, ACTIVE, PAUSED, ERROR }
enum class LinkPhase { REQUESTING, VERIFY, CONNECTING, IDENTIFYING, CONNECTED }

data class DiscoveredPeer(val endpointId: String, val name: String, val canConnect: Boolean = true)

data class PeerLink(
    val endpointId: String,
    val name: String,
    val phase: LinkPhase,
    val peerId: String? = null,
    val digits: String? = null,
    val incoming: Boolean = false
)

/** Device radio switches that decide whether Nearby can work. Null means Android did not say. */
data class RadioEnvironment(
    val bluetoothOn: Boolean? = null,
    val wifiOn: Boolean? = null,
    val airplaneMode: Boolean? = null,
    val locationOn: Boolean? = null,
    val locationNeeded: Boolean = false
)

data class NetworkEvent(val id: Long, val timestamp: Long, val description: String)

data class NetworkState(
    val advertising: RadioStatus = RadioStatus.OFF,
    val discovery: RadioStatus = RadioStatus.OFF,
    val nearby: List<DiscoveredPeer> = emptyList(),
    val links: List<PeerLink> = emptyList(),
    val sent: Long = 0,
    val mesh: MeshDiagnostics = MeshDiagnostics(),
    val connectionFailures: Long = 0,
    val droppedCallbacks: Long = 0,
    val linkLimit: Int = 0,
    val coolingCandidates: Int = 0,
    val lastError: String? = null,
    val events: List<NetworkEvent> = emptyList()
)
