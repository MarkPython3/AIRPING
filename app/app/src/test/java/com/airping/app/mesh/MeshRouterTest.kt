package com.airping.app.mesh

import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshPriority
import com.airping.app.protocol.MeshType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MeshRouterTest {
    @Test
    fun verifiedDirectLinksCarryBidirectionalUtf8AndEndReceipts() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        val multilingual = "Bună 🌍 مرحبًا 日本語"
        val first = checkNotNull(net.send(0, 1, multilingual))
        val second = checkNotNull(net.send(1, 0, "Reply"))
        net.step()
        assertEquals(ChatDelivery.FORWARDED, net.chat(0, 1, first, true)?.delivery)
        assertEquals(multilingual, net.chat(1, 0, first, false)?.body)
        net.step()
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 1, first, true)?.delivery)
        assertEquals(ChatDelivery.DELIVERED, net.chat(1, 0, second, true)?.delivery)
        assertEquals(1, net.nodes[0].router.diagnostics().lastReceivedHops)
    }

    @Test
    fun relayAndOriginRetainQueuesAcrossRestartAndPartition() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        val id = checkNotNull(net.send(0, 2))
        net.step()
        assertEquals(1, net.nodes[1].router.diagnostics().relayQueue)
        assertTrue(net.nodes[1].store.chat.isEmpty())
        assertNull(net.chat(2, 0, id, false))
        net.restart(0)
        net.restart(1)
        net.connect(1, 2)
        net.run(3)
        assertNotNull(net.chat(2, 0, id, false))
        assertEquals(ChatDelivery.FORWARDED, net.chat(0, 2, id, true)?.delivery)
        net.connect(0, 1)
        net.run(4)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 2, id, true)?.delivery)
        assertEquals(2, net.nodes[0].router.diagnostics().lastReceivedHops)
        assertTrue(net.nodes[1].store.chat.isEmpty())
        assertTrue(net.sent.filter { it.packet.type == MeshType.DIRECT_MESSAGE }.all { it.packet.id == id })
    }

    @Test
    fun fourNodesMultipleRoutesAndDuplicateRadioFramesStoreOnlyOnce() = runBlocking {
        val net = SimulatedNetwork(4)
        net.connect(0, 1)
        net.connect(0, 2)
        net.connect(1, 2)
        net.connect(1, 3)
        net.connect(2, 3)
        net.radio = { listOf(0, 1_000) }
        val id = checkNotNull(net.send(0, 3))
        net.run(40)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 3, id, true)?.delivery)
        assertEquals(1, net.nodes[3].store.chat.size)
        assertTrue(net.nodes[1].store.chat.isEmpty())
        assertTrue(net.nodes[2].store.chat.isEmpty())
        assertTrue(net.nodes[3].router.diagnostics().duplicates > 0)
        assertTrue(net.sent.count { it.packet.id == id } <= 2 * 10 * MeshRouter.MAX_ATTEMPTS)
        assertTrue(net.sent.none { it.packet.hopCount > it.packet.maxHops })
        assertTrue(net.sent.any { it.from == 1 && it.to == 3 && it.packet.type == MeshType.DIRECT_MESSAGE })
        assertTrue(net.sent.any { it.from == 2 && it.to == 3 && it.packet.type == MeshType.DIRECT_MESSAGE })
    }

    @Test
    fun hopBudgetAndExpiryPreventDeliveryToAnUnavailableRecipient() = runBlocking {
        val net = SimulatedNetwork(4)
        (0..2).forEach { net.connect(it, it + 1) }
        val id = checkNotNull(net.send(0, 3, hops = 2, ttl = 9_000))
        net.run(5)
        assertNull(net.chat(3, 0, id, false))
        assertTrue(net.nodes[2].router.diagnostics().rejected > 0)
        net.run(4)
        assertEquals(ChatDelivery.EXPIRED, net.chat(0, 3, id, true)?.delivery)
        assertEquals(0, net.nodes[0].router.diagnostics().pending)
        net.connect(0, 3)
        net.run(3)
        assertNull(net.chat(3, 0, id, false))
    }

    @Test
    fun dropsUseBackoffAndReconnectionResetsTheRetryBudget() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        net.radio = { emptyList() }
        val id = checkNotNull(net.send(0, 1))
        net.run(34)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L), net.sent.map { it.time })
        assertEquals(ChatDelivery.FORWARDED, net.chat(0, 1, id, true)?.delivery)
        net.radio = { listOf(0) }
        net.run(3)
        assertNull(net.chat(1, 0, id, false))
        net.disconnect(0, 1)
        net.connect(0, 1)
        net.run(3)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 1, id, true)?.delivery)
    }

    @Test
    fun expiredOversizedMalformedAndUnverifiedFramesAreRejected() = runBlocking {
        val net = SimulatedNetwork(2)
        val target = net.nodes[1]
        val peer = net.nodes[0].id
        val time = SimulatedNetwork.START
        val packet = MeshPacket(MeshType.DIRECT_MESSAGE, UUID(2, 1), peer, target.id, time, time + 1,
            hopCount = 1, maxHops = 2, payload = "Hi")
        val bytes = checkNotNull(MeshCodec.encode(packet))
        assertEquals(ReceiveResult.INVALID, target.router.receive(peer, bytes))
        net.connect(0, 1)
        assertEquals(ReceiveResult.INVALID, target.router.receive(peer, byteArrayOf(2)))
        assertEquals(ReceiveResult.INVALID, target.router.receive(peer, ByteArray(MeshCodec.MAX_PACKET_BYTES + 1)))
        assertEquals(ReceiveResult.INVALID, target.router.receive(peer, bytes.copyOf().apply {
            this[lastIndex] = 0xff.toByte()
        }))
        assertEquals(ReceiveResult.INVALID, target.router.receive(peer,
            checkNotNull(MeshCodec.encode(packet.copy(sender = UUID(3, 1))))))
        net.step()
        assertEquals(ReceiveResult.EXPIRED, target.router.receive(peer, bytes))
        assertTrue(target.store.chat.isEmpty())
    }

    @Test
    fun acknowledgementsMustMatchTheOutstandingRecipientAndMetadata() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        net.connect(0, 2)
        val target = net.nodes[0]
        val recipient = net.nodes[1].id
        val wrongPeer = net.nodes[2].id
        val id = checkNotNull(net.send(0, 1))
        val start = SimulatedNetwork.START
        val ack = MeshPacket(MeshType.ACKNOWLEDGEMENT, id, recipient, target.id, start,
            start + MeshCodec.DEFAULT_LIFETIME_MS, hopCount = 1, maxHops = MeshCodec.DEFAULT_HOPS,
            acknowledgement = id)
        suspend fun submit(peer: UUID, packet: MeshPacket) =
            target.router.receive(peer, checkNotNull(MeshCodec.encode(packet)))
        assertEquals(ReceiveResult.INVALID, submit(wrongPeer, ack.copy(sender = wrongPeer)))
        assertEquals(ReceiveResult.INVALID, submit(recipient, ack.copy(expiresAt = ack.expiresAt - 1)))
        val unknown = UUID(3, 9)
        assertEquals(ReceiveResult.INVALID, submit(recipient, ack.copy(id = unknown, acknowledgement = unknown)))
        assertEquals(ChatDelivery.QUEUED, net.chat(0, 1, id, true)?.delivery)
        net.run(3)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 1, id, true)?.delivery)
        assertEquals(ReceiveResult.DUPLICATE, submit(recipient, ack))
    }

    @Test
    fun localAndRelayCapacityAreIndependentAndQueuesReleaseOnExpiry() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        val relay = net.nodes[1]
        repeat(QueueKind.LOCAL.capacity) { assertNotNull(net.send(1, 2, ttl = 2_000)) }
        assertNull(net.send(1, 2, ttl = 2_000))
        val time = SimulatedNetwork.START
        val peer = net.nodes[0].id
        val packet = MeshPacket(MeshType.DIRECT_MESSAGE, UUID(9, 1), peer, net.nodes[2].id, time,
            time + 2_000, hopCount = 1, maxHops = 2, payload = "Relay")
        repeat(QueueKind.RELAY_TEXT.capacity) {
            val bytes = checkNotNull(MeshCodec.encode(packet.copy(id = UUID(9, it + 1L))))
            assertEquals(ReceiveResult.RELAY_QUEUED, relay.router.receive(peer, bytes))
        }
        val extra = checkNotNull(MeshCodec.encode(packet.copy(id = UUID(9, 500))))
        assertEquals(ReceiveResult.QUEUE_FULL, relay.router.receive(peer, extra))
        assertEquals(QueueKind.LOCAL.capacity, relay.router.diagnostics().pending)
        assertEquals(QueueKind.RELAY_TEXT.capacity, relay.router.diagnostics().relayQueue)
        net.run(2)
        assertEquals(0, relay.router.diagnostics().pending)
        assertEquals(0, relay.router.diagnostics().relayQueue)
        assertNotNull(net.send(1, 2))
    }

    @Test
    fun highPriorityUsesTheNextLimitedBatch() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        repeat(MeshRouter.BATCH_SIZE + 1) { net.send(0, 1, text = "Normal $it") }
        val high = net.send(0, 1, text = "High", priority = MeshPriority.HIGH)
        net.step()
        assertEquals(MeshRouter.BATCH_SIZE, net.sent.size)
        assertEquals(high, net.sent.first().packet.id)
    }

    @Test
    fun deterministicStressAcrossThirtyTwoVirtualNodes() = runBlocking {
        val size = 32
        val net = SimulatedNetwork(size)
        repeat(size) { i ->
            net.connect(i, (i + 1) % size)
            net.connect(i, (i + 4) % size)
        }
        var frames = 0
        net.radio = {
            frames++
            when {
                frames % 11 == 0 -> emptyList()
                frames % 7 == 0 -> listOf(1_000, 2_000)
                else -> listOf(0)
            }
        }
        val sends = (0 until size).flatMap { source ->
            listOf(7, 11).map { source to (source + it) % size }
        }
        val ids = sends.map { (source, target) -> checkNotNull(net.send(source, target)) }
        net.run(75)
        val delivered = sends.zip(ids).count { (pair, id) ->
            net.chat(pair.first, pair.second, id, true)?.delivery == ChatDelivery.DELIVERED
        }
        val received = net.nodes.sumOf { node -> node.store.chat.count { !it.key.third } }
        println("Mesh stress: nodes=$size edges=64 logicalMessages=${sends.size} ticks=75 " +
            "recipientWrites=$received delivered=$delivered frames=$frames drops=${frames / 11}")
        assertEquals(sends.size, delivered)
        assertEquals(sends.size, received)
        assertTrue(frames <= size * MeshRouter.BATCH_SIZE * 75)
    }
}
