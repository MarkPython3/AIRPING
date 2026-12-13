package com.airping.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.airping.app.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import com.airping.app.DemoSos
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
import com.airping.app.sos.SosDemo
import com.airping.app.data.StoredMessage
import com.airping.app.sos.HqStatus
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
    val error by model.sosError.collectAsState()
    val network by model.network.state.collectAsState()
    val local by model.identity.collectAsState()
    val active by model.demoSos.collectAsState()
    var category by rememberSaveable { mutableStateOf(SosCategory.UNSPECIFIED) }
    val organizer = local?.deviceId == SosDemo.adminId
    val nearby = network.links.count { it.phase == LinkPhase.CONNECTED }

    Column(
        Modifier.fillMaxSize().testTag("sos-screen").verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter).padding(bottom = 32.dp)
    ) {
        if (organizer) {
            PageTitle(SosDemo.ADMIN_NAME, "Relays SOS from the mesh to the dashboard.")
            error?.let { Box(Modifier.padding(bottom = 12.dp)) { ErrorText(it) } }
            OrganizerInbox(model, nearby)
            return@Column
        }
        PageTitle("Emergency SOS", "Ask the organizers for help, even with no signal.")
        error?.let { Box(Modifier.padding(bottom = 12.dp)) { ErrorText(it) } }

        // Holding SOS dissolves into the live timeline; stopping it eases back to the button.
        AnimatedContent(
            targetState = active,
            contentKey = { it != null },
            transitionSpec = {
                val settle = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
                (fadeIn(tween(260, delayMillis = 120)) + scaleIn(settle, initialScale = 0.98f)) togetherWith
                    (fadeOut(tween(240)) + scaleOut(settle, targetScale = if (targetState != null) 1.02f else 0.98f)) using
                    SizeTransform(clip = false)
            },
            label = "sos-state"
        ) { sos ->
            if (sos != null) {
                ActiveSos(model, sos, nearby)
            } else {
                Column {
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        HoldSosButton(enabled = hasName) { model.sendSos(category) }
                    }
                    Text(
                        "Delivery isn't guaranteed. If you can, call 112.",
                        style = MaterialTheme.typography.bodySmall,
                        color = air.mute,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)
                    )
                    CategoryPills(category) { category = it }
                    Spacer(Modifier.height(24.dp))
                    Stat("Phones nearby", nearby.toString(), live = nearby > 0)
                    if (!hasName) Stat("Profile name", "missing", warn = true)
                    if (permissionsMissing) Stat("Nearby permissions", "missing", warn = true)
                    if (!hasName || permissionsMissing || nearby == 0) {
                        QuietButton("Open Nearby", openNearby, Modifier.padding(top = 8.dp))
                    }
                }
            }
        }

        GroupTitle("Organizer")
        Text(
            "SOS hops phone to phone over Bluetooth to the phone named ${SosDemo.ADMIN_NAME}, which puts it on the dashboard.",
            style = MaterialTheme.typography.bodySmall,
            color = air.mute
        )
    }
}

