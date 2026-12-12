package com.airping.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.airping.app.AirPingViewModel
import com.airping.app.network.LinkPhase
import com.airping.app.sos.SosCategory
import com.airping.app.sos.SosState
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val HOLD_MS = 2_000L

/**
 * Emergency, in the same ink-on-black language as the rest of the app. Seriousness comes from
 * scale, weight and stillness, not from red. Green keeps its one meaning: this SOS is live.
 * Red is kept for what actually went wrong (expired, undeliverable).
 */
@Composable
internal fun SosScreen(
    model: AirPingViewModel,
    hasName: Boolean,
    permissionsMissing: Boolean,
    openNearby: () -> Unit
) {
    val air = Air.colors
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
    val verifiedLinks = network.links.count { it.phase == LinkPhase.CONNECTED }
    val chooseSetup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::importSos)
    }

    Column(
        Modifier.fillMaxSize().testTag("sos-screen").verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter).padding(bottom = 32.dp)
    ) {
        PageTitle("Emergency SOS", "Ask the organizers for help, even with no signal.")
        error?.let { Box(Modifier.padding(bottom = 12.dp)) { ErrorText(it) } }

        if (gateway) {
            // ── This phone is the event's gateway ─────────────────────────────────────────
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Radar(active = verifiedLinks > 0, modifier = Modifier.size(72.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Gateway", style = MaterialTheme.typography.headlineSmall)
                    Text("Keep AirPing open on this phone.", style = MaterialTheme.typography.bodySmall, color = air.mute)
                }
            }
            GroupTitle("Status")
            Stat("Organizer system", backend)
            Stat("Verified mesh links", "$verifiedLinks", live = verifiedLinks > 0, warn = verifiedLinks == 0)
            QuietButton("Manage Nearby connections", openNearby, Modifier.padding(top = 8.dp))
        } else {
            val active = incident != null && incident === latest && !incident.state.terminal
            if (active) {
                // ── An SOS is live: show where it is ──────────────────────────────────────
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Radar(active = true, modifier = Modifier.size(72.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("SOS active", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Keep AirPing open. Stay where you are if it's safe.",
                            style = MaterialTheme.typography.bodySmall,
                            color = air.mute
                        )
                    }
                }
            } else if (canActivate || latest == null) {
                // ── Ready ─────────────────────────────────────────────────────────────────
                Spacer(Modifier.height(20.dp))
                HoldSosButton(enabled = canActivate) {
                    selected = null
                    model.activateSos(category)
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "Delivery isn't guaranteed. If you can, call 112.",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = air.mute,
                    textAlign = TextAlign.Center
                )
                GroupTitle("What's happening (optional)")
                CategoryPills(category) { category = it }
            }

            if (incident != null) {
                GroupTitle(if (active) "Progress" else "Last SOS · " + shortTime(incident.createdAt))
                SosTimeline(incident.state, incident.createdAt, incident.acknowledgedAt)

                val note = when {
                    incident.cancelAt != null -> when {
                        incident.state == SosState.CANCELLED -> "Cancellation accepted."
                        incident.cancelReviewed -> "Cancellation reviewed by the organizer."
                        incident.state == SosState.RESOLVED -> "The organizer resolved this incident."
                        incident.cancelDelivered -> "Cancellation reached the gateway. Waiting for the organizer."
                        else -> "Cancellation saved on this phone. Not delivered yet."
                    }
                    incident.state == SosState.GATEWAY_RECEIVED -> "Waiting for the organizer system to confirm."
                    incident.state == SosState.QUEUED || incident.state == SosState.DELIVERY_UNCONFIRMED ->
                        "It moves on as soon as a verified mesh path appears. Keep AirPing open."
                    else -> null
                }
                note?.let {
                    Text(
                        it,
                        Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = air.mute
                    )
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if ((incident.state == SosState.QUEUED || incident.state == SosState.DELIVERY_UNCONFIRMED) && verifiedLinks == 0) {
                        QuietButton("Find people nearby", openNearby)
                    }
                    if (incident.cancelAt == null && incident.state != SosState.RESOLVED && incident.state != SosState.CANCELLED) {
                        QuietButton("Report accidental activation", { cancelling = incident.id }, enabled = !busy, color = air.mute)
                    }
                }
            }

            if (setup == null || !hasName || permissionsMissing) {
                GroupTitle("Before it can be delivered")
                if (setup == null) Stat("Organizer setup file", "missing", warn = true)
                if (!hasName) Stat("Profile name", "missing", warn = true)
                if (permissionsMissing) Stat("Nearby permissions", "missing", warn = true)
                if (!hasName || permissionsMissing) QuietButton("Open Nearby setup", openNearby, Modifier.padding(top = 8.dp))
            }

            if (recent.size > 1) {
                GroupTitle("Earlier")
                recent.forEach { row ->
                    PressableRow({ selected = row.id }, Modifier.heightIn(min = 44.dp).hairlineBottom()) {
                        Text(
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(row.createdAt)),
                            Modifier.weight(1f),
                            style = Mono,
                            color = if (row.id == incident?.id) air.ink else air.mute
                        )
                        Text(row.state.shortLabel, style = MaterialTheme.typography.bodySmall, color = air.mute)
                    }
                }
            }
        }

        GroupTitle("Organizer")
        PressableRow({ configurationOpen = !configurationOpen }, Modifier.heightIn(min = 44.dp)) {
            Text(
                if (gateway) "Gateway provisioned" else if (setup != null) "Event gateway provisioned" else "SOS setup",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            val turn by animateFloatAsState(if (configurationOpen) -90f else 180f, label = "chevron")
            Chevron(Modifier.size(16.dp).graphicsLayer { rotationZ = turn }, color = air.mute)
        }
        AnimatedVisibility(configurationOpen, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                local?.let {
                    Text("This device", style = MaterialTheme.typography.labelSmall, color = air.mute)
                    Text(it.deviceId.toString(), style = Mono)
                }
                LineButton(
                    "Import SOS setup file",
                    { chooseSetup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    enabled = !busy
                )
            }
        }
    }

    cancelling?.let { id ->
        AirDialog(
            title = "Report accidental activation?",
            onDismiss = { cancelling = null },
            confirm = { InkButton("Request cancellation", { cancelling = null; model.cancelSos(id) }) },
            dismiss = { QuietButton("Keep SOS active", { cancelling = null }, color = air.mute) }
        ) {
            Text(
                "AirPing sends a cancellation request. The organizer decides whether to close the incident.",
                style = MaterialTheme.typography.bodyMedium,
                color = air.mute
            )
        }
    }
}

