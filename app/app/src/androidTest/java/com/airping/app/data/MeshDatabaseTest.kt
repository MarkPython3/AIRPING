package com.airping.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airping.app.mesh.ChatDelivery
import com.airping.app.mesh.MeshRouter
import com.airping.app.mesh.ReceiveResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MeshDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val sender = UUID(1, 1)
    private val recipient = UUID(1, 2)

    @Test
    fun migrationKeepsHistoryAndPeerNamesFromVersionOne() = runBlocking {
        val name = "migration-" + UUID.randomUUID() + ".db"
        val schema = instrumentation.context.assets
            .open("com.airping.app.data.MessageDatabase/1.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val peerId = recipient.toString()
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    val placeholder = '$' + "{TABLE_NAME}"
                    db.execSQL(entity.getString("createSql").replace(placeholder, table))
                    entity.optJSONArray("indices")?.let { indices ->
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace(placeholder, table))
                        }
                    }
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                db.execSQL("INSERT INTO peers VALUES (?, 'Phase 1 peer')", arrayOf(peerId))
                db.execSQL("INSERT INTO messages VALUES (?, 'old-delivered', 1, 'Keep me', 100, 'DELIVERED')", arrayOf(peerId))
                db.execSQL("INSERT INTO messages VALUES (?, 'old-sending', 1, 'Unconfirmed', 101, 'SENDING')", arrayOf(peerId))
                db.version = 1
            }
            withDatabase(name) { db ->
                val peer = checkNotNull(db.messages().observePeer(peerId).first())
                assertEquals("Phase 1 peer", peer.name)
                assertTrue(peer.directlyVerified)
                val history = db.messages().observeMessages(peerId, 10).first().associateBy { it.id }
                assertEquals("Keep me", history["old-delivered"]?.body)
                assertEquals(StoredMessage.DELIVERED, history["old-delivered"]?.status)
                assertEquals(StoredMessage.FAILED, history["old-sending"]?.status)
                assertTrue(db.mesh().pending().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun queuedTextAndReceiptSurviveRoomCloseAndReopen() = runBlocking {
        val senderName = "outgoing-" + UUID.randomUUID() + ".db"
        val receiverName = "incoming-" + UUID.randomUUID() + ".db"
        val wallTime = 1_800_000_000_000L
        fun router(id: UUID, db: MessageDatabase) = MeshRouter(id, RoomMeshStore(db), { wallTime }, { 1_000L })
        try {
            val id = withDatabase(senderName) { db ->
                checkNotNull(router(sender, db).enqueue(recipient, "Durable 🛰️"))
            }
            val tx = withDatabase(senderName) { db ->
                val outgoing = router(sender, db)
                outgoing.connect(recipient)
                outgoing.pulse().single()
            }
            withDatabase(receiverName) { db ->
                val incoming = router(recipient, db)
                incoming.connect(sender)
                assertEquals(ReceiveResult.RECEIVED, incoming.receive(sender, tx.bytes))
                assertEquals(ReceiveResult.DUPLICATE, incoming.receive(sender, tx.bytes))
                val chat = db.messages().observeMessages(sender.toString(), 10).first()
                assertEquals("Durable 🛰️", chat.single().body)
            }
            val ack = withDatabase(receiverName) { db ->
                val incoming = router(recipient, db)
                incoming.connect(sender)
                incoming.pulse().single()
            }
            withDatabase(senderName) { db ->
                val outgoing = router(sender, db)
                outgoing.connect(recipient)
                assertEquals(ReceiveResult.DELIVERED, outgoing.receive(recipient, ack.bytes))
                assertEquals(0, outgoing.diagnostics().pending)
                val stored = db.messages().find(recipient.toString(), id.toString(), true)
                assertEquals(ChatDelivery.DELIVERED.name, stored?.status)
            }
        } finally {
            context.deleteDatabase(senderName)
            context.deleteDatabase(receiverName)
        }
    }

    private suspend fun <T> withDatabase(name: String, action: suspend (MessageDatabase) -> T): T {
        val database = Room.databaseBuilder(context, MessageDatabase::class.java, name)
            .addMigrations(MessageDatabase.MIGRATION_1_2, MessageDatabase.MIGRATION_2_3).build()
        return try {
            action(database)
        } finally {
            database.close()
        }
    }
}
