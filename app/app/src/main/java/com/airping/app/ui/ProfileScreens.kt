package com.airping.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.airping.app.R
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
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
import com.airping.app.sos.SosDemo
import com.airping.app.ui.theme.Air

@Composable
internal fun ProfileSetup(save: (String) -> Unit, storageError: String?, openSos: () -> Unit) {
    // A short staged rise: mark, name, promise, then the field. The mark's point turns green
    // as the last piece lands, the app's one sign of life.
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(1100, easing = LinearEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxHeight
        if (Air.colors.dark) WelcomeBackdrop()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = 32.dp)
        ) {
            Spacer(Modifier.height((room * 0.07f).coerceIn(24.dp, 72.dp)))
            AirPingMark(Modifier.size(56.dp).stagger(shown, 0), live = shown.value > 0.7f)
            Spacer(Modifier.height(28.dp))
            Text("AirPing", style = MaterialTheme.typography.displaySmall, modifier = Modifier.stagger(shown, 1))
            Spacer(Modifier.height(8.dp))
            Text(
                "Messages that travel phone to phone.\nNo signal. No problem.",
                style = MaterialTheme.typography.bodyLarge,
                color = Air.colors.mute,
                modifier = Modifier.stagger(shown, 2)
            )
            // Pushes the field toward the thumb on tall phones without breaking the scroll.
            Spacer(Modifier.height((room * 0.16f).coerceIn(48.dp, 160.dp)))
            Column(Modifier.stagger(shown, 3), verticalArrangement = Arrangement.spacedBy(20.dp)) {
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
            Row(Modifier.stagger(shown, 4), verticalAlignment = Alignment.CenterVertically) {
                Text("Need help now?", style = MaterialTheme.typography.bodySmall, color = Air.colors.mute)
                Spacer(Modifier.width(8.dp))
                QuietButton("Emergency SOS", openSos)
            }
        }
    }
}

/**
 * A night crowd seen from above, every phone a point of light joined into a mesh (Higgsfield
 * still, the same one the pitch uses). It fades in under the staged rise and drifts very
 * slowly, so the first screen already shows what the app does. The scrim keeps the name and
 * the field fully legible; the system animator scale (Remove animations) stills the drift.
 */
@Composable
private fun WelcomeBackdrop() {
    val drift = rememberInfiniteTransition(label = "welcome drift")
    val scale by drift.animateFloat(
        initialValue = 1.04f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "welcome scale"
    )
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(1800, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.welcome_crowd),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, 0.7f),
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = appear.value * 0.8f
            }
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.4f to Color.Black.copy(alpha = 0.15f),
                    0.62f to Color.Black.copy(alpha = 0.72f),
                    1f to Color.Black
                )
            )
        )
    }
}

/** Element [index] of a staged entrance: fades and rises 16dp, starting 120ms after the one before. */
private fun Modifier.stagger(progress: Animatable<Float, *>, index: Int) = graphicsLayer {
    val linear = ((progress.value - index * 0.11f) / 0.45f).coerceIn(0f, 1f)
    val p = FastOutSlowInEasing.transform(linear)
    alpha = p
    translationY = (1f - p) * 16.dp.toPx()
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
        QuietButton("Open Emergency SOS", openSos)

        GroupTitle("Privacy")
        Text(
            "Chat history lives on this phone. Messages hop phone to phone over Bluetooth and Wi-Fi, and phones that relay them can read them.\n\nThis is a demo build: Festival HQ connects to nearby phones by itself; to connect with a friend, tap Connect on Nearby and they accept. An SOS travels as a mesh message to the organizer phone (${SosDemo.ADMIN_NAME}), which posts it to the event dashboard. SOS does not include your location.",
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
        hint = "Shown to phones nearby · 1–32 characters",
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Words),
        keyboardActions = KeyboardActions(onDone = { submit() })
    )
    InkButton(button, submit, if (wide) Modifier.fillMaxWidth() else Modifier, enabled = valid)
}
