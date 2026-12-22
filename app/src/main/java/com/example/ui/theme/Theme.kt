package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val YunmuDarkColorScheme = darkColorScheme(
    primary = AuroraCyan,
    onPrimary = OnAurora,
    primaryContainer = ObsidianSurfaceHigh,
    onPrimaryContainer = AuroraCyan,
    secondary = AuroraViolet,
    onSecondary = OnViolet,
    secondaryContainer = ObsidianSurfaceVariant,
    onSecondaryContainer = SoftIvory,
    tertiary = WarmAmber,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = OnObsidian,
    surface = ObsidianSurface,
    onSurface = OnObsidian,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = SubtleWhite,
    error = SoftCoral,
    onError = ObsidianBg,
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun YunmuTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = YunmuDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
