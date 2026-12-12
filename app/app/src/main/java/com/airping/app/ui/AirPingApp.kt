
package com.airping.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airping.app.AirPingViewModel
import com.airping.app.network.LinkPhase
import com.airping.app.network.NearbyPermissions

private enum class Section(val label: String) {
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

    BackHandler(enabled = activeChat != null) { chatId = null }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (activeChat == null && (hasName || (me != null && section == Section.SOS))) {
                BottomNavigation(section) { section = it }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()) {
            when {
                me == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(storageError ?: "Opening AirPing…")
                }
                section == Section.SOS -> SosScreen(
                    model,
                    hasName = hasName,
                    permissionsMissing = missing.isNotEmpty(),
                    openNearby = { section = Section.NEARBY }
                )
                !hasName -> ProfileSetup(model::setName, storageError) { section = Section.SOS }
                activeChat != null -> ChatScreen(
                    model, activeChat, chatName,
                    network.links.any { it.peerId == activeChat && it.phase == LinkPhase.CONNECTED },
                    onBack = { chatId = null }
                )
                else -> when (section) {
                    Section.NEARBY -> NearbyScreen(
                        network, missing.isNotEmpty(), requestPermissions, model::restartNearby,
                        model.network::request, model.network::requestNext, model.network::disconnect, openChat
                    )
                    Section.CHATS -> ConversationsScreen(model, openChat) { section = Section.NEARBY }
                    Section.DIAGNOSTICS -> DiagnosticsScreen(me, network, permissions, radios)
                    Section.SOS -> Unit
                    Section.SETTINGS -> SettingsScreen(
                        me, permissions, storageError, model::setName, openAppSettings,
                        openSos = { section = Section.SOS }
                    )
                }
            }
        }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text("Allow Nearby access") },
            text = { Text("Android uses these permissions to find and connect to other devices over Bluetooth and Wi-Fi. AirPing does not collect GPS coordinates.") },
            confirmButton = {
                Button(onClick = {
                    showRationale = false
                    launcher.launch(NearbyPermissions.requestList(permissions))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false }) { Text("Cancel") } }
        )
    }

    val verify = network.links.firstOrNull { it.phase == LinkPhase.VERIFY }
    if (verify != null) {
        AlertDialog(
            // A stray tap outside the dialog must not reject the pairing. Reject is explicit.
            onDismissRequest = {},
            title = { Text(if (verify.incoming) "Connect with ${verify.name}?" else "Verify ${verify.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Check that both phones show the same code. Each person must accept. This link can also carry messages for other AirPing devices.")
                    Text(
                        verify.digits.orEmpty(),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(onClick = { model.network.decide(verify.endpointId, true) }) { Text("Codes match") }
            },
            dismissButton = {
                TextButton(onClick = { model.network.decide(verify.endpointId, false) }) { Text("Reject") }
            }
        )
    }
}

@Composable
private fun BottomNavigation(selected: Section, onSelect: (Section) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Section.entries.forEach { section ->
                TextButton(
                    onClick = { onSelect(section) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = if (selected == section) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                        contentColor = if (selected == section) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp)
                ) { Text(section.label, maxLines = 1) }
            }
        }
    }
}
