
package com.airping.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airping.app.network.LinkPhase
import com.airping.app.network.NetworkState
import com.airping.app.network.RadioStatus

@Composable
internal fun NearbyScreen(
    state: NetworkState,
    needsPermission: Boolean,
    requestPermission: () -> Unit,
    restart: () -> Unit,
    connect: (String) -> Unit,
    connectNext: () -> Unit,
    disconnect: (String) -> Unit,
    openChat: (String, String) -> Unit
) {
    val searching = state.discovery == RadioStatus.ACTIVE
    var query by rememberSaveable { mutableStateOf("") }
    val available = state.nearby
    val offered = available.filter { it.name.contains(query.trim(), ignoreCase = true) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageTitle("AirPing", "No signal. No problem.") }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    DiscoveryIndicator(searching)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when {
                                needsPermission -> "Nearby access required"
                                searching -> "Scanning nearby"
                                state.discovery == RadioStatus.STARTING -> "Starting Nearby…"
                                state.discovery == RadioStatus.ERROR -> "Nearby discovery failed"
                                else -> "Discovery is off"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Broadcast ${state.advertising.label} · Scan ${state.discovery.label}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (needsPermission) {
                    Text("Allow access to discover and connect to other Android phones.")
                    Button(onClick = requestPermission) { Text("Allow Nearby access") }
                } else if (state.advertising == RadioStatus.ERROR || state.discovery == RadioStatus.ERROR) {
                    Text("Check Bluetooth, Wi-Fi and Google Play services.")
                    OutlinedButton(onClick = restart) { Text("Restart Nearby") }
                }
                state.lastError?.let { ErrorText(it) }
            }
        }
        if (state.links.isNotEmpty()) item { GroupTitle("Connections") }
        items(state.links, key = { "link-${it.endpointId}" }) { link ->
            Panel {
                Text(link.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    when (link.phase) {
                        LinkPhase.REQUESTING -> "Connection requested"
                        LinkPhase.VERIFY -> "Check the verification code"
                        LinkPhase.CONNECTING -> "Waiting for both devices to accept"
                        LinkPhase.IDENTIFYING -> "Exchanging device identities"
                        LinkPhase.CONNECTED -> "Verified and connected"
                    },
                    color = if (link.phase == LinkPhase.CONNECTED) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val peerId = link.peerId
                if (link.phase == LinkPhase.CONNECTED && peerId != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { openChat(peerId, link.name) }) { Text("Chat") }
                        TextButton(onClick = { disconnect(link.endpointId) }) { Text("Disconnect") }
                    }
                }
            }
        }
        item { GroupTitle("Available devices") }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(32) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search devices") },
                singleLine = true
            )
        }
        if (query.isBlank() && offered.count { it.canConnect } > 1) {
            item {
                OutlinedButton(onClick = connectNext) { Text("Connect to a suggested device") }
            }
        }
        if (offered.isEmpty()) {
            item {
                Panel {
                    Text(if (available.isEmpty()) "No devices found" else "No device matches the search")
                    Text(
                        if (state.discovery == RadioStatus.PAUSED) "Scanning resumes when pairing finishes."
                        else "Keep AirPing open on both phones and move closer together.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        items(offered, key = { "offer-${it.endpointId}" }) { peer ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(peer.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(enabled = peer.canConnect, onClick = { connect(peer.endpointId) }) {
                        Text("Connect")
                    }
                }
            }
        }
    }
}

@Composable
internal fun GroupTitle(label: String) {
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun DiscoveryIndicator(active: Boolean) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val alpha by animateFloatAsState(if (active) 0.36f else 0.15f, label = "Discovery indicator")
    Canvas(Modifier.size(48.dp)) {
        drawCircle(color.copy(alpha = alpha), radius = size.minDimension * 0.47f, style = Stroke(1.dp.toPx()))
        drawCircle(color.copy(alpha = alpha), radius = size.minDimension * 0.32f, style = Stroke(1.dp.toPx()))
        drawCircle(color, radius = size.minDimension * 0.11f)
    }
}

internal val RadioStatus.label: String
    get() = when (this) {
        RadioStatus.OFF -> "off"
        RadioStatus.STARTING -> "starting"
        RadioStatus.ACTIVE -> "active"
        RadioStatus.PAUSED -> "paused while pairing"
        RadioStatus.ERROR -> "error"
    }
