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
}
