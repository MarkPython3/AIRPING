package com.airping.app.ui

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airping.app.AirPingViewModel
import com.airping.app.meet.LatLon
import com.airping.app.meet.MeetChat
import com.airping.app.meet.MeetGeometry
import com.airping.app.meet.Meeting
import com.airping.app.protocol.LocationFix
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Meeting points, layered over the whole app: an incoming request asks in a dialog, an open
 * meeting takes the screen. Back tucks it into a slim bar at the top; tap the bar to return.
 */
@Composable
internal fun MeetLayer(model: AirPingViewModel) {
    val state by model.features.meetings.state.collectAsState()
    val me by model.identity.collectAsState()
    var tucked by rememberSaveable { mutableStateOf(false) }
    val meeting = state.meeting
    LaunchedEffect(meeting?.id) { tucked = false }

    if (meeting != null && me != null) {
        if (tucked) {
            MeetBar(meeting, model) { tucked = false }
        } else {
            BackHandler { if (meeting.open) tucked = true else model.features.meetings.dismiss() }
            MeetingScreen(meeting, me!!.deviceId, model, onTuck = { if (meeting.open) tucked = true else model.features.meetings.dismiss() })
        }
    }

    val request = state.requests.firstOrNull()
    if (request != null && meeting?.open != true) {
        AirDialog(
            title = "${request.fromName} wants to meet",
            onDismiss = {},
            confirm = { InkButton("Accept", { model.features.meetings.accept(request.id) }) },
            dismiss = { QuietButton("Decline", { model.features.meetings.decline(request.id) }, color = Air.colors.mute) }
        ) {
            Text(
                if (request.groupId != null) "Everyone who accepts gets the same meeting point, picked so nobody walks much further than the rest."
                else "AirPing picks the point halfway between you. Accepting shares your location with ${request.fromName}.",
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
        }
    }
}

/** The tucked meeting: one hairline-bottomed line at the top of the screen. */
@Composable
private fun MeetBar(meeting: Meeting, model: AirPingViewModel, open: () -> Unit) {
    val live = rememberLiveFix(model)
    val remaining = remember(live, meeting.point) {
        val point = meeting.point
        if (live != null && point != null) MeetGeometry.distanceMeters(LatLon(live.latitude, live.longitude), point) else null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Air.colors.paper)
            .hairlineBottom()
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = open)
            .padding(horizontal = Gutter, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (meeting.phase == Meeting.Phase.ACTIVE) SignalDot(size = 6.dp)
        Text(
            when {
                meeting.phase == Meeting.Phase.WAITING -> "Meeting · waiting for answers"
                remaining != null -> "Meeting · ${meters(remaining)} to go"
                else -> "Meeting"
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge
        )
        Text("Open", style = MaterialTheme.typography.labelLarge, color = Air.colors.mute)
    }
}

@Composable
private fun MeetingScreen(meeting: Meeting, myId: java.util.UUID, model: AirPingViewModel, onTuck: () -> Unit) {
    val air = Air.colors
    val features = model.features
    val live = rememberLiveFix(model)
    LaunchedEffect(live) { live?.let(features.meetings::moved) }
    val here = live?.let { LatLon(it.latitude, it.longitude) }
    val point = meeting.point

    Column(Modifier.fillMaxSize().background(air.paper)) {
        Row(
            Modifier.fillMaxWidth().hairlineBottom().padding(start = 4.dp, end = Gutter, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onTuck)
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) { Chevron(Modifier.size(22.dp)) }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text("Meeting point", style = MaterialTheme.typography.titleMedium)
                Text(
                    when (meeting.phase) {
                        Meeting.Phase.WAITING -> if (meeting.mine) "Waiting for answers" else "Waiting for the point"
                        Meeting.Phase.ACTIVE -> "Follow the arrow"
                        Meeting.Phase.ARRIVED -> "You're there"
                        Meeting.Phase.CANCELLED -> "Cancelled"
                        Meeting.Phase.FAILED -> "No point picked"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (meeting.phase == Meeting.Phase.ACTIVE) air.signal else air.mute
                )
            }
        }

        // The live page fits the screen without scrolling; the other pages are short anyway.
        val fitsScreen = meeting.phase == Meeting.Phase.ACTIVE && point != null
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (fitsScreen) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = Gutter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (meeting.phase) {
                Meeting.Phase.WAITING -> Waiting(meeting, features.meetings::go, features::nameOf)
                Meeting.Phase.ACTIVE -> if (point != null) {
                    val heading = rememberHeading(here)
                    val bearing = here?.let { MeetGeometry.bearingDegrees(it, point) }
                    val remaining = here?.let { MeetGeometry.distanceMeters(it, point) }
                    // Share the height: the compass and the framed picture get what is left
                    // after the distance text, each no wider than the screen allows.
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val free = maxHeight - 12.dp - 76.dp - 12.dp - 12.dp
                        val compassSize = minOf(220.dp, maxWidth, free * 0.52f)
                        val pictureSize = minOf(maxWidth, free - compassSize, 360.dp)
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Compass(bearing, heading, compassSize)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                remaining?.let(::meters) ?: "Finding you…",
                                style = Mono.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium),
                                color = air.ink
                            )
                            Text(
                                if (remaining != null) "to go" else "Hold the phone flat, outdoors if you can",
                                style = MaterialTheme.typography.bodyMedium,
                                color = air.mute
                            )
                            Spacer(Modifier.height(12.dp))
                            // The map sits in a hairline box, like a framed card on paper.
                            StartsPicture(
                                meeting, myId, here,
                                Modifier.size(pictureSize)
                                    .border(1.dp, air.hairline, RoundedCornerShape(16.dp))
                                    .padding(12.dp)
                            )
                        }
                    }
                }
                else -> Column(
                    Modifier.fillMaxWidth().padding(top = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        when (meeting.phase) {
                            Meeting.Phase.ARRIVED -> "You're at the meeting point"
                            Meeting.Phase.CANCELLED -> meeting.note ?: "The meeting was cancelled"
                            else -> meeting.note ?: "No meeting point was picked"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    if (meeting.phase == Meeting.Phase.ARRIVED) {
                        Text("Look around for the others.", style = MaterialTheme.typography.bodyMedium, color = air.mute)
                    }
                }
            }
            if (!features.location.permitted) {
                Text(
                    "Location is off for AirPing. Allow it in Settings so the point and the arrow can work.",
                    Modifier.padding(top = 24.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = air.danger,
                    textAlign = TextAlign.Center
                )
            }
            meeting.note?.takeIf { meeting.open }?.let {
                Text(it, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodySmall, color = air.mute)
            }
            Spacer(Modifier.height(24.dp))
        }

        Row(
            Modifier.fillMaxWidth().hairlineTop().padding(horizontal = Gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.End
        ) {
            if (meeting.open) {
                QuietButton(if (meeting.mine) "Cancel meeting" else "Leave", features.meetings::cancel, color = air.danger)
            } else {
                InkButton("Done", features.meetings::dismiss)
            }
        }
    }
}

