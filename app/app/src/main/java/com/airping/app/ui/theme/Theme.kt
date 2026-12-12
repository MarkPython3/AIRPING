package com.airping.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors

// Dark only for now (Hackstage demo). To follow the system again: dark = isSystemInDarkTheme().
@Composable
fun AirPingTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val air = if (dark) DarkAir else LightAir
    // Material is mapped onto the same few values so stock pieces (dialogs, selection
    // handles) can't leak a tint the design doesn't own.
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = air.ink,
        onPrimary = air.paper,
        primaryContainer = air.fill,
        onPrimaryContainer = air.ink,
        secondary = air.mute,
        tertiary = air.signal,
        background = air.paper,
        onBackground = air.ink,
        surface = air.paper,
        onSurface = air.ink,
        surfaceVariant = air.fill,
        onSurfaceVariant = air.mute,
        surfaceContainerLowest = air.paper,
        surfaceContainerLow = air.paper,
        surfaceContainer = air.paper,
        surfaceContainerHigh = if (dark) air.fill else air.paper,
        surfaceContainerHighest = air.fill,
        surfaceTint = air.paper,
        outline = air.hairline,
        outlineVariant = air.hairline,
        error = air.danger,
        scrim = air.ink.copy(alpha = 0.4f)
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(28.dp)
        )
    ) {
        CompositionLocalProvider(
            LocalAirColors provides air,
            LocalContentColor provides air.ink,
            LocalIndication provides ripple(color = air.ink),
            LocalTextSelectionColors provides TextSelectionColors(air.signal, air.signal.copy(alpha = 0.25f)),
            content = content
        )
    }
}

object Air {
    val colors: AirColors
        @Composable @ReadOnlyComposable get() = LocalAirColors.current
}
