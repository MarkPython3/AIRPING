package com.airping.app.network

import com.airping.app.protocol.Ext
import com.airping.app.protocol.LocationFix
import com.airping.app.protocol.MeshPacket
import java.util.UUID

/** Things the mesh delivers besides chat and SOS. Collect from NetworkController.featureEvents. */
sealed interface MeshFeatureEvent {
    /** A flooded message from [from]. [hops] is how many links it crossed to reach this device. */
    data class Broadcast(
        val from: UUID, val id: UUID, val text: String, val sentAt: Long, val hops: Int
    ) : MeshFeatureEvent

    /** The answer to a coordinate request. [fix] is null when [from] has no usable GPS fix. */
    data class Location(val from: UUID, val requestId: UUID, val fix: LocationFix?) : MeshFeatureEvent

    /** A group chat or meeting packet addressed to this phone. */
    data class App(val kind: Ext, val packet: MeshPacket) : MeshFeatureEvent
}
