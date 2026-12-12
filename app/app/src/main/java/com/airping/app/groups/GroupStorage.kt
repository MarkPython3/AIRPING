package com.airping.app.groups

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "chat_groups", primaryKeys = ["id"])
data class StoredGroup(
    val id: String,
    val name: String,
    val state: String,
    val inviterId: String?,
    val inviterName: String?,
    val updatedAt: Long
)

@Entity(tableName = "group_members", primaryKeys = ["groupId", "memberId"])
data class StoredGroupMember(val groupId: String, val memberId: String, val name: String)

@Entity(tableName = "group_messages", primaryKeys = ["groupId", "id", "senderId"])
data class StoredGroupMessage(
    val groupId: String,
    val id: String,
    val senderId: String,
    val senderName: String,
    val body: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val event: Boolean,
    val recipients: Int
)

@Entity(tableName = "group_receipts", primaryKeys = ["groupId", "messageId", "memberId"])
data class StoredGroupReceipt(val groupId: String, val messageId: String, val memberId: String)

/** A row on the Chats screen. */
data class GroupSummary(
    val id: String,
    val name: String,
    val state: String,
    val inviterName: String?,
    val lastBody: String?,
    val lastTimestamp: Long,
    val members: Int
)

/** A group message with how many members have confirmed it. */
data class GroupMessageView(
    val groupId: String,
    val id: String,
    val senderId: String,
    val senderName: String,
    val body: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val event: Boolean,
    val recipients: Int,
    val delivered: Int
)

@Dao
interface GroupDao {
    @Query("SELECT * FROM chat_groups WHERE id = :id")
    suspend fun group(id: String): StoredGroup?

    @Upsert
    suspend fun saveGroup(group: StoredGroup)

    @Query("SELECT * FROM group_members WHERE groupId = :groupId ORDER BY name")
    suspend fun members(groupId: String): List<StoredGroupMember>

    @Query("DELETE FROM group_members WHERE groupId = :groupId")
    suspend fun clearMembers(groupId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<StoredGroupMember>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: StoredGroupMessage): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReceipt(receipt: StoredGroupReceipt): Long

    @Query("""
        SELECT g.id, g.name, g.state, g.inviterName,
            (SELECT body FROM group_messages WHERE groupId = g.id ORDER BY timestamp DESC, rowid DESC LIMIT 1) AS lastBody,
            MAX(g.updatedAt, COALESCE((SELECT MAX(timestamp) FROM group_messages WHERE groupId = g.id), 0)) AS lastTimestamp,
            (SELECT COUNT(*) FROM group_members WHERE groupId = g.id) AS members
        FROM chat_groups g WHERE g.state IN ('INVITED', 'JOINED')
        ORDER BY lastTimestamp DESC
    """)
    fun observeGroups(): Flow<List<GroupSummary>>

    @Query("SELECT * FROM chat_groups WHERE id = :id")
    fun observeGroup(id: String): Flow<StoredGroup?>

    @Query("SELECT * FROM group_members WHERE groupId = :groupId ORDER BY name")
    fun observeMembers(groupId: String): Flow<List<StoredGroupMember>>

    @Query("""
        SELECT m.*, (SELECT COUNT(*) FROM group_receipts r WHERE r.groupId = m.groupId AND r.messageId = m.id) AS delivered
        FROM group_messages m WHERE m.groupId = :groupId
        ORDER BY m.timestamp DESC, m.rowid DESC LIMIT :limit
    """)
    fun observeMessages(groupId: String, limit: Int): Flow<List<GroupMessageView>>

    companion object {
        /** Adds the group tables. Existing chat, mesh and SOS tables are untouched. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS chat_groups (
                        id TEXT NOT NULL, name TEXT NOT NULL, state TEXT NOT NULL, inviterId TEXT,
                        inviterName TEXT, updatedAt INTEGER NOT NULL, PRIMARY KEY(id)
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS group_members (
                        groupId TEXT NOT NULL, memberId TEXT NOT NULL, name TEXT NOT NULL,
                        PRIMARY KEY(groupId, memberId)
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS group_messages (
                        groupId TEXT NOT NULL, id TEXT NOT NULL, senderId TEXT NOT NULL, senderName TEXT NOT NULL,
                        body TEXT NOT NULL, timestamp INTEGER NOT NULL, outgoing INTEGER NOT NULL,
                        event INTEGER NOT NULL, recipients INTEGER NOT NULL, PRIMARY KEY(groupId, id, senderId)
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS group_receipts (
                        groupId TEXT NOT NULL, messageId TEXT NOT NULL, memberId TEXT NOT NULL,
                        PRIMARY KEY(groupId, messageId, memberId)
                    )
                """.trimIndent())
            }
        }
    }
}

/** [GroupStore] backed by Room. */
class RoomGroupStore(private val dao: GroupDao) : GroupStore {
    override suspend fun group(id: UUID) = dao.group(id.toString())?.let {
        GroupRecord(
            UUID.fromString(it.id), it.name, GroupState.valueOf(it.state),
            it.inviterId?.let(UUID::fromString), it.inviterName, it.updatedAt
        )
    }

    override suspend fun saveGroup(group: GroupRecord) = dao.saveGroup(
        StoredGroup(group.id.toString(), group.name, group.state.name, group.inviterId?.toString(), group.inviterName, group.updatedAt)
    )

    override suspend fun members(groupId: UUID) =
        dao.members(groupId.toString()).associate { UUID.fromString(it.memberId) to it.name }

    // GroupService calls this under its own lock, so clearing then inserting is not interleaved.
    override suspend fun setMembers(groupId: UUID, members: Map<UUID, String>) {
        dao.clearMembers(groupId.toString())
        dao.insertMembers(members.map { (id, name) -> StoredGroupMember(groupId.toString(), id.toString(), name) })
    }

    override suspend fun addLine(line: GroupLine) = dao.insertMessage(
        StoredGroupMessage(
            line.groupId.toString(), line.id.toString(), line.senderId.toString(), line.senderName, line.body,
            line.timestamp, line.outgoing, line.event, line.recipients
        )
    ) != -1L

    override suspend fun addReceipt(groupId: UUID, messageId: UUID, memberId: UUID) {
        dao.insertReceipt(StoredGroupReceipt(groupId.toString(), messageId.toString(), memberId.toString()))
    }
}
