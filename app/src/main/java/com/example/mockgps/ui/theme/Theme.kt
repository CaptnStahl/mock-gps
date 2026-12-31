package com.example.mockgps.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val White = Color(0xFFFFFFFF)

private val CockpitColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = OnAccent,
    primaryContainer = AccentCyanDark,
    onPrimaryContainer = White,
    secondary = AccentGreen,
    onSecondary = OnAccent,
    secondaryContainer = CockpitSurfaceVariant,
    onSecondaryContainer = OnSurface,
    tertiary = AccentAmber,
    onTertiary = OnAccent,
    background = CockpitBackground,
    onBackground = OnBackground,
    surface = CockpitSurface,
    onSurface = OnSurface,
    surfaceVariant = CockpitSurfaceVariant,
    onSurfaceVariant = OnSurfaceMuted,
    surfaceContainer = CockpitSurface,
    surfaceContainerHigh = CockpitSurfaceElevated,
    surfaceContainerHighest = CockpitSurfaceVariant,
    outline = CockpitOutline,
    outlineVariant = CockpitOutline,
    error = AccentRed,
    onError = OnAccent
)

val CockpitTypography = Typography()

/** Dark, navigation-app style cockpit theme (Material 3). */
@Composable
fun MockGPSTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        typography = CockpitTypography,
        content = content
    )
}
