
package com.airping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AirPingColors = darkColorScheme(
    primary = Color(0xFF62E5BC),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF12392F),
    onPrimaryContainer = Color(0xFFB2F7E0),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFF0F6FC),
    surface = Color(0xFF161B22),
    surfaceContainer = Color(0xFF161B22),
    surfaceContainerHigh = Color(0xFF202833),
    onSurface = Color(0xFFF0F6FC),
    onSurfaceVariant = Color(0xFF8B949E),
    outline = Color(0xFF72808E),
    outlineVariant = Color(0xFF313D48),
    error = Color(0xFFFFB4AB)
)

@Composable
fun AirPingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AirPingColors, typography = Typography, content = content)
}
