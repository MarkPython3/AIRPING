package com.airping.app.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.airping.app.data.StoredMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.airping.app.ui.theme.AirPingTheme

/**
 * Debug-only sandbox: a fake conversation whose Send button only appends locally.
 *   adb shell am start -n com.airping.app/com.airping.app.ui.MeshDemoActivity
 */
class MeshDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val now = System.currentTimeMillis()
        val min = 60_000L
        setContent {
            AirPingTheme {
                val history = remember {
                    mutableStateListOf(
                        StoredMessage("demo", "4", false, "it's packed, phones are useless here", now - 3 * min, StoredMessage.RECEIVED),
                        StoredMessage("demo", "3", false, "we left the main stage", now - 3 * min, StoredMessage.RECEIVED),
                        StoredMessage("demo", "2", true, "where are you guys??", now - 9 * min, StoredMessage.DELIVERED),
                        StoredMessage("demo", "1", false, "meet at the sound desk after the set?", now - 41 * min, StoredMessage.RECEIVED)
                    ).apply {
                        // Enough history that the conversation scrolls, like a real one.
                        val older = listOf("did you find parking", "yes, lot C", "bring water", "already have 2", "gate B is faster",
                            "ok heading there", "which stage first?", "the small one, 6pm", "save me a spot", "deal", "sunscreen??", "in my bag")
                        older.forEachIndexed { i, text ->
                            add(StoredMessage("demo", "o$i", i % 2 == 0, text, now - (60 + i * 7) * min, if (i % 2 == 0) StoredMessage.DELIVERED else StoredMessage.RECEIVED))
                        }
                    }
                }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val replies = remember { ArrayDeque(listOf("see you there", "we're by the ferris wheel", "ok!!", "come quick, they're starting")) }
                if (intent.hasExtra("sos")) {
                    // SOS sandbox: the real hold control and timeline, wired to nothing.
                    androidx.compose.foundation.layout.Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Gutter),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                    ) {
                        PageTitle("Emergency SOS", "Sandbox: nothing is sent.")
                        HoldSosButton(enabled = true) {}
                        GroupTitle("Progress")
                        SosTimeline(com.airping.app.sos.SosState.OPERATOR_ACKNOWLEDGED, now - 4 * min, now - 1 * min)
                    }
                    return@AirPingTheme
                }
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    ChatContent(
                        key = "demo", name = "Ioana", connected = true, meshVerified = true,
                        history = history, canLoadMore = false, loadMore = {},
                        send = { text ->
                            // Like the real app: the message appears after a database round trip,
                            // and the other person answers a little later.
                            scope.launch {
                                delay(120)
                                history.add(0, StoredMessage("demo", "s${history.size}", true, text, System.currentTimeMillis(), StoredMessage.SENDING))
                                delay(1600)
                                history.add(0, StoredMessage("demo", "r${history.size}", false, replies.removeFirstOrNull() ?: "ok", System.currentTimeMillis(), StoredMessage.RECEIVED))
                            }
                            true
                        },
                        onBack = ::finish
                    )
                }
            }
        }
    }
}
