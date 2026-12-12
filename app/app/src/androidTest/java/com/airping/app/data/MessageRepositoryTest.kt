
package com.airping.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airping.app.protocol.MessageType
import com.airping.app.protocol.WireMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MessageRepositoryTest {
    private val me = UUID.randomUUID()
    private val peer = UUID.randomUUID()

    @Test
    fun incomingDuplicatesAreStoredOnceAndConflictsAreDistinguished() = withRepository { repository ->
        val message = message(sender = peer, recipient = me)
        assertEquals(IncomingResult.STORED, repository.saveIncoming(message))
        assertEquals(IncomingResult.DUPLICATE, repository.saveIncoming(message))
        assertEquals(IncomingResult.CONFLICT, repository.saveIncoming(message.copy(payload = "Altered")))
        assertEquals(listOf(message.payload), repository.messages(peer.toString(), 10).first().map { it.body })
        assertEquals("Peer", repository.conversations.first().single().name)
    }

    @Test
    fun acknowledgementsCanOnlyDeliverAnOutgoingMessageForThatPeer() = withRepository { repository ->
        val message = message(sender = me, recipient = peer)
        val id = message.messageId.toString()
        val peerId = peer.toString()
        repository.saveOutgoing(message)
        assertFalse(repository.delivered(UUID.randomUUID().toString(), id))
        assertEquals(StoredMessage.SENDING, repository.messages(peerId, 10).first().single().status)
        assertTrue(repository.failed(peerId, id))
        assertEquals(StoredMessage.FAILED, repository.messages(peerId, 10).first().single().status)
        assertTrue(repository.delivered(peerId, id))
        assertFalse(repository.failed(peerId, id))
        assertFalse(repository.delivered(peerId, id))
        assertEquals(StoredMessage.DELIVERED, repository.messages(peerId, 10).first().single().status)
    }

    private fun withRepository(test: suspend (MessageRepository) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, MessageDatabase::class.java).build()
        try {
            val repository = MessageRepository(database.messages())
            repository.savePeer(peer.toString(), "Peer")
            test(repository)
        } finally {
            database.close()
        }
    }

    private fun message(sender: UUID, recipient: UUID) = WireMessage(
        WireMessage.VERSION, UUID.randomUUID(), sender, recipient,
        System.currentTimeMillis(), MessageType.TEXT, "AirPing from the test", 0
    )
}
