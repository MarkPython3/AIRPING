package com.airping.app.network

import android.Manifest
import android.content.Context
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionStatus(val permission: String, val label: String, val granted: Boolean)

object NearbyPermissions {
    internal fun runtimeRequirements(sdk: Int): List<Pair<String, String>> = buildList {
        if (sdk <= 32) {
            add(Manifest.permission.ACCESS_COARSE_LOCATION to "Approximate location")
            if (sdk >= 29) {
                add(Manifest.permission.ACCESS_FINE_LOCATION to "Precise location")
            }
        }
        if (sdk >= 31) {
            add(Manifest.permission.BLUETOOTH_SCAN to "Bluetooth scan")
            add(Manifest.permission.BLUETOOTH_CONNECT to "Bluetooth connect")
            add(Manifest.permission.BLUETOOTH_ADVERTISE to "Bluetooth advertise")
        }
        if (sdk >= 33) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES to "Nearby Wi-Fi")
        }
        if (sdk >= 37) {
            add(Manifest.permission.ACCESS_LOCAL_NETWORK to "Local network")
        }
    }

    fun status(context: Context): List<PermissionStatus> =
        runtimeRequirements(Build.VERSION.SDK_INT).map { (permission, label) ->
            PermissionStatus(
                permission, label, ContextCompat.checkSelfPermission(context, permission) ==
                    PackageManager.PERMISSION_GRANTED
            )
        }

    /** Reads radio switches only. It never reads a position, scan result or network name. */
    fun environment(context: Context): RadioEnvironment {
        fun <T> read(block: () -> T?): T? = try {
            block()
        } catch (_: RuntimeException) {
            null
        }
        val resolver = context.contentResolver
        return RadioEnvironment(
            bluetoothOn = read {
                context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled
            },
            wifiOn = read {
                context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled
            },
            airplaneMode = read {
                Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, -1).takeIf { it >= 0 }
                    ?.let { it != 0 }
            },
            locationOn = read {
                val manager = context.getSystemService(LocationManager::class.java)
                if (Build.VERSION.SDK_INT >= 28) manager?.isLocationEnabled
                else manager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true ||
                    manager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
            },
            // Android 12L and older tie Bluetooth and Wi-Fi scans to the Location switch.
            locationNeeded = Build.VERSION.SDK_INT <= 32
        )
    }

    fun requestList(status: List<PermissionStatus>): Array<String> {
        val missing = status.filterNot { it.granted }.map { it.permission }.toMutableSet()
        if (Manifest.permission.ACCESS_FINE_LOCATION in missing) {
            missing += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        return missing.toTypedArray()
    }
}
