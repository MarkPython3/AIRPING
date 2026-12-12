package com.airping.app.mesh

import com.airping.app.protocol.Ext
import com.airping.app.protocol.LocationFix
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

class MeshFeaturesTest {
    private fun listen(net: SimulatedNetwork): List<MutableList<MeshPacket>> =
        net.nodes.map { node ->
            val received = mutableListOf<MeshPacket>()
            node.router.extensions.onBroadcast = { received += it }
            received
        }

    @Test
    fun broadcastReachesEveryNodeInRangeExactlyOnceAcrossLoops() = runBlocking {
        val net = SimulatedNetwork(4)
        net.connect(0, 1)
        net.connect(0, 2)
        net.connect(1, 2)
        net.connect(2, 3)
        val heard = listen(net)
        val id = checkNotNull(net.nodes[0].router.extensions.broadcast("Stage left is blocked"))
        net.run(15)
        assertTrue("sender does not hear itself", heard[0].isEmpty())
        for (index in 1..3) {
            assertEquals("node $index", 1, heard[index].size)
            assertEquals(id, heard[index][0].id)
            assertEquals("Stage left is blocked", Ext.body(heard[index][0]))
            assertEquals(net.nodes[0].id, heard[index][0].sender)
        }
    }

    @Test
    fun broadcastStopsAtTheHopLimit() = runBlocking {
        val net = SimulatedNetwork(5)
        for (index in 0..3) net.connect(index, index + 1)
        val heard = listen(net)
        net.nodes[0].router.extensions.broadcast("limited", maxHops = 3)
        net.run(20)
        assertEquals(listOf(0, 1, 1, 1, 0), heard.map { it.size })
        assertEquals(3, heard[3][0].hopCount)
    }

