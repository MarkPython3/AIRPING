
package com.airping.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.airping.app.network.NearbyPermissions
import com.airping.app.ui.AirPingApp
import com.airping.app.ui.theme.AirPingTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[AirPingViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.sosSetup.collect { setup ->
                    if (setup?.isGateway == true) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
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
    }

    override fun onStop() {
        // A rotation recreates the activity straight away. Ending the Nearby session here would
        // drop every verified link and force both people to pair again.
        if (!isChangingConfigurations) model.setForeground(false)
        super.onStop()
    }

    private fun refreshPermissions() {
        model.updatePermissions(NearbyPermissions.status(this))
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
