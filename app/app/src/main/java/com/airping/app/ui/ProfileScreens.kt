package com.airping.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.airping.app.data.UserIdentity
import com.airping.app.network.PermissionStatus
import com.airping.app.protocol.MessageCodec
import com.airping.app.ui.theme.Air

@Composable
internal fun ProfileSetup(save: (String) -> Unit, storageError: String?, openSos: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = 32.dp)
    ) {
        Spacer(Modifier.height(56.dp))
        AirPingMark(Modifier.size(56.dp))
        Spacer(Modifier.height(28.dp))
        Text("AirPing", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Messages that travel phone to phone.\nNo signal. No problem.",
            style = MaterialTheme.typography.bodyLarge,
            color = Air.colors.mute
        )
        Spacer(Modifier.height(96.dp))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            UsernameEditor(
                initial = "",
                label = "What should people nearby call you?",
                button = "Continue",
                save = save,
                wide = true
            )
            storageError?.let { ErrorText(it) }
        }
        Spacer(Modifier.height(32.dp))
        // Needs no profile: someone in trouble shouldn't have to sign up first.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Need help now?", style = MaterialTheme.typography.bodySmall, color = Air.colors.mute)
            Spacer(Modifier.width(8.dp))
            QuietButton("Emergency SOS", openSos)
        }
    }
}

@Composable
internal fun SettingsScreen(
    identity: UserIdentity,
    permissions: List<PermissionStatus>,
    error: String?,
    save: (String) -> Unit,
    openSettings: () -> Unit,
    openSos: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 32.dp)
    ) {
        PageTitle("Settings")

        GroupTitle("Name")
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            UsernameEditor(identity.username, "Your name, as nearby devices see it", "Save", save)
            Text(
                "Changing it restarts Nearby and drops current connections.",
                style = MaterialTheme.typography.bodySmall,
                color = Air.colors.mute
            )
            error?.let { ErrorText(it) }
        }

        GroupTitle("Permissions")
        permissions.forEach { Stat(it.label, if (it.granted) "Allowed" else "Missing", live = it.granted, warn = !it.granted) }
        QuietButton("Open Android settings", openSettings, Modifier.padding(top = 8.dp))

        GroupTitle("Emergency")
        QuietButton("Open SOS and gateway settings", openSos)

        GroupTitle("Privacy")
        Text(
            "Chat history lives on this phone. Every connection is checked with a code you compare in person. Relays can read chat messages. SOS details are encrypted to the event gateway and stored by the organizer system; organizer replies are authenticated. SOS does not include location.",
            style = MaterialTheme.typography.bodyMedium,
            color = Air.colors.mute
        )
    }
}

@Composable
private fun UsernameEditor(
    initial: String,
    label: String,
    button: String,
    save: (String) -> Unit,
    wide: Boolean = false
) {
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    val focus = LocalFocusManager.current
    val valid = MessageCodec.validName(name.trim()) && name.trim() != initial
    val submit = {
        if (valid) {
            save(name)
            focus.clearFocus()
        }
    }
    Field(
        value = name,
        onValueChange = { name = it.take(64) },
        label = label,
        placeholder = "Your name",
        hint = "1–32 characters",
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Words),
        keyboardActions = KeyboardActions(onDone = { submit() })
    )
    InkButton(button, submit, if (wide) Modifier.fillMaxWidth() else Modifier, enabled = valid)
}
