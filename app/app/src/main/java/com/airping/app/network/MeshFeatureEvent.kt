package com.airping.app.network

import com.airping.app.protocol.LocationFix
import java.util.UUID

/** Things the mesh delivers to the app besides chat text. Collect from NetworkController.featureEvents. */
sealed interface MeshFeatureEvent {
    /** A flooded message from [from]. [hops] is how many links it crossed to reach this device. */
    data class Broadcast(
        val from: UUID, val id: UUID, val text: String, val sentAt: Long, val hops: Int
    ) : MeshFeatureEvent

    /**
     * The answer to a coordinate request. [fix] is null when [from] has no usable GPS fix.
     * [requestId] is the id returned when the request was made.
     */
    data class Location(val from: UUID, val requestId: UUID, val fix: LocationFix?) : MeshFeatureEvent
}