@Composable
private fun Waiting(meeting: Meeting, go: () -> Unit, nameOf: (java.util.UUID) -> String) {
    val air = Air.colors
    Spacer(Modifier.height(32.dp))
    if (!meeting.mine) {
        Text("You accepted", style = MaterialTheme.typography.titleLarge)
        Text(
            "${nameOf(meeting.requester)} picks the point. It appears here.",
            style = MaterialTheme.typography.bodyMedium, color = air.mute, textAlign = TextAlign.Center
        )
        return
    }
    val group = meeting.chat is MeetChat.Group
    Text(if (group) "Asked ${meeting.invited.size} people" else "Asked ${nameOf(meeting.invited.first())}", style = MaterialTheme.typography.titleLarge)
    Text(
        if (group) "Tap Go when enough people have accepted. Anyone who accepts later gets the same point."
        else "The point appears as soon as they accept.",
        Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodyMedium, color = air.mute, textAlign = TextAlign.Center
    )
    GroupTitle("Answers", Modifier.fillMaxWidth())
    meeting.invited.forEach { who ->
        Row(Modifier.fillMaxWidth().hairlineBottom().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Monogram(nameOf(who), size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Text(nameOf(who), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            val (label, live) = when (who) {
                in meeting.accepted -> "Accepted" to true
                in meeting.declined -> "Declined" to false
                else -> "Waiting" to false
            }
            if (live) { SignalDot(size = 5.dp); Spacer(Modifier.width(6.dp)) }
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (live) air.signal else air.mute)
        }
    }
    if (group) {
        Spacer(Modifier.height(24.dp))
        InkButton("Go · ${meeting.accepted.size + 1} people", go, enabled = meeting.accepted.isNotEmpty())
    }
}

/**
 * The dial stays still, with N at the top. The needle turns as you turn: when it points at
 * the N at the top, the meeting point is straight ahead of you. Without a compass sensor
 * the needle falls back to the real bearing, as if the phone faced north.
 */
@Composable
private fun Compass(bearing: Double?, heading: Float?, diameter: Dp) {
    val air = Air.colors
    val target = bearing?.let { (it - (heading ?: 0f)).toFloat() } ?: 0f
    // Turn the short way round, critically damped like the rest of the app.
    val unwrapped = remember { FloatArray(1) { target } }
    unwrapped[0] += MeetGeometry.signedDegrees((target - unwrapped[0]).toDouble()).toFloat()
    val angle by animateFloatAsState(unwrapped[0], spring(dampingRatio = 1f, stiffness = 120f), label = "needle")
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(air.hairline, r - 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))
            // Tick marks every 30°, the north one longer.
            for (i in 0 until 12) {
                val a = Math.toRadians((i * 30).toDouble())
                val inner = if (i == 0) r * 0.80f else r * 0.88f
                drawLine(
                    if (i == 0) air.ink else air.faint,
                    Offset(c.x + inner * sin(a).toFloat(), c.y - inner * cos(a).toFloat()),
                    Offset(c.x + (r - 6.dp.toPx()) * sin(a).toFloat(), c.y - (r - 6.dp.toPx()) * cos(a).toFloat()),
                    strokeWidth = if (i == 0) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            if (bearing != null) {
                rotate(angle, c) {
                    val tip = Offset(c.x, c.y - r * 0.70f)
                    val path = Path().apply {
                        moveTo(tip.x, tip.y)
                        lineTo(c.x + r * 0.13f, c.y + r * 0.10f)
                        lineTo(c.x, c.y)
                        lineTo(c.x - r * 0.13f, c.y + r * 0.10f)
                        close()
                    }
                    drawPath(path, air.ink)
                }
            }
            drawCircle(air.paper, 5.dp.toPx(), c)
            drawCircle(air.ink, 5.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
        }
        Text(
            "N",
            Modifier.offset { IntOffset(0, (-diameter.toPx() / 2 * 0.66f).roundToInt()) },
            style = MaterialTheme.typography.labelSmall,
            color = air.mute
        )
    }
}

/**
 * Where everyone stood when the point was chosen. It does not move. You are the triangle,
 * everyone else a grey dot, the meeting point a green target. Faint lines show each walk.
 */
@Composable
private fun StartsPicture(meeting: Meeting, myId: java.util.UUID, here: LatLon?, modifier: Modifier = Modifier) {
    val air = Air.colors
    val point = meeting.point ?: return
    // East and north meters from the point.
    fun local(p: LatLon): Offset {
        val d = MeetGeometry.distanceMeters(point, p)
        val b = Math.toRadians(MeetGeometry.bearingDegrees(point, p))
        return Offset((d * sin(b)).toFloat(), (d * cos(b)).toFloat())
    }
    // Everyone else stays where they started. You move with your live GPS position.
    val spots = meeting.starts.mapValues { (who, p) -> local(if (who == myId && here != null) here else p) }
    Canvas(modifier.semantics { contentDescription = "Starting positions of ${spots.size} people and the meeting point" }) {
        val pad = 10.dp.toPx()
        val extent = max(10f, spots.values.maxOfOrNull { max(kotlin.math.abs(it.x), kotlin.math.abs(it.y)) } ?: 10f)
        val scale = (minOf(size.width, size.height) / 2 - pad) / extent
        val c = Offset(size.width / 2, size.height / 2)
        fun screen(o: Offset) = Offset(c.x + o.x * scale, c.y - o.y * scale)
        spots.values.forEach { drawLine(air.hairline, screen(it), c, strokeWidth = 1.dp.toPx()) }
        spots.forEach { (who, o) ->
            val s = screen(o)
            if (who == myId) {
                val h = 6.dp.toPx()
                // The tip points along your line, at the meeting point.
                val toward = Math.toDegrees(kotlin.math.atan2((c.x - s.x).toDouble(), (s.y - c.y).toDouble())).toFloat()
                rotate(toward, s) {
                    drawPath(Path().apply {
                        moveTo(s.x, s.y - h * 1.3f)
                        lineTo(s.x + h * 0.75f, s.y + h * 0.6f)
                        lineTo(s.x - h * 0.75f, s.y + h * 0.6f)
                        close()
                    }, air.ink)
                }
            } else {
                drawCircle(air.mute, 3.dp.toPx(), s)
            }
        }
        drawCircle(air.signal, 7.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
        drawCircle(air.signal, 2.dp.toPx(), c)
    }
}

/** This phone's position, refreshed every second while shown. */
@Composable
private fun rememberLiveFix(model: AirPingViewModel): LocationFix? {
    var fix by remember { mutableStateOf<LocationFix?>(null) }
    LaunchedEffect(Unit) {
        model.features.location.start()
        while (true) {
            fix = model.features.location.current()?.let(LocationFix::parse)
            delay(1_000)
        }
    }
    return fix
}

/** Which way the top of the phone faces, degrees from true north, or null without a sensor. */
@Composable
private fun rememberHeading(here: LatLon?): Float? {
    val context = LocalContext.current
    var heading by remember { mutableStateOf<Float?>(null) }
    val declination = remember(here?.latitude?.roundToInt(), here?.longitude?.roundToInt()) {
        here?.let { GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), 0f, System.currentTimeMillis()).declination } ?: 0f
    }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val matrix = FloatArray(9)
        val angles = FloatArray(3)
        // Low-pass filter on the unit vector, so 359° and 1° average to 0°, not 180°.
        var sx = 0.0
        var sy = 0.0
        var seeded = false
        var shown = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                SensorManager.getOrientation(matrix, angles)
                val a = angles[0].toDouble()
                if (!seeded) { sx = Math.cos(a); sy = Math.sin(a); seeded = true }
                else { sx += (Math.cos(a) - sx) * 0.08; sy += (Math.sin(a) - sy) * 0.08 }
                val smooth = Math.toDegrees(Math.atan2(sy, sx)).toFloat()
                // Ignore hand tremor: only move when the heading changed by 2° or more.
                if (heading == null || kotlin.math.abs(MeetGeometry.signedDegrees((smooth - shown).toDouble())) >= 2.0) {
                    shown = smooth
                    heading = smooth
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager?.unregisterListener(listener) }
    }
    return heading?.let { (it + declination + 360f) % 360f }
}

private fun meters(value: Double): String =
    if (value >= 1_000) String.format(java.util.Locale.ROOT, "%.1f km", value / 1_000) else "${value.roundToInt()} m"
