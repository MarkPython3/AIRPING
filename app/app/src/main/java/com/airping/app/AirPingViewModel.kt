
package com.airping.app

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airping.app.data.IdentityStore
import com.airping.app.data.MessageDatabase
import com.airping.app.data.MessageRepository
import com.airping.app.data.RoomMeshStore
import com.airping.app.diagnostics.AirLog
import com.airping.app.diagnostics.logLine
import com.airping.app.location.DeviceLocationSource
import com.airping.app.network.NearbyPermissions
import com.airping.app.network.NetworkController
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment
import com.airping.app.network.RadioStatus
import com.airping.app.protocol.MessageCodec
import com.airping.app.transport.NearbyTransport
import kotlinx.coroutines.CancellationException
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

    private val deviceLocation = DeviceLocationSource(app)

    val network = NetworkController(
        NearbyTransport(app, log), messages, RoomMeshStore(database), viewModelScope, log,
        locationProvider = deviceLocation::current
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
        deviceLocation.stop()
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
