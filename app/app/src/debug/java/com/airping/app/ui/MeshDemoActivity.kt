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
import com.airping.app.data.StoredMessage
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
                    )
                }
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    ChatContent(
                        key = "demo", name = "Ioana", connected = true, meshVerified = true,
                        history = history, canLoadMore = false, loadMore = {},
                        send = { text ->
                            history.add(0, StoredMessage("demo", "${history.size + 1}", true, text, System.currentTimeMillis(), StoredMessage.SENDING))
                            true
                        },
                        onBack = ::finish
                    )
                }
            }
        }
    }
}
