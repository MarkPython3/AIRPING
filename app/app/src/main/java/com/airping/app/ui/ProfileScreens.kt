
package com.airping.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.airping.app.data.UserIdentity
import com.airping.app.network.PermissionStatus
import com.airping.app.protocol.MessageCodec

@Composable
internal fun ProfileSetup(save: (String) -> Unit, storageError: String?, openSos: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PageTitle("AirPing", "No signal. No problem.")
        TextButton(onClick = openSos) { Text("Emergency SOS") }
        Panel {
            GroupTitle("Choose a username")
            Text("People nearby will see this name when they find your device.")
            UsernameEditor("", "Continue", save)
            storageError?.let { ErrorText(it) }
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PageTitle("Settings", "Manage how AirPing appears to nearby devices.")
        Panel {
            GroupTitle("Profile")
            UsernameEditor(identity.username, "Save name", save)
            Text(
                "Saving a new name restarts Nearby and disconnects current peers.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            error?.let { ErrorText(it) }
        }
        Panel {
            GroupTitle("Permissions")
            permissions.forEach { Text("${it.label} · ${if (it.granted) "Allowed" else "Missing"}") }
            TextButton(onClick = openSettings) { Text("Open Android app settings") }
        }
        Panel {
            GroupTitle("Emergency SOS")
            TextButton(onClick = openSos) { Text("Open SOS and gateway settings") }
        }
        Panel {
            GroupTitle("About offline chat")
            Text("Conversation history is stored on this device. Nearby verifies connections with a code. Chat messages can be read by devices that relay them.")
        }
    }
}

@Composable
private fun UsernameEditor(initial: String, button: String, save: (String) -> Unit) {
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    val focus = LocalFocusManager.current
    val valid = MessageCodec.validName(name.trim()) && name.trim() != initial
    val submit = {
        if (valid) {
            save(name)
            focus.clearFocus()
        }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(64) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Username") },
        supportingText = { Text("Use 1–32 characters on one line.") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() })
    )
    Button(onClick = submit, enabled = valid) { Text(button) }
}
