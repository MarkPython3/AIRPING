package com.airping.app.mesh

import com.airping.app.protocol.MeshPacket
import java.util.UUID

/** Separate capacity for locally originated traffic and locally owed receipts. */
enum class QueueKind(val capacity: Int) {
    LOCAL(64), RELAY_TEXT(128), FINAL_ACK(128), RELAY_ACK(128), SOS_LOCAL(64), SOS_RELAY(96)
}

enum class ChatDelivery { QUEUED, FORWARDED, DELIVERED, EXPIRED, FAILED, RECEIVED }
enum class ChatInsert { STORED, DUPLICATE, CONFLICT }

data class PendingPacket(
    val key: String,
    val recipient: String,
    val ingress: String?,
    val priority: Int,
    val createdAt: Long,
    val kind: QueueKind
)

/** Room and the simulator provide the same atomic operations. */
interface MeshStore {
    suspend fun <T> transaction(action: suspend () -> T): T
    suspend fun pending(): List<PendingPacket>
    suspend fun packet(key: String): MeshPacket?
    suspend fun count(kind: QueueKind): Int
    suspend fun counts(): Map<QueueKind, Int>
    suspend fun oldestExpiry(): Long?
    suspend fun put(packet: MeshPacket, kind: QueueKind, ingress: UUID? = null)
    suspend fun remove(key: String)
    suspend fun expire(now: Long): Int
    suspend fun saveChat(packet: MeshPacket, outgoing: Boolean, delivery: ChatDelivery): ChatInsert
    suspend fun chatDelivery(peer: UUID, id: UUID, outgoing: Boolean): ChatDelivery?
    suspend fun advanceDelivery(packet: MeshPacket, delivery: ChatDelivery)
    suspend fun knownRemoteIdentities(): Int
}
