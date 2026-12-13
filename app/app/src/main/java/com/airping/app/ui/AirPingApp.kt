package com.airping.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airping.app.AirPingViewModel
import com.airping.app.network.LinkPhase
import com.airping.app.network.NearbyPermissions
import com.airping.app.sos.HqStatus
import com.airping.app.sos.SosDemo
import com.airping.app.ui.theme.Air
import com.airping.app.ui.theme.Mono

internal enum class Section(val label: String) {
    NEARBY("Nearby"), CHATS("Chats"), DIAGNOSTICS("Network"), SOS("SOS"), SETTINGS("Settings")
}

@Composable
fun AirPingApp(
    model: AirPingViewModel,
    shouldExplainPermission: (String) -> Boolean,
    refreshPermissions: () -> Unit,
    openAppSettings: () -> Unit
) {
    val profile by model.identity.collectAsState()
    val network by model.network.state.collectAsState()
    val permissions by model.permissions.collectAsState()
    val radios by model.radios.collectAsState()
    val storageError by model.storageError.collectAsState()
    var section by rememberSaveable { mutableStateOf(Section.NEARBY) }
    var chatId by rememberSaveable { mutableStateOf<String?>(null) }
    var chatName by rememberSaveable { mutableStateOf("") }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    var showRationale by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionRequested = true
        refreshPermissions()
    }
    val missing = permissions.filterNot { it.granted }
    val requestPermissions = {
        val ask = NearbyPermissions.requestList(permissions)
        when {
            ask.isEmpty() -> Unit
            missing.any { shouldExplainPermission(it.permission) } -> showRationale = true
            permissionRequested -> openAppSettings()
            else -> launcher.launch(ask)
        }
    }
    val openChat: (String, String) -> Unit = { id, name ->
        chatName = name
        chatId = id
    }
    val me = profile
    val hasName = me?.username?.isNotEmpty() == true
    val activeChat = chatId
    val livePeers = network.links.count { it.phase == LinkPhase.CONNECTED }
    val sosLive = model.demoSos.collectAsState().value != null
    // On the organizer phone the SOS tab is the HQ console: it lights up while anyone needs help.
    val organizer = me?.deviceId == SosDemo.adminId
    val hqInbox by model.organizerInbox.collectAsState()
    val hqStatus by model.hqStatus.collectAsState()
    val hqAlerts = if (organizer) organizerPeople(hqInbox).count { HqStatus.needsHelp(it, hqStatus) } else 0

    val openSos = { chatId = null; section = Section.SOS }
    BackHandler(enabled = activeChat != null || section == Section.SOS) {
        if (activeChat != null) chatId = null else section = Section.NEARBY
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Air.colors.paper)
            .safeDrawingPadding()
    ) {
        when {
            me == null -> Box(Modifier.fillMaxSize().padding(Gutter), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    AirPingMark(Modifier.size(40.dp), live = false)
                    storageError?.let { ErrorText(it) }
                }
            }
            !hasName && section != Section.SOS -> ProfileSetup(model::setName, storageError, openSos)
            else -> AnimatedContent(
                targetState = activeChat,
                transitionSpec = {
                    // Enter and leave along the same path: the chat arrives from the right
                    // and is dismissed to the right, the list underneath barely shifts.
                    val glide = spring<IntOffset>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
                    if (targetState != null) {
                        (slideInHorizontally(glide) { it } + fadeIn(tween(120))) togetherWith
                            (slideOutHorizontally(glide) { -it / 5 } + fadeOut(tween(220)))
                    } else {
                        ((slideInHorizontally(glide) { -it / 5 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(glide) { it } + fadeOut(tween(260, delayMillis = 60))))
                            .apply { targetContentZIndex = -1f }
                    }
                },
                label = "chat"
            ) { chat ->
                if (chat != null) {
                    ChatScreen(
                        model, chat, chatName,
                        network.links.any { it.peerId == chat && it.phase == LinkPhase.CONNECTED },
                        onBack = { chatId = null }
                    )
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Crossfade(section, Modifier.weight(1f), animationSpec = tween(180), label = "section") { current ->
                            when (current) {
                                Section.NEARBY -> NearbyScreen(
                                    network, missing.isNotEmpty(), requestPermissions, model::restartNearby,
                                    model.network::request, model.network::requestNext, model.network::disconnect, openChat
                                )
                                Section.CHATS -> ConversationsScreen(model, openChat) { section = Section.NEARBY }
                                Section.DIAGNOSTICS -> DiagnosticsScreen(me, network, permissions, radios, model.relaying.collectAsState().value)
                                Section.SOS -> SosScreen(model, hasName, missing.isNotEmpty(),
                                    openNearby = { section = Section.NEARBY })
                                Section.SETTINGS -> SettingsScreen(
                                    me, permissions, storageError, model::setName, openAppSettings, openSos
                                )
                            }
                        }
                        TabBar(
                            section, livePeers, sosLive || hqAlerts > 0,
                            labelFor = { if (organizer && it == Section.SOS) "HQ" else it.label }
                        ) { section = it }
                    }
                }
            }
        }
    }

    if (showRationale) {
        AirDialog(
            title = "Allow Nearby access",
            onDismiss = { showRationale = false },
            confirm = {
                InkButton("Continue", {
                    showRationale = false
                    launcher.launch(NearbyPermissions.requestList(permissions))
                })
            },
            dismiss = { QuietButton("Cancel", { showRationale = false }, color = Air.colors.mute) }
        ) {
            Text(
                "Android uses these permissions to find and connect to other devices over Bluetooth and Wi-Fi. AirPing does not collect GPS coordinates.",
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
        }
    }

    // Festival HQ links are accepted by the controller itself. A request from another
    // participant waits here for a person to say yes: nobody joins your phone without a tap.
    val asking = network.links.firstOrNull { it.phase == LinkPhase.VERIFY && it.incoming }
    if (asking != null) {
        AirDialog(
            title = "${asking.name} wants to connect",
            // Only the buttons decide: a stray tap outside must not turn a friend away.
            onDismiss = {},
            confirm = { InkButton("Accept", { model.network.decide(asking.endpointId, true) }) },
            dismiss = {
                QuietButton("Decline", { model.network.decide(asking.endpointId, false) }, color = Air.colors.mute)
            }
        ) {
            Text(
                "Accept to chat with ${asking.name} and relay each other's messages over Bluetooth and Wi-Fi. Festival HQ connects by itself.",
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
        }
    }
}

/**
 * Words, not icons. SOS is one tab away from anywhere and looks like its neighbours: an
 * emergency control that shouts all day stops being heard. The current tab is ink, the rest
 * recede. A green point means live: a verified peer on Nearby, an SOS in flight on SOS.
 */
@Composable
internal fun TabBar(
    selected: Section,
    livePeers: Int,
    sosLive: Boolean = false,
    labelFor: (Section) -> String = { it.label },
    onSelect: (Section) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().hairlineTop().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Section.entries.forEach { section ->
            val on = section == selected
            val color by animateColorAsState(if (on) Air.colors.ink else Air.colors.faint, label = "tab")
            Column(
                Modifier
                    .weight(1f)
                    .semantics { this.selected = on }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(section) }
                    .padding(top = 12.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    labelFor(section),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = color
                )
                Box(Modifier.height(4.dp), contentAlignment = Alignment.Center) {
                    if ((section == Section.NEARBY && livePeers > 0) || (section == Section.SOS && sosLive)) SignalDot(size = 4.dp)
                    else Spacer(Modifier.size(4.dp))
                }
            }
        }
    }
}
