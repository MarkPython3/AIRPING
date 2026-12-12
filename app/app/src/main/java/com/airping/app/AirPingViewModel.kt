
package com.airping.app

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.Uri
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airping.app.data.IdentityStore
import com.airping.app.data.MessageDatabase
import com.airping.app.data.MessageRepository
import com.airping.app.data.RoomMeshStore
import com.airping.app.diagnostics.AirLog
import com.airping.app.diagnostics.logLine
import com.airping.app.network.NearbyPermissions
import com.airping.app.network.NetworkController
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment
import com.airping.app.network.RadioStatus
import com.airping.app.protocol.MessageCodec
import com.airping.app.transport.NearbyTransport
import com.airping.app.sos.SosCategory
import com.airping.app.sos.SosGatewayApi
import com.airping.app.sos.SosService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AirPingViewModel(app: Application) : AndroidViewModel(app) {
    private val log = AirLog.debugSink(app)
    private val identities = IdentityStore(app)
    private val database = MessageDatabase.get(app)
    private val messages = MessageRepository(database.messages())
    private val foreground = MutableStateFlow(false)
    private val permissionState = MutableStateFlow<List<PermissionStatus>>(emptyList())
    private val identityError = MutableStateFlow<String?>(null)
    private val radioState = MutableStateFlow(RadioEnvironment())
    val permissions = permissionState.asStateFlow()
    val radios = radioState.asStateFlow()
    val storageError = identityError.asStateFlow()
    val identity = identities.identity.catch {
        identityError.value = "AirPing could not read the local profile."
        emit(null)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val meshStore = RoomMeshStore(database)
    private val sos = SosService(app, database, meshStore)
    private val sosErrorState = MutableStateFlow<String?>(null)
    private val backendState = MutableStateFlow("Checking backend connection")
    private val sosBusyState = MutableStateFlow(false)
    internal val sosSetup = sos.setup
    val sosIncidents = sos.recent.catch {
        sosErrorState.value = "AirPing could not read the local SOS history."
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sosError = sosErrorState.asStateFlow()
    val sosBusy = sosBusyState.asStateFlow()
    val gatewayBackend = backendState.asStateFlow()

    val network = NetworkController(
        NearbyTransport(app, log), messages, meshStore, viewModelScope, log, receiveSos = sos::receive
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
            if (foreground.value && (bluetoothReturned || wifiReturnedAfterFailure)) restartNearby()
        }
    }
    val conversations = messages.conversations.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    init {
        ContextCompat.registerReceiver(
            app, radioReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            },
            // Bluetooth broadcasts can originate from a privileged subsystem with a different UID.
            ContextCompat.RECEIVER_EXPORTED
        )
        viewModelScope.launch { saveProfile { identities.initialize() } }
        viewModelScope.launch {
            combine(identity, foreground, permissionState) { me, visible, grants ->
                me to (visible && grants.isNotEmpty() && grants.all { it.granted })
            }.collect { (me, enabled) -> network.configure(me, enabled) }
        }
        viewModelScope.launch {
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
        viewModelScope.launch {
            combine(sos.setup, foreground, identity) { setup, visible, me ->
                setup?.takeIf { visible && it.isGateway && it.gatewayId == me?.deviceId?.toString() }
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

    fun activateSos(category: SosCategory) = sosOperation("AirPing could not save the SOS. Try again.") {
        val me = checkNotNull(identity.value)
        val battery = getApplication<Application>().getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        sos.activate(me, category, battery)
    }

    fun cancelSos(id: String) = sosOperation("AirPing could not save the cancellation. Try again.") {
        sos.cancel(id)
    }

    fun importSos(uri: Uri) = sosOperation("The SOS setup file is invalid or belongs to another device.") {
        val me = checkNotNull(identity.value)
        val json = withContext(Dispatchers.IO) {
            checkNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).buffered().use { input ->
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
        viewModelScope.launch {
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

    fun setForeground(visible: Boolean) {
        if (foreground.value != visible) log?.invoke(logLine("app_foreground", "visible" to visible))
        foreground.value = visible
    }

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
        val now = NearbyPermissions.environment(getApplication())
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
        val grants = NearbyPermissions.status(getApplication())
        updatePermissions(grants)
        viewModelScope.launch {
            network.configure(identity.value, foreground.value && grants.all { it.granted }, restart = true)
        }
    }

    fun setName(name: String) {
        if (!MessageCodec.validName(name.trim())) return
        viewModelScope.launch { saveProfile { identities.setUsername(name) } }
    }

    fun history(peerId: String, limit: Int) = messages.messages(peerId, limit)
    fun peer(peerId: String) = messages.peer(peerId)

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(radioReceiver)
        network.close()
        super.onCleared()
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
}
