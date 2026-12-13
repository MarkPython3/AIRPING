package com.airping.app.ui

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airping.app.data.StoredMessage
import com.airping.app.sos.SosDemo
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono

/**
 * Where a demo SOS is on its round trip. 0 sent, 1 Festival HQ has it (delivery receipt),
 * 2 the dashboard pressed "Send help", 3 the dashboard pressed "Mark resolved".
 */
internal data class DemoProgress(
    val step: Int,
    val sentAt: Long?,
    val helpAt: Long?,
    val resolvedAt: Long?
)

/**
 * Derive the progress from the chat trail with Festival HQ. [trail] is newest first, as the
 * database returns it; [at] is when this SOS was sent. Anything older than five seconds before
 * [at] belongs to an earlier SOS and is ignored.
 */
internal fun demoProgress(trail: List<StoredMessage>, at: Long): DemoProgress {
    val since = at - 5_000
    val sent = trail.firstOrNull { it.outgoing && it.body.startsWith("SOS from") && it.timestamp >= since }
    val received = sent?.status == StoredMessage.DELIVERED
    // Replies the dashboard sent back through Festival HQ.
    val replies = trail.filter { !it.outgoing && it.timestamp >= since }
    val resolvedAt = replies.filter { it.body == SosDemo.RESOLVED }.minOfOrNull { it.timestamp }
    val helpAt = replies.filter { it.body == SosDemo.HELP_ON_THE_WAY }.minOfOrNull { it.timestamp }
    val resolved = resolvedAt != null
    val helping = resolved || helpAt != null
    val step = when {
        resolved -> 3
        helping -> 2
        received -> 1
        else -> 0
    }
    return DemoProgress(step, sent?.timestamp, helpAt, resolvedAt)
}

/** "0:07", "4:32", "1:02:09". */
internal fun elapsed(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private val DemoSteps = listOf(
    "Sent" to "Hopping phone to phone",
    "Organizers have it" to "Reached Festival HQ over the mesh",
    "Help on the way" to "An organizer is coming to you",
    "Resolved" to "Closed by the organizers"
)

/**
 * The SOS round trip as a vertical line. The spine grows from node to node as each step lands;
 * the step being waited on breathes in green; steps still ahead are open hairline rings.
 * Once resolved nothing is live any more, so the green settles back to ink.
 *
 * [reachedAt] is only known when this screen saw the delivery receipt arrive (the database
 * keeps no delivery time), so it is null after a restart.
 */
@Composable
internal fun DemoSosTimeline(progress: DemoProgress, reachedAt: Long?, modifier: Modifier = Modifier) {
    val air = Air.colors
    val step = progress.step
    val done = step >= DemoSteps.lastIndex
    val shown by animateFloatAsState(
        step.toFloat(),
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessVeryLow),
        label = "sos-spine"
    )
    val fill by animateColorAsState(
        if (done) air.ink.copy(alpha = 0.55f) else air.signal,
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow),
        label = "sos-spine-fill"
    )
    val pulse = rememberInfiniteTransition(label = "sos-now")
    val t by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "sos-now-t")
    val times = listOf(progress.sentAt, reachedAt, progress.helpAt, progress.resolvedAt)

    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        DemoSteps.forEachIndexed { i, (label, caption) ->
            val reached = i <= step
            val current = i == step && !done
            val last = i == DemoSteps.lastIndex
            // Each node lands with a small, critically damped grow as the spine arrives at it.
            val land = (shown - i + 1f).coerceIn(0f, 1f)
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 56.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    Modifier.width(32.dp).fillMaxHeight().drawBehind {
                        val cx = 10.dp.toPx()
                        val cy = 11.dp.toPx()
                        val r = 4.5.dp.toPx()
                        val gap = 5.dp.toPx()
                        val w = 1.5.dp.toPx()
                        if (!last) {
                            // Hairline to the next node, then the filled part on top of it.
                            val top = cy + r + gap
                            val bottom = size.height + cy - r - gap
                            drawLine(air.hairline, Offset(cx, top), Offset(cx, bottom), w, StrokeCap.Round)
                            val f = (shown - i).coerceIn(0f, 1f)
                            if (f > 0f) drawLine(fill, Offset(cx, top), Offset(cx, top + (bottom - top) * f), w, StrokeCap.Round)
                        }
                        when {
                            current -> {
                                drawCircle(air.signal.copy(alpha = (1f - t) * 0.7f), r + 10.dp.toPx() * t, Offset(cx, cy), style = Stroke(1.dp.toPx()))
                                drawCircle(air.signal, r * (0.6f + 0.4f * land), Offset(cx, cy))
                            }
                            reached -> drawCircle(air.ink, r * (0.6f + 0.4f * land), Offset(cx, cy))
                            else -> drawCircle(air.hairline, r - 0.5.dp.toPx(), Offset(cx, cy), style = Stroke(1.25.dp.toPx()))
                        }
                    }
                )
                Column(
                    Modifier.weight(1f).padding(bottom = if (last) 0.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                        color = if (reached) air.ink else air.faint
                    )
                    Text(
                        caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (reached) air.mute else air.faint
                    )
                }
                val time = times[i]
                if (reached && time != null) {
                    Text(clockTime(time), Modifier.padding(top = 3.dp, start = 12.dp), style = Mono, color = air.mute)
                }
            }
        }
    }
}
