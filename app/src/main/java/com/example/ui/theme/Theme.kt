package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import com.example.model.MonetColorSource

val LocalIsDarkTheme = compositionLocalOf { true }
val LocalPureBlack = compositionLocalOf { false }
val LocalAppFontFamily = compositionLocalOf<FontFamily?> { null }
val LocalLyricFontFamily = compositionLocalOf<FontFamily?> { null }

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

private val YunmuLightColorScheme = lightColorScheme(
    primary = LightPrimaryCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F3F5),
    onPrimaryContainer = Color(0xFF043B40),
    secondary = LightSecondaryViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECE6FF),
    onSecondaryContainer = Color(0xFF2B146B),
    tertiary = Color(0xFFB86B14),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = OnLight,
    surface = LightSurface,
    onSurface = OnLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightMutedSlate,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightBg,
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = LightSurfaceHigh,
    outline = LightOutline,
    outlineVariant = LightSubtleOutline,
    error = LightCoral,
    onError = Color.White,
)

internal fun buildCoverColorScheme(
    coverColors: ExtractedCoverColors?,
    darkTheme: Boolean,
    fallbackPrimary: Color? = null,
    fallbackSecondary: Color? = null,
): ColorScheme {
    val coverPalette = if (coverColors != null) {
        com.example.model.LyricStylePresets.resolve(
            com.example.model.LyricPresetId.COVER_DYNAMIC,
            coverColors,
            isDark = darkTheme,
        )
    } else {
        null
    }
    val seedPrimary = coverPalette?.activeStart
        ?: fallbackPrimary
        ?: return if (darkTheme) YunmuDarkColorScheme else YunmuLightColorScheme
    val seedSecondary = coverPalette?.activeEnd
        ?: fallbackSecondary
        ?: if (darkTheme) AuroraViolet else LightSecondaryViolet
    val seedTertiary = coverPalette?.glowColor ?: fallbackSecondary ?: WarmAmber

    val pHsv = CoverPaletteExtractor.rgbToHsv(seedPrimary.red, seedPrimary.green, seedPrimary.blue)
    val sHsv = CoverPaletteExtractor.rgbToHsv(seedSecondary.red, seedSecondary.green, seedSecondary.blue)
    val tHsv = CoverPaletteExtractor.rgbToHsv(seedTertiary.red, seedTertiary.green, seedTertiary.blue)

    val pHue = pHsv[0]
    val sHue = if (sHsv[1] > 0.08f) sHsv[0] else (pHue + 38f) % 360f
    val tHue = if (tHsv[1] > 0.08f) tHsv[0] else (pHue + 72f) % 360f
    val satScale = if (pHsv[1] < 0.08f) 0.16f else 1f

    return if (darkTheme) {
        darkColorScheme(
            primary = CoverPaletteExtractor.hsvToColor(pHue, (0.42f * satScale).coerceIn(0.08f, 0.48f), 0.94f),
            onPrimary = CoverPaletteExtractor.hsvToColor(pHue, (0.68f * satScale).coerceIn(0.10f, 0.72f), 0.18f),
            primaryContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.50f * satScale).coerceIn(0.08f, 0.56f), 0.28f),
            onPrimaryContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.24f * satScale).coerceIn(0.06f, 0.30f), 0.96f),
            secondary = CoverPaletteExtractor.hsvToColor(sHue, (0.36f * satScale).coerceIn(0.08f, 0.42f), 0.88f),
            onSecondary = CoverPaletteExtractor.hsvToColor(sHue, (0.62f * satScale).coerceIn(0.10f, 0.68f), 0.18f),
            secondaryContainer = CoverPaletteExtractor.hsvToColor(sHue, (0.42f * satScale).coerceIn(0.08f, 0.48f), 0.25f),
            onSecondaryContainer = CoverPaletteExtractor.hsvToColor(sHue, (0.22f * satScale).coerceIn(0.06f, 0.28f), 0.94f),
            tertiary = CoverPaletteExtractor.hsvToColor(tHue, (0.38f * satScale).coerceIn(0.08f, 0.44f), 0.88f),
            onTertiary = CoverPaletteExtractor.hsvToColor(tHue, (0.64f * satScale).coerceIn(0.10f, 0.70f), 0.18f),
            tertiaryContainer = CoverPaletteExtractor.hsvToColor(tHue, (0.42f * satScale).coerceIn(0.08f, 0.48f), 0.26f),
            onTertiaryContainer = CoverPaletteExtractor.hsvToColor(tHue, (0.22f * satScale).coerceIn(0.06f, 0.28f), 0.94f),
            background = CoverPaletteExtractor.hsvToColor(pHue, (0.28f * satScale).coerceIn(0.05f, 0.32f), 0.08f),
            onBackground = OnObsidian,
            surface = CoverPaletteExtractor.hsvToColor(pHue, (0.24f * satScale).coerceIn(0.05f, 0.28f), 0.10f),
            onSurface = OnObsidian,
            surfaceVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.22f * satScale).coerceIn(0.05f, 0.26f), 0.15f),
            onSurfaceVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.14f * satScale).coerceIn(0.03f, 0.18f), 0.76f),
            surfaceContainerLowest = CoverPaletteExtractor.hsvToColor(pHue, (0.28f * satScale).coerceIn(0.05f, 0.32f), 0.07f),
            surfaceContainerLow = CoverPaletteExtractor.hsvToColor(pHue, (0.24f * satScale).coerceIn(0.05f, 0.28f), 0.10f),
            surfaceContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.22f * satScale).coerceIn(0.05f, 0.26f), 0.13f),
            surfaceContainerHigh = CoverPaletteExtractor.hsvToColor(pHue, (0.22f * satScale).coerceIn(0.05f, 0.26f), 0.17f),
            outline = CoverPaletteExtractor.hsvToColor(pHue, (0.18f * satScale).coerceIn(0.04f, 0.22f), 0.42f),
            outlineVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.18f * satScale).coerceIn(0.04f, 0.22f), 0.22f),
            error = SoftCoral,
            onError = ObsidianBg,
        )
    } else {
        lightColorScheme(
            primary = CoverPaletteExtractor.hsvToColor(pHue, (0.68f * satScale).coerceIn(0.12f, 0.74f), 0.50f),
            onPrimary = Color.White,
            primaryContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.20f * satScale).coerceIn(0.06f, 0.26f), 0.94f),
            onPrimaryContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.72f * satScale).coerceIn(0.12f, 0.78f), 0.22f),
            secondary = CoverPaletteExtractor.hsvToColor(sHue, (0.56f * satScale).coerceIn(0.12f, 0.62f), 0.52f),
            onSecondary = Color.White,
            secondaryContainer = CoverPaletteExtractor.hsvToColor(sHue, (0.18f * satScale).coerceIn(0.06f, 0.24f), 0.94f),
            onSecondaryContainer = CoverPaletteExtractor.hsvToColor(sHue, (0.66f * satScale).coerceIn(0.12f, 0.72f), 0.24f),
            tertiary = CoverPaletteExtractor.hsvToColor(tHue, (0.58f * satScale).coerceIn(0.12f, 0.64f), 0.48f),
            onTertiary = Color.White,
            tertiaryContainer = CoverPaletteExtractor.hsvToColor(tHue, (0.18f * satScale).coerceIn(0.06f, 0.24f), 0.94f),
            onTertiaryContainer = CoverPaletteExtractor.hsvToColor(tHue, (0.66f * satScale).coerceIn(0.12f, 0.72f), 0.22f),
            background = CoverPaletteExtractor.hsvToColor(pHue, (0.05f * satScale).coerceIn(0.01f, 0.06f), 0.98f),
            onBackground = OnLight,
            surface = CoverPaletteExtractor.hsvToColor(pHue, (0.03f * satScale).coerceIn(0.01f, 0.04f), 0.99f),
            onSurface = OnLight,
            surfaceVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.08f * satScale).coerceIn(0.02f, 0.10f), 0.92f),
            onSurfaceVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.18f * satScale).coerceIn(0.04f, 0.22f), 0.34f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = CoverPaletteExtractor.hsvToColor(pHue, (0.04f * satScale).coerceIn(0.01f, 0.05f), 0.97f),
            surfaceContainer = CoverPaletteExtractor.hsvToColor(pHue, (0.07f * satScale).coerceIn(0.02f, 0.09f), 0.94f),
            surfaceContainerHigh = CoverPaletteExtractor.hsvToColor(pHue, (0.09f * satScale).coerceIn(0.02f, 0.12f), 0.91f),
            outline = CoverPaletteExtractor.hsvToColor(pHue, (0.16f * satScale).coerceIn(0.04f, 0.20f), 0.52f),
            outlineVariant = CoverPaletteExtractor.hsvToColor(pHue, (0.10f * satScale).coerceIn(0.02f, 0.14f), 0.82f),
            error = LightCoral,
            onError = Color.White,
        )
    }
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

