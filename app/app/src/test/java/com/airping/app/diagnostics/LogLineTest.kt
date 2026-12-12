package com.airping.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LogLineTest {
    @Test
    fun writesKeyValuePairsAndSkipsMissingValues() {
        assertEquals(
            "nearby_call_failed op=ADVERTISE reason=Nearby_status_8001",
            logLine("nearby_call_failed", "op" to "ADVERTISE", "endpoint" to null, "reason" to "Nearby status 8001")
        )
    }

    @Test
    fun identifiersAreStableWithinTheProcessAndRawValuesAreAbsent() {
        val privateKey = "2:sample-persistent-device-id:sample-random-message-id"
        val first = logLine("packet", "key" to privateKey)
        assertEquals(first, logLine("packet", "key" to privateKey))
        assertFalse(first.contains("sample-persistent-device-id"))
        assertNotEquals(first, logLine("packet", "key" to "different"))
        val incomingId = "sample-unverified-message-id"
        assertFalse(logLine("packet", "msg" to incomingId).contains(incomingId))
    }
}
