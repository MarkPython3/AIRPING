package com.airping.app.network

import com.airping.app.data.MessageDao
import com.airping.app.data.MessageRepository
import com.airping.app.data.UserIdentity
import com.airping.app.mesh.SimulatedStore
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshType
import com.airping.app.transport.Operation
import com.airping.app.transport.PeerTransport
import com.airping.app.transport.TransportEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkControllerTest {
    private val me = UserIdentity(UUID.fromString("00776655-4433-2211-8899-aabbccddeeff"), "Ana")
    private val peerId = UUID.fromString("11223344-5566-7788-9911-aabbccddeeff")
    private val peerName = "Ștefan"
    private val hq = UserIdentity(UUID.fromString("ad000000-0000-4000-8000-000000000123"), "Festival HQ")

    @Test
    fun anotherParticipantHasToBeAcceptedByHand() = harness {
        start()
        found("AAAA")
        transport.calls.clear()
        transport.emit(TransportEvent.Verification("AAAA", peerName, "1234", incoming = true))
        runCurrent()
        assertEquals(LinkPhase.VERIFY, state().links.single().phase)
        assertFalse(transport.calls.any { it.startsWith("accept") })
        controller.decide("AAAA", accept = true)
        runCurrent()
        assertEquals(LinkPhase.CONNECTING, state().links.single().phase)
        assertTrue("accept:AAAA" in transport.calls)
    }

    @Test
    fun theAskerGivesUpIfTheOtherPersonNeverAnswers() = harness {
        start()
        found("AAAA")
        controller.request("AAAA")
        runCurrent()
        transport.emit(TransportEvent.Verification("AAAA", peerName, "1234", incoming = false))
        runCurrent()
        assertEquals(LinkPhase.CONNECTING, state().links.single().phase)
        scope.advanceTimeBy(46_000)
        runCurrent()
        assertTrue(state().links.isEmpty())
    }

    @Test
    fun declinedParticipantIsDropped() = harness {
        start()
        found("AAAA")
        transport.emit(TransportEvent.Verification("AAAA", peerName, "1234", incoming = true))
        runCurrent()
        controller.decide("AAAA", accept = false)
        runCurrent()
        assertTrue(state().links.isEmpty())
    }

    @Test
    fun festivalHqIsAcceptedWithoutATap() = harness {
        start()
        found("HHHH", "Festival HQ")
        transport.emit(TransportEvent.Verification("HHHH", "Festival HQ", "1234", incoming = true))
        runCurrent()
        assertEquals(LinkPhase.CONNECTING, state().links.single().phase)
        assertTrue("accept:HHHH" in transport.calls)
    }

    @Test
    fun festivalHqAcceptsParticipantsWithoutATap() = harness(hq) {
        start()
        found("AAAA")
        transport.emit(TransportEvent.Verification("AAAA", peerName, "1234", incoming = true))
        runCurrent()
        assertEquals(LinkPhase.CONNECTING, state().links.single().phase)
    }

    @Test
    fun participantsNeverDialByThemselves() = harness {
        start()
        found("AAAA")
        found("HHHH", "Festival HQ")
        transport.calls.clear()
        scope.advanceTimeBy(30_000)
        runCurrent()
        assertFalse(transport.calls.any { it.startsWith("request") })
    }

    @Test
    fun festivalHqDialsParticipantsByItself() = harness(hq) {
        start()
        found("AAAA")
        scope.advanceTimeBy(6_000)
        runCurrent()
        assertTrue("request:AAAA" in transport.calls)
    }

    @Test
    fun repeatedDiscoveryDeduplicatesEndpointsAndRetainsIdenticalDisplayNames() = harness {
        start()
        found("AAAA")
        found("AAAA")
        found("BBBB")
        assertEquals(listOf("AAAA", "BBBB"), state().nearby.map { it.endpointId })
    }

    @Test
    fun scanningStopsBeforeTheRequestAndRestartsWhenPairingFinishes() = harness {
        pair("AAAA")
        assertEquals(listOf("pause", "request:AAAA", "restart"), transport.calls.filter {
            it == "pause" || it == "restart" || it.startsWith("request")
        })
        assertEquals(LinkPhase.CONNECTED, state().links.single().phase)
        assertEquals(RadioStatus.STARTING, state().discovery)
    }

    @Test
    fun endpointUnknownRemovesTheStaleDeviceAndRescans() = harness {
        start()
        found("AAAA")
        controller.request("AAAA")
        runCurrent()
        transport.emit(TransportEvent.Failure(
            Operation.REQUEST, "Nearby status 8011 (STATUS_ENDPOINT_UNKNOWN)", "AAAA", status = 8011
        ))
        runCurrent()
        assertTrue(state().links.isEmpty())
        assertTrue(state().nearby.isEmpty())
        assertEquals("restart", transport.calls.last())
        transport.emit(TransportEvent.Started(Operation.DISCOVER))
        found("CCCC")
        assertEquals(RadioStatus.ACTIVE, state().discovery)
        assertEquals(listOf("CCCC"), state().nearby.map { it.endpointId })
    }

    @Test
    fun aRadioErrorAtStartupIsRetried() = harness {
        controller.configure(me, enabled = true)
        runCurrent()
        transport.emit(TransportEvent.Failure(Operation.DISCOVER, "Nearby status 8007", status = 8007))
        runCurrent()
        assertEquals(1, transport.starts)
        scope.advanceTimeBy(1_600)
        runCurrent()
        assertEquals(2, transport.starts)
        transport.emit(TransportEvent.Started(Operation.ADVERTISE))
        transport.emit(TransportEvent.Started(Operation.DISCOVER))
        runCurrent()
        assertEquals(RadioStatus.ACTIVE, state().advertising)
        assertEquals(RadioStatus.ACTIVE, state().discovery)
    }

    @Test
    fun discoveryRecoveryDoesNotRestartAWorkingVerifiedLink() = harness {
        pair("AAAA")
        transport.emit(TransportEvent.Started(Operation.DISCOVER))
        runCurrent()
        transport.calls.clear()
        transport.emit(TransportEvent.Failure(Operation.DISCOVER, "Nearby status 8007", status = 8007))
        runCurrent()
        scope.advanceTimeBy(1_600)
        runCurrent()
        assertEquals(1, transport.starts)
        assertEquals(LinkPhase.CONNECTED, state().links.single().phase)
        assertEquals(listOf("restart"), transport.calls)
    }

    @Test
    fun aMissingPermissionAtStartupIsNotRetried() = harness {
        controller.configure(me, enabled = true)
        runCurrent()
        transport.emit(TransportEvent.Failure(Operation.ADVERTISE, "Nearby status 8032", status = 8032))
        runCurrent()
        scope.advanceTimeBy(10_000)
        runCurrent()
        assertEquals(1, transport.starts)
        assertEquals(RadioStatus.ERROR, state().advertising)
    }

    @Test
    fun simultaneousRequestsKeepTheLinkNearbyChose() = harness {
        start()
        found("AAAA")
        controller.request("AAAA")
        runCurrent()
        transport.emit(TransportEvent.Verification("AAAA", peerName, "1234", incoming = true))
        transport.emit(TransportEvent.Failure(Operation.REQUEST, "Nearby status 8003", "AAAA", status = 8003))
        runCurrent()
        // Verification is accepted automatically, so the link Nearby chose moves on to connecting.
        assertEquals(LinkPhase.CONNECTING, state().links.single().phase)
        assertNull(state().lastError)
    }

    @Test
    fun aDisconnectRescansSoThePhoneCanBeFoundAgain() = harness {
        pair("AAAA")
        transport.emit(TransportEvent.Started(Operation.DISCOVER))
        runCurrent()
        transport.calls.clear()
        transport.emit(TransportEvent.Disconnected("AAAA"))
        runCurrent()
        assertTrue(state().links.isEmpty())
        assertEquals(listOf("restart"), transport.calls)
        transport.emit(TransportEvent.Started(Operation.DISCOVER))
        found("DDDD")
        assertEquals(listOf("DDDD"), state().nearby.map { it.endpointId })
    }

    @Test
    fun logsCarryIdsAndSizesButNeverNamesTextOrCodes() = harness {
        pair("AAAA")
        controller.send(peerId.toString(), "Bună 🎧 ă â î ș ț")
        runCurrent()
        val all = logs.joinToString("\n")
        assertTrue(Regex("connection_result endpoint=[0-9a-f]{16} success=true").containsMatchIn(all))
        assertFalse(all.contains("endpoint=AAAA"))
        assertFalse(all.contains(peerId.toString().take(8)))
        assertTrue(all.contains("payload_sent type=HELLO"))
        for (secret in listOf("Bună", "🎧", peerName, me.username, "1234")) {
            assertFalse("log leaked $secret", all.contains(secret))
        }
    }

    private fun harness(identity: UserIdentity = me, body: suspend Harness.() -> Unit) = runTest {
        val harness = Harness(this, identity)
        try {
            harness.body()
        } finally {
            harness.controller.close()
        }
    }

    private inner class Harness(val scope: TestScope, val identity: UserIdentity) {
        val transport = FakeTransport()
        val logs = mutableListOf<String>()
        val controller = NetworkController(
            transport, MessageRepository(fakeDao()), SimulatedStore(), scope.backgroundScope,
            log = { logs += it }, monotonicTime = { scope.testScheduler.currentTime }
        )

        fun runCurrent() = scope.runCurrent()
        fun state() = controller.state.value

        suspend fun start() {
            controller.configure(identity, enabled = true)
            runCurrent()
            transport.emit(TransportEvent.Started(Operation.ADVERTISE))
            transport.emit(TransportEvent.Started(Operation.DISCOVER))
            runCurrent()
        }

        fun found(endpoint: String, name: String = peerName) {
            transport.emit(TransportEvent.Found(endpoint, name))
            runCurrent()
        }

        suspend fun pair(endpoint: String) {
            start()
            found(endpoint)
            controller.request(endpoint)
            runCurrent()
            transport.emit(TransportEvent.Verification(endpoint, peerName, "1234", incoming = false))
            runCurrent()
            controller.decide(endpoint, accept = true)
            runCurrent()
            transport.emit(TransportEvent.ConnectionResult(endpoint, true, 0))
            runCurrent()
            val now = System.currentTimeMillis()
            val hello = MeshPacket(
                MeshType.HELLO, UUID.randomUUID(), peerId, MeshCodec.NIL, now, now + 60_000, payload = peerName
            )
            transport.emit(TransportEvent.Packet(endpoint, requireNotNull(MeshCodec.encode(hello))))
            runCurrent()
        }
    }

    /** The controller only writes peer rows through this DAO. Other calls return empty values. */
    private fun fakeDao(): MessageDao = Proxy.newProxyInstance(
        MessageDao::class.java.classLoader, arrayOf(MessageDao::class.java)
    ) { _, method, _ ->
        when (method.returnType) {
            Int::class.javaPrimitiveType, Integer::class.java -> 0
            Long::class.javaPrimitiveType, java.lang.Long::class.java -> 1L
            kotlinx.coroutines.flow.Flow::class.java -> kotlinx.coroutines.flow.emptyFlow<Any>()
            else -> Unit
        }
    } as MessageDao

    private class FakeTransport : PeerTransport {
        private var listener: ((TransportEvent) -> Unit)? = null
        val calls = mutableListOf<String>()
        var starts = 0

        fun emit(event: TransportEvent) = requireNotNull(listener)(event)
        override fun start(username: String, onEvent: (TransportEvent) -> Unit) {
            starts++
            listener = onEvent
        }
        override fun stop() = Unit
        override fun pauseDiscovery() {
            calls += "pause"
        }
        override fun restartDiscovery() {
            calls += "restart"
        }
        override fun request(endpointId: String) {
            calls += "request:$endpointId"
        }
        override fun accept(endpointId: String) {
            calls += "accept:$endpointId"
        }
        override fun reject(endpointId: String) = Unit
        override fun disconnect(endpointId: String) = Unit
        override fun send(endpointId: String, bytes: ByteArray, messageId: String?) = Unit
    }
}
