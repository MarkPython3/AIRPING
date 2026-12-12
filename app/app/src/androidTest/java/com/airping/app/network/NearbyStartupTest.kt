package com.airping.app.network

import android.Manifest.permission
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airping.app.data.MessageDatabase
import com.airping.app.data.MessageRepository
import com.airping.app.data.RoomMeshStore
import com.airping.app.data.UserIdentity
import com.airping.app.transport.Operation
import com.airping.app.transport.PeerTransport
import com.airping.app.transport.TransportEvent
import com.airping.app.transport.nearbyStatusMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NearbyStartupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    @Suppress("DEPRECATION")
    fun installedManifestGrantsNormalWifiPermissionsAndDeclaresRuntimeRequirements() {
        val declared = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        for (normal in listOf(permission.ACCESS_WIFI_STATE, permission.CHANGE_WIFI_STATE)) {
            assertTrue("$normal is missing on API ${Build.VERSION.SDK_INT}", normal in declared)
            assertEquals(normal, PackageManager.PERMISSION_GRANTED, ContextCompat.checkSelfPermission(context, normal))
        }
        val runtime = NearbyPermissions.runtimeRequirements(Build.VERSION.SDK_INT).map { it.first }
        assertTrue("Missing runtime declarations: ${runtime - declared}", declared.containsAll(runtime))
    }

    @Test
    fun reportedWifiSwitchMatchesThePlatformWifiManager() {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        assertEquals(wifi?.isWifiEnabled, NearbyPermissions.environment(context).wifiOn)
    }

    @Test
    fun grantThenRestartRecoversFromNearbyStartupFailure() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, MessageDatabase::class.java).build()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val transport = FailingStartupTransport()
        val controller = NetworkController(
            transport, MessageRepository(database.messages()), RoomMeshStore(database), scope
        )
        val identity = UserIdentity(UUID(1, 2), "Test phone")
        try {
            controller.configure(identity, enabled = false, restart = true)
            controller.configure(identity, enabled = true)
            val failed = withTimeout(5_000) {
                controller.state.first { it.discovery == RadioStatus.ERROR && it.advertising == RadioStatus.ERROR }
            }
            assertEquals(1, transport.starts)
            assertTrue(failed.lastError.orEmpty().contains("8032 (MISSING_PERMISSION_ACCESS_WIFI_STATE)"))

            controller.configure(identity, enabled = true, restart = true)
            val restarted = withTimeout(5_000) {
                controller.state.first { it.discovery == RadioStatus.ACTIVE && it.advertising == RadioStatus.ACTIVE }
            }
            assertEquals(2, transport.starts)
            assertEquals(1, transport.stops)
            assertNull(restarted.lastError)
        } finally {
            scope.cancel()
            controller.close()
            database.close()
        }
    }

    private class FailingStartupTransport : PeerTransport {
        var starts = 0
            private set
        var stops = 0
            private set

        override fun start(username: String, onEvent: (TransportEvent) -> Unit) {
            starts++
            for (operation in listOf(Operation.ADVERTISE, Operation.DISCOVER)) {
                if (starts == 1) onEvent(TransportEvent.Failure(operation, nearbyStatusMessage(8032)))
                else onEvent(TransportEvent.Started(operation))
            }
        }

        override fun stop() { stops++ }
        override fun request(endpointId: String) = Unit
        override fun accept(endpointId: String) = Unit
        override fun reject(endpointId: String) = Unit
        override fun disconnect(endpointId: String) = Unit
        override fun send(endpointId: String, bytes: ByteArray, messageId: String?) = Unit
    }
}
