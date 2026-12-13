package com.airping.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.airping.app.ui.theme.Air
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// ─── Layout ────────────────────────────────────────────────────────────────────────────

internal val Gutter = 24.dp

@Composable
internal fun PageTitle(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 20.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Air.colors.mute) }
        }
        trailing?.invoke()
    }
}

/** A small grey caption that opens a group. Sentence case: no shouting labels. */
@Composable
internal fun GroupTitle(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier.padding(top = 28.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = Air.colors.mute
    )
}

/**
 * A group of related content. No fill, no shadow, no rounded card: a hairline above is
 * enough to say "this belongs together".
 */
@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().hairlineTop().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
internal fun Modifier.hairlineTop(inset: Dp = 0.dp): Modifier {
    val color = Air.colors.hairline
    return drawBehind {
        val y = 0.5.dp.toPx() / 2
        drawLine(color, Offset(inset.toPx(), y), Offset(size.width, y), strokeWidth = 0.5.dp.toPx().coerceAtLeast(1f))
    }
}

@Composable
internal fun Modifier.hairlineBottom(inset: Dp = 0.dp): Modifier {
    val color = Air.colors.hairline
    return drawBehind {
        val w = 0.5.dp.toPx().coerceAtLeast(1f)
        drawLine(color, Offset(inset.toPx(), size.height - w / 2), Offset(size.width, size.height - w / 2), strokeWidth = w)
    }
}

/** A label on the left, a value on the right in tabular figures. */
@Composable
internal fun Stat(label: String, value: String, live: Boolean = false, warn: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).hairlineBottom(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (live) SignalDot()
        Text(
            value,
            style = com.airping.app.ui.theme.Mono,
            color = when {
                warn -> Air.colors.danger
                live -> Air.colors.ink
                else -> Air.colors.mute
            }
        )
    }
}

@Composable
internal fun ErrorText(message: String) {
    Text(message, color = Air.colors.danger, style = MaterialTheme.typography.bodySmall)
}

// ─── Signal ────────────────────────────────────────────────────────────────────────────

/** The only green in the app. It means: alive, verified, connected. */
@Composable
internal fun SignalDot(on: Boolean = true, size: Dp = 6.dp) {
    val color by animateColorAsState(if (on) Air.colors.signal else Air.colors.faint, label = "signal")
    Box(Modifier.size(size).background(color, CircleShape))
}

/**
 * Hairline rings around a point. While scanning, one ring breathes outward in green.
 * [peers] connected phones sit on the middle ring as small ink points, each easing in as it joins.
 */
@Composable
internal fun Radar(active: Boolean, modifier: Modifier = Modifier, peers: Int = 0) {
    val air = Air.colors
    val shownPeers = peers.coerceIn(0, 6)
    val dots = (0 until 6).map { i ->
        animateFloatAsState(
            if (i < shownPeers) 1f else 0f,
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow),
            label = "radar-peer-$i"
        )
    }
    val pulse = rememberInfiniteTransition(label = "radar")
    val t by pulse.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "radar-t"
    )
    val presence by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow), label = "radar-on")
    Canvas(modifier) {
        val r = size.minDimension / 2
        val stroke = Stroke(0.75.dp.toPx())
        drawCircle(air.hairline, r * 0.98f, style = stroke)
        drawCircle(air.hairline, r * 0.66f, style = stroke)
        drawCircle(air.hairline, r * 0.34f, style = stroke)
        if (presence > 0f) {
            // Eased so the ring leaves quickly and settles softly, like sound spreading.
            val e = 1f - (1f - t) * (1f - t)
            drawCircle(air.signal.copy(alpha = (1f - t) * 0.9f * presence), r * (0.12f + 0.86f * e), style = Stroke(1.dp.toPx()))
        }
        dots.forEachIndexed { i, dot ->
            val p = dot.value
            if (p > 0f) {
                // Golden-angle spacing keeps any count evenly spread without a layout pass.
                val a = Math.toRadians(-90.0 + i * 137.5)
                val pr = r * 0.66f
                drawCircle(
                    air.ink.copy(alpha = p),
                    2.5.dp.toPx() * (0.4f + 0.6f * p),
                    Offset(center.x + pr * cos(a).toFloat(), center.y + pr * sin(a).toFloat())
                )
            }
        }
        drawCircle(if (active) air.signal else air.faint, r * 0.07f)
    }
}

/** Two arcs and a point. Same drawing as the launcher icon. */
@Composable
internal fun AirPingMark(modifier: Modifier = Modifier, live: Boolean = true) {
    val air = Air.colors
    val dot by animateColorAsState(if (live) air.signal else air.ink, tween(600), label = "mark-dot")
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = Stroke(s * 0.075f, cap = StrokeCap.Round)
        val cx = size.width / 2
        // Outer and inner arcs, opening upward from the dot.
        drawArc(air.ink, 225f, 90f, false, Offset(cx - s * 0.46f, s * 0.12f), Size(s * 0.92f, s * 0.92f), style = stroke)
        drawArc(air.ink, 225f, 90f, false, Offset(cx - s * 0.27f, s * 0.36f), Size(s * 0.54f, s * 0.54f), style = stroke)
        drawCircle(dot, s * 0.08f, Offset(cx, s * 0.80f))
    }
}

// ─── Buttons ───────────────────────────────────────────────────────────────────────────

private enum class Weight { INK, LINE, QUIET }

