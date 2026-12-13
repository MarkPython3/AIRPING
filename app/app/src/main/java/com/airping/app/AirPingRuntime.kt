package com.airping.app

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.airping.app.data.IdentityStore
import com.airping.app.data.MessageDatabase
import com.airping.app.data.MessageRepository
import com.airping.app.data.RoomMeshStore
import com.airping.app.data.UserIdentity
import com.airping.app.diagnostics.AirLog
import com.airping.app.diagnostics.logLine
import com.airping.app.network.NearbyPermissions
import com.airping.app.network.NetworkController
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment
import com.airping.app.network.RadioStatus
import com.airping.app.protocol.MessageCodec
import com.airping.app.relay.AirPingService
import com.airping.app.relay.RelayGate
import com.airping.app.relay.meshSwitch
import com.airping.app.relay.shouldStartRelay
import com.airping.app.sos.SosCategory
import com.airping.app.sos.HqStatus
import com.airping.app.sos.SosDemo
import com.airping.app.sos.SosGatewayApi
import com.airping.app.sos.SosService
import com.airping.app.transport.NearbyTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** This phone's own demo SOS, while it is on. */
data class DemoSos(val at: Long, val category: SosCategory)

/**
 * Everything that has to outlive the screen: the Nearby session, the mesh, Room, and Festival HQ's
 * bridge to the dashboard. One per process. Activities only watch it; [AirPingService] keeps the
 * process in the foreground so it keeps relaying with the screen off or the task swiped away.
 *
 * Runs on the main thread, exactly as the ViewModel did: NetworkController's queue assumes one
 * thread, so nothing here changes how the mesh behaves, only who owns it.
 */
