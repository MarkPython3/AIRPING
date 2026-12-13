package com.airping.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.airping.app.network.NearbyPermissions
import com.airping.app.relay.keepScreenOn
import com.airping.app.sos.SosDemo
import com.airping.app.ui.AirPingApp
import com.airping.app.ui.theme.AirPingTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[AirPingViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        holdScreenWhileNeeded()
        setContent {
            AirPingTheme {
                AirPingApp(
                    model = model,
                    shouldExplainPermission = ::shouldShowRequestPermissionRationale,
                    refreshPermissions = ::refreshPermissions,
                    openAppSettings = ::openAppSettings
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        refreshPermissions()
        model.setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        askForNotificationsOnce()
    }

    override fun onStop() {
        // A rotation recreates the activity straight away. Ending the Nearby session here would
        // drop every verified link and force both people to pair again.
        if (!isChangingConfigurations) model.setForeground(false)
        super.onStop()
    }

    /**
     * The relay service keeps the mesh alive with the screen off, so the screen no longer has to
     * stay on. Until the service runs (or if Android refused it, or the person tapped Stop) the
     * mesh lives with the screen, so keep it on exactly as before. Also during a live SOS, and on
     * Festival HQ, which sits on stage.
     */
    private fun holdScreenWhileNeeded() = lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            combine(model.relaying, model.demoSos, model.identity) { relaying, sos, me ->
                keepScreenOn(relaying, sosLive = sos != null, organizer = me?.deviceId == SosDemo.adminId)
            }.distinctUntilChanged().collect { on ->
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    /** Android 13+: ask once, and only after the Nearby dialog is done, so two dialogs never stack. */
    private fun askForNotificationsOnce() {
        if (!AirPingRuntime.RELAY_IN_BACKGROUND || Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val grants = NearbyPermissions.status(this)
        if (grants.isEmpty() || !grants.all { it.granted }) return
        val prefs = getSharedPreferences("airping_ui", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        // The answer changes nothing: without notifications the mesh and SOS work the same, the
        // phone just stays quiet when a reply lands with the screen off.
        runCatching { ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 33) }
    }

    private fun refreshPermissions() {
        model.updatePermissions(NearbyPermissions.status(this))
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
