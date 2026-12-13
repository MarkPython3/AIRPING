package com.airping.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airping.app.network.PermissionStatus
import com.airping.app.sos.SosCategory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/**
 * What the screens see. The mesh, Room, the demo SOS loops and Festival HQ's dashboard bridge
 * live in [AirPingRuntime] so they keep running when this ViewModel is gone.
 *
 * Deliberately no onCleared: closing the shared NetworkController here would kill the
 * background relay for good after the first swipe or back press.
 */
class AirPingViewModel(app: Application) : AndroidViewModel(app) {
    private val rt = AirPingRuntime.get(app)

    val network = rt.network
    val identity = rt.identity
    val permissions = rt.permissions
    val radios = rt.radios
    val storageError = rt.storageError

    internal val sosSetup = rt.sos.setup
    val sosIncidents = rt.sosIncidents
    val sosError = rt.sosError
    val sosBusy = rt.sosBusy
    val gatewayBackend = rt.gatewayBackend

    /** This phone's own SOS, while it is on. */
    val demoSos = rt.demoSos
    /** On the organizer: inbox keys ("peer/id") already on the dashboard. */
    val posted = rt.posted
    /** On the organizer: alerts the dashboard answered ("fromId/at" to IN_PROGRESS or RESOLVED). */
    val hqStatus = rt.hqStatus
    /** The background relay service is running: the mesh keeps going with the screen off. */
    val relaying = rt.relay.relaying

    val conversations = rt.messages.conversations.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    /** On the organizer: received SOS messages, newest first. */
    val organizerInbox = rt.messages.incomingSos().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun sendSos(category: SosCategory) = rt.sendSos(category)
    fun stopSos() = rt.stopSos()
    fun closeSos() = rt.closeSos()

    fun activateSos(category: SosCategory) = rt.activateSos(category)
    fun cancelSos(id: String) = rt.cancelSos(id)
    fun importSos(uri: Uri) = rt.importSos(uri)

    fun setForeground(visible: Boolean) = rt.setVisible(visible)
    fun updatePermissions(status: List<PermissionStatus>) = rt.updatePermissions(status)
    fun refreshRadios() = rt.refreshRadios()
    fun restartNearby() = rt.restartNearby()
    fun setName(name: String) = rt.setName(name)

    fun history(peerId: String, limit: Int) = rt.messages.messages(peerId, limit)
    fun peer(peerId: String) = rt.messages.peer(peerId)
}
