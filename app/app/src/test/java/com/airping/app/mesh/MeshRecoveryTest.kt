package com.airping.app.mesh

import com.airping.app.protocol.MeshType
import com.airping.app.protocol.meshKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshRecoveryTest {
    @Test
    fun stillConnectedButBlackholedDirectLinkDoesNotBlockAnotherRoute() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 2)
        net.connect(0, 1)
        net.connect(1, 2)
        net.radio = { flight ->
            if (setOf(flight.from, flight.to) == setOf(0, 2)) emptyList() else listOf(0)
        }

        val id = checkNotNull(net.send(0, 2))
        net.run(60)

        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 2, id, true)?.delivery)
        assertEquals(1, net.nodes[2].store.chat.size)
        assertTrue(net.nodes[1].store.chat.isEmpty())
        assertTrue(net.sent.any { it.from == 1 && it.to == 0 && it.packet.type == MeshType.ACKNOWLEDGEMENT })
    }

    @Test
    fun finalRelayCanRecoverAfterTwoReceiptDrops() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        net.connect(1, 2)
        var receiptOffers = 0
        net.radio = { flight ->
            val finalReceipt = flight.from == 1 && flight.to == 0 &&
                flight.packet.type == MeshType.ACKNOWLEDGEMENT
            if (finalReceipt && ++receiptOffers <= 2) emptyList() else listOf(0)
        }

        val id = checkNotNull(net.send(0, 2, hops = 2))
        net.run(30)

        assertEquals(3, receiptOffers)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 2, id, true)?.delivery)
        assertEquals(1, net.nodes[2].store.chat.size)
        assertTrue(net.nodes[1].store.chat.isEmpty())
    }

    @Test
    fun aHealthyDirectRecipientCanStoreMoreMessagesThanTheReceiptCacheCapacity() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        val count = QueueKind.FINAL_ACK.capacity + 12

        repeat(count) { index ->
            val id = checkNotNull(net.send(0, 1, text = "Synthetic message $index"))
            net.run(3)
            assertNotNull("Recipient write for message $index", net.chat(1, 0, id, false))
            assertEquals("End receipt for message $index", ChatDelivery.DELIVERED, net.chat(0, 1, id, true)?.delivery)
        }

        assertEquals(count, net.nodes[1].store.chat.size)
        assertTrue(net.nodes[1].router.diagnostics().acknowledgementQueue <= QueueKind.FINAL_ACK.capacity)
    }

    @Test
    fun retryRecreatesAReclaimedReceiptWithoutWritingAnotherChatRow() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        val sender = net.nodes[0]
        val recipient = net.nodes[1]
        val first = checkNotNull(net.send(0, 1, text = "First synthetic message"))
        val receiptKey = meshKey(MeshType.ACKNOWLEDGEMENT, recipient.id, first, sender.id)
        net.radio = { flight ->
            if (flight.packet.key == receiptKey) emptyList() else listOf(0)
        }

        net.run(25)
        assertEquals(ChatDelivery.FORWARDED, net.chat(0, 1, first, true)?.delivery)
        assertNotNull(recipient.store.packet(receiptKey))

        repeat(QueueKind.FINAL_ACK.capacity) { index ->
            val id = checkNotNull(net.send(0, 1, text = "Synthetic message $index"))
            net.run(3)
            assertEquals(ChatDelivery.DELIVERED, net.chat(0, 1, id, true)?.delivery)
        }
        assertNull(recipient.store.packet(receiptKey))

        net.radio = { listOf(0) }
        net.disconnect(0, 1)
        net.connect(0, 1)
        net.run(5)

        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 1, first, true)?.delivery)
        assertEquals(QueueKind.FINAL_ACK.capacity + 1, recipient.store.chat.size)
        assertTrue(recipient.router.diagnostics().acknowledgementQueue <= QueueKind.FINAL_ACK.capacity)
    }
}
