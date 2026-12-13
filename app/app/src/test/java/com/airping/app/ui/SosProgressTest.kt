package com.airping.app.ui

import com.airping.app.data.StoredMessage
import com.airping.app.sos.SosCategory
import com.airping.app.sos.SosDemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SosProgressTest {
    private val at = 1_700_000_000_000L
    private val hq = SosDemo.ADMIN_ID
    private val alertBody = SosDemo.alert("Mara", SosCategory.MEDICAL, 54)

    private fun out(id: String, body: String, time: Long, status: String = StoredMessage.SENDING) =
        StoredMessage(hq, id, true, body, time, status)

    private fun reply(id: String, body: String, time: Long) =
        StoredMessage(hq, id, false, body, time, StoredMessage.RECEIVED)

    @Test fun onlyTheAlertIsStepZero() {
        val p = demoProgress(listOf(out("a", alertBody, at)), at)
        assertEquals(0, p.step)
        assertEquals(at, p.sentAt)
        assertNull(p.helpAt)
    }

    @Test fun deliveredAlertMeansFestivalHqHasIt() {
        assertEquals(1, demoProgress(listOf(out("a", alertBody, at, StoredMessage.DELIVERED)), at).step)
    }

    @Test fun helpReplyIsStepTwoWithItsTime() {
        val trail = listOf(
            reply("r1", SosDemo.HELP_ON_THE_WAY, at + 30_000),
            out("a", alertBody, at, StoredMessage.DELIVERED)
        )
        val p = demoProgress(trail, at)
        assertEquals(2, p.step)
        assertEquals(at + 30_000, p.helpAt)
        assertNull(p.resolvedAt)
    }

    @Test fun resolvedImpliesHelpEvenWithoutAHelpReply() {
        val trail = listOf(
            reply("r2", SosDemo.RESOLVED, at + 90_000),
            out("a", alertBody, at)
        )
        val p = demoProgress(trail, at)
        assertEquals(3, p.step)
        assertEquals(at + 90_000, p.resolvedAt)
        assertNull(p.helpAt)
    }

    @Test fun messagesFromAnEarlierSosAreIgnored() {
        val old = at - 60_000
        val trail = listOf(
            reply("r0", SosDemo.RESOLVED, old + 10_000),
            out("a0", alertBody, old, StoredMessage.DELIVERED)
        )
        val p = demoProgress(trail, at)
        assertEquals(0, p.step)
        assertNull(p.sentAt)
        assertNull(p.resolvedAt)
    }

    @Test fun aStopMessageIsNotTheSentAlert() {
        val trail = listOf(out("s", SosDemo.stop("Mara"), at, StoredMessage.DELIVERED))
        val p = demoProgress(trail, at)
        assertEquals(0, p.step)
        assertNull(p.sentAt)
    }

    @Test fun ordinaryChatRepliesDoNotAdvance() {
        val trail = listOf(reply("r", "on my way?", at + 5_000), out("a", alertBody, at))
        assertEquals(0, demoProgress(trail, at).step)
    }

    @Test fun elapsedFormatsMinutesAndHours() {
        assertEquals("0:07", elapsed(7_400))
        assertEquals("4:32", elapsed(272_000))
        assertEquals("1:02:09", elapsed(3_729_000))
        assertEquals("0:00", elapsed(-3_000))
    }

    @Test fun organizerShowsOneRowPerPersonFromTheirLatestMessage() {
        val inbox = listOf(
            StoredMessage("p1", "3", false, SosDemo.stop("Mara"), at + 20_000, StoredMessage.RECEIVED),
            StoredMessage("p2", "2", false, SosDemo.alert("Tudor", SosCategory.SECURITY, 80), at + 10_000, StoredMessage.RECEIVED),
            StoredMessage("p1", "1", false, alertBody, at, StoredMessage.RECEIVED)
        )
        val people = organizerPeople(inbox)
        assertEquals(listOf("3", "2"), people.map { it.id })
    }
}
