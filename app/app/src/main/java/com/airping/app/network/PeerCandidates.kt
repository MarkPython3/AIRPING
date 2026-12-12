package com.airping.app.network

import com.airping.app.mesh.MeshRouter

/** Link setup counts against the same budget as verified links. */
data class NeighborLimits(
    val total: Int = MeshRouter.MAX_NEIGHBORS,
    val reservedIncoming: Int = 2,
    val outgoingInProgress: Int = 1
) {
    init {
        require(total in 1..MeshRouter.MAX_NEIGHBORS)
        require(reservedIncoming in 0 until total)
        require(outgoingInProgress in 1..total)
    }

    fun canDial(occupied: Int, pending: Int): Boolean =
        occupied < total - reservedIncoming && pending < outgoingInProgress
}

/** Session-scoped observations keyed by temporary endpoints. A name is never an identity. */
internal class PeerCandidates(
    private val now: () -> Long,
    private val jitter: (Long) -> Long
) {
    private data class Candidate(
        val endpoint: String,
        var name: String,
        var seenAt: Long,
        var visible: Boolean = true,
        var eligibleAt: Long = 0,
        var failures: Int = 0,
        var stableSessions: Int = 0,
        var lastRequestAt: Long = Long.MIN_VALUE
    )

    private val entries = linkedMapOf<String, Candidate>()
    private var selections = 0

    fun found(endpoint: String, name: String, occupied: Set<String>): Boolean {
        val existing = entries[endpoint]
        if (existing != null) {
            val newlyVisible = !existing.visible
            existing.name = name
            existing.visible = true
            existing.seenAt = now()
            return newlyVisible
        }
        if (entries.size >= MAX_CANDIDATES) {
            val victim = entries.values.asSequence().filter { it.endpoint !in occupied }
                .minWithOrNull(compareBy<Candidate> { it.visible }.thenBy { it.seenAt })
                ?: return false
            entries.remove(victim.endpoint)
        }
        entries[endpoint] = Candidate(endpoint, name, now())
        return true
    }

    fun lost(endpoint: String): Boolean {
        val candidate = entries[endpoint]?.takeIf { it.visible } ?: return false
        candidate.visible = false
        return true
    }

    fun clearSightings() { entries.values.forEach { it.visible = false } }

    fun reset() {
        entries.clear()
        selections = 0
    }

    fun canConnect(endpoint: String): Boolean =
        entries[endpoint]?.let { it.visible && it.eligibleAt <= now() } == true

    fun name(endpoint: String): String? = entries[endpoint]?.name

    fun coolingDown(endpoint: String): Boolean =
        entries[endpoint]?.let { it.eligibleAt > now() } == true

    fun requested(endpoint: String) {
        entries[endpoint]?.lastRequestAt = now()
    }

    fun failed(endpoint: String) {
        val candidate = entries[endpoint] ?: return
        candidate.failures = (candidate.failures + 1).coerceAtMost(6)
        val delay = 1_000L shl (candidate.failures - 1)
        candidate.eligibleAt = now() + delay + jitter(delay / 4).coerceIn(0, delay / 4)
    }

    fun closed(endpoint: String, duration: Long) {
        val candidate = entries[endpoint] ?: return
        if (duration >= STABLE_LINK_MS) {
            candidate.stableSessions = (candidate.stableSessions + 1).coerceAtMost(3)
            candidate.failures = 0
            candidate.eligibleAt = now() + 1_000
        } else {
            failed(endpoint)
        }
    }

    fun select(occupied: Set<String>): String? {
        val available = entries.values.filter {
            it.endpoint !in occupied && it.visible && it.eligibleAt <= now()
        }
        if (available.isEmpty()) return null
        val order = if (++selections % 4 == 0) fairnessOrder else reliableOrder
        return available.minWithOrNull(order)?.endpoint
    }

    fun visible(occupied: Set<String>, slotAvailable: Boolean): List<DiscoveredPeer> {
        val time = now()
        return entries.values.asSequence().filter { it.visible && it.endpoint !in occupied }
            .sortedWith(compareBy<Candidate> { it.eligibleAt > time }.then(reliableOrder))
            .map { DiscoveredPeer(it.endpoint, it.name, slotAvailable && it.eligibleAt <= time) }
            .toList()
    }

    fun coolingCount(): Int {
        val time = now()
        return entries.values.count { it.visible && it.eligibleAt > time }
    }

    private val fairnessOrder = compareBy<Candidate> { it.lastRequestAt }.thenBy { it.endpoint }
    private val reliableOrder = compareByDescending<Candidate> { it.stableSessions }
        .thenBy { it.failures }.then(fairnessOrder)

    private companion object {
        const val MAX_CANDIDATES = 100
        const val STABLE_LINK_MS = 15_000L
    }
}