/** Short names for the timeline and the history list. */
private val SosState.shortLabel: String
    get() = when (this) {
        SosState.QUEUED -> "Saved"
        SosState.GATEWAY_RECEIVED -> "At gateway"
        SosState.BACKEND_RECEIVED -> "With organizers"
        SosState.OPERATOR_ACKNOWLEDGED -> "Acknowledged"
        SosState.IN_PROGRESS -> "Help on the way"
        SosState.RESOLVED -> "Resolved"
        SosState.CANCELLED -> "Cancelled"
        SosState.DELIVERY_UNCONFIRMED -> "Unconfirmed"
        SosState.EXPIRED -> "Expired"
    }

private val Steps = listOf(
    SosState.QUEUED to "Saved on this phone",
    SosState.GATEWAY_RECEIVED to "Reached the event gateway",
    SosState.BACKEND_RECEIVED to "Organizers received it",
    SosState.OPERATOR_ACKNOWLEDGED to "An organizer acknowledged",
    SosState.IN_PROGRESS to "Help is on the way",
    SosState.RESOLVED to "Resolved"
)

/**
 * Where the SOS is on its way to a person. Done steps are solid, the current one breathes
 * in green, the rest are open rings. A single hairline spine ties them together.
 */
@Composable
internal fun SosTimeline(state: SosState, createdAt: Long, acknowledgedAt: Long?) {
    val air = Air.colors
    val reached = when (state) {
        SosState.DELIVERY_UNCONFIRMED, SosState.EXPIRED -> 0
        SosState.CANCELLED -> -1
        else -> Steps.indexOfFirst { it.first == state }
    }
    val live = !state.terminal
    val pulse = rememberInfiniteTransition(label = "sos-step")
    val t by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "sos-step-t")

    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Steps.forEachIndexed { i, (_, label) ->
            val done = i < reached || (i == reached && !live)
            val current = i == reached && live
            val last = i == Steps.lastIndex
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.width(28.dp).height(44.dp)) {
                    val dotColor = air.ink
                    val spine = air.hairline
                    val signal = air.signal
                    Canvas(Modifier.matchParentSize()) {
                        val cx = 10.dp.toPx()
                        val cy = 12.dp.toPx()
                        val w = 1.dp.toPx()
                        if (!last) drawLine(if (i < reached) dotColor.copy(alpha = 0.6f) else spine, Offset(cx, cy + 6.dp.toPx()), Offset(cx, size.height + cy - 6.dp.toPx()), w)
                        when {
                            current -> {
                                drawCircle(signal.copy(alpha = (1f - t) * 0.8f), (4f + 10f * t).dp.toPx(), Offset(cx, cy), style = Stroke(w))
                                drawCircle(signal, 4.dp.toPx(), Offset(cx, cy))
                            }
                            done -> drawCircle(dotColor, 4.dp.toPx(), Offset(cx, cy))
                            else -> drawCircle(spine, 4.dp.toPx(), Offset(cx, cy), style = Stroke(w * 1.25f))
                        }
                    }
                }
                Text(
                    label,
                    Modifier.weight(1f).padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                    color = when {
                        current -> air.ink
                        done -> air.ink
                        else -> air.faint
                    }
                )
                val time = when (i) {
                    0 -> createdAt
                    3 -> acknowledgedAt
                    else -> null
                }
                if (time != null && (done || current)) {
                    Text(clockTime(time), Modifier.padding(top = 3.dp), style = Mono, color = air.mute)
                }
            }
        }
        when (state) {
            SosState.CANCELLED -> Text("Cancelled by the organizer.", style = MaterialTheme.typography.bodyMedium, color = air.mute)
            SosState.EXPIRED -> ErrorText("The transmission window expired before it was delivered.")
            SosState.DELIVERY_UNCONFIRMED -> ErrorText("Delivery is unconfirmed.")
            else -> Unit
        }
    }
}

