
package com.airping.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.airping.app.data.UserIdentity
import com.airping.app.network.LinkPhase
import com.airping.app.network.NetworkState
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment

@Composable
internal fun DiagnosticsScreen(
    identity: UserIdentity,
    state: NetworkState,
    permissions: List<PermissionStatus>,
    radios: RadioEnvironment
) {
    val peers = state.links.filter { it.phase == LinkPhase.CONNECTED }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageTitle("Network diagnostics", "Live data from this device’s Nearby transport.") }
        item {
            Panel {
                GroupTitle("Device identity")
                Text(identity.username)
                SelectionContainer { Text(identity.deviceId.toString(), style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            Panel {
                GroupTitle("Nearby Connections")
                Text("P2P Cluster")
                Text("Advertising · ${state.advertising.label}")
                Text("Discovery · ${state.discovery.label}")
                Text("Discovered endpoints · ${state.nearby.size}")
                Text("Occupied link slots · ${state.links.size} / ${state.linkLimit}")
                Text("Candidates cooling down · ${state.coolingCandidates}")
                Text("Verified peers · ${peers.size}")
                Text("Connection failures this session · ${state.connectionFailures}")
                Text("Transport callbacks dropped locally · ${state.droppedCallbacks}")
                state.lastError?.let { ErrorText(it) }
            }
        }
        item {
            Panel {
                GroupTitle("Device radios")
                Text("Bluetooth · ${radios.bluetoothOn.switchLabel}")
                Text("Wi-Fi · ${radios.wifiOn.switchLabel}")
                Text("Airplane mode · ${radios.airplaneMode.switchLabel}")
                Text("Location switch · ${radios.locationOn.switchLabel}")
                if (radios.bluetoothOn == false) ErrorText("Turn Bluetooth on to find nearby phones.")
                if (radios.locationNeeded && radios.locationOn == false) {
                    ErrorText("This Android version needs the Location switch on to find nearby phones.")
                }
                state.links.filter { it.phase != LinkPhase.CONNECTED }.forEach {
                    Text("Pairing · ${it.endpointId} · ${it.phase.name.lowercase()}")
                }
                Text("Last error · ${state.lastError ?: "none"}")
            }
        }
        item {
            Panel {
                GroupTitle("Mesh queues")
                Text("Outgoing pending · ${state.mesh.pending}")
                Text("Relay packets · ${state.mesh.relayQueue}")
                Text("Acknowledgements queued (including relays) · ${state.mesh.acknowledgementQueue}")
                Text("Known remote identities · ${state.mesh.remoteIdentities}")
            }
        }
        item {
            Panel {
                GroupTitle("Messages this session")
                Text("Packets accepted by Nearby · ${state.sent}")
                Text("Relay transfers accepted by Nearby · ${state.mesh.forwarded}")
                Text("Received and stored · ${state.mesh.stored}")
                Text("Delivered by final recipient ACK · ${state.mesh.delivered}")
                Text("Duplicate packets discarded · ${state.mesh.duplicates}")
                Text("Expired packets purged or rejected · ${state.mesh.expired}")
                Text("Invalid or hop-limited packets discarded · ${state.mesh.rejected}")
                Text("Queue capacity rejections · ${state.mesh.capacityDrops}")
                Text("Packets offered · ${state.mesh.offered} · Retries ${state.mesh.retries}")
                Text("Alternate route offers · ${state.mesh.alternateOffers}")
                Text("Previously offered receipts reclaimed · ${state.mesh.reclaimedReceipts}")
                state.mesh.lastReceivedHops?.let { Text("Last accepted text or ACK · $it hops") }
            }
        }
        item {
            Panel {
                GroupTitle("Permissions")
                permissions.forEach { Text("${it.label} · ${if (it.granted) "Allowed" else "Missing"}") }
            }
        }
        item { GroupTitle("Network and payload events") }
        if (state.events.isEmpty()) item { Text("No network events yet.") }
        items(state.events, key = { it.id }) { event ->
            Panel {
                Text(eventTime(event.timestamp), style = MaterialTheme.typography.labelSmall)
                Text(event.description)
            }
        }
    }
}

private val Boolean?.switchLabel: String
    get() = when (this) {
        true -> "on"
        false -> "off"
        null -> "unknown"
    }
