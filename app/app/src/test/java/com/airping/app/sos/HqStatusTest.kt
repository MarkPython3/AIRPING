package com.airping.app.sos

import com.airping.app.data.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HqStatusTest {
    private val ana = "11223344-5566-7788-9911-aabbccddeeff"
    private val ben = "99223344-5566-7788-9911-aabbccddeeff"

    private fun received(peer: String, at: Long, body: String) =
        StoredMessage(peer, "id-$peer-$at", false, body, at, StoredMessage.RECEIVED)

    private fun alert(peer: String, at: Long, name: String = "Ana") =
        received(peer, at, SosDemo.alert(name, SosCategory.values().first(), 40))

    /** What ntfy's JSON stream carries: the dashboard's event as a string inside "message". */
    private fun line(id: String, event: String) =
        """{"id":"$id","time":1,"event":"message","topic":"t","message":${com.google.gson.JsonPrimitive(event)}}"""

    @Test
    fun parsesDashboardUpdatesWithTheAlertTheyAnswer() {
        val help = SosDemo.parseUpdate(line("m1", """{"kind":"update","fromId":"$ana","alertAt":1700,"status":"IN_PROGRESS","at":1800}"""))
        assertEquals(SosDemo.Update("m1", ana, SosDemo.HELP_ON_THE_WAY, SosDemo.IN_PROGRESS, 1700), help)
        val done = SosDemo.parseUpdate(line("m2", """{"kind":"update","fromId":"$ana","alertAt":1700,"status":"RESOLVED","at":1900}"""))
        assertEquals(SosDemo.RESOLVED, done?.text)
        assertEquals(SosDemo.RESOLVED_STATUS, done?.status)
        // Clear resets HQ's console and carries nothing to forward to a phone.
        assertEquals(SosDemo.Update("m3", "", "", SosDemo.CLEAR), SosDemo.parseUpdate(line("m3", """{"kind":"clear","at":2000}""")))
    }

    @Test
    fun ignoresEverythingElseOnTheTopic() {
        // HQ's own posts, keepalives, unknown statuses and junk are never forwarded.
        assertNull(SosDemo.parseUpdate(line("a", """{"kind":"sos","name":"Ana","category":"Medical","battery":"40%","fromId":"$ana","at":1}""")))
        assertNull(SosDemo.parseUpdate("""{"id":"k","event":"keepalive"}"""))
        assertNull(SosDemo.parseUpdate(line("b", """{"kind":"update","fromId":"$ana","status":"ACKNOWLEDGED"}""")))
        assertNull(SosDemo.parseUpdate("not json"))
        // An older dashboard without alertAt still works: HQ falls back to the person's latest alert.
        assertNull(SosDemo.parseUpdate(line("c", """{"kind":"update","fromId":"$ana","status":"RESOLVED"}"""))?.alertAt)
    }

    @Test
    fun resolvedAlertNoLongerNeedsHelp() {
        val inbox = listOf(alert(ana, 1700))
        var status = emptyMap<String, String>()
        assertTrue(HqStatus.needsHelp(inbox.first(), status))
        status = HqStatus.apply(status, SosDemo.Update("1", ana, SosDemo.HELP_ON_THE_WAY, SosDemo.IN_PROGRESS, 1700), inbox)
        assertTrue("help sent is still an open alert", HqStatus.needsHelp(inbox.first(), status))
        status = HqStatus.apply(status, SosDemo.Update("2", ana, SosDemo.RESOLVED, SosDemo.RESOLVED_STATUS, 1700), inbox)
        assertFalse(HqStatus.needsHelp(inbox.first(), status))
        // A late "Send help" never reopens a resolved alert.
        status = HqStatus.apply(status, SosDemo.Update("3", ana, SosDemo.HELP_ON_THE_WAY, SosDemo.IN_PROGRESS, 1700), inbox)
        assertFalse(HqStatus.needsHelp(inbox.first(), status))
    }

    @Test
    fun aNewSosFromTheSamePersonIsOpenAgain() {
        val first = alert(ana, 1700)
        val status = HqStatus.apply(emptyMap(), SosDemo.Update("1", ana, SosDemo.RESOLVED, SosDemo.RESOLVED_STATUS, 1700), listOf(first))
        assertTrue(HqStatus.needsHelp(alert(ana, 5000), status))
    }

    @Test
    fun clearClosesEveryAlertOnTheConsole() {
        val inbox = listOf(alert(ben, 2000, "Ben"), received(ana, 1800, SosDemo.stop("Ana")), alert(ana, 1700))
        val status = HqStatus.apply(emptyMap(), SosDemo.Update("c", "", "", SosDemo.CLEAR), inbox)
        assertFalse(HqStatus.needsHelp(inbox[0], status))
        assertFalse(HqStatus.needsHelp(inbox[2], status))
        // Stops are not alerts, and never need help.
        assertFalse(HqStatus.needsHelp(inbox[1], status))
    }

    @Test
    fun updateWithoutAlertTimeAppliesToTheLatestAlert() {
        val inbox = listOf(alert(ana, 3000), alert(ana, 1700))
        val status = HqStatus.apply(emptyMap(), SosDemo.Update("1", ana, SosDemo.RESOLVED, SosDemo.RESOLVED_STATUS), inbox)
        assertFalse(HqStatus.needsHelp(inbox[0], status))
        // Unknown person: nothing changes.
        val same = HqStatus.apply(status, SosDemo.Update("2", ben, SosDemo.RESOLVED, SosDemo.RESOLVED_STATUS), inbox)
        assertEquals(status, same)
    }

    @Test
    fun survivesARestartThroughPrefs() {
        val status = mapOf(HqStatus.key(ana, 1700) to SosDemo.RESOLVED_STATUS, HqStatus.key(ben, 2000) to SosDemo.IN_PROGRESS)
        assertEquals(status, HqStatus.decode(HqStatus.encode(status)))
        assertEquals(emptyMap<String, String>(), HqStatus.decode(null))
        assertEquals(emptyMap<String, String>(), HqStatus.decode(setOf("garbage", "=x")))
    }
}
