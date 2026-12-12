package com.airping.app.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.airping.app.ui.theme.Air
import java.util.PriorityQueue
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * A message leaving the phone, drawn as what it really is: a packet hopping across a mesh.
 *
 * The mesh is invisible at rest. When something is sent, a green packet leaves the send
 * button and hops node to node toward the person at the top of the screen. Like a lantern,
 * it reveals the dots and links around it as it passes, then the field goes dark again.
 * Every route is different, the way a real mesh would route it.
 */

/** Where a pulse starts and ends, read at the moment of sending. */
internal class MeshAnchors {
    var field: LayoutCoordinates? = null
    var from: LayoutCoordinates? = null
    var to: LayoutCoordinates? = null

    fun resolve(): Pair<Offset, Offset>? {
        val f = field?.takeIf { it.isAttached } ?: return null
        val a = from?.takeIf { it.isAttached } ?: return null
        val b = to?.takeIf { it.isAttached } ?: return null
        val start = f.localPositionOf(a, Offset(a.size.width / 2f, a.size.height / 2f))
        val end = f.localPositionOf(b, Offset(b.size.width / 2f, b.size.height / 2f))
        return start to end
    }
}

internal class Pulse(
    val route: List<Offset>,
    val arrivals: FloatArray, // ms at which the packet reaches route[i]
    val cumulative: FloatArray, // path length up to route[i]
    val bornAt: Long
) {
    val total get() = arrivals.last()
    val length get() = cumulative.last()
}

// Timing, in ms. Tuned on device.
private const val FLIGHT_BASE = 520f
private const val FLIGHT_PER_DP = 0.55f
private const val FLIGHT_MAX = 1150f
private const val BEAT = 0.4f // how much the packet settles on each node, 0..1
private const val RING = 560f
private const val LAST_RING = 560f
private const val TRAIL = 380f
private const val NODE_GLOW = 700f
private const val FIELD_IN = 140f
private const val FIELD_OUT = 520f

/** Shared by the field (behind content) and the packet (above it). */
internal class MeshState(val anchors: MeshAnchors = MeshAnchors()) {
    internal var size by mutableStateOf(IntSize.Zero)
    internal var density = 1f
    internal var mesh: Mesh = Mesh.EMPTY
    internal val pulses = mutableStateListOf<Pulse>()
    internal var now by mutableLongStateOf(0L)
    /** Bumps each time a packet reaches its destination. */
    var landed by mutableIntStateOf(0)
        internal set
}

@Composable
internal fun rememberMeshState(): MeshState = remember { MeshState() }

/** Call once per successful send. */
@Composable
internal fun MeshDriver(state: MeshState, trigger: Int) {
    val context = LocalContext.current
    state.density = LocalDensity.current.density
    state.mesh = remember(state.size) { Mesh.scatter(state.size, state.density) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        // Respect "Remove animations": the message is sent, no theatre needed.
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        if (scale == 0f) return@LaunchedEffect
        val (from, to) = state.anchors.resolve() ?: return@LaunchedEffect
        val route = state.mesh.route(from, to, Random(trigger * 7919 + 17)) ?: return@LaunchedEffect
        val cumulative = FloatArray(route.size)
        for (i in 1 until route.size) cumulative[i] = cumulative[i - 1] + dist(route[i - 1], route[i])
        val total = min(FLIGHT_MAX, FLIGHT_BASE + cumulative.last() / state.density * FLIGHT_PER_DP)
        // One ease over the whole flight: leave gently, glide, settle into the avatar.
        val arrivals = FloatArray(route.size) { total * easeInOutInverse(cumulative[it] / cumulative.last()) }
        withFrameMillis { t ->
            state.now = t
            state.pulses += Pulse(route, arrivals, cumulative, t)
        }
    }
    LaunchedEffect(state.pulses.isNotEmpty()) {
        while (state.pulses.isNotEmpty()) {
            withFrameMillis { t ->
                val before = state.now
                state.now = t
                state.pulses.forEach { p -> if (before - p.bornAt < p.total && t - p.bornAt >= p.total) state.landed++ }
                state.pulses.removeAll { t - it.bornAt > it.total + max(LAST_RING, FIELD_OUT) + 50 }
            }
        }
    }
}

/** The dots and links, revealed around the packet. Sits behind the conversation. */
@Composable
internal fun MeshField(state: MeshState, modifier: Modifier = Modifier) {
    val air = Air.colors
    Canvas(modifier.onSizeChanged { state.size = it }) {
        if (state.pulses.isEmpty()) return@Canvas
        val heads = state.pulses.map { head(it, (state.now - it.bornAt).toFloat()) }
        drawField(state.mesh, heads, air.ink, state.density)
        state.pulses.forEachIndexed { i, p -> drawPulse(p, (state.now - p.bornAt).toFloat(), heads[i], air.signal, state.density) }
    }
}

