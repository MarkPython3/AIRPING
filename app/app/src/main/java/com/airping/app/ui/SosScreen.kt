package com.airping.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airping.app.AirPingViewModel
import com.airping.app.network.LinkPhase
import com.airping.app.sos.SosCategory
import com.airping.app.sos.SosState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val HOLD_MS = 2_000L
private val sosRed = Color(0xFFB91C2B)

@Composable
internal fun SosScreen(
    model: AirPingViewModel,
    hasName: Boolean,
    permissionsMissing: Boolean,
    openNearby: () -> Unit
) {
    val recent by model.sosIncidents.collectAsState()
    val setup by model.sosSetup.collectAsState()
    val error by model.sosError.collectAsState()
    val busy by model.sosBusy.collectAsState()
    val backend by model.gatewayBackend.collectAsState()
    val network by model.network.state.collectAsState()
    val local by model.identity.collectAsState()
    var category by rememberSaveable { mutableStateOf(SosCategory.UNSPECIFIED) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var cancelling by rememberSaveable { mutableStateOf<String?>(null) }
    var configurationOpen by rememberSaveable { mutableStateOf(false) }
    val latest = recent.firstOrNull()
    val incident = recent.firstOrNull { it.id == selected } ?: latest
    val gateway = setup?.isGateway == true
    val canActivate = !busy && (latest == null || latest.state.terminal)
    val chooseSetup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::importSos)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PageTitle("Emergency SOS", "Request on-site assistance over AirPing’s offline mesh.")
        Text("AirPing is a supplementary assistance channel. Delivery is not guaranteed. For emergencies, call 112 if you can.")
        error?.let { ErrorText(it) }

        if (gateway) {
            Panel {
                GroupTitle("SOS gateway")
                Text(backend, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                val verifiedLinks = network.links.count { it.phase == LinkPhase.CONNECTED }
                Text(if (verifiedLinks == 0) "Mesh has no verified links." else "Verified mesh links: $verifiedLinks")
                Text("Keep AirPing open on this device.")
                TextButton(onClick = openNearby) { Text("Manage Nearby connections") }
            }
        } else {
            if (incident != null) {
                Panel {
                    GroupTitle("SOS incident")
                    Text(incident.state.label, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text("Created " + DateFormat.getDateTimeInstance().format(Date(incident.createdAt)))
                    incident.acknowledgedAt?.let {
                        Text("Acknowledged " + DateFormat.getDateTimeInstance().format(Date(it)))
                    }
                    if (incident.cancelAt != null) {
                        val cancellation = when {
                            incident.state == SosState.CANCELLED -> "Cancellation accepted."
                            incident.cancelReviewed -> "Cancellation reviewed by the organizer."
                            incident.state == SosState.RESOLVED -> "The organizer resolved this incident."
                            incident.cancelDelivered -> "Cancellation saved by the gateway. Organizer decision pending."
                            else -> "Cancellation saved locally. Delivery is unconfirmed."
                        }
                        Text(cancellation)
                    } else if (incident.state != SosState.RESOLVED && incident.state != SosState.CANCELLED) {
                        TextButton(onClick = { cancelling = incident.id }, enabled = !busy) {
                            Text("Report accidental activation")
                        }
                    }
                    if (incident.state == SosState.GATEWAY_RECEIVED) {
                        Text("Waiting for confirmation from the organizer system.")
                    }
                    if (incident.state == SosState.QUEUED || incident.state == SosState.DELIVERY_UNCONFIRMED) {
                        Text("Delivery can resume when a verified mesh path returns. Keep AirPing open.")
                        if (network.links.none { it.phase == LinkPhase.CONNECTED }) {
                            TextButton(onClick = openNearby) { Text("Manage Nearby connections") }
                        }
                    }
                }
            }
            if (canActivate || latest == null) {
                HoldSosButton(enabled = canActivate) {
                    selected = null
                    model.activateSos(category)
                }
                Text("Hold for 2 seconds to save an SOS.", style = MaterialTheme.typography.bodyMedium)
                Panel {
                    GroupTitle("Category (optional)")
                    SosCategory.entries.forEach { option ->
                        RadioButtonChoice(option.label, option == category) { category = option }
                    }
                }
            }
            if (setup == null || !hasName || permissionsMissing) {
                Panel {
                    GroupTitle("Delivery setup")
                    if (setup == null) Text("An organizer setup file is needed to send saved alerts to the event gateway.")
                    if (!hasName || permissionsMissing) {
                        Text("Nearby needs a profile and radio permissions to deliver your saved SOS.")
                        TextButton(onClick = openNearby) { Text("Open Nearby setup") }
                    }
                }
            }
            if (recent.size > 1) {
                Panel {
                    GroupTitle("Recent incidents")
                    recent.forEach { row ->
                        val time = DateFormat.getDateTimeInstance().format(Date(row.createdAt))
                        TextButton(onClick = { selected = row.id }) { Text("$time · ${row.state.label}") }
                    }
                }
            }
        }

        TextButton(onClick = { configurationOpen = !configurationOpen }) {
            Text(if (configurationOpen) "Hide SOS setup" else "SOS setup")
        }
        if (configurationOpen) {
            Panel {
                GroupTitle("Organizer provisioning")
                Text(if (gateway) "Gateway provisioned" else if (setup != null) "Event gateway provisioned" else "Setup file needed")
                local?.let { Text("Device ID ${it.deviceId}", style = MaterialTheme.typography.bodySmall) }
                Button(onClick = { chooseSetup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    enabled = !busy) { Text("Import SOS setup file") }
            }
        }
    }

    cancelling?.let { id ->
        AlertDialog(
            onDismissRequest = { cancelling = null },
            title = { Text("Report accidental activation?") },
            text = { Text("AirPing will send a cancellation request. The organizer decides whether to close the incident.") },
            confirmButton = {
                Button(onClick = { cancelling = null; model.cancelSos(id) }) { Text("Request cancellation") }
            },
            dismissButton = { TextButton(onClick = { cancelling = null }) { Text("Keep SOS active") } }
        )
    }
}

@Composable
private fun RadioButtonChoice(label: String, selected: Boolean, choose: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = choose)
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(end = 12.dp))
        Text(label)
    }
}