    @Test
    fun broadcastIsRejectedWithRecipientOrBlankBody() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        assertNull(net.nodes[0].router.extensions.broadcast("   "))
        val packet = MeshPacket(
            MeshType.EXTENSION, UUID(3, 1), net.nodes[0].id, net.nodes[1].id,
            SimulatedNetwork.START, SimulatedNetwork.START + 60_000, maxHops = 2, payload = Ext.payload(Ext.BROADCAST, "hi")
        )
        assertNull(MeshCodec.encode(packet))
    }

    @Test
    fun coordinateRequestIsAnsweredAcrossRelays() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        net.connect(1, 2)
        val fix = LocationFix(44.4268, 26.1025, 8f, SimulatedNetwork.START)
        net.nodes[2].router.extensions.locationProvider = { fix.encode() }
        val answers = mutableListOf<MeshPacket>()
        net.nodes[0].router.extensions.onLocationUpdate = { answers += it }
        val relayAnswers = mutableListOf<MeshPacket>()
        net.nodes[1].router.extensions.onLocationUpdate = { relayAnswers += it }
        val id = checkNotNull(net.nodes[0].router.extensions.requestLocation(net.nodes[2].id))
        net.run(15)
        assertEquals(1, answers.size)
        assertEquals(net.nodes[2].id, answers[0].sender)
        assertEquals(id, answers[0].acknowledgement)
        assertEquals(fix, LocationFix.parse(Ext.body(answers[0])))
        assertTrue("relays pass the answer on without reading it", relayAnswers.isEmpty())
        // The answered request leaves the requester's queue, so it is not retried.
        assertEquals(0, net.nodes[0].router.diagnostics().pending)
    }

    @Test
    fun deviceWithoutAFixAnswersUnavailable() = runBlocking {
        val net = SimulatedNetwork(2)
        net.connect(0, 1)
        val answers = mutableListOf<MeshPacket>()
        net.nodes[0].router.extensions.onLocationUpdate = { answers += it }
        net.nodes[0].router.extensions.requestLocation(net.nodes[1].id)
        net.run(10)
        assertEquals(1, answers.size)
        assertEquals(LocationFix.UNAVAILABLE, Ext.body(answers[0]))
        assertNull(LocationFix.parse(Ext.body(answers[0])))
    }

    @Test
    fun answerFromTheWrongDeviceIsIgnored() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        net.connect(0, 2)
        val answers = mutableListOf<MeshPacket>()
        net.nodes[0].router.extensions.onLocationUpdate = { answers += it }
        val id = checkNotNull(net.nodes[0].router.extensions.requestLocation(net.nodes[1].id))
        val forged = MeshPacket(
            MeshType.EXTENSION, UUID(3, 2), net.nodes[2].id, net.nodes[0].id,
            SimulatedNetwork.START, SimulatedNetwork.START + 60_000, hopCount = 1, maxHops = 2,
            acknowledgement = id, payload = Ext.payload(Ext.LOCATION_UPDATE, "1.0,1.0,5.0,1")
        )
        net.nodes[0].router.receiveDecoded(net.nodes[2].id, forged)
        assertTrue(answers.isEmpty())
    }

    @Test
    fun repeatedRequestFramesAreAnsweredOnce() = runBlocking {
        val net = SimulatedNetwork(3)
        net.connect(0, 1)
        net.connect(0, 2)
        net.connect(1, 2)
        net.nodes[1].router.extensions.locationProvider = { LocationFix(1.0, 2.0, 3f, SimulatedNetwork.START).encode() }
        net.nodes[0].router.extensions.requestLocation(net.nodes[1].id)
        net.run(15)
        val replies = net.sent.filter { Ext.of(it.packet) == Ext.LOCATION_UPDATE }.map { it.packet.id }.toSet()
        assertEquals(1, replies.size)
    }

    /** A 6x5 grid of phones, each linked to its right and lower neighbor. Node 28 is 8 links from node 0. */
    private fun grid(loss: Double, seed: Int): SimulatedNetwork {
        val net = SimulatedNetwork(30)
        for (row in 0 until 5) for (col in 0 until 6) {
            val index = row * 6 + col
            if (col < 5) net.connect(index, index + 1)
            if (row < 4) net.connect(index, index + 6)
        }
        val random = kotlin.random.Random(seed)
        net.radio = { if (random.nextDouble() < loss) emptyList() else listOf(0L) }
        return net
    }

    @Test
    fun broadcastAndRequestReachTheFarEdgeOfAGridWithTenPercentFrameLoss() = runBlocking {
        for (seed in 1..10) {
            val net = grid(0.1, seed)
            val heard = listen(net)
            net.nodes[0].router.extensions.broadcast("gate 3 is open", maxHops = 8)
            val fix = LocationFix(44.4, 26.1, 5f, SimulatedNetwork.START)
            net.nodes[28].router.extensions.locationProvider = { fix.encode() }
            val answers = mutableListOf<MeshPacket>()
            net.nodes[0].router.extensions.onLocationUpdate = { answers += it }
            net.nodes[0].router.extensions.requestLocation(net.nodes[28].id, maxHops = 8)
            net.run(40)
            // Node 29 is 9 links away, beyond the hop limit, so it must not hear it.
            assertTrue("seed $seed", heard[29].isEmpty())
            for (index in 1..28) assertEquals("seed $seed node $index", 1, heard[index].size)
            assertEquals("seed $seed", 1, answers.size)
            assertEquals(fix, LocationFix.parse(Ext.body(answers[0])))
        }
    }

    @Test
    fun broadcastStillReachesNearlyEveryoneWithThirtyPercentFrameLossAndNeverTwice() = runBlocking {
        var heardTotal = 0
        for (seed in 1..10) {
            val net = grid(0.3, seed)
            val heard = listen(net)
            net.nodes[0].router.extensions.broadcast("evacuate north", maxHops = 8)
            net.run(40)
            assertTrue("seed $seed", heard.all { it.size <= 1 })
            heardTotal += (1..28).count { heard[it].size == 1 }
        }
        // Broadcasts have no receipts, so some loss is expected. Nearly everyone should still hear it.
        assertTrue("heard $heardTotal of 280", heardTotal >= 280 * 95 / 100)
    }

    @Test
    fun codecRoundTripsNewTypesAndStillRejectsReservedCodeFour() {
        val base = MeshPacket(
            MeshType.EXTENSION, UUID(3, 3), UUID(3, 4), MeshCodec.NIL,
            SimulatedNetwork.START, SimulatedNetwork.START + 60_000, maxHops = 4, payload = Ext.payload(Ext.BROADCAST, "Bună 🌍")
        )
        val request = base.copy(recipient = UUID(3, 5), payload = Ext.payload(Ext.LOCATION_REQUEST, ""))
        val update = base.copy(
            recipient = UUID(3, 5),
            acknowledgement = UUID(3, 6), payload = Ext.payload(Ext.LOCATION_UPDATE, "44.426800,26.102500,8.0,1")
        )
        for (packet in listOf(base, request, update)) {
            val bytes = checkNotNull(MeshCodec.encode(packet))
            assertEquals(packet, MeshCodec.decode(bytes))
        }
        val reserved = checkNotNull(MeshCodec.encode(base)).also { it[65] = 4 }
        assertNull(MeshCodec.decode(reserved))
        // A request carries no text, and an update must name the request it answers.
        assertNull(MeshCodec.encode(request.copy(payload = Ext.payload(Ext.LOCATION_REQUEST, "where"))))
        assertNull(MeshCodec.encode(update.copy(acknowledgement = null)))
        assertNull(MeshCodec.encode(base.copy(priority = MeshPriority.HIGH, recipient = UUID(3, 5))))
    }

    @Test
    fun locationFixParsingRejectsBadInput() {
        val fix = LocationFix(-33.8688, 151.2093, 12.5f, 1_800_000_000_000L)
        assertEquals(fix, LocationFix.parse(fix.encode()))
        assertNotNull(LocationFix.parse("0.0,0.0,0.0,1"))
        for (bad in listOf("", "unavailable", "1,2,3", "91,0,1,1", "0,181,1,1", "0,0,-1,1", "0,0,NaN,1", "0,0,1,0", "a,b,c,d")) {
            assertNull(bad, LocationFix.parse(bad))
        }
    }
}