/** The live SOS: reads its progress from the chat trail with Festival HQ, buzzes on each new step. */
@Composable
private fun ActiveSos(model: AirPingViewModel, sos: DemoSos, nearby: Int) {
    val trail by remember { model.history(SosDemo.ADMIN_ID, 10) }.collectAsState<List<StoredMessage>, List<StoredMessage>?>(null)
    val progress = trail?.let { demoProgress(it, sos.at) }
    val haptics = LocalHapticFeedback.current
    // Only steps that land while this screen watches count as news: the first load is not.
    var seen by remember(sos.at) { mutableStateOf<Int?>(null) }
    var reachedAt by remember(sos.at) { mutableStateOf<Long?>(null) }
    LaunchedEffect(progress?.step) {
        val step = progress?.step ?: return@LaunchedEffect
        val before = seen
        seen = step
        if (before != null && step > before) {
            if (before < 1) reachedAt = System.currentTimeMillis()
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sos.at) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    SosActiveContent(
        sos = sos,
        progress = progress ?: DemoProgress(0, null, null, null),
        reachedAt = reachedAt,
        nearby = nearby,
        now = now,
        stop = model::stopSos,
        done = model::closeSos
    )
}

@Composable
internal fun SosActiveContent(
    sos: DemoSos,
    progress: DemoProgress,
    reachedAt: Long?,
    nearby: Int,
    now: Long,
    stop: () -> Unit,
    done: () -> Unit
) {
    val air = Air.colors
    val step = progress.step
    val resolved = step == 3
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Radar(active = !resolved, modifier = Modifier.size(72.dp), peers = if (resolved) 0 else nearby)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        when (step) { 3 -> "Resolved"; 2 -> "Help is coming"; else -> "SOS active" },
                        style = MaterialTheme.typography.headlineMedium, color = air.ink
                    )
                    Text(
                        when (step) {
                            3 -> "The organizers closed your SOS."
                            2 -> "Stay where you are if it's safe."
                            1 -> "The organizers have it."
                            else -> "Looking for a path to the organizers…"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (step in 1..2) air.signal else air.mute
                    )
                }
                Text(
                    progress.resolvedAt?.let { "Closed after ${elapsed(it - sos.at)}" }
                        ?: "${elapsed(now - sos.at)} since SOS",
                    style = Mono,
                    color = air.faint
                )
            }
        }
        GroupTitle("Progress")
        DemoSosTimeline(progress, reachedAt, Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        Stat("Type", sos.category.label)
        Stat("Phones nearby", nearby.toString(), live = nearby > 0)
        if (resolved) {
            InkButton("Done", done, Modifier.fillMaxWidth().padding(top = 24.dp))
        } else {
            InkButton("Stop SOS", stop, Modifier.fillMaxWidth().padding(top = 24.dp))
        }
    }
}

/** The organizer phone (Festival HQ): every SOS that reached it, and whether it's on the dashboard. */
@Composable
private fun OrganizerInbox(model: AirPingViewModel, nearby: Int) {
    val inbox by model.organizerInbox.collectAsState()
    val posted by model.posted.collectAsState()
    val status by model.hqStatus.collectAsState()
    OrganizerInboxContent(inbox, posted, nearby, status)
}

/** One row per person, newest first: their latest message says whether they still need help. */
internal fun organizerPeople(inbox: List<StoredMessage>) = inbox.groupBy { it.peerId }.values.map { it.first() }