class AirPingRuntime private constructor(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val log = AirLog.debugSink(app)
    private val identities = IdentityStore(app)
    private val database = MessageDatabase.get(app)
    val messages = MessageRepository(database.messages())
    private val meshStore = RoomMeshStore(database)
    internal val sos = SosService(app, database, meshStore)

    val relay = RelayGate()
    private val activeState = MutableStateFlow(false)
    /** Nearby should run: a screen is visible or the relay service is up. */
    val active: StateFlow<Boolean> = activeState.asStateFlow()

    private val permissionState = MutableStateFlow<List<PermissionStatus>>(emptyList())
    private val identityError = MutableStateFlow<String?>(null)
    private val radioState = MutableStateFlow(RadioEnvironment())
    val permissions = permissionState.asStateFlow()
    val radios = radioState.asStateFlow()
    val storageError = identityError.asStateFlow()
    val identity = identities.identity.catch {
        identityError.value = "AirPing could not read the local profile."
        emit(null)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val sosErrorState = MutableStateFlow<String?>(null)
    private val backendState = MutableStateFlow("Checking backend connection")
    private val sosBusyState = MutableStateFlow(false)
    val sosIncidents = sos.recent.catch {
        sosErrorState.value = "AirPing could not read the local SOS history."
        emit(emptyList())
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val sosError = sosErrorState.asStateFlow()
    val sosBusy = sosBusyState.asStateFlow()
    val gatewayBackend = backendState.asStateFlow()

    val network = NetworkController(
        NearbyTransport(app, log), messages, meshStore, scope, log, receiveSos = sos::receive
    )

    private val radioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val previous = radioState.value
            refreshRadios()
            val current = radioState.value
            val state = network.state.value
            val bluetoothReturned = intent.action == BluetoothAdapter.ACTION_STATE_CHANGED &&
                previous.bluetoothOn != true && current.bluetoothOn == true
            val wifiReturnedAfterFailure = intent.action == WifiManager.WIFI_STATE_CHANGED_ACTION &&
                previous.wifiOn == false && current.wifiOn == true && state.links.isEmpty() &&
                (state.advertising == RadioStatus.ERROR || state.discovery == RadioStatus.ERROR)
            if (active.value && (bluetoothReturned || wifiReturnedAfterFailure)) restartNearby()
        }
    }

    // ── Hackathon demo SOS: a mesh message to the organizer (Festival HQ), which posts it to the dashboard ──

    private val demoPrefs = app.getSharedPreferences("demo_sos", Application.MODE_PRIVATE)
    private val demoSosState = MutableStateFlow(
        demoPrefs.getLong("at", 0L).takeIf { it > 0 }?.let { at ->
            val category = runCatching { SosCategory.valueOf(demoPrefs.getString("category", "")!!) }
                .getOrDefault(SosCategory.values().first())
            DemoSos(at, category)
        }
    )
    /** This phone's own SOS, while it is on. */
    val demoSos = demoSosState.asStateFlow()
    private val postedState = MutableStateFlow(demoPrefs.getStringSet("posted", emptySet())!!.toSet())
    /** On the organizer: inbox keys ("peer/id") already on the dashboard. */
    val posted = postedState.asStateFlow()
    private val hqStatusState = MutableStateFlow(HqStatus.decode(demoPrefs.getStringSet("hq_status", emptySet())))
    /** On the organizer: what the dashboard did with each alert ("fromId/at" to IN_PROGRESS or RESOLVED). */
    val hqStatus = hqStatusState.asStateFlow()

    init {
        ContextCompat.registerReceiver(
            app, radioReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            },
            // Bluetooth broadcasts can originate from a privileged subsystem with a different UID.
            ContextCompat.RECEIVER_EXPORTED
        )
        scope.launch {
            saveProfile { identities.initialize() }
            // Demo: phones set up as "admin123" become "Festival HQ" (same organizer).
            val me = identities.identity.first()
            if (me != null && SosDemo.isAdmin(me.username) && me.username != SosDemo.ADMIN_NAME) {
                saveProfile { identities.setUsername(SosDemo.ADMIN_NAME) }
            }
        }
        scope.launch {
            combine(relay.visible, relay.relaying) { visible, relaying -> visible || relaying }
                .collect { activeState.value = it }
        }
        runDemoSos()
        runDemoReplies()
        scope.launch {
            meshSwitch(identity, relay, permissionState).collect { (me, enabled) -> network.configure(me, enabled) }
        }
        scope.launch {
            combine(
                relay.visible, relay.stoppedByUser, relay.failed, identity, permissionState
            ) { visible, stopped, failed, me, grants ->
                shouldStartRelay(RELAY_IN_BACKGROUND, visible, stopped, failed, me, grants)
            }.distinctUntilChanged().collect { if (it) startRelayService() }
        }
        scope.launch {
            val queueError = "AirPing could not process the local SOS queue. It will retry."
            while (isActive) {
                try {
                    identity.value?.let { sos.maintain(it.deviceId) }
                    sosErrorState.compareAndSet(queueError, null)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    sosErrorState.compareAndSet(null, queueError)
                }
                delay(1_000)
            }
        }
        scope.launch {
            combine(sos.setup, active, identity) { setup, on, me ->
                setup?.takeIf { on && it.isGateway && it.gatewayId == me?.deviceId?.toString() }
            }.collectLatest { setup ->
                backendState.value = "Checking backend connection"
                if (setup != null) {
                    var retry = 2_000L
                    var connection: SosGatewayApi? = null
                    while (isActive) {
                        try {
                            val api = connection ?: withContext(Dispatchers.IO) { SosGatewayApi(setup) }
                                .also { connection = it }
                            val healthy = sos.synchronize(setup, api)
                            backendState.value = if (healthy) "Backend reachable" else "Backend rejected an upload. Retrying."
                            retry = 2_000L
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            backendState.value = "Backend unavailable. Pending alerts are saved."
                            retry = minOf(30_000L, retry * 2)
                        }
                        delay(retry)
                    }
                }
            }
        }
    }

    // ── Background relay ──

    private fun startRelayService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, AirPingService::class.java))
            log?.invoke(logLine("relay_start_requested"))
        } catch (error: Exception) {
            // Android 12+ refuses foreground services started from the background, and some
            // OEMs refuse more. The mesh then simply runs while AirPing is on screen, as before.
            log?.invoke(logLine("relay_start_refused", "error" to error.javaClass.simpleName))
            relay.serviceFailed()
        }
    }

    /** The service calls this when no activity is around to report permissions. */
    fun refreshPermissions() = updatePermissions(NearbyPermissions.status(app))

    fun setVisible(visible: Boolean) {
        if (relay.visible.value != visible) log?.invoke(logLine("app_foreground", "visible" to visible))
        relay.setVisible(visible)
    }

    // ── Demo SOS ──

    /** Hold-to-send finished: tell the organizer over the mesh (or post directly if this is the organizer). */
    fun sendSos(category: SosCategory) {
        val me = identity.value ?: return
        if (!demoSend(me, SosDemo.alert(me.username.ifBlank { "Someone" }, category, battery()))) {
            sosErrorState.value = "AirPing is busy. Hold again in a moment."
            return
        }
        val at = System.currentTimeMillis()
        demoPrefs.edit().putLong("at", at).putString("category", category.name).apply()
        demoSosState.value = DemoSos(at, category)
        sosErrorState.value = null
    }

    fun stopSos() {
        val me = identity.value ?: return
        demoSend(me, SosDemo.stop(me.username.ifBlank { "Someone" }))
        demoPrefs.edit().remove("at").remove("category").apply()
        demoSosState.value = null
    }

    /** This phone's SOS was resolved by the organizers: clear it without sending a stop. */
    fun closeSos() {
        demoPrefs.edit().remove("at").remove("category").apply()
        demoSosState.value = null
    }

    private fun battery() = app.getSystemService(BatteryManager::class.java)
        ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

    private fun demoSend(me: UserIdentity, text: String): Boolean {
        if (me.deviceId != SosDemo.adminId) return network.send(SosDemo.ADMIN_ID, text)
        val event = SosDemo.event(text, me.deviceId.toString(), System.currentTimeMillis()) ?: return false
        scope.launch(Dispatchers.IO) { SosDemo.publish(event) }
        return true
    }

    /** On the organizer phone: forward the dashboard's "Send help" / "Resolved" to that phone. */
    private fun runDemoReplies() = scope.launch {
        identity.collectLatest { me ->
            if (me?.deviceId != SosDemo.adminId) return@collectLatest
            // First run: only updates from now on (ntfy takes a message id or a unix time).
            var last = demoPrefs.getString("lastUpdate", null) ?: (System.currentTimeMillis() / 1000).toString()
            while (isActive) {
                val updates = withContext(Dispatchers.IO) { SosDemo.updates(last) }
                for (update in updates) {
                    // "Clear" only resets this console; there is nothing to tell the phones.
                    if (update.status != SosDemo.CLEAR && update.fromId != me.deviceId.toString()) {
                        network.send(update.fromId, update.text)
                    }
                    noteDashboard(update)
                    last = update.eventId
                    demoPrefs.edit().putString("lastUpdate", last).apply()
                }
                delay(4_000)
            }
        }
    }

    /** Remember what the dashboard did, so Festival HQ's console stops counting closed alerts. */
    private suspend fun noteDashboard(update: SosDemo.Update) {
        val inbox = try {
            messages.incomingSos().first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
        val next = HqStatus.apply(hqStatusState.value, update, inbox)
        if (next == hqStatusState.value) return
        hqStatusState.value = next
        demoPrefs.edit().putStringSet("hq_status", HqStatus.encode(next)).apply()
    }

    /** On the organizer phone: put every received SOS on the dashboard, retrying until it lands. */
    private fun runDemoSos() = scope.launch {
        combine(identity, messages.incomingSos()) { me, inbox ->
            if (me?.deviceId == SosDemo.adminId) inbox else emptyList()
        }.collectLatest { inbox ->
            while (isActive) {
                // Oldest first, so an alert always reaches the dashboard before its stop.
                val pending = inbox.reversed().filter { "${it.peerId}/${it.id}" !in postedState.value }
                if (pending.isEmpty()) break
                for (message in pending) {
                    val event = SosDemo.event(message.body, message.peerId, message.timestamp)
                    if (event != null && !withContext(Dispatchers.IO) { SosDemo.publish(event) }) break
                    postedState.value = postedState.value + "${message.peerId}/${message.id}"
                    demoPrefs.edit().putStringSet("posted", postedState.value).apply()
                }
                delay(5_000)
            }
        }
    }

    // ── Signed SOS (older path, kept for the gateway setup screen) ──

    fun activateSos(category: SosCategory) = sosOperation("AirPing could not save the SOS. Try again.") {
        val me = checkNotNull(identity.value)
        val battery = app.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        sos.activate(me, category, battery)
    }

    fun cancelSos(id: String) = sosOperation("AirPing could not save the cancellation. Try again.") {
        sos.cancel(id)
    }

    fun importSos(uri: Uri) = sosOperation("The SOS setup file is invalid or belongs to another device.") {
        val me = checkNotNull(identity.value)
        val json = withContext(Dispatchers.IO) {
            checkNotNull(app.contentResolver.openInputStream(uri)).buffered().use { input ->
                val bytes = ByteArray(24_577)
                var end = 0
                while (end < bytes.size) {
                    val count = input.read(bytes, end, bytes.size - end)
                    if (count < 0) break
                    end += count
                }
                require(end < bytes.size)
                bytes.decodeToString(0, end, throwOnInvalidSequence = true)
            }
        }
        sos.provision(json, me.deviceId)
    }

    private fun sosOperation(message: String, action: suspend () -> Unit) {
        if (sosBusyState.value) return
        sosBusyState.value = true
        scope.launch {
            try {
                sosErrorState.value = null
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                sosErrorState.value = message
            } finally {
                sosBusyState.value = false
            }
        }
    }

    // ── Settings ──

    fun updatePermissions(status: List<PermissionStatus>) {
        if (permissionState.value != status) {
            log?.invoke(logLine(
                "permissions", "sdk" to android.os.Build.VERSION.SDK_INT,
                "allGranted" to (status.isNotEmpty() && status.all { it.granted }),
                *status.map { it.permission.substringAfterLast('.') to it.granted }.toTypedArray()
            ))
        }
        permissionState.value = status
        refreshRadios()
    }

    fun refreshRadios() {
        val now = NearbyPermissions.environment(app)
        if (radioState.value != now) {
            log?.invoke(logLine(
                "radio_settings", "bluetooth" to now.bluetoothOn, "wifi" to now.wifiOn,
                "airplane" to now.airplaneMode, "location" to now.locationOn,
                "locationNeeded" to now.locationNeeded
            ))
        }
        radioState.value = now
    }

    fun restartNearby() {
        val grants = NearbyPermissions.status(app)
        updatePermissions(grants)
        scope.launch {
            network.configure(identity.value, active.value && grants.all { it.granted }, restart = true)
        }
    }

    fun setName(name: String) {
        if (!MessageCodec.validName(name.trim())) return
        scope.launch { saveProfile { identities.setUsername(name) } }
    }

    private suspend fun saveProfile(action: suspend () -> Unit) {
        try {
            action()
            identityError.value = null
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            identityError.value = "AirPing could not save the local profile."
        }
    }

    companion object {
        /**
         * Kill switch. false = the tested foreground-only demo: no service, no notifications,
         * and the screen stays on while AirPing is open.
         */
        const val RELAY_IN_BACKGROUND = true

        @Volatile private var instance: AirPingRuntime? = null

        fun get(context: Context): AirPingRuntime = instance ?: synchronized(this) {
            instance ?: AirPingRuntime(context.applicationContext as Application).also { instance = it }
        }
    }
}
