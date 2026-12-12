package com.airping.app.sos

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airping.app.data.MessageDatabase
import com.airping.app.data.RoomMeshStore
import com.airping.app.data.UserIdentity
import com.airping.app.mesh.MeshRouter
import com.airping.app.mesh.ReceiveResult
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SosRoomTest {
    @Test
    fun queuedAlertSurvivesProcessRestartAndGatewaySendsAReceiptBeforeBackend() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val participantEnv = isolatedPreferences(app, "participant")
        val gatewayEnv = isolatedPreferences(app, "gateway")
        val senderId = UUID.randomUUID()
        val gatewayId = UUID.randomUUID()
        val stamp = System.currentTimeMillis()
        var clock = stamp
        var tick = 0L
        val generator = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }
        val encryption = generator.generateKeyPair()
        val signing = generator.generateKeyPair()
        val authority = generator.generateKeyPair()
        val encoding = Base64.getUrlEncoder().withoutPadding()
        val participantConfig = SosProvisioning(
            gatewayId.toString(), encoding.encodeToString(encryption.public.encoded),
            encoding.encodeToString(signing.public.encoded), encoding.encodeToString(authority.public.encoded)
        )
        val gatewayConfig = participantConfig.copy(
            encryptionPrivate = encoding.encodeToString(encryption.private.encoded),
            signingPrivate = encoding.encodeToString(signing.private.encoded),
            backendUrl = "https://127.0.0.1:3443",
            backendToken = SosCrypto.secret()
        )
        val filename = "sos-test-" + UUID.randomUUID()
        val gatewayFile = filename + "-gateway"
        fun storedDb(name: String) = Room.databaseBuilder(app, MessageDatabase::class.java, name).build()
        var senderDb = storedDb(filename)
        var gatewayDb = storedDb(gatewayFile)
        try {
            var service = SosService(participantEnv, senderDb, RoomMeshStore(senderDb)) { clock }
            val me = UserIdentity(senderId, "Synthetic participant")
            assertTrue(service.activate(me, SosCategory.UNSPECIFIED, null))
            assertFalse(service.activate(me, SosCategory.MEDICAL, null))
            val saved = requireNotNull(senderDb.sos().latest())
            assertEquals(SosState.QUEUED, saved.state)
            assertNull(saved.requestKey)
            senderDb.close()

            senderDb = storedDb(filename)
            service = SosService(participantEnv, senderDb, RoomMeshStore(senderDb)) { clock }
            assertEquals(saved, senderDb.sos().latest())
            clock += 121_000
            service.maintain(senderId)
            assertEquals(SosState.DELIVERY_UNCONFIRMED, senderDb.sos().latest()?.state)
            service.provision(SosCrypto.json(participantConfig), senderId)
            var gateway = SosService(gatewayEnv, gatewayDb, RoomMeshStore(gatewayDb)) { clock }
            gateway.provision(SosCrypto.json(gatewayConfig), gatewayId)
            service.maintain(senderId)
            val source = MeshRouter(senderId, RoomMeshStore(senderDb), { clock }, { tick },
                receiveSos = service::receive)
            var sink = MeshRouter(gatewayId, RoomMeshStore(gatewayDb), { clock }, { tick },
                receiveSos = gateway::receive)
            source.connect(gatewayId)
            sink.connect(senderId)
            val outbound = source.pulse().single()
            assertEquals(ReceiveResult.RECEIVED, sink.receive(senderId, outbound.bytes))
            assertEquals(ReceiveResult.DUPLICATE, sink.receive(senderId, outbound.bytes))
            assertNull(gatewayDb.sos().latest())
            assertEquals(1, gatewayDb.sos().gatewayTotal())
            assertEquals(-1, gatewayDb.sos().gateway(saved.id)?.uploadedRevision)
            gatewayDb.close()
            gatewayDb = storedDb(gatewayFile)
            gateway = SosService(gatewayEnv, gatewayDb, RoomMeshStore(gatewayDb)) { clock }
            sink = MeshRouter(gatewayId, RoomMeshStore(gatewayDb), { clock }, { tick },
                receiveSos = gateway::receive)
            sink.connect(senderId)
            assertEquals(1, gatewayDb.sos().pendingUploads(clock).size)
            gateway.maintain(gatewayId)
            val returned = sink.pulse().single()
            assertEquals(ReceiveResult.DELIVERED, source.receive(gatewayId, returned.bytes))
            assertEquals(SosState.GATEWAY_RECEIVED, senderDb.sos().latest()?.state)

            val alert = SosCrypto.parse(saved.alert, SosAlert::class.java)
            val latest = SosSnapshot(saved.id, alert.participantId, SosState.IN_PROGRESS, 3,
                clock, false, 0)
            fun signed(snapshot: SosSnapshot, backendSigned: Boolean = true): MeshPacket {
                val signature = Signature.getInstance("SHA256withRSA").run {
                    initSign(if (backendSigned) authority.private else signing.private)
                    update(snapshot.signedBytes())
                    encoding.encodeToString(sign())
                }
                return SosCrypto.sealReply(
                    SosCrypto.packet(snapshot.type, saved.id, gatewayId.toString(), senderId.toString(),
                        clock, clock + 1_000), snapshot.copy(backendSignature = signature), alert.secret, signing.private
                ).copy(hopCount = 1)
            }
            assertEquals(ReceiveResult.INVALID, source.receive(gatewayId, MeshCodec.encode(signed(latest, false))))
            assertEquals(SosState.GATEWAY_RECEIVED, senderDb.sos().latest()?.state)
            assertEquals(ReceiveResult.DELIVERED, source.receive(gatewayId, MeshCodec.encode(signed(latest))))
            val old = latest.copy(status = SosState.BACKEND_RECEIVED, revision = 1, acknowledgedAt = null)
            assertEquals(ReceiveResult.DUPLICATE, source.receive(gatewayId, MeshCodec.encode(signed(old))))
            assertEquals(SosState.IN_PROGRESS, senderDb.sos().latest()?.state)
            assertEquals(3, senderDb.sos().latest()?.backendRevision)

            assertTrue(service.cancel(saved.id))
            assertFalse(service.cancel(saved.id))
            service.maintain(senderId)
            tick += 1_000
            for (frame in source.pulse()) sink.receive(senderId, frame.bytes)
            assertEquals(1, gatewayDb.sos().gateway(saved.id)?.requestRevision)
        } finally {
            senderDb.close()
            app.deleteDatabase(filename)
            gatewayDb.close()
            app.deleteDatabase(gatewayFile)
            participantEnv.getSharedPreferences("airping_sos", Context.MODE_PRIVATE).edit().clear().commit()
            gatewayEnv.getSharedPreferences("airping_sos", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun isolatedPreferences(app: Context, role: String): Context =
        object : android.content.ContextWrapper(app) {
            private val suffix = "-sos-test-$role-" + UUID.randomUUID()
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences(name + suffix, mode)
        }
}