@Composable
private fun CategoryPills(selected: SosCategory, choose: (SosCategory) -> Unit) {
    val air = Air.colors
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SosCategory.entries.forEach { option ->
            val on = option == selected
            val bg by animateColorAsState(if (on) air.ink else air.paper, label = "pill-bg")
            val fg by animateColorAsState(if (on) air.paper else air.mute, label = "pill-fg")
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .background(bg, RoundedCornerShape(50))
                    .border(1.dp, if (on) air.ink else air.hairline, RoundedCornerShape(50))
                    .selectable(selected = on, role = Role.RadioButton, onClick = { choose(option) }),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (option == SosCategory.UNSPECIFIED) "Not sure" else option.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Hold to send. A ring at rest; while you hold, an ink arc draws itself around it and the
 * ring fills from the centre until it is solid. Lifting early lets it drain back.
 * Two seconds is long enough to be deliberate, short enough for a frightened hand.
 */
@Composable
private fun SosLabel(enabled: Boolean, color: Color, hint: Color, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "SOS",
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, letterSpacing = 0.08.em),
                fontWeight = FontWeight.SemiBold,
                color = color
            )
            Text(if (enabled) "Hold 2 seconds" else "Unavailable", style = MaterialTheme.typography.labelSmall, color = hint)
        }
    }
}

@Composable
internal fun HoldSosButton(enabled: Boolean, activate: () -> Unit) {
    val air = Air.colors
    var progress by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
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
    // While held, progress tracks time exactly. On release it drains back with a spring.
    val shown by animateFloatAsState(
        progress,
        if (holding) spring(stiffness = Spring.StiffnessHigh * 4) else spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow),
        label = "sos-progress"
    )
    val scale by animateFloatAsState(
        if (holding) 0.96f else 1f,
        spring(dampingRatio = 1f, stiffness = if (holding) Spring.StiffnessHigh else Spring.StiffnessMedium),
        label = "sos-press"
    )

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(224.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (enabled) onClick(label = "Open SOS confirmation") { accessible = true; true }
                    else disabled()
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(onPress = {
                        coroutineScope {
                            holding = true
                            val hold = launch {
                                val start = withFrameNanos { it }
                                var lastTick = 0
                                while (true) {
                                    val elapsed = withFrameNanos { (it - start) / 1_000_000 }
                                    progress = (elapsed.toFloat() / HOLD_MS).coerceIn(0f, 1f)
                                    // A soft tick each half second, so the hand knows it's working.
                                    val tick = (elapsed / 500).toInt()
                                    if (tick > lastTick && elapsed < HOLD_MS) {
                                        lastTick = tick
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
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
                                holding = false
                                progress = 0f
                            }
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize()) {
                val r = size.minDimension / 2
                val c = Offset(size.width / 2, size.height / 2)
                val hair = 1.dp.toPx()
                val arc = 3.dp.toPx()
                // Outer hairline and the inner ring that reads as "press here".
                drawCircle(air.hairline, r - hair, c, style = Stroke(hair))
                drawCircle(if (enabled) air.ink.copy(alpha = 0.9f) else air.hairline, r - 14.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
                if (shown > 0f) {
                    // Ink rises from the centre…
                    val e = 1f - (1f - shown) * (1f - shown)
                    drawCircle(air.ink, (r - 14.dp.toPx()) * e, c)
                    // …while the arc closes the loop around it.
                    val inset = arc / 2 + hair
                    drawArc(
                        air.ink, -90f, 360f * shown, false,
                        Offset(c.x - r + inset, c.y - r + inset), Size((r - inset) * 2, (r - inset) * 2),
                        style = Stroke(arc, cap = StrokeCap.Round)
                    )
                }
            }
            // The label is drawn twice: ink outside the fill, paper inside it, clipped to the
            // growing circle, so the letters invert exactly where the ink passes through them.
            SosLabel(enabled, if (enabled) air.ink else air.faint, air.mute)
            if (shown > 0f) {
                SosLabel(
                    enabled, air.paper, air.paper.copy(alpha = 0.7f),
                    Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
                        val r = (size.minDimension / 2 - 14.dp.toPx()) * (1f - (1f - shown) * (1f - shown))
                        clipPath(Path().apply { addOval(Rect(center, r)) }) { this@drawWithContent.drawContent() }
                    }
                )
            }
        }
    }

    if (accessible && enabled) {
        AirDialog(
            title = "Activate SOS?",
            onDismiss = { accessible = false },
            confirm = { InkButton("Send SOS", { accessible = false; action() }, enabled = ready) },
            dismiss = { QuietButton("Cancel", { accessible = false }, color = air.mute) }
        ) {
            Text(
                if (ready) "Confirm to send your emergency request." else "Confirmation is available in two seconds.",
                style = MaterialTheme.typography.bodyMedium,
                color = air.mute
            )
        }
    }
}
