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
                    Column(Modifier.fillMaxSize()) {
                        QuietButton("Emergency SOS", openSos,
                            Modifier.align(Alignment.End).padding(horizontal = Gutter), color = Air.colors.danger)
                        Box(Modifier.weight(1f)) {
                            ChatScreen(
                                model, chat, chatName,
                                network.links.any { it.peerId == chat && it.phase == LinkPhase.CONNECTED },
                                onBack = { chatId = null }
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Crossfade(section, Modifier.weight(1f), animationSpec = tween(180), label = "section") { current ->
                            when (current) {
                                Section.NEARBY -> NearbyScreen(
                                    network, missing.isNotEmpty(), requestPermissions, model::restartNearby,
                                    model.network::request, model.network::requestNext, model.network::disconnect, openChat
                                )
                                Section.CHATS -> ConversationsScreen(model, openChat) { section = Section.NEARBY }
                                Section.DIAGNOSTICS -> DiagnosticsScreen(me, network, permissions, radios)
                                Section.SOS -> SosScreen(model, hasName, missing.isNotEmpty(),
                                    openNearby = { section = Section.NEARBY })
                                Section.SETTINGS -> SettingsScreen(
                                    me, permissions, storageError, model::setName, openAppSettings, openSos
                                )
                            }
                        }
                        TabBar(section, livePeers) { section = it }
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

    val verify = network.links.firstOrNull { it.phase == LinkPhase.VERIFY }
    if (verify != null) {
        AirDialog(
            title = if (verify.incoming) "Connect with ${verify.name}?" else "Verify ${verify.name}",
            // A stray tap outside the dialog must not reject the pairing. Reject is explicit.
            onDismiss = {},
            confirm = { InkButton("Codes match", { model.network.decide(verify.endpointId, true) }) },
            dismiss = {
                QuietButton("Reject", { model.network.decide(verify.endpointId, false) }, color = Air.colors.mute)
            }
        ) {
            Text(
                "Both phones should show the same code. Each person must accept. This link can also carry messages for other AirPing devices.",
                style = MaterialTheme.typography.bodyMedium,
                color = Air.colors.mute
            )
            Text(
                verify.digits.orEmpty().toCharArray().joinToString(" "),
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                style = Mono.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Named destinations keep SOS directly accessible. The current one is ink,
 * the rest recede. A green point on Nearby says a verified peer is connected right now.
 */
@Composable
internal fun TabBar(selected: Section, livePeers: Int, onSelect: (Section) -> Unit) {
    Row(
        Modifier.fillMaxWidth().hairlineTop().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Section.entries.forEach { section ->
            val on = section == selected
            val color by animateColorAsState(if (section == Section.SOS) Air.colors.danger else if (on) Air.colors.ink else Air.colors.mute, label = "tab")
            Column(
                Modifier
                    .weight(1f)
                    .semantics { this.selected = on }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(section) }
                    .background(if (section == Section.SOS) Air.colors.fill else Air.colors.paper)
                    .padding(top = 12.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    section.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (on || section == Section.SOS) FontWeight.SemiBold else FontWeight.Medium,
                    color = color
                )
                Box(Modifier.height(4.dp), contentAlignment = Alignment.Center) {
                    if (section == Section.NEARBY && livePeers > 0) SignalDot(size = 4.dp)
                    else Spacer(Modifier.size(4.dp))
                }
            }
        }
    }
}
