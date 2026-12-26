package com.example

import com.example.ui.theme.CoverPaletteExtractor
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPaletteExtractorTest {

    @Test
    fun extractFromArgbPixels_dimsBrightAuraAndKeepsLyricAccentReadable() {
        val brightPixels = IntArray(400) { idx ->
            when {
                idx < 250 -> 0xFF0A24C4.toInt() // Deep saturated blue
                else -> 0xFFFF2255.toInt()      // Bright neon pink-red
            }
        }

        val colors = CoverPaletteExtractor.extractFromArgbPixels(brightPixels)

        // Dark-mode aura must be dimmed so it is never glaring
        val primaryHsv = CoverPaletteExtractor.rgbToHsv(
            colors.auraPrimary.red,
            colors.auraPrimary.green,
            colors.auraPrimary.blue,
        )
        assertTrue("Expected dimmed aura value <= 0.43, got ${primaryHsv[2]}", primaryHsv[2] <= 0.43f)
        assertTrue("Expected restrained aura saturation <= 0.57, got ${primaryHsv[1]}", primaryHsv[1] <= 0.57f)

        // Active lyric accent must maintain high WCAG contrast against dark ambient backdrop
        val contrast = CoverPaletteExtractor.contrastWithBackdrop(colors.readableLyricAccent)
        assertTrue("Expected readable lyric contrast >= 7.2, got $contrast", contrast >= 7.2)
    }

    @Test
    fun extractFromArgbPixels_handlesBlindingWhiteAndPureBlackCoversGracefully() {
        val whitePixels = IntArray(400) { 0xFFFFFFFF.toInt() }
        val whiteExtracted = CoverPaletteExtractor.extractFromArgbPixels(whitePixels)
        val whiteAuraHsv = CoverPaletteExtractor.rgbToHsv(
            whiteExtracted.auraPrimary.red,
            whiteExtracted.auraPrimary.green,
            whiteExtracted.auraPrimary.blue,
        )
        assertTrue("White cover aura must be dimmed <= 0.35, got ${whiteAuraHsv[2]}", whiteAuraHsv[2] <= 0.35f)
        assertTrue(CoverPaletteExtractor.contrastWithBackdrop(whiteExtracted.readableLyricAccent) >= 7.2)

        val blackPixels = IntArray(400) { 0xFF060606.toInt() }
        val blackExtracted = CoverPaletteExtractor.extractFromArgbPixels(blackPixels)
        assertTrue(CoverPaletteExtractor.contrastWithBackdrop(blackExtracted.readableLyricAccent) >= 7.2)
    }

    @Test
    fun ensureReadableLyricAccent_liftsDeepCrimsonAndIndigoToClearReadability() {
        val liftedRed = CoverPaletteExtractor.ensureReadableLyricAccent(hue = 355f, saturation = 0.85f, value = 0.35f)
        val liftedIndigo = CoverPaletteExtractor.ensureReadableLyricAccent(hue = 240f, saturation = 0.90f, value = 0.30f)
        assertTrue(CoverPaletteExtractor.contrastWithBackdrop(liftedRed) >= 7.2)
        assertTrue(CoverPaletteExtractor.contrastWithBackdrop(liftedIndigo) >= 7.2)
    }

    @Test
    fun extractFromArgbPixels_capsYellowAuraLuminanceAndKeepsLightModeReadable() {
        val yellowPixels = IntArray(400) { 0xFFFFEE00.toInt() }
        val colors = CoverPaletteExtractor.extractFromArgbPixels(yellowPixels)
        val auraLum = CoverPaletteExtractor.relativeLuminance(
            colors.auraPrimary.red,
            colors.auraPrimary.green,
            colors.auraPrimary.blue,
        )
        assertTrue("Expected luminance-capped yellow aura <= 0.068, got $auraLum", auraLum <= 0.068)
        assertTrue(CoverPaletteExtractor.contrastWithBackdrop(colors.readableLyricAccent) >= 7.2)

        val lightYellowPalette = com.example.model.LyricStylePresets.resolve(
            id = com.example.model.LyricPresetId.COVER_DYNAMIC,
            coverColors = colors,
            isDark = false,
        )
        assertTrue(
            "Expected light-mode COVER_DYNAMIC contrast >= 5.4, got ${CoverPaletteExtractor.contrastWithLightBackdrop(lightYellowPalette.activeStart)}",
            CoverPaletteExtractor.contrastWithLightBackdrop(lightYellowPalette.activeStart) >= 5.4,
        )

        val lightFrostPalette = com.example.model.LyricStylePresets.resolve(
            id = com.example.model.LyricPresetId.PURE_FROST,
            coverColors = colors,
            isDark = false,
        )
        assertTrue(
            "Expected light-mode PURE_FROST contrast >= 5.4, got ${CoverPaletteExtractor.contrastWithLightBackdrop(lightFrostPalette.activeStart)}",
            CoverPaletteExtractor.contrastWithLightBackdrop(lightFrostPalette.activeStart) >= 5.4,
        )
    }

    @Test
    fun ensureReadableForegroundAndBestOnColor_enforceWcagTargets() {
        val brightYellow = androidx.compose.ui.graphics.Color(0xFFFFEE33)
        val onYellow = CoverPaletteExtractor.ensureBestOnColor(
            preferred = androidx.compose.ui.graphics.Color.White,
            surface = brightYellow,
            minContrast = 4.8,
        )
        val onYellowContrast = CoverPaletteExtractor.contrastRatio(
            CoverPaletteExtractor.relativeLuminance(onYellow.red, onYellow.green, onYellow.blue),
            CoverPaletteExtractor.relativeLuminance(brightYellow.red, brightYellow.green, brightYellow.blue),
        )
        assertTrue("Expected onYellow contrast >= 4.8, got $onYellowContrast", onYellowContrast >= 4.8)

        val darkSurface = androidx.compose.ui.graphics.Color(0xFF1E2230)
        val lowContrastBlue = androidx.compose.ui.graphics.Color(0xFF2B3568)
        val fixedBlue = CoverPaletteExtractor.ensureReadableForeground(
            foreground = lowContrastBlue,
            background = darkSurface,
            minContrast = 4.6,
            preferLight = true,
        )
        val fixedContrast = CoverPaletteExtractor.contrastRatio(
            CoverPaletteExtractor.relativeLuminance(fixedBlue.red, fixedBlue.green, fixedBlue.blue),
            CoverPaletteExtractor.relativeLuminance(darkSurface.red, darkSurface.green, darkSurface.blue),
        )
        assertTrue("Expected lifted primary contrast >= 4.6, got $fixedContrast", fixedContrast >= 4.6)
    }

    @Test
    fun ensureKaraokeFillColor_respectsBorderColorInBothLightAndDarkThemes() {
        val darkBorder = androidx.compose.ui.graphics.Color(0xFF0A0F1B)
        val whiteBorder = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
        val deepBlue = androidx.compose.ui.graphics.Color(0xFF1A2EB8)
        val deepCrimson = androidx.compose.ui.graphics.Color(0xFFB81A38)

        // Even in light mode, dark border must get a bright, saturated fill (>= 4.5 contrast vs border, not black, not white)
        val blueOnDarkBorder = CoverPaletteExtractor.ensureKaraokeFillColor(
            baseColor = deepBlue,
            borderColor = darkBorder,
            hasBorder = true,
            isDarkTheme = false,
        )
        val blueContrast = CoverPaletteExtractor.contrastRatio(
            CoverPaletteExtractor.relativeLuminance(blueOnDarkBorder.red, blueOnDarkBorder.green, blueOnDarkBorder.blue),
            CoverPaletteExtractor.relativeLuminance(darkBorder.red, darkBorder.green, darkBorder.blue),
        )
        val blueHsv = CoverPaletteExtractor.rgbToHsv(blueOnDarkBorder.red, blueOnDarkBorder.green, blueOnDarkBorder.blue)
        assertTrue("Expected blue fill contrast >= 4.5 vs dark border, got $blueContrast", blueContrast >= 4.5)
        assertTrue("Expected blue fill to stay vivid (sat >= 0.30), got ${blueHsv[1]}", blueHsv[1] >= 0.30f)

        // Even in dark mode, white border must get a deep, saturated fill (>= 4.5 contrast vs white border)
        val redOnWhiteBorder = CoverPaletteExtractor.ensureKaraokeFillColor(
            baseColor = deepCrimson,
            borderColor = whiteBorder,
            hasBorder = true,
            isDarkTheme = true,
        )
        val redContrast = CoverPaletteExtractor.contrastRatio(
            CoverPaletteExtractor.relativeLuminance(redOnWhiteBorder.red, redOnWhiteBorder.green, redOnWhiteBorder.blue),
            CoverPaletteExtractor.relativeLuminance(whiteBorder.red, whiteBorder.green, whiteBorder.blue),
        )
        assertTrue("Expected red fill contrast >= 4.5 vs white border, got $redContrast", redContrast >= 4.5)

        val whiteColors = CoverPaletteExtractor.extractFromArgbPixels(IntArray(400) { 0xFFFFFFFF.toInt() })
        val blackColors = CoverPaletteExtractor.extractFromArgbPixels(IntArray(400) { 0xFF060606.toInt() })
        assertTrue("Expected white cover avgLum > 0.85, got ${whiteColors.averageLuminance}", whiteColors.averageLuminance > 0.85f)
        assertTrue("Expected black cover avgLum < 0.05, got ${blackColors.averageLuminance}", blackColors.averageLuminance < 0.05f)
    }

    @Test
    fun ensureVibrantSweepColor_keepsDistinctHueAndContrastInBothThemes() {
        val deepBluePixels = IntArray(400) { 0xFF0E29C8.toInt() }
        val deepBlueColors = CoverPaletteExtractor.extractFromArgbPixels(deepBluePixels)

        val darkPalette = com.example.model.LyricStylePresets.resolve(
            id = com.example.model.LyricPresetId.COVER_DYNAMIC,
            coverColors = deepBlueColors,
            isDark = true,
        )
        val darkSweepContrast = CoverPaletteExtractor.contrastWithBackdrop(darkPalette.sweepAccentColor)
        val darkSweepHsv = CoverPaletteExtractor.rgbToHsv(
            darkPalette.sweepAccentColor.red,
            darkPalette.sweepAccentColor.green,
            darkPalette.sweepAccentColor.blue,
        )
        assertTrue("Expected dark sweep contrast >= 4.6, got $darkSweepContrast", darkSweepContrast >= 4.6)
        assertTrue("Expected dark sweep saturation >= 0.40 (not washed out), got ${darkSweepHsv[1]}", darkSweepHsv[1] >= 0.40f)

        val lightPalette = com.example.model.LyricStylePresets.resolve(
            id = com.example.model.LyricPresetId.COVER_DYNAMIC,
            coverColors = deepBlueColors,
            isDark = false,
        )
        val lightSweepContrast = CoverPaletteExtractor.contrastWithLightBackdrop(lightPalette.sweepAccentColor)
        val lightSweepHsv = CoverPaletteExtractor.rgbToHsv(
            lightPalette.sweepAccentColor.red,
            lightPalette.sweepAccentColor.green,
            lightPalette.sweepAccentColor.blue,
        )
        assertTrue("Expected light sweep contrast >= 4.5, got $lightSweepContrast", lightSweepContrast >= 4.5)
        assertTrue("Expected light sweep saturation >= 0.50 (not muddy gray), got ${lightSweepHsv[1]}", lightSweepHsv[1] >= 0.50f)

        // PURE_FROST unplayed text must stay visibly softer than played sweep in both themes
        val darkUnplayed = com.example.model.LyricStylePresets.resolveUnplayedBaseTextColor(isDark = true)
        assertTrue("Expected dark unplayed alpha <= 0.55 for clear white sweep, got ${darkUnplayed.alpha}", darkUnplayed.alpha <= 0.55f)

        val lightFrost = com.example.model.LyricStylePresets.resolve(
            id = com.example.model.LyricPresetId.PURE_FROST,
            coverColors = deepBlueColors,
            isDark = false,
        )
        val lightUnplayed = com.example.model.LyricStylePresets.resolveUnplayedBaseTextColor(isDark = false)
        val frostGap = CoverPaletteExtractor.contrastRatio(
            CoverPaletteExtractor.relativeLuminance(lightUnplayed.red, lightUnplayed.green, lightUnplayed.blue),
            CoverPaletteExtractor.relativeLuminance(lightFrost.sweepAccentColor.red, lightFrost.sweepAccentColor.green, lightFrost.sweepAccentColor.blue),
        )
        assertTrue("Expected PURE_FROST light played-vs-unplayed contrast >= 3.0, got $frostGap", frostGap >= 3.0)
    }
}
