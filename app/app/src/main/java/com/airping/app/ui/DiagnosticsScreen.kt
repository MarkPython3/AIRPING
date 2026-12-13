package com.airping.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.airping.app.data.UserIdentity
import com.airping.app.network.LinkPhase
import com.airping.app.network.NetworkState
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment
import com.airping.app.network.RadioStatus
import com.airping.app.relay.AirPingNotifications
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono

@Composable
internal fun DiagnosticsScreen(
    identity: UserIdentity,
    state: NetworkState,
    permissions: List<PermissionStatus>,
    radios: RadioEnvironment,
    relaying: Boolean = false
) {
    val peers = state.links.filter { it.phase == LinkPhase.CONNECTED }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding) {
        item { PageTitle("Network", "Live from this phone's Nearby transport.") }

        item {
            Column(Modifier.fillMaxWidth().hairlineTop().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(identity.username, style = MaterialTheme.typography.titleLarge)
                Text("Device ID: share it so people can reach you by ID", style = MaterialTheme.typography.labelSmall, color = Air.colors.mute)
                SelectionContainer { Text(identity.deviceId.toString(), style = Mono) }
            }
        }

        item {
            GroupTitle("Nearby Connections · P2P cluster")
            // On: the relay service keeps this phone forwarding with the screen off.
            Stat("Background relay", if (relaying) "on" else "only while open", live = relaying)
            val alerts = AirPingNotifications.canPost(LocalContext.current)
            // Alerts are posted by the relay service, so they need both the service and the permission.
            Stat(
                "Screen-off alerts",
                when { !alerts -> "notifications off"; !relaying -> "off"; else -> "on" },
                live = alerts && relaying
            )
            Stat("Broadcasting", state.advertising.label, live = state.advertising == RadioStatus.ACTIVE, warn = state.advertising == RadioStatus.ERROR)
            Stat("Scanning", state.discovery.label, live = state.discovery == RadioStatus.ACTIVE, warn = state.discovery == RadioStatus.ERROR)
            Stat("Connected peers", "${peers.size}", live = peers.isNotEmpty())
            Stat("Discovered endpoints", "${state.nearby.size}")
            Stat("Link slots", "${state.links.size} / ${state.linkLimit}")
            Stat("Cooling down", "${state.coolingCandidates}")
            Stat("Connection failures", "${state.connectionFailures}", warn = state.connectionFailures > 0)
            Stat("Callbacks dropped", "${state.droppedCallbacks}")
        }

        item {
            GroupTitle("Radios")
            Stat("Bluetooth", radios.bluetoothOn.switchLabel, live = radios.bluetoothOn == true, warn = radios.bluetoothOn == false)
            Stat("Wi-Fi", radios.wifiOn.switchLabel, live = radios.wifiOn == true)
            Stat("Airplane mode", radios.airplaneMode.switchLabel)
            Stat(
                "Location", radios.locationOn.switchLabel,
                warn = radios.locationNeeded && radios.locationOn == false
            )
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (radios.bluetoothOn == false) ErrorText("Turn Bluetooth on to find nearby phones.")
                if (radios.locationNeeded && radios.locationOn == false) {
                    ErrorText("This Android version needs Location on to find nearby phones.")
                }
                state.links.filter { it.phase != LinkPhase.CONNECTED }.forEach {
                    Text("Pairing ${it.endpointId} · ${it.phase.name.lowercase()}", style = Mono, color = Air.colors.mute)
                }
                state.lastError?.let { ErrorText(it) }
            }
        }

        item {
            GroupTitle("Mesh queues")
            Stat("Outgoing pending", "${state.mesh.pending}")
            Stat("Relay packets", "${state.mesh.relayQueue}")
            Stat("Acks queued", "${state.mesh.acknowledgementQueue}")
            Stat("Known identities", "${state.mesh.remoteIdentities}")
        }

        item {
            GroupTitle("This session")
            Stat("Sent via Nearby", "${state.sent}")
            Stat("Relayed for others", "${state.mesh.forwarded}")
            Stat("Received and stored", "${state.mesh.stored}")
            Stat("Delivered, confirmed", "${state.mesh.delivered}", live = state.mesh.delivered > 0)
            Stat("Duplicates dropped", "${state.mesh.duplicates}")
            Stat("Expired", "${state.mesh.expired}")
            Stat("Invalid or hop-limited", "${state.mesh.rejected}")
            Stat("Queue full", "${state.mesh.capacityDrops}", warn = state.mesh.capacityDrops > 0)
            Stat("Offered · retries", "${state.mesh.offered} · ${state.mesh.retries}")
            Stat("Alternate routes", "${state.mesh.alternateOffers}")
            Stat("Receipts reclaimed", "${state.mesh.reclaimedReceipts}")
            state.mesh.lastReceivedHops?.let { Stat("Last hop count", "$it") }
        }

        item {
            GroupTitle("Permissions")
            permissions.forEach { Stat(it.label, if (it.granted) "allowed" else "missing", live = it.granted, warn = !it.granted) }
        }

        item { GroupTitle("Events") }
        if (state.events.isEmpty()) {
            item { Text("Nothing yet.", style = MaterialTheme.typography.bodyMedium, color = Air.colors.mute) }
        }
        items(state.events, key = { it.id }) { event ->
            Row(Modifier.fillMaxWidth().hairlineBottom().padding(vertical = 10.dp)) {
                Text(eventTime(event.timestamp), style = Mono, color = Air.colors.faint)
                androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
                Text(event.description, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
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
