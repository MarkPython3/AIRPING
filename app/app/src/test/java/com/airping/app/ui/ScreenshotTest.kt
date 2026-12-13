package com.airping.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.airping.app.data.Conversation
import com.airping.app.data.StoredMessage
import com.airping.app.data.UserIdentity
import com.airping.app.mesh.ChatDelivery
import com.airping.app.mesh.MeshDiagnostics
import com.airping.app.network.DiscoveredPeer
import com.airping.app.network.LinkPhase
import com.airping.app.network.NetworkEvent
import com.airping.app.network.NetworkState
import com.airping.app.network.PeerLink
import com.airping.app.network.PermissionStatus
import com.airping.app.network.RadioEnvironment
import com.airping.app.network.RadioStatus
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.AirPingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.UUID

/**
 * Renders each screen with realistic data into docs/screenshots. Run with:
 *   ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val min = 60_000L
    private val me = UserIdentity(UUID.fromString("7f3c2a91-4b8e-4d2f-9a61-0c5e8b7d1f24"), "Mara")

    private val network = NetworkState(
        advertising = RadioStatus.ACTIVE,
        discovery = RadioStatus.ACTIVE,
        nearby = listOf(
            DiscoveredPeer("e3", "Tudor"),
            DiscoveredPeer("e4", "Ana-Maria"),
            DiscoveredPeer("e5", "Pixel 7a", canConnect = false)
        ),
        links = listOf(
            PeerLink("e1", "Ioana", LinkPhase.CONNECTED, peerId = "p1"),
            PeerLink("e2", "Vlad", LinkPhase.IDENTIFYING)
        ),
        sent = 42,
        linkLimit = 3,
        coolingCandidates = 1,
        mesh = MeshDiagnostics(pending = 2, relayQueue = 5, acknowledgementQueue = 1, remoteIdentities = 9, stored = 31, forwarded = 17, delivered = 38, duplicates = 6, offered = 64, retries = 3, lastReceivedHops = 2),
        events = listOf(
            NetworkEvent(3, now - 12_000, "Verified link with Ioana"),
            NetworkEvent(2, now - 47_000, "Relayed 1 packet toward 3f9a…c21e"),
            NetworkEvent(1, now - 95_000, "Discovery started")
        )
    )

    private val permissions = listOf(
        PermissionStatus("a", "Nearby Wi-Fi devices", true),
        PermissionStatus("b", "Bluetooth scan", true),
        PermissionStatus("c", "Bluetooth connect", true),
        PermissionStatus("d", "Notifications", false)
    )

    private val history = listOf(
        // Newest first, as the repository returns it.
        StoredMessage("p1", "8", true, "omw, 2 min", now - 1 * min, StoredMessage.SENDING),
        StoredMessage("p1", "7", true, "ok, by the ferris wheel then", now - 2 * min, StoredMessage.DELIVERED),
        StoredMessage("p1", "6", false, "it's packed, phones are useless here", now - 3 * min, StoredMessage.RECEIVED),
        StoredMessage("p1", "5", false, "we left the main stage", now - 3 * min, StoredMessage.RECEIVED),
        StoredMessage("p1", "4", true, "where are you guys??", now - 9 * min, StoredMessage.DELIVERED),
        StoredMessage("p1", "3", true, "my signal just died completely", now - 9 * min, StoredMessage.DELIVERED),
        StoredMessage("p1", "2", false, "meet at the sound desk after the set?", now - 41 * min, StoredMessage.RECEIVED),
        StoredMessage("p1", "1", true, "Got here! Gate B was so quick", now - 64 * min, ChatDelivery.FORWARDED.name)
    )

    @Test fun pitchSos() = shot("13-pitch-sos") {
        val model = androidx.compose.runtime.remember {
            com.airping.app.AirPingViewModel(org.robolectric.RuntimeEnvironment.getApplication())
        }
        Frame(Section.SOS, 0) { SosScreen(model, true, false, {}) }
    }

    @Test fun onboarding() = shot("01-onboarding") { ProfileSetup({}, null, {}) }

    @Test fun onboardingDark() = shot("14-onboarding-dark", dark = true) { ProfileSetup({}, null, {}) }

    @Test fun festivalHqDark() = shot("15-festival-hq-dark", dark = true) {
        val now = System.currentTimeMillis()
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            OrganizerInboxContent(
                inbox = listOf(StoredMessage("p9", "1", false, "SOS from Mara · Medical · battery 42%", now, StoredMessage.RECEIVED)),
                posted = emptySet(),
                nearby = 2
            )
        }
    }

    @Test fun nearby() = shot("02-nearby") {
        Frame(Section.NEARBY, 1) {
            NearbyScreen(network, false, {}, {}, {}, {}, {}) { _, _ -> }
        }
    }

    @Test fun chats() = shot("03-chats") {
        Frame(Section.CHATS, 1) {
            ConversationsContent(
                listOf(
                    Conversation("p1", "Ioana", "omw, 2 min", now - 1 * min),
                    Conversation("p2", "Vlad", "lost my power bank, anyone have a cable?", now - 38 * min),
                    Conversation("p3", "Teodora", "Saving us spots near the front", now - 3 * 60 * min),
                    Conversation("p4", "Andrei", "see you saturday", now - 26 * 60 * min)
                ),
                me.deviceId, { _, _ -> }, {}
            )
        }
    }

    @Test fun chat() = shot("04-chat") { ChatBody() }

    @Test fun chatDark() = shot("05-chat-dark", dark = true) { ChatBody() }

    @Test fun pitchChatSending() = shot("10-pitch-chat-sending") {
        PitchChat("Ioana", true, StoredMessage.SENDING)
    }

    @Test fun pitchChatDelivered() = shot("11-pitch-chat-delivered") {
        PitchChat("Ioana", true, StoredMessage.DELIVERED)
    }

    @Test fun pitchChatIncoming() = shot("12-pitch-chat-incoming") {
        PitchChat("Mara", false, StoredMessage.RECEIVED)
    }

    @Composable
    private fun PitchChat(peer: String, outgoing: Boolean, status: String) {
        ChatContent(
            key = "p1", name = peer, connected = false, meshVerified = true,
            history = listOf(
                StoredMessage("p1", "3", outgoing, "Meet at the sound desk?", now, status),
                StoredMessage("p1", "2", !outgoing, "I’m near the main stage.", now - min, StoredMessage.RECEIVED),
                StoredMessage("p1", "1", outgoing, "Where did everyone go?", now - 2 * min, StoredMessage.DELIVERED)
            ),
            canLoadMore = false, loadMore = {}, send = { true }, onBack = {}, initialDraft = ""
        )
    }

    @Test fun network() = shot("06-network") {
        Frame(Section.DIAGNOSTICS, 1) {
            DiagnosticsScreen(me, network, permissions, RadioEnvironment(true, true, false, true))
        }
    }

    @Test fun settings() = shot("07-settings") {
        Frame(Section.SETTINGS, 1) { SettingsScreen(me, permissions, null, {}, {}, {}) }
    }

    @Test fun nearbyDark() = shot("08-nearby-dark", dark = true) {
        Frame(Section.NEARBY, 1) {
            NearbyScreen(network, false, {}, {}, {}, {}, {}) { _, _ -> }
        }
    }

    @Composable
    private fun ChatBody() = ChatContent(
        key = "p1", name = "Ioana", connected = true, meshVerified = true,
        history = history, canLoadMore = false, loadMore = {}, send = { true }, onBack = {},
        initialDraft = ""
    )

    @Composable
    private fun Frame(section: Section, live: Int, content: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            TabBar(section, live) {}
            Spacer(Modifier.height(16.dp))
        }
    }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AirPingTheme(dark = dark) {
                Column(Modifier.fillMaxSize().background(Air.colors.paper)) {
                    Spacer(Modifier.height(32.dp)) // where the status bar sits
                    Box(Modifier.weight(1f)) { content() }
                }
            }
        }
        rule.mainClock.advanceTimeBy(900)
        rule.onRoot().captureRoboImage("../docs/screenshots/$name.png")
    }
}
