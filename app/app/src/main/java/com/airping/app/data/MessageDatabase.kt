
package com.airping.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "peers")
data class StoredPeer(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(defaultValue = "1") val directlyVerified: Boolean = true
)

@Entity(
    tableName = "messages",
    primaryKeys = ["peerId", "id", "outgoing"],
    foreignKeys = [ForeignKey(
        entity = StoredPeer::class,
        parentColumns = ["id"],
        childColumns = ["peerId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("peerId", "timestamp")]
)
data class StoredMessage(
    val peerId: String,
    val id: String,
    val outgoing: Boolean,
    val body: String,
    val timestamp: Long,
    val status: String
) {
    companion object {
        const val SENDING = "SENDING"
        const val DELIVERED = "DELIVERED"
        const val FAILED = "FAILED"
        const val RECEIVED = "RECEIVED"
    }
}

data class Conversation(
    val peerId: String,
    val name: String,
    val lastBody: String,
    val lastTimestamp: Long
)

@Dao
interface MessageDao {
    @Upsert
    suspend fun savePeer(peer: StoredPeer)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPeer(peer: StoredPeer): Long

    @Query("SELECT COUNT(*) FROM peers WHERE directlyVerified = 0")
    suspend fun countRemoteIdentities(): Int

    @Query("""
        UPDATE messages SET status = :delivery
        WHERE peerId = :peerId AND id = :id AND outgoing = 1
        AND (status = 'QUEUED' OR (status = 'FORWARDED' AND :delivery = 'DELIVERED'))
    """)
    suspend fun advanceMeshDelivery(peerId: String, id: String, delivery: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: StoredMessage): Long

    @Query("SELECT * FROM messages WHERE peerId = :peerId AND id = :id AND outgoing = :outgoing")
    suspend fun find(peerId: String, id: String, outgoing: Boolean): StoredMessage?

    @Query("SELECT * FROM messages WHERE peerId = :peerId ORDER BY timestamp DESC, rowid DESC LIMIT :limit")
    fun observeMessages(peerId: String, limit: Int): Flow<List<StoredMessage>>

    @Query("SELECT * FROM peers WHERE id = :peerId")
    fun observePeer(peerId: String): Flow<StoredPeer?>

    @Query("""
        SELECT p.id AS peerId, p.name, m.body AS lastBody, m.timestamp AS lastTimestamp
        FROM peers p JOIN messages m ON m.rowid = (
            SELECT rowid FROM messages WHERE peerId = p.id ORDER BY timestamp DESC, rowid DESC LIMIT 1
        )
        ORDER BY m.timestamp DESC, m.rowid DESC
    """)
    fun observeConversations(): Flow<List<Conversation>>

    @Query("""
        UPDATE messages SET status = 'DELIVERED'
        WHERE peerId = :peerId AND id = :id AND outgoing = 1 AND status IN ('SENDING', 'FAILED')
    """)
    suspend fun markDelivered(peerId: String, id: String): Int

    @Query("""
        UPDATE messages SET status = 'FAILED'
        WHERE outgoing = 1 AND status = 'SENDING'
        AND (:peerId IS NULL OR peerId = :peerId) AND (:id IS NULL OR id = :id)
    """)
    suspend fun failPending(peerId: String? = null, id: String? = null): Int
}

@Database(entities = [StoredPeer::class, StoredMessage::class, StoredMeshPacket::class], version = 2)
abstract class MessageDatabase : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun mesh(): MeshDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE peers ADD COLUMN directlyVerified INTEGER NOT NULL DEFAULT 1")
                db.execSQL("""
                    CREATE TABLE mesh_queue (
                        `key` TEXT NOT NULL PRIMARY KEY, messageId TEXT NOT NULL, recipient TEXT NOT NULL,
                        ingress TEXT, priority INTEGER NOT NULL, createdAt INTEGER NOT NULL,
                        expiresAt INTEGER NOT NULL, kind TEXT NOT NULL, bytes BLOB NOT NULL
                    )
                """.trimIndent())
                db.execSQL("UPDATE messages SET status = 'FAILED' WHERE outgoing = 1 AND status = 'SENDING'")
            }
        }

        @Volatile private var instance: MessageDatabase? = null

        fun get(context: Context): MessageDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, MessageDatabase::class.java, "airping_messages.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
