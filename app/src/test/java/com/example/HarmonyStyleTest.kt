package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricStyleConfig
import com.example.model.LyricVisualStyle
import com.example.model.expandHarmonyLinesAsMain
import com.example.model.stripOuterParentheses
import com.example.model.stripOuterParenthesesFromSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HarmonyStyleTest {

    @Test
    fun resolveHarmonyTypography_followMain_scalesProportionallyAndClampsScaleRange() {
        val mid = LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = true,
            followMainScale = 0.50f,
            mainFontSizeSp = 30f,
            mainRubySizeRatio = 0.50f,
            mainTranslationFontSizeSp = 20f,
            mainRubySpacingDp = 4f,
            mainFontWeight = 700,
            customFontSizeSp = 18f,
            customRubySizeRatio = 0.30f,
            customTranslationFontSizeSp = 14f,
            customRubySpacingDp = 1f,
            customFontWeight = 400,
        )
        assertEquals(15f, mid.fontSizeSp, 0.001f)
        assertEquals(7.5f, mid.rubyFontSizeSp, 0.001f)
        assertEquals(10f, mid.translationFontSizeSp, 0.001f)
        assertEquals(
            LyricVisualStyle.computeScaledRubySpacingDp(4f, 15f),
            mid.rubySpacingDp,
            0.001f,
        )
        assertEquals(700, mid.fontWeight)

        val clampedLow = LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = true,
            followMainScale = 0.10f,
            mainFontSizeSp = 40f,
            mainRubySizeRatio = 0.40f,
            mainTranslationFontSizeSp = 30f,
            mainRubySpacingDp = 0f,
            mainFontWeight = 600,
            customFontSizeSp = 18f,
            customRubySizeRatio = 0.44f,
            customTranslationFontSizeSp = 14f,
            customRubySpacingDp = 0f,
            customFontWeight = 500,
        )
        assertEquals(40f * 0.35f, clampedLow.fontSizeSp, 0.001f)
        assertEquals(30f * 0.35f, clampedLow.translationFontSizeSp, 0.001f)

        val clampedHigh = LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = true,
            followMainScale = 1.50f,
            mainFontSizeSp = 40f,
            mainRubySizeRatio = 0.40f,
            mainTranslationFontSizeSp = 24f,
            mainRubySpacingDp = 0f,
            mainFontWeight = 600,
            customFontSizeSp = 18f,
            customRubySizeRatio = 0.44f,
            customTranslationFontSizeSp = 14f,
            customRubySpacingDp = 0f,
            customFontWeight = 500,
        )
        assertEquals(40f, clampedHigh.fontSizeSp, 0.001f)
        assertEquals(16f, clampedHigh.rubyFontSizeSp, 0.001f)
        assertEquals(24f, clampedHigh.translationFontSizeSp, 0.001f)
    }

    @Test
    fun resolveHarmonyTypography_independentMode_usesCustomValuesAndClamps() {
        val resolved = LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = false,
            followMainScale = 0.50f,
            mainFontSizeSp = 40f,
            mainRubySizeRatio = 0.40f,
            mainTranslationFontSizeSp = 24f,
            mainRubySpacingDp = 8f,
            mainFontWeight = 700,
            customFontSizeSp = 20f,
            customRubySizeRatio = 0.45f,
            customTranslationFontSizeSp = 15f,
            customRubySpacingDp = -4f,
            customFontWeight = 300,
        )
        assertEquals(20f, resolved.fontSizeSp, 0.001f)
        assertEquals(9f, resolved.rubyFontSizeSp, 0.001f)
        assertEquals(15f, resolved.translationFontSizeSp, 0.001f)
        assertEquals(
            LyricVisualStyle.computeScaledRubySpacingDp(-4f, 20f),
            resolved.rubySpacingDp,
            0.001f,
        )
        assertEquals(300, resolved.fontWeight)

        val clamped = LyricVisualStyle.resolveHarmonyTypography(
            followMainStyle = false,
            followMainScale = 0.50f,
            mainFontSizeSp = 40f,
            mainRubySizeRatio = 0.40f,
            mainTranslationFontSizeSp = 24f,
            mainRubySpacingDp = 0f,
            mainFontWeight = 700,
            customFontSizeSp = 5f,
            customRubySizeRatio = 0.10f,
            customTranslationFontSizeSp = 4f,
            customRubySpacingDp = 99f,
            customFontWeight = 50,
            maxFontSizeSp = 50f,
            minCustomFontSizeSp = 12f,
            minTranslationFontSizeSp = 10f,
        )
        assertEquals(12f, clamped.fontSizeSp, 0.001f)
        assertEquals(6f, clamped.rubyFontSizeSp, 0.001f)
        assertEquals(10f, clamped.translationFontSizeSp, 0.001f)
        assertEquals(LyricVisualStyle.MIN_FONT_WEIGHT, clamped.fontWeight)
    }

    @Test
    fun styleConfig_fullAndMiniHarmonySettingsRoundTripIndependently() {
        val base = LyricStyleConfig(
            harmonyFollowMainStyle = false,
            harmonyScale = 0.78f,
            harmonyFontSizeSp = 21f,
            harmonyTranslationFontSizeSp = 16f,
            harmonyFontWeight = 700,
            harmonyRubySizeRatio = 0.52f,
            harmonyRubySpacingDp = 3f,
            miniFollowFullStyle = false,
            miniStyle = LyricVisualStyle.defaultMini().copy(
                harmonyFollowMainStyle = true,
                harmonyScale = 0.45f,
                harmonyFontSizeSp = 13f,
                harmonyTranslationFontSizeSp = 11f,
                harmonyFontWeight = 400,
                harmonyRubySizeRatio = 0.38f,
                harmonyRubySpacingDp = -2f,
            ),
        )

        val fullExtracted = base.extractFullVisualStyle()
        assertFalse(fullExtracted.harmonyFollowMainStyle)
        assertEquals(0.78f, fullExtracted.harmonyScale, 0.001f)
        assertEquals(21f, fullExtracted.harmonyFontSizeSp, 0.001f)
        assertEquals(16f, fullExtracted.harmonyTranslationFontSizeSp, 0.001f)
        assertEquals(700, fullExtracted.harmonyFontWeight)
        assertEquals(0.52f, fullExtracted.harmonyRubySizeRatio, 0.001f)
        assertEquals(3f, fullExtracted.harmonyRubySpacingDp, 0.001f)

        val miniEffective = base.effectiveMiniStyleConfig()
        assertTrue(miniEffective.harmonyFollowMainStyle)
        assertEquals(0.45f, miniEffective.harmonyScale, 0.001f)
        assertEquals(13f, miniEffective.harmonyFontSizeSp, 0.001f)
        assertEquals(11f, miniEffective.harmonyTranslationFontSizeSp, 0.001f)
        assertEquals(400, miniEffective.harmonyFontWeight)
        assertEquals(0.38f, miniEffective.harmonyRubySizeRatio, 0.001f)
        assertEquals(-2f, miniEffective.harmonyRubySpacingDp, 0.001f)

        val followingMini = base.copy(miniFollowFullStyle = true).effectiveMiniStyleConfig()
        assertEquals(base.harmonyFontSizeSp, followingMini.harmonyFontSizeSp, 0.001f)
        assertFalse(followingMini.harmonyFollowMainStyle)
    }

    @Test
    fun stripOuterParentheses_handlesAsciiAndFullWidthAndPreservesSeparatePairs() {
        assertEquals("hello world", stripOuterParentheses("(hello world)"))
        assertEquals("和聲內容", stripOuterParentheses("（和聲內容）"))
        assertEquals("outer (inner)", stripOuterParentheses("(outer (inner))"))
        assertEquals("(a) (b)", stripOuterParentheses("(a) (b)"))
        assertEquals("no parens", stripOuterParentheses("no parens"))
        assertEquals("(mismatched）", stripOuterParentheses("(mismatched）"))
    }

    @Test
    fun stripOuterParenthesesFromSegments_preservesTimingsAndRuby() {
        val segs = listOf(
            LyricSegment("(", startMs = 1000L, endMs = 1100L),
            LyricSegment("光", startMs = 1100L, endMs = 1500L, ruby = "ひかり"),
            LyricSegment(")", startMs = 1500L, endMs = 1600L),
        )
        val stripped = stripOuterParenthesesFromSegments(segs)
        assertEquals(1, stripped.size)
        assertEquals("光", stripped[0].text)
        assertEquals(1100L, stripped[0].startMs)
        assertEquals(1500L, stripped[0].endMs)
        assertEquals("ひかり", stripped[0].ruby)

        val inline = listOf(
            LyricSegment("（あした）", startMs = 2000L, endMs = 2800L),
        )
        val strippedInline = stripOuterParenthesesFromSegments(inline)
        assertEquals(1, strippedInline.size)
        assertEquals("あした", strippedInline[0].text)
        assertEquals(2000L, strippedInline[0].startMs)
        assertEquals(2800L, strippedInline[0].endMs)

        val separatePairs = listOf(
            LyricSegment("(a)", startMs = 0L, endMs = 500L),
            LyricSegment(" ", startMs = 500L, endMs = 600L, isWhitespace = true),
            LyricSegment("(b)", startMs = 600L, endMs = 1000L),
        )
        assertEquals(separatePairs, stripOuterParenthesesFromSegments(separatePairs))
    }

    @Test
    fun expandHarmonyLinesAsMain_splitsBackgroundStripsParensAndReindexes() {
        val lineWithBg = LyricLine(
            index = 0,
            startMs = 1000L,
            endMs = 4000L,
            segments = listOf(
                LyricSegment("Lead ", startMs = 1000L, endMs = 2000L),
                LyricSegment("line", startMs = 2000L, endMs = 2900L),
            ),
            translation = "主歌詞",
            backgroundSegments = listOf(
                LyricSegment("(", startMs = 1000L, endMs = 1100L),
                LyricSegment("echo", startMs = 1100L, endMs = 2200L),
                LyricSegment(")", startMs = 2200L, endMs = 2300L),
            ),
            backgroundTranslation = "（回音）",
            isWordTimed = true,
        )
        val standaloneBg = LyricLine(
            index = 1,
            startMs = 5000L,
            endMs = 7000L,
            segments = listOf(LyricSegment("（Ooh yeah）", startMs = 5000L, endMs = 7000L)),
            translation = "(哦耶)",
            isBackground = true,
        )

        val expanded = expandHarmonyLinesAsMain(listOf(lineWithBg, standaloneBg))
        assertEquals(3, expanded.size)
        assertEquals(listOf(0, 1, 2), expanded.map { it.index })

        val lead = expanded[0]
        assertFalse(lead.isBackground)
        assertEquals("Lead line", lead.plainText)
        assertEquals(2900L, lead.endMs)
        assertTrue(lead.backgroundSegments.isEmpty())
        assertNull(lead.backgroundTranslation)

        val splitBg = expanded[1]
        assertTrue(splitBg.isBackground)
        assertEquals("echo", splitBg.plainText)
        assertEquals("回音", splitBg.translation)
        assertEquals(1100L, splitBg.startMs)
        assertEquals(2200L, splitBg.endMs)
        assertTrue(splitBg.isWordTimed)

        val soloBg = expanded[2]
        assertTrue(soloBg.isBackground)
        assertEquals("Ooh yeah", soloBg.plainText)
        assertEquals("哦耶", soloBg.translation)
    }

    @Test
    fun computeHarmonyWakeProgress_smoothlyRampsBeforeStartAndHandlesEdgeCases() {
        // Delayed harmony: stays calm at 0 before the 450ms window, eases smoothly to 1 at bgStartMs.
        assertEquals(
            0f,
            com.example.ui.components.computeHarmonyWakeProgress(
                positionMs = 18_000L,
                lineStartMs = 18_000L,
                bgStartMs = 21_000L,
                hasDistinctTiming = true,
                isActive = true,
                isPast = false,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            com.example.ui.components.computeHarmonyWakeProgress(
                positionMs = 20_550L,
                lineStartMs = 18_000L,
                bgStartMs = 21_000L,
                hasDistinctTiming = true,
                isActive = true,
                isPast = false,
            ),
            0.001f,
        )
        val midpoint = com.example.ui.components.computeHarmonyWakeProgress(
            positionMs = 20_775L,
            lineStartMs = 18_000L,
            bgStartMs = 21_000L,
            hasDistinctTiming = true,
            isActive = true,
            isPast = false,
        )
        assertEquals(0.5f, midpoint, 0.01f)
        val earlyRamp = com.example.ui.components.computeHarmonyWakeProgress(
            positionMs = 20_650L,
            lineStartMs = 18_000L,
            bgStartMs = 21_000L,
            hasDistinctTiming = true,
            isActive = true,
            isPast = false,
        )
        assertTrue(earlyRamp in 0.05f..0.4f)
        assertEquals(
            1f,
            com.example.ui.components.computeHarmonyWakeProgress(
                positionMs = 21_000L,
                lineStartMs = 18_000L,
                bgStartMs = 21_000L,
                hasDistinctTiming = true,
                isActive = true,
                isPast = false,
            ),
            0.001f,
        )

        // Short delay (200ms) clamps wake window to (bgStartMs - lineStartMs).
        assertEquals(
            0.5f,
            com.example.ui.components.computeHarmonyWakeProgress(
                positionMs = 1_100L,
                lineStartMs = 1_000L,
                bgStartMs = 1_200L,
                hasDistinctTiming = true,
                isActive = true,
                isPast = false,
            ),
            0.01f,
        )

        // Immediate harmony starts fully awake immediately so no fade dims the first character.
        assertEquals(
            1f,
            com.example.ui.components.computeHarmonyWakeProgress(
                positionMs = 1_000L,
                lineStartMs = 1_000L,
                bgStartMs = 1_000L,
                hasDistinctTiming = false,
                isActive = true,
                isPast = false,
            ),
            0.001f,
        )
    }

    @Test
    fun computeAnchorOffsetDp_shiftsUpForLargeCompactFontsAndPreservesFullMode() {
        // Normal font in compact mode honors requested fraction.
        assertEquals(
            57.2f,
            com.example.ui.components.computeAnchorOffsetDp(
                viewportHeightDp = 220f,
                positionFraction = 0.26f,
                compactMode = true,
                estimatedActiveLineHeightDp = 52f,
            ),
            0.01f,
        )

        // Large font + translation + harmony in compact mode shifts anchor upward so content fits.
        val shifted = com.example.ui.components.computeAnchorOffsetDp(
            viewportHeightDp = 220f,
            positionFraction = 0.26f,
            compactMode = true,
            estimatedActiveLineHeightDp = 165f,
        )
        assertEquals(33f, shifted, 0.01f)

        // Huge font clamps cleanly above top fade (5% floor).
        val floored = com.example.ui.components.computeAnchorOffsetDp(
            viewportHeightDp = 220f,
            positionFraction = 0.26f,
            compactMode = true,
            estimatedActiveLineHeightDp = 240f,
        )
        assertEquals(11f, floored, 0.01f)

        // Full lyrics mode always honors requested fraction.
        assertEquals(
            156f,
            com.example.ui.components.computeAnchorOffsetDp(
                viewportHeightDp = 600f,
                positionFraction = 0.26f,
                compactMode = false,
                estimatedActiveLineHeightDp = 240f,
            ),
            0.01f,
        )
    }
}
