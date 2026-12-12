package com.airping.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.airping.app.protocol.LocationFix

/**
 * Reads this phone's own GPS position so the mesh can answer coordinate requests.
 *
 * It is separate from the Nearby permissions: the mesh works without it. Until the user grants a
 * location permission, [current] returns null and requesters see "unavailable".
 */
class DeviceLocationSource(
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var listener: LocationListener? = null
    private var latest: Location? = null

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val permitted: Boolean
        get() = granted(Manifest.permission.ACCESS_FINE_LOCATION) ||
            granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    /** Starts keeping a recent fix. Safe to call repeatedly, and again after a permission is granted. */
    @SuppressLint("MissingPermission")
    fun start() {
        if (listener != null || !permitted) return
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        val updates = LocationListener { latest = it }
        try {
            val providers = manager.getProviders(true)
                .filter { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER }
            if (providers.isEmpty()) return
            providers.forEach { manager.requestLocationUpdates(it, UPDATE_MS, 0f, updates, Looper.getMainLooper()) }
            listener = updates
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the request.
        } catch (_: RuntimeException) {
            // The provider disappeared. The next call retries.
        }
    }

    fun stop() {
        val updates = listener ?: return
        listener = null
        try {
            context.getSystemService(LocationManager::class.java)?.removeUpdates(updates)
        } catch (_: RuntimeException) {
        }
    }

    /** The fix text for a LOCATION_UPDATE payload, or null when there is no recent usable position. */
    @SuppressLint("MissingPermission")
    fun current(): String? {
        if (!permitted) return null
        start()
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val known = try {
            manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
        } catch (_: RuntimeException) {
            emptyList()
        }
        val best = (known + listOfNotNull(latest))
            .filter { clock() - it.time in 0..MAX_AGE_MS }
            .minByOrNull { it.accuracy } ?: return null
        return LocationFix(best.latitude, best.longitude, best.accuracy, best.time).encode()
    }

    private companion object {
        const val UPDATE_MS = 5_000L
        const val MAX_AGE_MS = 2 * 60_000L
    }
}
