package com.airping.app.mesh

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
import kotlin.random.Random

class MeshMobilityTest {
    @Test
    fun carrierAndReceiptCrossSeparatePartitionsAndSurviveRestart() = runBlocking {
        val net = SimulatedNetwork(5)
        net.connect(0, 1)
        val id = checkNotNull(net.send(0, 2))
        net.run(2)
        assertNull(net.chat(2, 0, id, false))

        net.restart(1)
        net.connect(1, 2)
        net.run(5)
        assertEquals(ChatDelivery.RECEIVED, net.chat(2, 0, id, false)?.delivery)
        assertEquals(ChatDelivery.FORWARDED, net.chat(0, 2, id, true)?.delivery)
        assertTrue(net.nodes[1].store.chat.isEmpty())

        net.restart(1)
        net.connect(1, 3)
        net.connect(3, 0)
        net.run(8)
        assertEquals(ChatDelivery.DELIVERED, net.chat(0, 2, id, true)?.delivery)
        assertTrue(net.nodes[3].store.chat.isEmpty())
        assertTrue(net.nodes[4].store.chat.isEmpty())
    }

    @Test
    fun fullReceiptQueueKeepsReceiptsThatHaveNeverBeenOffered() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        val target = net.nodes[1]
        val peer = net.nodes[0].id
        for (i in 1..QueueKind.FINAL_ACK.capacity + 1) {
            val text = MeshPacket(
                MeshType.DIRECT_MESSAGE, UUID(22, i.toLong()), peer, target.id,
                SimulatedNetwork.START, SimulatedNetwork.START + 90_000,
                hopCount = 1, maxHops = 4, payload = "Synthetic $i"
            )
            val result = target.router.receive(peer, checkNotNull(com.airping.app.protocol.MeshCodec.encode(text)))
            val expected = if (i <= QueueKind.FINAL_ACK.capacity) ReceiveResult.RECEIVED else ReceiveResult.QUEUE_FULL
            assertEquals(expected, result)
        }
        assertEquals(QueueKind.FINAL_ACK.capacity, target.store.chat.size)
        assertEquals(QueueKind.FINAL_ACK.capacity, target.router.diagnostics().acknowledgementQueue)
    }

    @Test
    fun repeatableMobilityAndLossKeepQueuesBounded() = runBlocking {
        for (size in listOf(5, 10, 32, 64, 100, 250, 500, 1000)) mobility(size)
    }

    private data class Text(val from: Int, val to: Int, val id: UUID, val submittedAt: Long)

    private suspend fun mobility(size: Int) {
        val net = SimulatedNetwork(size)
        val seed = 7249 + size
        val random = Random(seed)
        val groups = (0 until size).shuffled(random).chunked(5).filter { it.size >= 3 }
        val rings = groups.map { group -> group.indices.map { i -> group[i] to group[(i + 1) % group.size] } }
        rings.flatten().forEach { (a, b) -> net.connect(a, b) }
        val affected = rings.map { it[1] }
        val preferred = groups.take(60)
        val blackholed = preferred.filterIndexed { index, _ -> index % 4 == 0 }
            .flatMap { listOf(it.first() to it.last(), it.last() to it.first()) }.toSet()
        var drops = 0
        var duplicated = 0
        var churn = 0
        net.radio = {
            when {
                (it.from to it.to) in blackholed && it.time <= 40_000 || random.nextInt(9) == 0 -> {
                    drops++
                    emptyList()
                }
                random.nextInt(11) == 0 -> {
                    duplicated++
                    listOf(0L, 2_000L)
                }
                else -> listOf(random.nextLong(3) * 1_000)
            }
        }

        val messages = mutableListOf<Text>()
        val delivered = mutableMapOf<UUID, Long>()
        val written = mutableMapOf<UUID, Long>()
        var queuePeak = 0
        for (tick in 0 until 70) {
            if (tick in listOf(6, 21, 36)) {
                affected.forEach { (a, b) -> net.disconnect(a, b) }
                churn += affected.size
            } else if (tick in listOf(12, 27, 42)) {
                affected.forEach { (a, b) -> net.connect(a, b) }
                churn += affected.size
            }
            if (tick == 0 || tick == 16) {
                for (group in preferred) {
                    val from = if (tick == 0) group.first() else group.last()
                    val to = if (tick == 0) group.last() else group.first()
                    val id = checkNotNull(net.send(
                        from, to, ttl = 50_000, priority = if (tick == 0) MeshPriority.NORMAL else MeshPriority.HIGH
                    ))
                    messages += Text(from, to, id, net.time)
                }
            }

            net.step()
            for ((from, to, id, start) in messages) {
                if (net.chat(to, from, id, false)?.delivery == ChatDelivery.RECEIVED) {
                    written.putIfAbsent(id, net.time - start)
                }
                if (net.chat(from, to, id, true)?.delivery == ChatDelivery.DELIVERED) {
                    delivered.putIfAbsent(id, net.time - start)
                }
            }
            queuePeak = maxOf(queuePeak, net.nodes.maxOf { it.store.queued })
        }

        val expired = messages.count { net.chat(it.from, it.to, it.id, true)?.delivery == ChatDelivery.EXPIRED }
        val repeatOffers = net.sent.size - net.sent.map { Triple(it.from, it.to, it.packet.key) }.toSet().size
        println(
            "Mesh mobility nodes=$size seed=$seed messages=${messages.size} stored=${written.size} " +
                "delivered=${delivered.size} expired=$expired frames=${net.sent.size} retries=$repeatOffers " +
                "drop=$drops duplicateInjections=$duplicated peakQueue=$queuePeak linkChanges=$churn " +
                "maxStoreMs=${written.values.maxOrNull()} maxAckMs=${delivered.values.maxOrNull()}"
        )
        assertTrue("At least one receipt was produced in the seeded network of $size", delivered.isNotEmpty())
        assertEquals("All local messages reach a terminal state", messages.size, delivered.size + expired)
        assertTrue("No unbounded forwarding queue", queuePeak <= QueueKind.entries.sumOf { it.capacity })
        for ((from, to, id) in messages) {
            if (id in delivered) assertNotNull(net.chat(to, from, id, false))
        }
    }
}
