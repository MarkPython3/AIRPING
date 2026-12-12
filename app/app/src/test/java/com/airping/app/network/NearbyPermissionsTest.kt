package com.airping.app.network

import android.Manifest.permission
import com.airping.app.transport.nearbyStatusMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class NearbyPermissionsTest {
    @Test
    fun runtimeRequirementsFollowPlatformBoundaries() {
        val approximate = setOf(permission.ACCESS_COARSE_LOCATION)
        val location = approximate + permission.ACCESS_FINE_LOCATION
        val bluetooth = setOf(
            permission.BLUETOOTH_SCAN, permission.BLUETOOTH_CONNECT, permission.BLUETOOTH_ADVERTISE
        )
        val nearby = bluetooth + permission.NEARBY_WIFI_DEVICES
        val cases = mapOf(
            26 to approximate,
            28 to approximate,
            29 to location,
            30 to location,
            31 to location + bluetooth,
            32 to location + bluetooth,
            33 to nearby,
            36 to nearby,
            37 to nearby + permission.ACCESS_LOCAL_NETWORK
        )

        for ((sdk, expected) in cases) {
            assertEquals("API $sdk", expected, NearbyPermissions.runtimeRequirements(sdk).map { it.first }.toSet())
        }
    }

    @Test
    fun preciseLocationRequestIncludesCoarseLocationEvenWhenAlreadyGranted() {
        val status = listOf(
            PermissionStatus(permission.ACCESS_COARSE_LOCATION, "Approximate location", true),
            PermissionStatus(permission.ACCESS_FINE_LOCATION, "Precise location", false)
        )
        assertEquals(
            setOf(permission.ACCESS_FINE_LOCATION, permission.ACCESS_COARSE_LOCATION),
            NearbyPermissions.requestList(status).toSet()
        )
        assertArrayEquals(emptyArray<String>(), NearbyPermissions.requestList(status.map { it.copy(granted = true) }))
    }

    @Test
    fun wifiAndRadioDiagnosticsIncludeCodeAndMeaning() {
        assertEquals("Nearby status 8032 (MISSING_PERMISSION_ACCESS_WIFI_STATE)", nearbyStatusMessage(8032))
        assertEquals("Nearby status 8033 (MISSING_PERMISSION_CHANGE_WIFI_STATE)", nearbyStatusMessage(8033))
        assertEquals("Nearby status 8007 (STATUS_RADIO_ERROR)", nearbyStatusMessage(8007))
    }
}
