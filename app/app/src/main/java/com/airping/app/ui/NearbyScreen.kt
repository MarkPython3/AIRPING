package com.airping.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Color
import com.airping.app.sos.SosDemo
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.airping.app.network.LinkPhase
import com.airping.app.network.NetworkState
import com.airping.app.network.RadioStatus
import com.airping.app.ui.theme.Air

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
    val searching = state.discovery == RadioStatus.ACTIVE && !needsPermission
    var query by rememberSaveable { mutableStateOf("") }
    val available = state.nearby
    val offered = available.filter { it.name.contains(query.trim(), ignoreCase = true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding) {
        item(key = "title") { PageTitle("Nearby", "No signal. No problem.") }

        item(key = "status") {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).animateContentSize(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val connected = state.links.count { it.phase == LinkPhase.CONNECTED }
                val healthy = !needsPermission && state.advertising != RadioStatus.ERROR && state.discovery != RadioStatus.ERROR
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Radar(searching || (healthy && connected > 0), Modifier.size(84.dp), peers = if (healthy) connected else 0)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // The headline states the result; it changes as an event, not a flicker.
                        AnimatedContent(
                            targetState = when {
                                needsPermission -> "Nearby access needed"
                                healthy && connected == 1 -> "Connected to 1 phone"
                                healthy && connected > 1 -> "Connected to $connected phones"
                                searching -> "Listening"
                                state.discovery == RadioStatus.STARTING -> "Starting"
                                state.discovery == RadioStatus.PAUSED -> "Paused while pairing"
                                state.discovery == RadioStatus.ERROR -> "Discovery failed"
                                else -> "Discovery is off"
                            },
                            transitionSpec = {
                                (fadeIn(tween(220, delayMillis = 60)) +
                                    slideInVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { it / 3 }) togetherWith
                                    fadeOut(tween(120))
                            },
                            label = "nearby-headline"
                        ) { headline ->
                            Text(headline, style = MaterialTheme.typography.headlineSmall)
                        }
                        if (healthy && connected > 0) {
                            Text(
                                "Messages can hop through them",
                                style = MaterialTheme.typography.bodySmall,
                                color = Air.colors.signal
                            )
                        }
                        Text(
                            "Broadcast ${state.advertising.label}  ·  Scan ${state.discovery.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (healthy && connected > 0) Air.colors.faint else Air.colors.mute
                        )
                    }
                }
                if (needsPermission) {
                    Text(
                        "Allow access to discover and connect to other Android phones.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Air.colors.mute
                    )
                    InkButton("Allow Nearby access", requestPermission, Modifier.fillMaxWidth())
                } else if (state.advertising == RadioStatus.ERROR || state.discovery == RadioStatus.ERROR) {
                    Text("Check Bluetooth, Wi-Fi and Google Play services.", style = MaterialTheme.typography.bodyMedium, color = Air.colors.mute)
                    LineButton("Restart Nearby", restart)
                }
                state.lastError?.let { ErrorText(it) }
            }
        }

        if (state.links.isNotEmpty()) item(key = "links-title") {
            val connected = state.links.count { it.phase == LinkPhase.CONNECTED }
            GroupTitle(if (connected > 0) "Connected · $connected" else "Connecting")
        }
        items(state.links, key = { "link-${it.endpointId}" }) { link ->
            val live = link.phase == LinkPhase.CONNECTED
            val peerId = link.peerId
            val hq = link.peerId == SosDemo.ADMIN_ID || SosDemo.isAdmin(link.name)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 68.dp).hairlineBottom().animateItem(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Monogram(link.name, live = live, ring = if (hq) Air.colors.ink else Color.Unspecified)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(link.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (link.phase) {
                            LinkPhase.REQUESTING -> "Connecting…"
                            LinkPhase.VERIFY -> "Confirming…"
                            LinkPhase.CONNECTING -> "Waiting for both to accept"
                            LinkPhase.IDENTIFYING -> "Saying hello…"
                            LinkPhase.CONNECTED -> if (hq) "Receives SOS" else "Connected"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (live) Air.colors.signal else Air.colors.mute
                    )
                }
                if (live && peerId != null) {
                    Spacer(Modifier.width(8.dp))
                    QuietButton("Disconnect", { disconnect(link.endpointId) }, color = Air.colors.faint)
                    Spacer(Modifier.width(12.dp))
                    InkButton("Chat", { openChat(peerId, link.name) })
                }
            }
        }

        item(key = "available-title") {
            Row(verticalAlignment = Alignment.Bottom) {
                GroupTitle("Around you", Modifier.weight(1f))
                if (query.isBlank() && offered.count { it.canConnect } > 1) {
                    QuietButton("Connect to suggested", connectNext, Modifier.padding(bottom = 2.dp))
                }
            }
        }
        if (available.size > 4 || query.isNotEmpty()) {
            item(key = "search") {
                Field(
                    value = query,
                    onValueChange = { query = it.take(32) },
                    label = "Search",
                    placeholder = "Device name",
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        if (offered.isEmpty()) {
            item(key = "empty") {
                Column(
                    Modifier.fillMaxWidth().hairlineTop().padding(vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        if (available.isEmpty()) "Nobody in range yet" else "No device matches",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (state.discovery == RadioStatus.PAUSED) "Scanning resumes when pairing finishes."
                        else "Keep AirPing open on both phones and move a little closer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Air.colors.mute
                    )
                }
            }
        }
        items(offered, key = { "offer-${it.endpointId}" }) { peer ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).hairlineBottom().animateItem(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Monogram(peer.name)
                Spacer(Modifier.width(14.dp))
                Text(
                    peer.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LineButton("Connect", { connect(peer.endpointId) }, enabled = peer.canConnect)
            }
        }
    }
}

internal val RadioStatus.label: String
    get() = when (this) {
        RadioStatus.OFF -> "off"
        RadioStatus.STARTING -> "starting"
        RadioStatus.ACTIVE -> "on"
        RadioStatus.PAUSED -> "paused"
        RadioStatus.ERROR -> "error"
    }