/** Primary action: solid ink. One per screen. */
@Composable
internal fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    AirButton(text, onClick, modifier, enabled, Weight.INK)

/** Secondary action: hairline outline. */
@Composable
internal fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    AirButton(text, onClick, modifier, enabled, Weight.LINE)

/** Tertiary action: text only. */
@Composable
internal fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Color.Unspecified
) = AirButton(text, onClick, modifier, enabled, Weight.QUIET, color)

@Composable
private fun AirButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    weight: Weight,
    tint: Color = Color.Unspecified
) {
    val air = Air.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Feedback lands on touch-down and is critically damped: it answers, it doesn't wobble.
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 1f, stiffness = if (pressed) Spring.StiffnessHigh else Spring.StiffnessMedium),
        label = "press"
    )
    val alpha by animateFloatAsState(if (enabled) 1f else 0.28f, label = "enabled")
    val shape = RoundedCornerShape(50)
    val (bg, fg) = when (weight) {
        Weight.INK -> air.ink to air.paper
        Weight.LINE -> Color.Transparent to air.ink
        Weight.QUIET -> Color.Transparent to (if (tint != Color.Unspecified) tint else air.ink)
    }
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .heightIn(min = 44.dp)
            .background(bg, shape)
            .then(if (weight == Weight.LINE) Modifier.border(1.dp, air.hairline, shape) else Modifier)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (weight == Weight.QUIET) 4.dp else 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (weight == Weight.QUIET && pressed) fg.copy(alpha = 0.5f) else fg,
            maxLines = 1
        )
    }
}

/** A row that answers the finger with a faint wash, not a ripple flood. */
@Composable
internal fun PressableRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val wash by animateColorAsState(
        if (pressed) Air.colors.fill else Air.colors.paper,
        spring(dampingRatio = 1f, stiffness = if (pressed) Spring.StiffnessHigh else Spring.StiffnessMediumLow),
        label = "row"
    )
    Row(
        modifier
            .fillMaxWidth()
            .background(wash)
            .clickable(source, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

// ─── Input ─────────────────────────────────────────────────────────────────────────────

/** Label above, text on a single hairline. The line turns ink while you type. */
@Composable
internal fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    hint: String? = null,
    error: Boolean = false,
    singleLine: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val air = Air.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val line by animateColorAsState(
        when {
            error -> air.danger
            focused -> air.ink
            else -> air.hairline
        },
        label = "field-line"
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = air.mute)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = textStyle.copy(color = air.ink),
            cursorBrush = SolidColor(air.signal),
            interactionSource = source,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp).drawBehind {
                        val w = if (focused || error) 1.5.dp.toPx() else 1.dp.toPx()
                        val y = size.height + 10.dp.toPx() - w / 2
                        drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = w)
                    }
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = textStyle, color = air.faint)
                    }
                    inner()
                }
            }
        )
        Spacer(Modifier.height(4.dp))
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (error) air.danger else air.mute) }
    }
}

// ─── Glyphs ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun Chevron(modifier: Modifier = Modifier, color: Color = Air.colors.ink) {
    Canvas(modifier) {
        val w = 1.75.dp.toPx()
        val h = size.height
        val x0 = size.width * 0.62f
        val x1 = size.width * 0.32f
        drawLine(color, Offset(x0, h * 0.2f), Offset(x1, h * 0.5f), w, StrokeCap.Round)
        drawLine(color, Offset(x1, h * 0.5f), Offset(x0, h * 0.8f), w, StrokeCap.Round)
    }
}

@Composable
internal fun ArrowUp(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = 2.dp.toPx()
        val cx = size.width / 2
        drawLine(color, Offset(cx, size.height * 0.78f), Offset(cx, size.height * 0.24f), w, StrokeCap.Round)
        drawLine(color, Offset(cx, size.height * 0.22f), Offset(cx - size.width * 0.26f, size.height * 0.48f), w, StrokeCap.Round)
        drawLine(color, Offset(cx, size.height * 0.22f), Offset(cx + size.width * 0.26f, size.height * 0.48f), w, StrokeCap.Round)
    }
}

/** A person's initial in a hairline ring. Quiet, and never a random colour. */
@Composable
internal fun Monogram(name: String, live: Boolean = false, size: Dp = 44.dp, ring: Color = Color.Unspecified) {
    val air = Air.colors
    Box(Modifier.size(size)) {
        Box(
            Modifier.size(size).border(1.dp, if (ring.isSpecified) ring else air.hairline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "·",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
        if (live) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(12.dp).background(air.paper, CircleShape),
                contentAlignment = Alignment.Center
            ) { SignalDot(size = 8.dp) }
        }
    }
}

// ─── Dialog ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AirDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: @Composable () -> Unit,
    dismiss: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit
) {
    val air = Air.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (air.dark) air.fill else air.paper,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = body)
        },
        confirmButton = confirm,
        dismissButton = dismiss
    )
}

internal val ListPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 32.dp)

// ─── Time ──────────────────────────────────────────────────────────────────────────────

internal fun timestamp(value: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()))

/** Today shows the time, anything older shows the date. */
internal fun shortTime(value: Long): String {
    val at = Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault())
    return if (at.toLocalDate() == LocalDate.now()) DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(at)
    else DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).format(at)
}

internal fun clockTime(value: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()))

internal fun eventTime(value: Long): String =
    DateTimeFormatter.ofPattern("HH:mm:ss")
        .format(Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()))
