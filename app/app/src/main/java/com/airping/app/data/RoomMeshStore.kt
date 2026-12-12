package com.airping.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.withTransaction
import com.airping.app.mesh.ChatDelivery
import com.airping.app.mesh.ChatInsert
import com.airping.app.mesh.MeshStore
import com.airping.app.mesh.PendingPacket
import com.airping.app.mesh.QueueKind
import com.airping.app.protocol.MeshCodec
import com.airping.app.protocol.MeshPacket
import java.util.UUID

@Entity(tableName = "mesh_queue")
data class StoredMeshPacket(
    @PrimaryKey val key: String,
    val messageId: String,
    val recipient: String,
    val ingress: String?,
    val priority: Int,
    val createdAt: Long,
    val expiresAt: Long,
    val kind: QueueKind,
    val bytes: ByteArray
)

data class MeshQueueCount(val kind: QueueKind, val total: Int)

@Dao
interface MeshDao {
    @Query("SELECT `key`, recipient, ingress, priority, createdAt, kind FROM mesh_queue")
    suspend fun pending(): List<PendingPacket>

    @Query("SELECT bytes FROM mesh_queue WHERE `key` = :key")
    suspend fun packet(key: String): ByteArray?

    @Query("SELECT COUNT(*) FROM mesh_queue WHERE kind = :kind")
    suspend fun count(kind: QueueKind): Int

    @Query("SELECT kind, COUNT(*) AS total FROM mesh_queue GROUP BY kind")
    suspend fun counts(): List<MeshQueueCount>

    @Query("SELECT MIN(expiresAt) FROM mesh_queue")
    suspend fun oldestExpiry(): Long?

    @Upsert
    suspend fun put(row: StoredMeshPacket)

    @Query("DELETE FROM mesh_queue WHERE `key` = :key")
    suspend fun remove(key: String)

    @Query("""
        UPDATE messages SET status = 'EXPIRED'
        WHERE outgoing = 1 AND status IN ('QUEUED', 'FORWARDED') AND EXISTS (
            SELECT 1 FROM mesh_queue
            WHERE kind = 'LOCAL' AND expiresAt <= :now AND messageId = messages.id AND recipient = messages.peerId
        )
    """)
    suspend fun expireChat(now: Long)

    @Query("DELETE FROM mesh_queue WHERE expiresAt <= :now")
    suspend fun expirePackets(now: Long): Int
}

class RoomMeshStore(private val database: MessageDatabase) : MeshStore {
    private val queue = database.mesh()
    private val history = database.messages()

    override suspend fun <T> transaction(action: suspend () -> T): T = database.withTransaction(action)
    override suspend fun pending(): List<PendingPacket> = queue.pending()
    override suspend fun packet(key: String): MeshPacket? = queue.packet(key)?.let(MeshCodec::decode)
    override suspend fun count(kind: QueueKind): Int = queue.count(kind)
    override suspend fun counts(): Map<QueueKind, Int> = queue.counts().associate { it.kind to it.total }
    override suspend fun oldestExpiry(): Long? = queue.oldestExpiry()
    override suspend fun remove(key: String) = queue.remove(key)

    override suspend fun put(packet: MeshPacket, kind: QueueKind, ingress: UUID?) {
        val bytes = checkNotNull(MeshCodec.encode(packet))
        queue.put(StoredMeshPacket(
            packet.key, packet.id.toString(), packet.recipient.toString(), ingress?.toString(),
            packet.priority.code, packet.createdAt, packet.expiresAt, kind, bytes
        ))
    }

    override suspend fun expire(now: Long): Int {
        queue.expireChat(now)
        return queue.expirePackets(now)
    }

    override suspend fun saveChat(packet: MeshPacket, outgoing: Boolean, delivery: ChatDelivery): ChatInsert {
        val peer = (if (outgoing) packet.recipient else packet.sender).toString()
        history.insertPeer(StoredPeer(peer, "Device ${peer.take(8)}", directlyVerified = false))
        val row = StoredMessage(peer, packet.id.toString(), outgoing, packet.payload, packet.createdAt, delivery.name)
        if (history.insert(row) != -1L) return ChatInsert.STORED
        return if (history.find(peer, row.id, outgoing) == row) ChatInsert.DUPLICATE else ChatInsert.CONFLICT
    }

    override suspend fun chatDelivery(peer: UUID, id: UUID, outgoing: Boolean): ChatDelivery? {
        val status = history.find(peer.toString(), id.toString(), outgoing)?.status
        return ChatDelivery.entries.firstOrNull { it.name == status }
    }

    override suspend fun advanceDelivery(packet: MeshPacket, delivery: ChatDelivery) {
        history.advanceMeshDelivery(packet.recipient.toString(), packet.id.toString(), delivery.name)
    }

    override suspend fun knownRemoteIdentities(): Int = history.countRemoteIdentities()
}
