package com.airping.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerCandidatesTest {
    @Test
    fun cooldownSurvivesRediscoveryAndUsesExponentialDelayWithBoundedJitter() {
        var time = 0L
        val directory = PeerCandidates({ time }) { it }
        directory.found("A", "Same name", emptySet())
        directory.found("B", "Same name", emptySet())
        directory.failed("A")
        directory.clearSightings()
        directory.found("A", "Same name", emptySet())
        directory.found("B", "Same name", emptySet())
        assertEquals("B", directory.select(emptySet()))
        assertFalse(directory.canConnect("A"))
        time = 1_250
        assertTrue(directory.canConnect("A"))
        directory.failed("A")
        time += 2_499
        assertFalse(directory.canConnect("A"))
        time++
        assertTrue(directory.canConnect("A"))
    }

    @Test
    fun prefersStablePeerAndPeriodicallySelectsAnUntriedCandidate() {
        var time = 0L
        val directory = PeerCandidates({ time }) { 0 }
        directory.found("A", "A", emptySet())
        directory.found("B", "B", emptySet())
        directory.closed("A", 16_000)
        time = 2_000
        repeat(3) {
            assertEquals("A", directory.select(emptySet()))
            directory.requested("A")
            time++
        }
        assertEquals("B", directory.select(emptySet()))
        assertNull(directory.select(setOf("A", "B")))
    }

    @Test
    fun reservesIncomingSlotsAndLimitsPendingOutgoingRequests() {
        val limits = NeighborLimits(total = 3, reservedIncoming = 1, outgoingInProgress = 1)
        assertTrue(limits.canDial(1, 0))
        assertFalse(limits.canDial(2, 0))
        assertFalse(limits.canDial(1, 1))
    }
}
