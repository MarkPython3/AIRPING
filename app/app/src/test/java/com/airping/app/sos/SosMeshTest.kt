package com.airping.app.sos

import com.airping.app.mesh.MeshRouter
import com.airping.app.mesh.QueueKind
import com.airping.app.mesh.ReceiveResult
import com.airping.app.mesh.SimulatedNetwork
import com.airping.app.mesh.SimulatedStore
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import com.airping.app.protocol.MeshType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.UUID

class SosMeshTest {
    @Test
    fun sealedAlertAndSignedReplyTraverseDifferentThreeHopPaths() = runTest {
        val start = SimulatedNetwork.START
        val ids = List(5) { UUID(1, it.toLong() + 1) }
        val stores = List(ids.size) { SimulatedStore() }
        var clock = 0L
        val encryptionKeys = rsa.generateKeyPair()
        val signingKeys = rsa.generateKeyPair()
        val alert = SosAlert(UUID.randomUUID().toString(), ids[0].toString(), "Synthetic participant",
            SosCategory.MEDICAL, start, start + 60_000, null, SosCrypto.secret())
        val received = mutableListOf<SosAlert>()
        val confirmed = mutableListOf<SosSnapshot>()
        val routers = ids.mapIndexed { index, id ->
            MeshRouter(id, stores[index], { start + clock }, { clock }, receiveSos = { packet ->
                when (index) {
                    0 -> confirmed += SosCrypto.openReply(packet, alert.secret, signingKeys.public)
                    4 -> {
                        val decoded = SosCrypto.parse(SosCrypto.openAtGateway(packet, encryptionKeys.private),
                            SosSubmission::class.java)
                        if (received.contains(decoded.alert)) return@MeshRouter ReceiveResult.DUPLICATE
                        received += decoded.alert
                    }
                    else -> error("An intermediate node consumed an addressed SOS")
                }
                ReceiveResult.RECEIVED
            })
        }.toMutableList()

        fun link(a: Int, b: Int) {
            routers[a].connect(ids[b])
            routers[b].connect(ids[a])
        }

        suspend fun transfer(from: Int, to: Int): MeshPacket {
            clock += MeshRouter.PULSE_INTERVAL_MS
            val frames = routers[from].pulse()
            val frame = frames.first { it.peer == ids[to] }
            routers[to].receive(ids[from], frame.bytes)
            return checkNotNull(MeshCodec.decode(frame.bytes))
        }

        val envelope = SosCrypto.packet(MeshType.SOS_ALERT, alert.id, ids[0].toString(), ids[4].toString(),
            alert.createdAt, alert.expiresAt)
        val packet = SosCrypto.sealToGateway(envelope, SosSubmission(alert, 0), encryptionKeys.public)
        assertFalse(packet.payload.contains(alert.displayName))
        stores[0].put(packet, QueueKind.SOS_LOCAL)

        link(0, 1)
        assertEquals(1, transfer(0, 1).hopCount)
        assertEquals(1, stores[1].count(QueueKind.SOS_RELAY))
        assertTrue(stores[1].chat.isEmpty())
        assertTrue(received.isEmpty())

        routers[0].disconnect(ids[1])
        routers[1] = MeshRouter(ids[1], stores[1], { start + clock }, { clock })
        clock += 5000
        assertTrue(routers[1].pulse().isEmpty())
        link(1, 2)
        assertEquals(2, transfer(1, 2).hopCount)
        link(2, 4)
        val thirdHop = transfer(2, 4)
        assertEquals(3, thirdHop.hopCount)
        assertEquals(listOf(alert), received)
        assertEquals(ReceiveResult.DUPLICATE, routers[4].receive(ids[2], MeshCodec.encode(thirdHop)))
        assertTrue(stores[2].chat.isEmpty())

        // The reply follows a separate route and is opaque to each forwarding router.
        link(4, 3)
        link(3, 1)
        link(1, 0)
        val status = SosSnapshot(alert.id, alert.participantId, SosState.OPERATOR_ACKNOWLEDGED, 2,
            start + clock, false, 0)
        val replyEnvelope = SosCrypto.packet(status.type, alert.id, ids[4].toString(), ids[0].toString(),
            start + clock, start + clock + 60_000)
        val reply = SosCrypto.sealReply(replyEnvelope, status, alert.secret, signingKeys.private)
        stores[4].put(reply, QueueKind.SOS_LOCAL)
        transfer(4, 3)
        transfer(3, 1)
        val returned = transfer(1, 0)
        assertEquals(3, returned.hopCount)
        assertEquals(listOf(status), confirmed)
        assertTrue(runCatching {
            SosCrypto.openReply(returned.copy(expiresAt = returned.expiresAt + 1), alert.secret, signingKeys.public)
        }.isFailure)
        assertTrue(runCatching {
            SosCrypto.openReply(returned, alert.secret, encryptionKeys.public)
        }.isFailure)
    }

    @Test
    fun criticalTrafficGoesFirstWithReservedChatSlotsAndRelayIsBounded() = runTest {
        val source = UUID(1, 1)
        val neighbor = UUID(1, 2)
        val destination = UUID(1, 3)
        val start = SimulatedNetwork.START
        var clock = 0L
        val store = SimulatedStore()
        val router = MeshRouter(source, store, { start + clock }, { clock })
        router.connect(neighbor)
        repeat(14) {
            assertNotNull(router.enqueue(neighbor, "Chat $it"))
            val emergency = SosCrypto.packet(MeshType.SOS_ALERT, UUID.randomUUID().toString(), source.toString(),
                destination.toString(), start, start + 60_000).copy(payload = "A".repeat(64))
            store.put(emergency, QueueKind.SOS_LOCAL)
        }
        val offered = router.pulse().map { checkNotNull(MeshCodec.decode(it.bytes)).type }
        assertEquals(List(9) { MeshType.SOS_ALERT } + List(3) { MeshType.DIRECT_MESSAGE }, offered)
        val incoming = SosCrypto.packet(MeshType.SOS_ALERT, UUID.randomUUID().toString(), neighbor.toString(),
            destination.toString(), start, start + 1_000).copy(payload = "A".repeat(64), hopCount = 1)
        assertEquals(ReceiveResult.RELAY_QUEUED, router.receive(neighbor, MeshCodec.encode(incoming)))
        assertEquals(ReceiveResult.DUPLICATE, router.receive(neighbor, MeshCodec.encode(incoming)))
        repeat(23) {
            assertEquals(ReceiveResult.RELAY_QUEUED,
                router.receive(neighbor, MeshCodec.encode(incoming.copy(id = UUID.randomUUID()))))
        }
        assertEquals(ReceiveResult.QUEUE_FULL,
            router.receive(neighbor, MeshCodec.encode(incoming.copy(id = UUID.randomUUID()))))
        clock += 1_000
        assertEquals(ReceiveResult.EXPIRED, router.receive(neighbor, MeshCodec.encode(incoming)))
        router.pulse()
        assertEquals(0, store.count(QueueKind.SOS_RELAY))
    }

    private companion object {
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }
    }
}