/** The packet, its trail and the rings. Flies above the conversation. */
@Composable
internal fun MeshPackets(state: MeshState, modifier: Modifier = Modifier) {
    val air = Air.colors
    Canvas(modifier) {
        if (state.pulses.isEmpty()) return@Canvas
        state.pulses.forEach { p ->
            val e = (state.now - p.bornAt).toFloat()
            if (e < p.total) drawHead(head(p, e), air.signal, state.density)
        }
    }
}

/** Where the packet is, and how fast it's going (0..1), at time [e]. */
private class Head(val at: Offset, val dir: Offset, val speed: Float, val envelope: Float)

private fun head(p: Pulse, e: Float): Head {
    val r = p.route
    val envelope = when {
        e < FIELD_IN -> easeOut(e / FIELD_IN)
        e > p.total -> 1f - ((e - p.total) / FIELD_OUT).coerceIn(0f, 1f)
        else -> 1f
    }
    if (e >= p.total) return Head(r.last(), Offset.Zero, 0f, envelope)
    val g = e / p.total
    val travelled = easeInOut(g) * p.length
    var i = 0
    while (i < r.size - 2 && travelled >= p.cumulative[i + 1]) i++
    val seg = (p.cumulative[i + 1] - p.cumulative[i]).coerceAtLeast(1f)
    val t = ((travelled - p.cumulative[i]) / seg).coerceIn(0f, 1f)
    // A small beat on every node so the hops read as hops, not a slide.
    val local = t + (easeInOut(t) - t) * BEAT
    val a = r[i]
    val b = r[i + 1]
    val globalSpeed = (if (g < 0.5f) 12f * g * g else 12f * (1f - g) * (1f - g)) / 3f
    val beatSpeed = 1f - BEAT + BEAT * (if (t < 0.5f) 12f * t * t else 12f * (1f - t) * (1f - t)) / 3f
    return Head(a + (b - a) * local, (b - a) / seg, globalSpeed * beatSpeed, envelope)
}

private fun DrawScope.drawField(mesh: Mesh, heads: List<Head>, ink: Color, density: Float) {
    val reach = 170f * density
    // How lit each node is: the strongest lantern wins.
    val light = FloatArray(mesh.nodes.size)
    for (h in heads) {
        if (h.envelope <= 0f) continue
        mesh.nodes.forEachIndexed { k, n ->
            val d = dist(n, h.at)
            if (d < reach) {
                val f = (1f - d / reach).pow(1.3f) * h.envelope
                if (f > light[k]) light[k] = f
            }
        }
    }
    val hair = 0.75f * density
    for ((a, b) in mesh.edges) {
        val l = min(light[a], light[b])
        if (l > 0.01f) drawLine(ink.copy(alpha = l * 0.3f), mesh.nodes[a], mesh.nodes[b], hair)
    }
    mesh.nodes.forEachIndexed { k, n ->
        val l = light[k]
        if (l > 0.01f) drawCircle(ink.copy(alpha = l * 0.7f), (1.2f + l * 1.0f) * density, n)
    }
}

private fun DrawScope.drawPulse(p: Pulse, e: Float, h: Head, signal: Color, density: Float) {
    val r = p.route
    val hair = 1f * density

    // Trail: each finished hop stays drawn for a moment, then fades.
    for (j in 0 until r.size - 1) {
        if (e < p.arrivals[j]) break
        val done = p.arrivals[j + 1]
        if (e < done) {
            drawLine(signal.copy(alpha = 0.8f), r[j], h.at, hair, StrokeCap.Round)
        } else {
            val a = 1f - ((e - done) / TRAIL).coerceIn(0f, 1f)
            if (a > 0f) drawLine(signal.copy(alpha = 0.8f * a * a), r[j], r[j + 1], hair, StrokeCap.Round)
        }
    }

    // Nodes the packet has touched: a point that glows and a ring that spreads.
    for (k in r.indices) {
        val dt = e - p.arrivals[k]
        if (dt < 0f) break
        val last = k == r.size - 1
        val first = k == 0
        if (!first && !last) {
            val g = 1f - (dt / NODE_GLOW).coerceIn(0f, 1f)
            if (g > 0f) drawCircle(signal.copy(alpha = g), 2.2f * density, r[k])
        }
        if (first) continue
        val span = if (last) LAST_RING else RING
        if (dt < span) {
            val t = dt / span
            val radius = (if (last) 18f + 12f * easeOut(t) else 3f + 13f * easeOut(t)) * density
            val alpha = (1f - t).pow(2f) * if (last) 0.8f else 0.6f
            drawCircle(signal.copy(alpha = alpha), radius, r[k], style = Stroke(if (last) 1.25f * density else hair))
        }
    }

}

