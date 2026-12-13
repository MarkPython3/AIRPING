package com.airping.app.relay

import com.airping.app.data.MessageDao
import com.airping.app.data.MessageRepository
import com.airping.app.data.UserIdentity
import com.airping.app.mesh.SimulatedStore
import com.airping.app.network.NetworkController
import com.airping.app.network.PermissionStatus
import com.airping.app.transport.PeerTransport
import com.airping.app.transport.TransportEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.UUID

/**
 * The runtime's wiring, end to end on the JVM: RelayGate -> meshSwitch -> NetworkController.
 * Handing the mesh from the screen to the relay service (and back) must never restart the
 * Nearby session, because a restart drops every verified link.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayHandoffTest {
    private val me = UserIdentity(UUID.fromString("00776655-4433-2211-8899-aabbccddeeff"), "Ana")
    private val granted = listOf(PermissionStatus("scan", "Bluetooth scan", true))

    @Test
    fun screenToServiceAndBackKeepsOneSession() = runTest {
        val transport = CountingTransport()
        val controller = NetworkController(
            transport, MessageRepository(fakeDao()), SimulatedStore(), backgroundScope,
            monotonicTime = { testScheduler.currentTime }
        )
        val gate = RelayGate()
        val identity = MutableStateFlow<UserIdentity?>(me)
        val grants = MutableStateFlow<List<PermissionStatus>>(emptyList())
        backgroundScope.launch {
            meshSwitch(identity, gate, grants).collect { (who, enabled) -> controller.configure(who, enabled) }
        }
        runCurrent()
        assertEquals(0, transport.starts)

        gate.setVisible(true)
        grants.value = granted
        runCurrent()
        assertEquals(1, transport.starts)

        gate.serviceStarted()       // the relay service comes up while AirPing is open
        gate.setVisible(false)      // screen off / home / task swiped away
        runCurrent()
        gate.setVisible(true)       // back again
        gate.setVisible(false)
        runCurrent()
        assertEquals(1, transport.starts)
        assertEquals(0, transport.stops)

        gate.stopByUser()           // Stop on the notification, with AirPing off screen
        runCurrent()
        assertEquals(1, transport.stops)

        gate.setVisible(true)       // opening AirPing brings the mesh back
        runCurrent()
        assertEquals(2, transport.starts)
        controller.close()
    }

    @Test
    fun withoutTheServiceTheMeshStopsWithTheScreenAsBefore() = runTest {
        val transport = CountingTransport()
        val controller = NetworkController(
            transport, MessageRepository(fakeDao()), SimulatedStore(), backgroundScope,
            monotonicTime = { testScheduler.currentTime }
        )
        val gate = RelayGate()
        backgroundScope.launch {
            meshSwitch(MutableStateFlow(me), gate, MutableStateFlow(granted))
                .collect { (who, enabled) -> controller.configure(who, enabled) }
        }
        gate.setVisible(true)
        runCurrent()
        gate.serviceFailed()
        gate.setVisible(false)
        runCurrent()
        assertEquals(1, transport.starts)
        assertEquals(1, transport.stops)
        controller.close()
    }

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

    private class CountingTransport : PeerTransport {
        var starts = 0
        var stops = 0
        override fun start(username: String, onEvent: (TransportEvent) -> Unit) {
            starts++
        }
        override fun stop() {
            stops++
        }
        override fun pauseDiscovery() = Unit
        override fun restartDiscovery() = Unit
        override fun request(endpointId: String) = Unit
        override fun accept(endpointId: String) = Unit
        override fun reject(endpointId: String) = Unit
        override fun disconnect(endpointId: String) = Unit
        override fun send(endpointId: String, bytes: ByteArray, messageId: String?) = Unit
    }
}
