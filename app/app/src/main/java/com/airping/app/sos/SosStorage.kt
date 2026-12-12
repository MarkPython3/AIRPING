package com.airping.app.sos

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sos_participant")
data class ParticipantSos(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val expiresAt: Long,
    val alert: String,
    val gatewayId: String? = null,
    val state: SosState = SosState.QUEUED,
    val backendRevision: Int = 0,
    val acknowledgedAt: Long? = null,
    val cancelAt: Long? = null,
    val cancelDelivered: Boolean = false,
    val cancelReviewed: Boolean = false,
    val requestKey: String? = null,
    val cancelKey: String? = null,
    val confirmationKey: String? = null
)

@Entity(tableName = "sos_gateway")
data class GatewaySos(
    @PrimaryKey val id: String,
    val receivedAt: Long,
    val alert: String,
    val requestRevision: Int,
    val uploadedRevision: Int = -1,
    val backendRevision: Int = 0,
    val reportedRevision: Int = 0,
    val snapshot: String? = null,
    val deliveredRevision: Int = 0,
    val replyKey: String? = null,
    val replyRevision: Int = -1,
    val replyRequestRevision: Int = -1,
    val replyExpiresAt: Long = 0,
    val nextUploadAt: Long = 0,
    val uploadFailures: Int = 0
)

@Dao
interface SosDao {
    @Query("SELECT * FROM sos_participant ORDER BY createdAt DESC, rowid DESC LIMIT 10")
    fun observeRecent(): Flow<List<ParticipantSos>>

    @Query("SELECT * FROM sos_participant ORDER BY createdAt DESC, rowid DESC LIMIT 1")
    suspend fun latest(): ParticipantSos?

    @Query("SELECT * FROM sos_participant WHERE id = :id")
    suspend fun participant(id: String): ParticipantSos?

    @Query("""
        SELECT * FROM sos_participant
        WHERE state IN ('QUEUED', 'DELIVERY_UNCONFIRMED', 'GATEWAY_RECEIVED')
          OR (cancelAt IS NOT NULL AND cancelReviewed = 0 AND cancelDelivered = 0 AND cancelAt > :cancelCutoff)
        ORDER BY createdAt DESC
    """)
    suspend fun participantWork(cancelCutoff: Long): List<ParticipantSos>

    @Query("DELETE FROM sos_participant WHERE createdAt < :cutoff AND state IN ('RESOLVED', 'CANCELLED', 'EXPIRED')")
    suspend fun pruneParticipant(cutoff: Long)

    @Upsert
    suspend fun save(row: ParticipantSos)

    @Query("SELECT * FROM sos_gateway WHERE id = :id")
    suspend fun gateway(id: String): GatewaySos?

    @Query("SELECT COUNT(*) FROM sos_gateway")
    suspend fun gatewayTotal(): Int

    @Query("SELECT COUNT(*) FROM sos_gateway WHERE receivedAt > :cutoff")
    suspend fun gatewayRecent(cutoff: Long): Int

    @Query("""
        SELECT * FROM sos_gateway
        WHERE (replyRevision < 0 OR requestRevision > replyRequestRevision OR backendRevision > deliveredRevision)
          AND (replyRevision < backendRevision OR requestRevision > replyRequestRevision OR replyExpiresAt <= :now)
          AND receivedAt > :cutoff
        ORDER BY CASE WHEN replyKey IS NULL THEN 0 ELSE 1 END, receivedAt LIMIT 24
    """)
    suspend fun gatewayReplies(now: Long, cutoff: Long): List<GatewaySos>

    @Query("""
        SELECT * FROM sos_gateway WHERE requestRevision > uploadedRevision AND nextUploadAt <= :now
        ORDER BY nextUploadAt, receivedAt LIMIT 16
    """)
    suspend fun pendingUploads(now: Long): List<GatewaySos>

    @Query("SELECT * FROM sos_gateway WHERE backendRevision > reportedRevision ORDER BY receivedAt LIMIT 32")
    suspend fun pendingReports(): List<GatewaySos>

    @Query("DELETE FROM sos_gateway WHERE receivedAt < :cutoff AND snapshot IS NOT NULL AND deliveredRevision = backendRevision AND uploadedRevision = requestRevision")
    suspend fun pruneGateway(cutoff: Long)

    @Upsert
    suspend fun save(row: GatewaySos)
}