internal fun ensureAccessibleColorScheme(
    scheme: ColorScheme,
    darkTheme: Boolean,
): ColorScheme {
    val bg = scheme.background
    val surface = scheme.surface
    val surfaceHigh = scheme.surfaceContainerHigh

    val onBg = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onBackground,
        background = bg,
        minContrast = 9.0,
        preferLight = darkTheme,
    )
    val onSurf = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onSurface,
        background = surface,
        minContrast = 9.0,
        preferLight = darkTheme,
    )
    val onSurfVarVsSurface = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onSurfaceVariant,
        background = surface,
        minContrast = 5.5,
        preferLight = darkTheme,
    )
    val onSurfVar = CoverPaletteExtractor.ensureReadableForeground(
        foreground = onSurfVarVsSurface,
        background = surfaceHigh,
        minContrast = 5.0,
        preferLight = darkTheme,
    )

    val primary = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.primary,
        background = surfaceHigh,
        minContrast = 4.6,
        preferLight = darkTheme,
    )
    val secondary = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.secondary,
        background = surfaceHigh,
        minContrast = 4.5,
        preferLight = darkTheme,
    )
    val tertiary = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.tertiary,
        background = surfaceHigh,
        minContrast = 4.5,
        preferLight = darkTheme,
    )

    val onPrimary = CoverPaletteExtractor.ensureBestOnColor(scheme.onPrimary, primary, minContrast = 4.8)
    val onSecondary = CoverPaletteExtractor.ensureBestOnColor(scheme.onSecondary, secondary, minContrast = 4.8)
    val onTertiary = CoverPaletteExtractor.ensureBestOnColor(scheme.onTertiary, tertiary, minContrast = 4.8)

    val onPrimaryContainer = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onPrimaryContainer,
        background = scheme.primaryContainer,
        minContrast = 5.5,
        preferLight = darkTheme,
    )
    val onSecondaryContainer = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onSecondaryContainer,
        background = scheme.secondaryContainer,
        minContrast = 5.5,
        preferLight = darkTheme,
    )
    val onTertiaryContainer = CoverPaletteExtractor.ensureReadableForeground(
        foreground = scheme.onTertiaryContainer,
        background = scheme.tertiaryContainer,
        minContrast = 5.5,
        preferLight = darkTheme,
    )
    val onError = CoverPaletteExtractor.ensureBestOnColor(scheme.onError, scheme.error, minContrast = 4.8)

    return scheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        onTertiaryContainer = onTertiaryContainer,
        onBackground = onBg,
        onSurface = onSurf,
        onSurfaceVariant = onSurfVar,
        onError = onError,
    )
}

