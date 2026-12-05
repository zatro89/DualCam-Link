package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CinemaDarkColorScheme = darkColorScheme(
    primary = LinkEmerald,
    onPrimary = ObsidianBlack,
    primaryContainer = LinkEmeraldDark,
    onPrimaryContainer = TungstenWhite,
    secondary = MonitorAmber,
    onSecondary = ObsidianBlack,
    secondaryContainer = SlateSurfaceElevated,
    onSecondaryContainer = MonitorAmber,
    tertiary = FocusCyan,
    onTertiary = ObsidianBlack,
    error = RecordCrimson,
    onError = TungstenWhite,
    errorContainer = RecordCrimsonDark,
    onErrorContainer = TungstenWhite,
    background = ObsidianBlack,
    onBackground = TungstenWhite,
    surface = CarbonSurface,
    onSurface = TungstenWhite,
    surfaceVariant = SlateSurfaceElevated,
    onSurfaceVariant = CoolSilver,
    outline = GraphiteBorder,
    outlineVariant = MutedSteel,
)

@Composable
fun DualCamTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CinemaDarkColorScheme,
        typography = Typography,
        content = content
    )
}