@Composable
internal fun HoldSosButton(enabled: Boolean, activate: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    var accessible by rememberSaveable { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val action by rememberUpdatedState {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        activate()
    }
    LaunchedEffect(accessible) {
        ready = false
        if (accessible) {
            delay(HOLD_MS)
            ready = true
        }
    }

    Box(
        Modifier.fillMaxWidth().heightIn(min = 88.dp)
            .background(if (enabled) sosRed else Color(0xFF792332), RoundedCornerShape(18.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) onClick(label = "Open SOS confirmation") { accessible = true; true }
                else disabled()
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    coroutineScope {
                        val hold = launch {
                            val start = withFrameNanos { it }
                            while (true) {
                                val elapsed = withFrameNanos { (it - start) / 1_000_000 }
                                progress = (elapsed.toFloat() / HOLD_MS).coerceIn(0f, 1f)
                                if (elapsed >= HOLD_MS) {
                                    action()
                                    break
                                }
                            }
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            hold.cancel()
                            progress = 0f
                        }
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Text("SOS", Modifier.padding(12.dp), color = Color.White, style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.ExtraBold)
        if (progress > 0) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                color = Color.White, trackColor = Color.White.copy(alpha = 0.3f)
            )
        }
    }

    if (accessible && enabled) {
        AlertDialog(
            onDismissRequest = { accessible = false },
            title = { Text("Activate SOS?") },
            text = { Text(if (ready) "Confirm to save your emergency request." else "Confirmation is available in two seconds.") },
            confirmButton = {
                Button(enabled = ready, onClick = { accessible = false; action() }) { Text("Send SOS") }
            },
            dismissButton = { TextButton(onClick = { accessible = false }) { Text("Cancel") } }
        )
    }
}