@Composable
internal fun OrganizerInboxContent(
    inbox: List<StoredMessage>,
    posted: Set<String>,
    nearby: Int,
    status: Map<String, String> = emptyMap()
) {
    val air = Air.colors
    val people = organizerPeople(inbox)
    val needHelp = people.count { HqStatus.needsHelp(it, status) }
    val pending = inbox.count { "${it.peerId}/${it.id}" !in posted }
    val haptics = LocalHapticFeedback.current

    // A new alert gets a green flash on its row and a buzz. The first load on entry does not.
    val newest = inbox.firstOrNull { it.body.startsWith("SOS from") }
    val newestKey = newest?.let { "${it.peerId}/${it.id}" }
    val enteredAt = remember { System.currentTimeMillis() }
    var seen by remember { mutableStateOf<String?>(null) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(newestKey) {
        val before = seen
        seen = newestKey
        if (newestKey == null || newestKey == before || System.currentTimeMillis() - enteredAt < 1_000) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        flash.snapTo(1f)
        flash.animateTo(0f, tween(1400, easing = LinearEasing))
    }

    if (air.dark) HqBanner()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Radar(active = nearby > 0, modifier = Modifier.size(72.dp), peers = nearby)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(
                if (needHelp > 0) "$needHelp need${if (needHelp == 1) "s" else ""} help" else "Listening for SOS",
                style = MaterialTheme.typography.headlineSmall,
                color = air.ink
            )
            Text(
                when (nearby) {
                    0 -> "No phones connected yet."
                    1 -> "On the mesh with 1 phone."
                    else -> "On the mesh with $nearby phones."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (nearby > 0) air.signal else air.mute
            )
        }
    }
    Stat("Phones nearby", nearby.toString(), live = nearby > 0)
    Stat("Need help now", needHelp.toString(), live = needHelp > 0)
    Stat(
        "Dashboard",
        when {
            pending > 0 -> "Posting · $pending"
            inbox.isEmpty() -> "Waiting"
            else -> "Up to date"
        },
        live = pending == 0 && inbox.isNotEmpty()
    )

    GroupTitle("People")
    if (people.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().hairlineTop().padding(top = 40.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AirPingMark(Modifier.size(36.dp), live = false)
            Spacer(Modifier.height(6.dp))
            Text("Waiting for SOS", style = MaterialTheme.typography.titleLarge)
            Text(
                "Phones that hold SOS reach this phone over the mesh.",
                style = MaterialTheme.typography.bodyMedium,
                color = air.mute,
                textAlign = TextAlign.Center
            )
        }
    }
    people.forEach { latest ->
        // Still asking for help: their latest message is an alert the dashboard hasn't closed.
        val active = HqStatus.needsHelp(latest, status)
        val answer = if (latest.body.startsWith("SOS from")) status[HqStatus.keyOf(latest)] else null
        val lastAlert = inbox.firstOrNull { it.peerId == latest.peerId && it.body.startsWith("SOS from") }
        val onDashboard = "${latest.peerId}/${latest.id}" in posted
        val name = lastAlert?.body?.removePrefix("SOS from ")?.substringBefore(" · ")
            ?: latest.body.removePrefix("SOS stopped by ")
        val isNewest = lastAlert != null && lastAlert.peerId == newest?.peerId && lastAlert.id == newest.id
        val ring = when {
            isNewest && flash.value > 0f -> lerp(air.signal.copy(alpha = 0.45f), air.signal, flash.value)
            active -> air.signal.copy(alpha = 0.45f)
            else -> air.hairline
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).hairlineBottom().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Monogram(name, size = 44.dp, ring = ring)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    name, style = MaterialTheme.typography.titleMedium,
                    color = if (active) air.ink else air.mute,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                lastAlert?.body?.substringAfter(" · ")?.let { details ->
                    Text(
                        details.replace(" · ", "  ·  "),
                        style = MaterialTheme.typography.bodySmall, color = if (active) air.mute else air.faint,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        !onDashboard -> Text("Posting…", style = MaterialTheme.typography.labelMedium, color = air.mute)
                        answer == SosDemo.RESOLVED_STATUS ->
                            Text("Resolved", style = MaterialTheme.typography.labelMedium, color = air.faint)
                        active -> {
                            SignalDot()
                            Text(
                                if (answer == SosDemo.IN_PROGRESS) "Help sent" else "On dashboard",
                                style = MaterialTheme.typography.labelMedium, color = air.ink
                            )
                        }
                        else -> Text("Stopped", style = MaterialTheme.typography.labelMedium, color = air.faint)
                    }
                }
                Text(clockTime(latest.timestamp), style = Mono, color = air.faint)
            }
        }
    }
}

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
    // The moment it sends: one green ring breathes out past the button. Drawing only, in this
    // composable's own scope, so it can never hold up the gesture or the send.
    val bloom = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            bloom.snapTo(0f)
            bloom.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        }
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
                val b = bloom.value
                if (b > 0f && b < 1f) {
                    drawCircle(air.signal.copy(alpha = 1f - b), r * (1f + 0.22f * b), c, style = Stroke(2.5.dp.toPx() * (1f - b) + hair))
                }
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

/**
 * The organizer tent at night (Higgsfield still, the one the pitch uses for Festival HQ),
 * drifting very slowly under a scrim: this phone is the organizers' post, and looks it.
 */
@Composable
private fun HqBanner() {
    val drift = rememberInfiniteTransition(label = "hq drift")
    val scale by drift.animateFloat(
        initialValue = 1.02f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(22_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "hq scale"
    )
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).aspectRatio(2.4f).clip(RoundedCornerShape(20.dp))
    ) {
        Image(
            painter = painterResource(R.drawable.hq_tent),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = 0.85f
            }
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.1f), 1f to Color.Black.copy(alpha = 0.75f))
            )
        )
        Text(
            "FESTIVAL HQ",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
        )
    }
}
