package com.airping.app.protocol

import java.util.Locale

/** A GPS position as carried in a LOCATION_UPDATE payload: "lat,lon,accuracyMeters,fixTimeMillis". */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val fixTime: Long
) {
    fun encode(): String =
        String.format(Locale.ROOT, "%.6f,%.6f,%.1f,%d", latitude, longitude, accuracyMeters, fixTime)

    companion object {
        /** Sent when the device has no usable fix, so the requester can stop waiting. */
        const val UNAVAILABLE = "unavailable"

        /** Returns null for [UNAVAILABLE] or anything malformed or out of range. */
        fun parse(payload: String): LocationFix? {
            val parts = payload.split(',')
            if (parts.size != 4) return null
            val lat = parts[0].toDoubleOrNull() ?: return null
            val lon = parts[1].toDoubleOrNull() ?: return null
            val accuracy = parts[2].toFloatOrNull() ?: return null
            val time = parts[3].toLongOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0 || !(accuracy >= 0f) || time <= 0L) return null
            return LocationFix(lat, lon, accuracy, time)
        }
    }
}
