package com.airping.app.network

import android.app.KeyguardManager
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.airping.app.AirPingViewModel
import com.airping.app.MainActivity
import com.airping.app.data.MessageDatabase
import com.airping.app.mesh.ChatDelivery
import com.airping.app.protocol.MessageCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in on exactly two phones. Keep the apps visible and verify the codes on both screens. */
@RunWith(AndroidJUnit4::class)
class PhysicalDirectProbe {
    @Test
    fun verifiedPeersExchangeSyntheticBurstsAndDurableReceipts() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val role = args.getString("airpingRole").orEmpty()
        val runId = args.getString("airpingRun").orEmpty()
        assumeTrue(role in setOf("A", "B") && runId.matches(Regex("[a-f0-9]{8}")))
        val recovery = args.getString("airpingRecovery").orEmpty()
        require(recovery in setOf("", "queue", "resume"))
        val lockForRecovery = args.getString("airpingLock") == "true"
        require(!lockForRecovery || recovery == "queue")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var model: AirPingViewModel
            scenario.onActivity { model = ViewModelProvider(it)[AirPingViewModel::class.java] }
            val identity = withTimeout(15_000) { model.identity.first { it != null } }!!
            if (identity.username.isEmpty()) {
                withContext(Dispatchers.Main) { model.setName("AirPing QA $role") }
            }
            if (role == "A") {
                val visible = withTimeout(180_000) {
                    model.network.state.first { it.nearby.any { peer -> peer.canConnect } || it.links.isNotEmpty() }
                }
                if (visible.links.isEmpty()) {
                    if (visible.nearby.count { it.canConnect } == 1) model.network.requestNext()
                }
            }

            val linked = withTimeout(180_000) {
                model.network.state.first { state -> state.links.any { it.phase == LinkPhase.CONNECTED } }
            }
            val peer = checkNotNull(linked.links.single { it.phase == LinkPhase.CONNECTED }.peerId)
            assertTrue("The remote identity differs from the local identity", peer != identity.deviceId.toString())
            val db = MessageDatabase.get(instrumentation.targetContext)
            val outgoing = samples(runId, role)
            val incoming = samples(runId, if (role == "A") "B" else "A")
            val tooLarge = "AirPing QA $runId $role invalid " + "x".repeat(MessageCodec.MAX_TEXT_BYTES)
            assertTrue("Oversized input is rejected", !MessageCodec.validText(tooLarge))
            assertTrue("Empty input is rejected", !MessageCodec.validText(""))
            val offlineSample = "AirPing QA $runId queued across restart"
            if (recovery == "resume") {
                withContext(Dispatchers.IO) {
                    assertTrue("Previous history matches the re-verified identity", batchStored(db, peer, outgoing, incoming))
                }
                val start = SystemClock.elapsedRealtime()
                val status = if (role == "A") ChatDelivery.DELIVERED else ChatDelivery.RECEIVED
                awaitStatus(db, peer, role == "A", offlineSample, status)
                val duration = SystemClock.elapsedRealtime() - start
                delay(3_000)
                report("AIRPING_RECOVERY role=$role history=verified queuedStatus=$status waitMs=$duration")
                return@runBlocking
            }

            val start = SystemClock.elapsedRealtime()
            for (text in outgoing) assertTrue("Local queue accepted the request", model.network.send(peer, text))
            model.network.send(peer, tooLarge)
            withTimeout(90_000) {
                while (!batchComplete(db, peer, outgoing, incoming)) delay(200)
            }
            val duration = SystemClock.elapsedRealtime() - start
            withContext(Dispatchers.IO) {
                assertEquals(emptyList<String>(), statuses(db, peer, true, tooLarge))
                outgoing.forEach { assertEquals(listOf(ChatDelivery.DELIVERED.name), statuses(db, peer, true, it)) }
                incoming.forEach { assertEquals(listOf(ChatDelivery.RECEIVED.name), statuses(db, peer, false, it)) }
            }

            // Give the other phone time to observe its receipts before this activity leaves the foreground.
            delay(3_000)
            report("AIRPING_PROBE role=$role sent=${outgoing.size} received=${incoming.size} ackBatchMs=$duration")
            if (recovery == "queue") {
                if (role == "B") {
                    if (lockForRecovery) {
                        val keyguard = instrumentation.targetContext.getSystemService(KeyguardManager::class.java)
                        withTimeout(LOCK_TIMEOUT_MS) {
                            while (!keyguard.isKeyguardLocked || scenario.state != Lifecycle.State.CREATED) {
                                delay(200)
                            }
                        }
                        report("AIRPING_RECOVERY role=B activity=locked")
                    } else {
                        scenario.moveToState(Lifecycle.State.CREATED)
                        report("AIRPING_RECOVERY role=B activity=stopped")
                    }
                } else {
                    withTimeout(if (lockForRecovery) LOCK_TIMEOUT_MS else 60_000) {
                        model.network.state.first { state ->
                            state.links.none { it.phase == LinkPhase.CONNECTED }
                        }
                    }
                    assertTrue("Offline send request accepted", model.network.send(peer, offlineSample))
                    awaitStatus(db, peer, outgoing = true, offlineSample, ChatDelivery.QUEUED)
                    report("AIRPING_RECOVERY role=A link=lost queuedStatus=QUEUED")
                }
            }
        } finally {
            scenario.close()
        }
    }

    private fun samples(run: String, role: String): List<String> {
        val prefix = "AirPing QA $run $role "
        return List(8) { "$prefix$it · Bună, țară · 👋🏽" } +
            (prefix + "x".repeat(MessageCodec.MAX_TEXT_BYTES - prefix.length))
    }

    private suspend fun batchComplete(
        db: MessageDatabase, peer: String, outgoing: List<String>, incoming: List<String>
    ): Boolean = withContext(Dispatchers.IO) { batchStored(db, peer, outgoing, incoming) }

    private fun batchStored(
        db: MessageDatabase, peer: String, outgoing: List<String>, incoming: List<String>
    ): Boolean = outgoing.all { statuses(db, peer, true, it) == listOf(ChatDelivery.DELIVERED.name) } &&
        incoming.all { statuses(db, peer, false, it) == listOf(ChatDelivery.RECEIVED.name) }

    private suspend fun awaitStatus(
        db: MessageDatabase, peer: String, outgoing: Boolean, sample: String, delivery: ChatDelivery
    ) = withTimeout(60_000) {
        withContext(Dispatchers.IO) {
            while (statuses(db, peer, outgoing, sample) != listOf(delivery.name)) delay(200)
        }
    }

    private fun report(summary: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("stream", "\n$summary\n")
        })
    }

    private fun statuses(db: MessageDatabase, peer: String, outgoing: Boolean, sample: String): List<String> {
        val query = SimpleSQLiteQuery(
            "SELECT status FROM messages WHERE peerId = ? AND outgoing = ? AND body = ?",
            arrayOf<Any?>(peer, if (outgoing) 1 else 0, sample)
        )
        return db.openHelper.readableDatabase.query(query).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
    }

    private companion object {
        const val LOCK_TIMEOUT_MS = 150_000L
    }
}