/** The packet: round at rest, drawn out along its path at speed. */
private fun DrawScope.drawHead(h: Head, signal: Color, density: Float) {
    val stretch = h.speed * 14f * density
    drawLine(signal, h.at - h.dir * stretch, h.at, 4.5f * density, StrokeCap.Round)
}

/** A jittered grid of nodes, each linked to its nearest neighbours. Stable per screen size. */
internal class Mesh(val nodes: List<Offset>, val edges: List<Pair<Int, Int>>, val near: List<IntArray>) {

    fun route(from: Offset, to: Offset, random: Random): List<Offset>? {
        if (nodes.size < 4) return null
        // Join the two anchors into the graph through their nearest nodes.
        val pts = nodes + from + to
        val s = pts.size - 2
        val t = pts.size - 1
        val adj = Array(pts.size) { mutableListOf<Int>() }
        near.forEachIndexed { i, ns -> ns.forEach { adj[i] += it } }
        for (anchor in listOf(s, t)) {
            nodes.indices.sortedBy { dist(nodes[it], pts[anchor]) }.take(3).forEach {
                adj[anchor] += it
                adj[it] += anchor
            }
        }
        // Dijkstra with lengths raised to a power (prefers several short hops over one long
        // jump) and a random tilt per edge, so no two sends take the same way.
        val tilt = HashMap<Long, Float>()
        fun cost(a: Int, b: Int): Float {
            val key = min(a, b).toLong() shl 32 or max(a, b).toLong()
            val w = tilt.getOrPut(key) { 0.65f + random.nextFloat() * 0.9f }
            return dist(pts[a], pts[b]).pow(1.12f) * w
        }
        val best = FloatArray(pts.size) { Float.MAX_VALUE }
        val prev = IntArray(pts.size) { -1 }
        best[s] = 0f
        val queue = PriorityQueue<Pair<Int, Float>>(compareBy { it.second })
        queue += s to 0f
        while (queue.isNotEmpty()) {
            val (u, d) = queue.poll()!!
            if (u == t) break
            if (d > best[u]) continue
            for (v in adj[u]) {
                val nd = d + cost(u, v)
                if (nd < best[v]) {
                    best[v] = nd
                    prev[v] = u
                    queue += v to nd
                }
            }
        }
        if (prev[t] == -1) return null
        val path = ArrayList<Offset>()
        var c = t
        while (c != -1) {
            path += pts[c]
            c = prev[c]
        }
        return path.reversed()
    }

    companion object {
        val EMPTY = Mesh(emptyList(), emptyList(), emptyList())

        fun scatter(size: IntSize, density: Float): Mesh {
            if (size.width <= 0 || size.height <= 0) return EMPTY
            val cell = 74f * density
            val random = Random(42)
            val cols = max(1, (size.width / cell).toInt())
            val rows = max(1, (size.height / cell).toInt())
            val cw = size.width.toFloat() / cols
            val ch = size.height.toFloat() / rows
            val nodes = ArrayList<Offset>()
            for (y in 0 until rows) for (x in 0 until cols) {
                nodes += Offset(
                    (x + 0.5f + (random.nextFloat() - 0.5f) * 0.72f) * cw,
                    (y + 0.5f + (random.nextFloat() - 0.5f) * 0.72f) * ch
                )
            }
            val near = nodes.indices.map { i ->
                nodes.indices.filter { it != i }.sortedBy { dist(nodes[it], nodes[i]) }.take(4).toIntArray()
            }
            val edges = LinkedHashSet<Pair<Int, Int>>()
            near.forEachIndexed { i, ns -> ns.take(3).forEach { edges += min(i, it) to max(i, it) } }
            return Mesh(nodes, edges.toList(), near)
        }
    }
}

private fun dist(a: Offset, b: Offset) = hypot(a.x - b.x, a.y - b.y)
private fun easeOut(t: Float) = 1f - (1f - t).pow(3)
private fun easeInOut(t: Float) = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
/** Time fraction at which [easeInOut] reaches [y]. */
private fun easeInOutInverse(y: Float): Float =
    if (y < 0.5f) (y / 4f).toDouble().pow(1.0 / 3).toFloat()
    else 1f - (2f * (1f - y)).toDouble().pow(1.0 / 3).toFloat() / 2f
