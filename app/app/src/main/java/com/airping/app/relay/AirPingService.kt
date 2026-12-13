package com.airping.app.relay

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.airping.app.AirPingRuntime
import com.airping.app.diagnostics.logLine
import com.airping.app.network.LinkPhase
import com.airping.app.sos.SosDemo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps [AirPingRuntime] relaying while AirPing is off screen: a connectedDevice foreground
 * service with a quiet ongoing notification and a partial wake lock.
 *
 * It owns nothing about the mesh. It only keeps the process in the foreground, flips
 * [RelayGate.relaying], and posts notifications. If Android refuses the foreground service it
 * stops itself and AirPing falls back to relaying while on screen. It never crashes the demo.
 */
class AirPingService : Service() {
    private lateinit var rt: AirPingRuntime
    private var jobs: List<Job> = emptyList()
    private var foreground = false
    private var wake: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        rt = AirPingRuntime.get(this)
        AirPingNotifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            rt.log?.invoke(logLine("relay_stopped_by_user"))
            // If a start was still pending, Android expects startForeground before the stop.
            if (!foreground) enterForeground()
            rt.relay.stopByUser()
            shutDown()
            return START_NOT_STICKY
        }
        // First, always: Android allows only a few seconds between startForegroundService and this.
        if (!enterForeground()) {
            rt.relay.serviceFailed()
            shutDown()
            return START_NOT_STICKY
        }
        // A sticky restart after the process was killed has no activity to report permissions.
        rt.refreshPermissions()
        rt.relay.serviceStarted()
        rt.log?.invoke(logLine("relay_on", "restart" to (intent == null)))
        if (jobs.isEmpty()) {
            jobs = listOf(AirPingNotifications.watchStatus(this, rt), holdWakeLock()) +
                AirPingNotifications.watchIncoming(this, rt)
        }
        return START_STICKY
    }

    /** Returns false if Android refused. Tries the narrowest type next before giving up. */
    private fun enterForeground(): Boolean {
        val state = rt.network.state.value
        val notification = AirPingNotifications.status(
            this, state.links.count { it.phase == LinkPhase.CONNECTED },
            rt.identity.value?.deviceId == SosDemo.adminId
        )
        val types = if (Build.VERSION.SDK_INT < 29) listOf(0) else buildList {
            val device = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            if (Build.VERSION.SDK_INT <= 32 && hasLocationGrant()) {
                // Android 10–12L tie Bluetooth scans to location. Never on 33+, where
                // the location permissions are capped by maxSdkVersion and this would throw.
                add(device or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            }
            add(device)
        }
        for (type in types) {
            try {
                start(notification, type)
                foreground = true
                return true
            } catch (error: Exception) {
                // ForegroundServiceStartNotAllowedException (12+), SecurityException (14+ prerequisites),
                // or an OEM's own refusal.
                rt.log?.invoke(logLine("relay_foreground_refused", "type" to type, "error" to error.javaClass.simpleName))
            }
        }
        return false
    }

    private fun start(notification: Notification, type: Int) {
        // Platform call: core-ktx 1.10's ServiceCompat cannot pass a type. Always pass an
        // explicit type on 29+, never the two-argument overload.
        if (Build.VERSION.SDK_INT >= 29) startForeground(AirPingNotifications.STATUS_ID, notification, type)
        else startForeground(AirPingNotifications.STATUS_ID, notification)
    }

    private fun hasLocationGrant() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    /**
     * With the screen off the CPU sleeps, and the mesh's timers (relay pulse, auto-dial, Festival
     * HQ's dashboard polling) sleep with it. Hold a partial wake lock while relaying, renewed with
     * a timeout so it can never outlive the service by more than a few minutes.
     */
    private fun holdWakeLock(): Job = rt.scope.launch {
        val lock = runCatching {
            getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AirPing:relay")
                ?.apply { setReferenceCounted(false) }
        }.getOrNull() ?: return@launch
        wake = lock
        while (isActive) {
            runCatching { lock.acquire(WAKE_TIMEOUT_MS) }
            delay(WAKE_RENEW_MS)
        }
    }

    private fun shutDown() {
        // Watchers first: a late status update must not re-post the ongoing line after removal.
        release()
        if (foreground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foreground = false
        }
        AirPingNotifications.cancelStatus(this)
        stopSelf()
    }

    private fun release() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        wake?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        wake = null
    }

    override fun onDestroy() {
        release()
        AirPingNotifications.cancelStatus(this)
        rt.relay.serviceStopped()
        rt.log?.invoke(logLine("relay_off"))
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.airping.app.relay.STOP"
        private const val WAKE_TIMEOUT_MS = 30 * 60_000L
        private const val WAKE_RENEW_MS = 25 * 60_000L
    }
}