internal fun applyPureBlackSurface(scheme: ColorScheme): ColorScheme {
    return scheme.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0A0A0A),
        surfaceContainer = Color(0xFF101010),
        surfaceContainerHigh = Color(0xFF161616),
    )
}

@Composable
fun YunmuTheme(
    darkTheme: Boolean = true,
    pureBlack: Boolean = false,
    monetEnabled: Boolean = false,
    monetSource: MonetColorSource = MonetColorSource.WALLPAPER,
    coverColors: ExtractedCoverColors? = null,
    coverAccentFallback: Color? = null,
    coverSecondaryFallback: Color? = null,
    fontConfig: GlobalFontConfig = GlobalFontConfig(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectivePureBlack = darkTheme && pureBlack
    val scheme = remember(
        darkTheme,
        effectivePureBlack,
        monetEnabled,
        monetSource,
        coverColors,
        coverAccentFallback,
        coverSecondaryFallback,
        context,
    ) {
        val baseScheme = when {
            monetEnabled && monetSource == MonetColorSource.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val raw = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                ensureAccessibleColorScheme(raw, darkTheme = darkTheme)
            }
            monetEnabled && monetSource == MonetColorSource.COVER -> {
                ensureAccessibleColorScheme(
                    buildCoverColorScheme(
                        coverColors = coverColors,
                        darkTheme = darkTheme,
                        fallbackPrimary = coverAccentFallback,
                        fallbackSecondary = coverSecondaryFallback,
                    ),
                    darkTheme = darkTheme,
                )
            }
            darkTheme -> YunmuDarkColorScheme
            else -> YunmuLightColorScheme
        }
        if (effectivePureBlack) applyPureBlackSurface(baseScheme) else baseScheme
    }
    val resolvedFontFamily = remember(fontConfig) {
        GlobalFontManager.buildFontFamily(fontConfig)
    }
    val resolvedLyricFontFamily = remember(
        fontConfig.mode,
        fontConfig.customFontPath,
        fontConfig.customFontIsVariable,
        fontConfig.customFontWghtMin,
        fontConfig.customFontWghtDefault,
        fontConfig.customFontWghtMax,
        resolvedFontFamily,
    ) {
        if (fontConfig.mode == GlobalFontMode.CUSTOM && fontConfig.customFontIsVariable) {
            GlobalFontManager.buildFontFamily(
                config = fontConfig,
                overrideWeight = fontConfig.effectiveDefaultWeight,
            )
        } else {
            resolvedFontFamily
        }
    }
    val resolvedTypography = remember(fontConfig, resolvedFontFamily) {
        GlobalFontManager.buildAppTypography(fontConfig, resolvedFontFamily)
    }
    CompositionLocalProvider(
        LocalIsDarkTheme provides darkTheme,
        LocalPureBlack provides effectivePureBlack,
        LocalAppFontFamily provides resolvedFontFamily,
        LocalLyricFontFamily provides resolvedLyricFontFamily,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = resolvedTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
