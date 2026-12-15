package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val OneUiDarkColorScheme = darkColorScheme(
    primary = OneUiBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A2E5C),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = OneUiDarkSurface,
    onSecondary = OneUiDarkTextPrimary,
    secondaryContainer = OneUiDarkSurfaceVariant,
    onSecondaryContainer = OneUiDarkTextPrimary,
    background = OneUiDarkBackground,
    onBackground = OneUiDarkTextPrimary,
    surface = OneUiDarkSurface,
    onSurface = OneUiDarkTextPrimary,
    tertiary = OneUiCyanAccent,
    onTertiary = Color.White,
    surfaceVariant = OneUiDarkSurfaceVariant,
    onSurfaceVariant = OneUiDarkTextSecondary,
    outline = Color(0xFF22353E)
)

private val OneUiLightColorScheme = lightColorScheme(
    primary = OneUiBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF002B66),
    secondary = OneUiLightSurface,
    onSecondary = OneUiLightTextPrimary,
    secondaryContainer = OneUiLightSurfaceVariant,
    onSecondaryContainer = OneUiLightTextPrimary,
    background = OneUiLightBackground,
    onBackground = OneUiLightTextPrimary,
    surface = OneUiLightSurface,
    onSurface = OneUiLightTextPrimary,
    tertiary = OneUiDeepBlue,
    onTertiary = Color.White,
    surfaceVariant = OneUiLightSurfaceVariant,
    onSurfaceVariant = OneUiLightTextSecondary,
    outline = Color(0xFFD5DAE5)
)

val OneUiShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) OneUiDarkColorScheme else OneUiLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = OneUiShapes,
        content = content
    )
}
