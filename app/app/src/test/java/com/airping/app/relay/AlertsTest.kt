package com.airping.app.relay

import com.airping.app.data.StoredMessage
import com.airping.app.sos.SosCategory
import com.airping.app.sos.SosDemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class AlertsTest {
    private val ana = "11223344-5566-7788-9911-aabbccddeeff"
    private val participant = UUID.fromString("00776655-4433-2211-8899-aabbccddeeff")

    private fun received(id: String, body: String, peer: String = ana, at: Long = id.toLong()) =
        StoredMessage(peer, id, false, body, at, StoredMessage.RECEIVED)

    @Test
    fun festivalHqRepliesAreSosReplies() {
        assertEquals(
            Alert.SosReply(SosDemo.HELP_ON_THE_WAY, resolved = false),
            classify(received("1", SosDemo.HELP_ON_THE_WAY, SosDemo.ADMIN_ID), participant)
        )
        assertEquals(
            Alert.SosReply(SosDemo.RESOLVED, resolved = true),
            classify(received("2", SosDemo.RESOLVED, SosDemo.ADMIN_ID), participant)
        )
        // The same words from anyone else are just a chat.
        assertEquals(Alert.Chat(ana, SosDemo.HELP_ON_THE_WAY), classify(received("3", SosDemo.HELP_ON_THE_WAY), participant))
    }

    @Test
    fun festivalHqSeesIncomingAndStoppedSos() {
        val alert = SosDemo.alert("Ana", SosCategory.values().first(), 42)
        val incoming = classify(received("1", alert), SosDemo.adminId)
        assertEquals(Alert.SosIncoming("Ana", SosCategory.values().first().label, "42%"), incoming)
        assertEquals(Alert.SosStopped("Ana"), classify(received("2", SosDemo.stop("Ana")), SosDemo.adminId))
        assertEquals(Alert.Chat(ana, "see you at the gate"), classify(received("3", "see you at the gate"), SosDemo.adminId))
        // A participant phone never treats SOS-shaped text as an alert.
        assertEquals(Alert.Chat(ana, alert), classify(received("4", alert), participant))
    }

    @Test
    fun theFirstListIsABaselineAndEachNewRowComesOutOnce() {
        val fresh = FreshMessages()
        val history = listOf(received("2", "older"), received("1", "oldest")) // newest first, like Room
        assertTrue("history is never announced", fresh.take(history).isEmpty())
        assertTrue(fresh.take(history).isEmpty())

        val next = listOf(received("4", "newest"), received("3", "new")) + history
        assertEquals(listOf("3", "4"), fresh.take(next).map { it.id }) // oldest first
        assertTrue("duplicates are ignored", fresh.take(next).isEmpty())
    }

    @Test
    fun anEmptyStartStillAnnouncesTheFirstMessage() {
        val fresh = FreshMessages()
        assertTrue(fresh.take(emptyList()).isEmpty())
        assertEquals(listOf("1"), fresh.take(listOf(received("1", "hi"))).map { it.id })
    }

    @Test
    fun memoryIsBoundedButRecentRowsStayKnown() {
        val fresh = FreshMessages(memory = 3)
        fresh.take(emptyList())
        for (i in 1..10) {
            val window = (i downTo maxOf(1, i - 1)).map { received("$it", "m$it") }
            assertEquals(listOf("$i"), fresh.take(window).map { it.id })
        }
    }

    @Test
    fun sosReceiptFiresOnceWhenTheOwnAlertIsDelivered() {
        val receipts = SosReceipts()
        fun sos(status: String, id: String = "9") =
            StoredMessage(SosDemo.ADMIN_ID, id, true, "SOS from Ana · Medical · battery 42%", 9, status)
        assertFalse("baseline", receipts.take(listOf(sos("FORWARDED"))))
        assertFalse(receipts.take(listOf(sos("FORWARDED"))))
        assertTrue(receipts.take(listOf(sos(StoredMessage.DELIVERED))))
        assertFalse("only once", receipts.take(listOf(sos(StoredMessage.DELIVERED))))

        val delivered = SosReceipts()
        assertFalse("already delivered before the relay started", delivered.take(listOf(sos(StoredMessage.DELIVERED))))
        val stop = StoredMessage(SosDemo.ADMIN_ID, "10", true, "SOS stopped by Ana", 10, StoredMessage.DELIVERED)
        assertFalse("a stop is not an alert", delivered.take(listOf(stop, sos(StoredMessage.DELIVERED))))
    }
}
