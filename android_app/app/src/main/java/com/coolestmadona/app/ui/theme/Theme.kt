package com.coolestmadona.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val DarkColorScheme = darkColorScheme(
    primary = AccentAmber,
    onPrimary = Color(0xFF1C1302),
    primaryContainer = AccentAmberDark,
    onPrimaryContainer = Color(0xFFFFDF9E),
    secondary = StatusReadyGreen,
    onSecondary = Color(0xFF05200F),
    secondaryContainer = StatusReadyGreenDark,
    onSecondaryContainer = Color(0xFFA7F3C0),
    error = StatusAlertRed,
    onError = Color(0xFFFFFFFF),
    errorContainer = StatusAlertRedDark,
    onErrorContainer = Color(0xFFFFB4B4),
    background = FieldBackgroundDark,
    onBackground = FieldOnSurfaceDark,
    surface = FieldSurfaceDark,
    onSurface = FieldOnSurfaceDark,
    surfaceVariant = FieldSurfaceVariantDark,
    onSurfaceVariant = FieldOnSurfaceMutedDark,
)

private val LightColorScheme = lightColorScheme(
    primary = AccentAmberLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF451A03),
    secondary = Color(0xFF15803D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCFCE7),
    onSecondaryContainer = Color(0xFF052E16),
    error = Color(0xFFB91C1C),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF450A0A),
    background = FieldBackgroundLight,
    onBackground = FieldOnSurfaceLight,
    surface = FieldSurfaceLight,
    onSurface = FieldOnSurfaceLight,
    surfaceVariant = FieldSurfaceVariantLight,
    onSurfaceVariant = FieldOnSurfaceMutedLight,
)

@Composable
fun CoolestmadonaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
