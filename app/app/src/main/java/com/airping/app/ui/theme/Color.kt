package com.airping.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Ink on paper. Every surface is black or white. Hierarchy comes from type weight, grey
 * steps and hairlines, never from tinted cards. Green has exactly one meaning: a live
 * signal (scanning, verified, connected, delivered). If something is green, it is alive.
 */
@Immutable
data class AirColors(
    val paper: Color,      // background
    val ink: Color,        // primary text, primary buttons
    val mute: Color,       // secondary text
    val faint: Color,      // tertiary text, disabled
    val hairline: Color,   // dividers, outlines
    val fill: Color,       // incoming bubbles, input wells
    val signal: Color,     // the one green
    val danger: Color,
    val dark: Boolean
)

internal val LightAir = AirColors(
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF0B0B0C),
    mute = Color(0xFF6B6B70),
    faint = Color(0xFFA6A6AB),
    hairline = Color(0xFFE6E6E8),
    fill = Color(0xFFF4F4F5),
    signal = Color(0xFF13894A),
    danger = Color(0xFFC4321F),
    dark = false
)

internal val DarkAir = AirColors(
    paper = Color(0xFF000000),
    ink = Color(0xFFF5F5F6),
    mute = Color(0xFF8E8E93),
    faint = Color(0xFF55555A),
    hairline = Color(0xFF232325),
    fill = Color(0xFF141415),
    signal = Color(0xFF4FD787),
    danger = Color(0xFFFF6B57),
    dark = true
)

val LocalAirColors = staticCompositionLocalOf { LightAir }
