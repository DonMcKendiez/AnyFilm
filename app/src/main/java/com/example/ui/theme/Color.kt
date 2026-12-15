package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

// Samsung Galaxy One UI 6/7 Blue Palette
val OneUiBlueLight = Color(0xFF0381FE)
val OneUiBlueDark = Color(0xFF1278FF)
val OneUiBlue = OneUiBlueLight
val OneUiDeepBlue = Color(0xFF0057D9)
val OneUiCyanAccent = Color(0xFF28B8E8)
val OneUiCyan = OneUiCyanAccent
val CoralRed = Color(0xFFFF454F)
val OneUiMagentaAccent = Color(0xFFB92BFF)
val PrimeGoldBadge = Color(0xFFF5C518)

// One UI Light Surfaces
val OneUiLightBackground = Color(0xFFF2F3F7)
val OneUiLightSurface = Color(0xFFFFFFFF)
val OneUiLightSurfaceVariant = Color(0xFFE8ECF4)
val OneUiLightTextPrimary = Color(0xFF0B0D14)
val OneUiLightTextSecondary = Color(0xFF5B6270)

// PrimeVision Deep Obsidian-Slate Dark Surfaces
val OneUiDarkBackground = Color(0xFF081014)
val OneUiDarkSurface = Color(0xFF0F1A20)
val OneUiDarkSurfaceVariant = Color(0xFF17252C)
val OneUiDarkTextPrimary = Color(0xFFF7F8FA)
val OneUiDarkTextSecondary = Color(0xFF9BA8B4)

// Glassy Surface & Border Helpers
val PrimeGlassDark = Color(0xCC111E25)
val PrimeGlassPillDark = Color(0x99182830)
val PrimeGlassBorder = Color(0x26FFFFFF)

// Adaptive Semantic Tokens bridging screens seamlessly into PrimeVision x One UI Blue
val ObsidianDark: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.background

val ObsidianCard: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.surface

val CinematicRed: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.primary

val CrimsonRed: Color
    @Composable
    @ReadOnlyComposable
    get() = OneUiDeepBlue

val AccentAmber: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.tertiary

val TextPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onBackground

val TextSecondary: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurfaceVariant

// Legacy compatibility
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)
