package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.ui.components.KARAOKE_SOLID_PRESETS
import com.example.ui.components.KTV_COUNTDOWN_STAR_SPACING_DP
import com.example.ui.components.KTV_COUNTDOWN_STAR_SIZE_DP
import com.example.ui.components.KaraokeColorSource
import com.example.ui.components.KaraokeCountdownColorSource
import com.example.ui.components.KaraokeCountdownStyle
import com.example.ui.components.KaraokeOverflowMode
import com.example.ui.components.MvLyricEffectStyle
import com.example.ui.components.MIN_KARAOKE_AUTO_SHRINK_SCALE
import com.example.ui.components.MV_TWO_PI
import com.example.ui.components.KTV_INTRO_CARD_MAX_DURATION_MS
import com.example.ui.components.computeCoverDynamicViewportTransform
import com.example.ui.components.computeKaraokeClassicSlots
import com.example.ui.components.computeKaraokeCountdownSizeDp
import com.example.ui.components.computeKaraokeCountdownSpacingDp
import com.example.ui.components.computeKaraokeCountdownStrokePx
import com.example.ui.components.computeEffectiveAtomFeatherPx
import com.example.ui.components.computeKaraokeFeatherRange
import com.example.ui.components.computeKaraokeInfoCards
import com.example.ui.components.computeKaraokeInfoCardsWithCoverage
import com.example.ui.components.computeKaraokeIntroCardData
import com.example.ui.components.resolveKaraokeDisplayLines
import com.example.ui.components.KTV_MID_CARD_MAX_DURATION_MS
import com.example.ui.components.computeKaraokeScaledFontSizes
import com.example.ui.components.computeKaraokeStarAlphas
import com.example.ui.components.computeKaraokeWidthFitScale
import com.example.ui.components.computeSweepBrushStops
import com.example.ui.components.filterKaraokeSingableLines
import androidx.compose.ui.geometry.Rect
import com.example.ui.components.WrapItemSpec
import com.example.ui.components.isPureClipSweep
import com.example.ui.components.packIntoSpacePreferredRows
import com.example.ui.components.sanitizeKaraokeCreditText
import com.example.ui.components.splitTitleAndVersionNote
import com.example.ui.components.splitWhitespaceForWrap
import com.example.ui.screens.computeTrackInfoAvoidance
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MvKaraokeClassicTest {

    private fun wordTimedLine(
        index: Int,
        startMs: Long,
        endMs: Long,
        text: String = "Line $index",
        isRightAligned: Boolean = false,
        isCentered: Boolean = false,
    ): LyricLine = LyricLine(
        index = index,
        startMs = startMs,
        endMs = endMs,
        segments = listOf(
            LyricSegment(text = text, startMs = startMs, endMs = (startMs + endMs) / 2),
            LyricSegment(text = "!", startMs = (startMs + endMs) / 2, endMs = endMs),
        ),
        isRightAligned = isRightAligned,
        isCentered = isCentered,
        isWordTimed = true,
    )

    private fun lineTimedLine(
        index: Int,
        startMs: Long,
        endMs: Long,
        text: String = "LRC $index",
    ): LyricLine = LyricLine(
        index = index,
        startMs = startMs,
        endMs = endMs,
        segments = listOf(LyricSegment(text = text, startMs = startMs, endMs = endMs)),
        isWordTimed = false,
    )

    @Test
    fun karaokeClassicStyle_isAlwaysFirstAndSupportsPortrait() {
        assertEquals(MvLyricEffectStyle.KARAOKE_CLASSIC, MvLyricEffectStyle.entries.first())
        assertFalse(MvLyricEffectStyle.KARAOKE_CLASSIC.landscapeOnly)
        assertFalse(MvLyricEffectStyle.LUMINOUS_UNFOLD.landscapeOnly)
        assertEquals(MvLyricEffectStyle.LUMINOUS_UNFOLD, MvLyricEffectStyle.fromId(null))
        assertEquals(KaraokeColorSource.FOLLOW_GLOBAL, KaraokeColorSource.fromId(null))
        assertEquals(KaraokeColorSource.COVER, KaraokeColorSource.fromId("COVER"))
        assertEquals(KaraokeColorSource.SYSTEM, KaraokeColorSource.fromId("system"))
        assertEquals(KaraokeColorSource.CUSTOM, KaraokeColorSource.fromId("CUSTOM"))
        assertEquals(12, KARAOKE_SOLID_PRESETS.size)
        assertEquals(KARAOKE_SOLID_PRESETS.size, KARAOKE_SOLID_PRESETS.toSet().size)
        assertTrue(KARAOKE_SOLID_PRESETS.all { (it and 0xFF000000.toInt()) == 0xFF000000.toInt() })
    }

    @Test
    fun wordTimedSlots_alternatesMidPhraseAndKeepsLastTwoLinesAtSongEnd() {
        val lines = listOf(
            wordTimedLine(0, 6_000L, 9_000L, isRightAligned = true),
            wordTimedLine(1, 9_200L, 12_000L, isCentered = true),
            wordTimedLine(2, 12_300L, 15_000L, isRightAligned = true),
            wordTimedLine(3, 15_200L, 18_000L, isRightAligned = true),
        )

        // At exactly T-3.5s before line 0: line 0 locked left + 3.5s countdown, line 1 preloaded right
        val introStart = computeKaraokeClassicSlots(lines, 2_500L)
        assertFalse(introStart.isLineTimedMode)
        assertEquals(0, introStart.topLineIndex)
        assertEquals(1, introStart.bottomLineIndex)
        assertEquals(0, introStart.countdownTargetIndex)
        assertEquals(3_500L, introStart.countdownRemainingMs)

        // Singing line 0 (even) -> top-left slot, preloads line 1 in bottom-right slot
        val atLine0 = computeKaraokeClassicSlots(lines, 7_000L)
        assertEquals(0, atLine0.topLineIndex)
        assertEquals(1, atLine0.bottomLineIndex)
        assertEquals(0, atLine0.primaryLineIndex)

        // Singing line 1 (odd) -> classic alternating: line 2 replaces line 0 in top-left, line 1 stays bottom-right
        val atLine1 = computeKaraokeClassicSlots(lines, 10_000L)
        assertEquals(2, atLine1.topLineIndex)
        assertEquals(1, atLine1.bottomLineIndex)
        assertEquals(1, atLine1.primaryLineIndex)

        // Singing line 2 (even) -> line 3 replaces line 1 in bottom-right, line 2 stays top-left
        val atLine2 = computeKaraokeClassicSlots(lines, 13_000L)
        assertEquals(2, atLine2.topLineIndex)
        assertEquals(3, atLine2.bottomLineIndex)
        assertEquals(2, atLine2.primaryLineIndex)

        // Singing line 3 (final line) -> MUST KEEP line 2 in top-left so BOTH disappear together at song end
        val atLine3 = computeKaraokeClassicSlots(lines, 16_000L)
        assertEquals(2, atLine3.topLineIndex)
        assertEquals(3, atLine3.bottomLineIndex)
        assertEquals(3, atLine3.primaryLineIndex)

        // After song ends -> BOTH lines clear together
        val afterSong = computeKaraokeClassicSlots(lines, 18_100L)
        assertEquals(-1, afterSong.topLineIndex)
        assertEquals(-1, afterSong.bottomLineIndex)
    }

    @Test
    fun oddLengthPhrase_keepsLastTwoLinesBeforeCountdownAndAtEnd() {
        val lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 4_200L, 7_000L),
            wordTimedLine(2, 7_200L, 10_000L),
            wordTimedLine(3, 13_800L, 16_800L), // 3.8s gap -> medium countdown gap
            wordTimedLine(4, 17_000L, 20_000L),
        )

        // Line 0 -> (0, 1), Line 1 -> (2, 1) (classic alternating)
        val atLine0 = computeKaraokeClassicSlots(lines, 2_000L)
        assertEquals(0, atLine0.topLineIndex)
        assertEquals(1, atLine0.bottomLineIndex)

        val atLine1 = computeKaraokeClassicSlots(lines, 5_000L)
        assertEquals(2, atLine1.topLineIndex)
        assertEquals(1, atLine1.bottomLineIndex)

        // Line 2 (last line of 3-line phrase) -> MUST KEEP line 1 on bottom-right: (2, 1)
        val atLine2 = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(2, atLine2.topLineIndex)
        assertEquals(1, atLine2.bottomLineIndex)

        // Between line 2 end and T-3.5s countdown (10_150ms) -> BOTH (2, 1) stay visible together
        val beforeCue = computeKaraokeClassicSlots(lines, 10_150L)
        assertEquals(2, beforeCue.topLineIndex)
        assertEquals(1, beforeCue.bottomLineIndex)

        // At exact T-3.5s before line 3 (10_300ms) -> BOTH swap to new phrase starting on Top-Left (3, 4)
        val atCue = computeKaraokeClassicSlots(lines, 10_300L)
        assertEquals(3, atCue.topLineIndex)
        assertEquals(4, atCue.bottomLineIndex)
        assertEquals(3, atCue.countdownTargetIndex)
        assertEquals(3_500L, atCue.countdownRemainingMs)
    }

    @Test
    fun countdownStars_3Stars3Point5SecondsLeadIn1Point1sThenFadeOutRightToLeft0Point8sEach() {
        // Outside 3.5s window -> all hidden
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(3_501L))
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(0L))

        // At start of 3.5s window (elapsed 0ms) -> fading in from 0
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(3_500L))

        // Mid fade-in (elapsed 200ms) -> all 3 stars fading in equally
        val midFadeIn = computeKaraokeStarAlphas(3_300L)
        assertTrue(midFadeIn[0] in 0.1f..0.95f)
        assertEquals(midFadeIn[0], midFadeIn[1], 0.001f)
        assertEquals(midFadeIn[1], midFadeIn[2], 0.001f)

        // End of fade-in / lead-in hold (elapsed 600ms & 1100ms) -> all 3 stars fully visible
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(2_900L))
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(2_400L))

        // elapsed 1500ms (remaining 2000ms): rightmost star[2] halfway fading out, others full
        val step1 = computeKaraokeStarAlphas(2_000L)
        assertEquals(1f, step1[0], 0.001f)
        assertEquals(1f, step1[1], 0.001f)
        assertTrue("Expected star[2] fading out but got ${step1[2]}", step1[2] in 0.1f..0.95f)

        // elapsed 1900ms (remaining 1600ms): rightmost star[2] gone, left two full
        assertEquals(listOf(1f, 1f, 0f), computeKaraokeStarAlphas(1_600L))

        // elapsed 2300ms (remaining 1200ms): middle star[1] fading out, leftmost full, right gone
        val step2 = computeKaraokeStarAlphas(1_200L)
        assertEquals(1f, step2[0], 0.001f)
        assertTrue(step2[1] in 0.1f..0.95f)
        assertEquals(0f, step2[2], 0.001f)

        // elapsed 2700ms (remaining 800ms): only leftmost star[0] remains
        assertEquals(listOf(1f, 0f, 0f), computeKaraokeStarAlphas(800L))

        // elapsed 3100ms (remaining 400ms): leftmost star[0] fading out
        val step3 = computeKaraokeStarAlphas(400L)
        assertTrue(step3[0] in 0.1f..0.95f)
        assertEquals(0f, step3[1], 0.001f)
        assertEquals(0f, step3[2], 0.001f)
    }

    @Test
    fun longInterludeAndShortGap_alwaysPlaceCountdownLineOnLeftAndResetAlternation() {
        val lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 15_000L, 18_000L),
            wordTimedLine(2, 18_500L, 21_500L),
        )

        // While singing line 0, line 1 has an 11s gap -> MUST NOT preload into bottom-right slot
        val singingLine0 = computeKaraokeClassicSlots(lines, 2_000L)
        assertEquals(0, singingLine0.topLineIndex)
        assertEquals(-1, singingLine0.bottomLineIndex)

        // Mid-interlude -> blank stage
        val midGap = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(-1, midGap.topLineIndex)
        assertEquals(-1, midGap.bottomLineIndex)

        // Exact 3.5s before line 1 (even though index 1 is odd) -> countdown MUST be on TOP-LEFT slot
        val cue = computeKaraokeClassicSlots(lines, 11_500L)
        assertEquals(1, cue.topLineIndex)
        assertEquals(2, cue.bottomLineIndex)
        assertEquals(1, cue.countdownTargetIndex)
        assertEquals(3_500L, cue.countdownRemainingMs)

        // While singing line 1 after countdown -> pair (1, 2)
        val singingLine1 = computeKaraokeClassicSlots(lines, 16_000L)
        assertEquals(1, singingLine1.topLineIndex)
        assertEquals(2, singingLine1.bottomLineIndex)

        // While singing line 2 -> line 1 MUST STAY visible on TOP-LEFT so both disappear together
        val singingLine2 = computeKaraokeClassicSlots(lines, 19_500L)
        assertEquals(1, singingLine2.topLineIndex)
        assertEquals(2, singingLine2.bottomLineIndex)
        assertEquals(2, singingLine2.primaryLineIndex)

        // After line 2 finishes -> BOTH lines clear together
        val afterPhrase = computeKaraokeClassicSlots(lines, 21_600L)
        assertEquals(-1, afterPhrase.topLineIndex)
        assertEquals(-1, afterPhrase.bottomLineIndex)

        // 3.8s gap: countdown line 1 MUST be on LEFT, never preloaded on RIGHT
        val tight38Lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 7_800L, 10_800L),
        )
        assertEquals(-1, computeKaraokeClassicSlots(tight38Lines, 2_000L).bottomLineIndex)
        val tight38Cue = computeKaraokeClassicSlots(tight38Lines, 4_300L)
        assertEquals(1, tight38Cue.topLineIndex)
        assertEquals(-1, tight38Cue.bottomLineIndex)
        assertEquals(1, tight38Cue.countdownTargetIndex)
        assertEquals(3_500L, tight38Cue.countdownRemainingMs)

        // 6s gap: immediately after line 0 ends (timeToNext = 6s > 3.5s) -> BOTH slots clear to fade out
        val tightLines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 10_000L, 13_000L),
        )
        val rightAfterLine0 = computeKaraokeClassicSlots(tightLines, 4_100L)
        assertEquals(-1, rightAfterLine0.topLineIndex)
        assertEquals(-1, rightAfterLine0.bottomLineIndex)

        // Exact 5.0s gap: clears immediately after endMs until T-3.5s countdown starts
        val exact5sLines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 9_000L, 12_000L),
        )
        val rightAfterExact5s = computeKaraokeClassicSlots(exact5sLines, 4_100L)
        assertEquals(-1, rightAfterExact5s.topLineIndex)
        assertEquals(-1, rightAfterExact5s.bottomLineIndex)
        val exact5sCue = computeKaraokeClassicSlots(exact5sLines, 5_500L)
        assertEquals(1, exact5sCue.topLineIndex)
        assertEquals(1, exact5sCue.countdownTargetIndex)
        assertEquals(3_500L, exact5sCue.countdownRemainingMs)

        // At T-3.5s on 6s gap, countdown starts cleanly on LEFT slot
        val tightCue = computeKaraokeClassicSlots(tightLines, 6_500L)
        assertEquals(1, tightCue.topLineIndex)
        assertEquals(-1, tightCue.bottomLineIndex)
        assertEquals(1, tightCue.countdownTargetIndex)
        assertEquals(3_500L, tightCue.countdownRemainingMs)

        // After the final line finishes -> BOTH slots clear immediately to fade out
        val afterSong = computeKaraokeClassicSlots(tightLines, 13_100L)
        assertEquals(-1, afterSong.topLineIndex)
        assertEquals(-1, afterSong.bottomLineIndex)
    }

    @Test
    fun lineTimedLyrics_useCenteredModeAndFadeOutOnGapOrEnd() {
        val lines = listOf(
            lineTimedLine(0, 1_000L, 5_000L),
            lineTimedLine(1, 5_200L, 9_000L),
            lineTimedLine(2, 15_000L, 18_000L),
        )
        val state = computeKaraokeClassicSlots(lines, 2_500L)
        assertTrue(state.isLineTimedMode)
        assertEquals(0, state.topLineIndex)
        assertEquals(1, state.bottomLineIndex)
        assertEquals(0, state.primaryLineIndex)

        // >=5s gap -> clears both lines to fade out
        val inGap = computeKaraokeClassicSlots(lines, 9_200L)
        assertEquals(-1, inGap.topLineIndex)
        assertEquals(-1, inGap.bottomLineIndex)

        // After last line -> clears both lines to fade out
        val afterEnd = computeKaraokeClassicSlots(lines, 18_200L)
        assertEquals(-1, afterEnd.topLineIndex)
        assertEquals(-1, afterEnd.bottomLineIndex)
    }

    @Test
    fun countdownSizeIs15xAndOverflowModeScalesRubyProportionally() {
        assertEquals(30f, KTV_COUNTDOWN_STAR_SIZE_DP, 0.001f)
        assertEquals(15f, KTV_COUNTDOWN_STAR_SPACING_DP, 0.001f)
        assertEquals(KaraokeOverflowMode.WRAP, KaraokeOverflowMode.fromId(null))
        assertEquals(KaraokeOverflowMode.SHRINK, KaraokeOverflowMode.fromId("shrink"))

        val longText = "这是一段非常非常非常非常非常非常非常非常非常非常长的卡拉OK歌词用于测试缩小比例"
        val (wrapBase, wrapRuby, wrapTrans) = computeKaraokeScaledFontSizes(
            heroFontSp = 50f,
            rubyFontSp = 18f,
            translationFontSp = 28f,
            plainText = longText,
            overflowMode = KaraokeOverflowMode.WRAP,
        )
        assertEquals(45f, wrapBase, 0.001f)
        assertEquals(18f, wrapRuby, 0.001f)
        assertEquals(20.16f, wrapTrans, 0.001f)

        val (shrinkBase, shrinkRuby, shrinkTrans) = computeKaraokeScaledFontSizes(
            heroFontSp = 50f,
            rubyFontSp = 12f,
            translationFontSp = 28f,
            plainText = longText,
            overflowMode = KaraokeOverflowMode.SHRINK,
        )
        // Ruby & translation scale strictly proportionally to base without old 0.84f / 10sp floors
        val baseRatio = shrinkBase / wrapBase
        assertEquals(0.62f, baseRatio, 0.001f)
        assertEquals(12f * baseRatio, shrinkRuby, 0.001f)
        assertEquals(wrapTrans * baseRatio, shrinkTrans, 0.001f)

        assertEquals(KaraokeCountdownStyle.STAR, KaraokeCountdownStyle.fromId(null))
        assertEquals(KaraokeCountdownStyle.APP_ICON, KaraokeCountdownStyle.fromId("app_icon"))
        assertEquals(7, KaraokeCountdownStyle.entries.size)
        assertEquals(20f, computeKaraokeCountdownSizeDp(0.5f), 0.001f)
        assertEquals(30f, computeKaraokeCountdownSizeDp(1.5f), 0.001f)
        assertEquals(100f, computeKaraokeCountdownSizeDp(8.0f), 0.001f)
        assertEquals(10f, computeKaraokeCountdownSpacingDp(1.0f), 0.001f)
        assertEquals(15f, computeKaraokeCountdownSpacingDp(1.5f), 0.001f)
        assertEquals(36f, computeKaraokeCountdownSpacingDp(5.0f), 0.001f)
    }

    @Test
    fun sweepAndCountdownBorderHelpers_respectZeroMinimumAndClamp() {
        // Default 0f/0f MUST stay on pure hardware clipRect fast path
        assertTrue(isPureClipSweep(0f, 0f))
        assertFalse(isPureClipSweep(0.5f, 0f))
        assertFalse(isPureClipSweep(0f, 0.5f))

        // Feather range stays strictly outside glyph bleed bounds at progress 0 and 1
        val (s0, e0) = computeKaraokeFeatherRange(progress = 0f, widthPx = 100f, bleedPx = 4f, featherPx = 20f)
        assertTrue("Expected feather end <= -bleed at 0f, got $e0", e0 <= -4f + 0.001f)
        val (s1, _) = computeKaraokeFeatherRange(progress = 1f, widthPx = 100f, bleedPx = 4f, featherPx = 20f)
        assertTrue("Expected feather start >= width+bleed at 1f, got $s1", s1 >= 104f - 0.001f)
        assertTrue(s0 < e0)

        // Lyric brush stops are strictly monotonic and razor sharp at 0f
        val (sharpA, sharpB) = computeSweepBrushStops(progress = 0.5f, widthPx = 120f, featherPx = 0f, blurPx = 0f)
        assertTrue(sharpA < sharpB)
        assertTrue((sharpB - sharpA) <= 0.005f)
        val (softA, softB) = computeSweepBrushStops(progress = 0.5f, widthPx = 120f, featherPx = 30f, blurPx = 0f)
        assertTrue(softA < softB)
        assertTrue((softB - softA) > 0.1f)

        // Countdown border width starts at 0f and clamps to [0, 10] dp
        assertEquals(0f to 0f, computeKaraokeCountdownStrokePx(0f, density = 3f))
        assertEquals(0f to 0f, computeKaraokeCountdownStrokePx(-2f, density = 3f))
        val (outer2, inner2) = computeKaraokeCountdownStrokePx(2f, density = 3f)
        assertEquals(12f, outer2, 0.001f)
        assertEquals(6f, inner2, 0.001f)
        val (outerMax, innerMax) = computeKaraokeCountdownStrokePx(99f, density = 2f)
        assertEquals(40f, outerMax, 0.001f)
        assertEquals(20f, innerMax, 0.001f)
    }

    @Test
    fun overlappingLyrics_turnoverFinishedCompanionWithoutSlotJumping() {
        assertEquals(KaraokeCountdownColorSource.FOLLOW_KARAOKE, KaraokeCountdownColorSource.fromId(null))
        assertEquals(KaraokeCountdownColorSource.CUSTOM, KaraokeCountdownColorSource.fromId("custom"))

        // Special overlapping lyrics: Line 0 stays singing until 10s while Line 1 finishes at 6s
        val lines = listOf(
            wordTimedLine(0, 1_000L, 10_000L),
            wordTimedLine(1, 3_000L, 6_000L),
            wordTimedLine(2, 7_000L, 12_000L),
            wordTimedLine(3, 11_000L, 15_000L),
        )

        // While singing Line 0 & Line 1 together -> (0, 1)
        val both = computeKaraokeClassicSlots(lines, 5_000L)
        assertEquals(0, both.topLineIndex)
        assertEquals(1, both.bottomLineIndex)

        // Line 1 ALREADY finished (6_000 < 6_500) while Line 0 is STILL singing (10_000 >= 6_500)
        // -> MUST fade out Line 1 and fade in Line 2 in bottomRight slot, keeping Line 0 in topLeft!
        val turnover1 = computeKaraokeClassicSlots(lines, 6_500L)
        assertEquals(0, turnover1.topLineIndex)
        assertEquals(2, turnover1.bottomLineIndex)

        // Both Line 0 & Line 2 singing together -> (0, 2)
        val bothNext = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(0, bothNext.topLineIndex)
        assertEquals(2, bothNext.bottomLineIndex)

        // Now Line 0 finishes at 10s while Line 2 is STILL singing until 12s
        // -> Line 2 stays anchored in bottomRight (NO jumping!), Line 0 yields to Line 3 in topLeft
        val turnover2 = computeKaraokeClassicSlots(lines, 10_500L)
        assertEquals(3, turnover2.topLineIndex)
        assertEquals(2, turnover2.bottomLineIndex)

        // At phrase end (both final lines) -> keep (3, 2) together
        val phraseEnd = computeKaraokeClassicSlots(lines, 12_500L)
        assertEquals(3, phraseEnd.topLineIndex)
        assertEquals(2, phraseEnd.bottomLineIndex)

        // Triple overlap where Line 0 spans over Lines 1, 2, AND 3
        val triple = listOf(
            wordTimedLine(0, 1_000L, 15_000L),
            wordTimedLine(1, 2_000L, 4_000L),
            wordTimedLine(2, 5_000L, 7_000L),
            wordTimedLine(3, 8_000L, 16_000L),
        )
        assertEquals(0 to 1, computeKaraokeClassicSlots(triple, 3_000L).let { it.topLineIndex to it.bottomLineIndex })
        assertEquals(0 to 2, computeKaraokeClassicSlots(triple, 4_500L).let { it.topLineIndex to it.bottomLineIndex })
        assertEquals(0 to 3, computeKaraokeClassicSlots(triple, 7_500L).let { it.topLineIndex to it.bottomLineIndex })

        // Overlap with >= 3.5s gap between Line 1 end and Line 2 start while Line 0 is still active
        val heldOverGap = listOf(
            wordTimedLine(0, 1_000L, 11_000L),
            wordTimedLine(1, 2_000L, 4_000L),
            wordTimedLine(2, 9_000L, 13_000L),
        )
        val duringHeld = computeKaraokeClassicSlots(heldOverGap, 5_000L)
        assertEquals(0, duringHeld.topLineIndex)
        assertEquals(2, duringHeld.bottomLineIndex)
    }

    @Test
    fun karaokeWidthFitScale_neverShrinksWhenRoomExistsAndFitsProportionallyWhenOverflowing() {
        // Long line text that easily fits inside a wide landscape viewport MUST keep exact 1.0f scale
        assertEquals(1.0f, computeKaraokeWidthFitScale(measuredTextWidthPx = 680f, fixedPaddingPx = 40f, availableWidthPx = 1000f), 0.0001f)
        assertEquals(1.0f, computeKaraokeWidthFitScale(measuredTextWidthPx = 960f, fixedPaddingPx = 40f, availableWidthPx = 1000f), 0.0001f)

        // When measured text + padding overflows available width, shrink cleanly so fitted width stays <= available width
        val fitted = computeKaraokeWidthFitScale(measuredTextWidthPx = 1200f, fixedPaddingPx = 40f, availableWidthPx = 1000f)
        assertTrue("Expected scale < 1.0f when overflowing, got $fitted", fitted < 1.0f)
        assertTrue("Expected fitted line width <= availableWidthPx", 1200f * fitted + 40f <= 1000f)

        // Very extreme overflow clamps cleanly to MIN_KARAOKE_AUTO_SHRINK_SCALE
        assertEquals(
            MIN_KARAOKE_AUTO_SHRINK_SCALE,
            computeKaraokeWidthFitScale(measuredTextWidthPx = 5000f, fixedPaddingPx = 40f, availableWidthPx = 1000f),
            0.0001f,
        )

        // Width-fit override flows proportionally into base, ruby, and translation
        val (base, ruby, trans) = computeKaraokeScaledFontSizes(
            heroFontSp = 50f,
            rubyFontSp = 18f,
            translationFontSp = 28f,
            plainText = "非常长非常长非常长非常长非常长非常长非常长非常长的一句歌词",
            overflowMode = KaraokeOverflowMode.SHRINK,
            widthFitScale = 1.0f,
        )
        assertEquals(45f, base, 0.001f)
        assertEquals(18f, ruby, 0.001f)
        assertEquals(20.16f, trans, 0.001f)
    }

    @Test
    fun coverDynamicViewport_driftsOffCenterWhileStrictlyCoveringViewport() {
        val scenarios = listOf(
            Triple(2400f, 1080f, 1.0f),   // Square album cover on wide landscape phone
            Triple(2400f, 1080f, 1.78f),  // 16:9 cover on 20:9 landscape phone
            Triple(2400f, 1080f, 0.75f),  // Portrait cover on landscape phone
            Triple(1080f, 2400f, 1.0f),   // Square cover on portrait phone
            Triple(1080f, 2400f, 1.78f),  // Wide cover on portrait phone
            Triple(1920f, 1080f, null),   // Unknown aspect ratio fallback
        )

        for ((viewW, viewH, imgRatio) in scenarios) {
            val staticT = computeCoverDynamicViewportTransform(viewW, viewH, imgRatio, motionEnabled = false, phase = 1.2f)
            assertEquals(1.0f, staticT.scale, 0.0001f)
            assertEquals(0f, staticT.translationX, 0.0001f)
            assertEquals(0f, staticT.translationY, 0.0001f)

            var sawOffCenter = false
            for (step in 0 until 64) {
                val phase = (step.toFloat() / 64f) * MV_TWO_PI
                val t = computeCoverDynamicViewportTransform(viewW, viewH, imgRatio, motionEnabled = true, phase = phase)
                val scaledW = t.baseWidthPx * t.scale
                val scaledH = t.baseHeightPx * t.scale
                val left = (viewW - scaledW) * 0.5f + t.translationX
                val right = (viewW + scaledW) * 0.5f + t.translationX
                val top = (viewH - scaledH) * 0.5f + t.translationY
                val bottom = (viewH + scaledH) * 0.5f + t.translationY

                assertTrue("Left edge leaked ($left) for $viewW x $viewH ratio=$imgRatio", left <= 0.01f)
                assertTrue("Right edge leaked ($right < $viewW) for $viewW x $viewH ratio=$imgRatio", right >= viewW - 0.01f)
                assertTrue("Top edge leaked ($top) for $viewW x $viewH ratio=$imgRatio", top <= 0.01f)
                assertTrue("Bottom edge leaked ($bottom < $viewH) for $viewW x $viewH ratio=$imgRatio", bottom >= viewH - 0.01f)

                if (abs(t.translationX) > 5f || abs(t.translationY) > 5f) {
                    sawOffCenter = true
                }
            }
            assertTrue("Expected dynamic drift off-center for $viewW x $viewH ratio=$imgRatio", sawOffCenter)
        }
    }

    @Test
    fun rapidIntroCredits_areFilteredAndShowConcise5sIntroCard() {
        val creditLines = listOf(
            LyricLine(0, 1L, 534L, listOf(LyricSegment("天地龙鳞 - 王力宏", 1L, 534L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 534L, 710L, listOf(LyricSegment("词：方文山", 534L, 710L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 710L, 877L, listOf(LyricSegment("曲：王力宏", 710L, 877L)), isWordTimed = false, isCredit = true),
            LyricLine(3, 877L, 1_027L, listOf(LyricSegment("编曲：唐达", 877L, 1_027L)), isWordTimed = false, isCredit = true),
            LyricLine(4, 1_027L, 1_177L, listOf(LyricSegment("制作人：王力宏", 1_027L, 1_177L)), isWordTimed = false, isCredit = true),
            LyricLine(5, 1_177L, 1_350L, listOf(LyricSegment("宣传：陈静", 1_177L, 1_350L)), isWordTimed = false, isCredit = true),
        )
        val realLyrics = listOf(
            wordTimedLine(6, 19_039L, 23_500L, text = "这江山"),
            wordTimedLine(7, 23_600L, 27_000L, text = "谁画的"),
        )
        val allLines = creditLines + realLyrics

        val singable = filterKaraokeSingableLines(allLines)
        assertEquals(2, singable.size)
        assertEquals(6, singable[0].index)

        // Intro card caps strictly to 5.0s even when first singable line starts at 19.039s
        val card = computeKaraokeIntroCardData(
            allLines = allLines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertTrue(card != null)
        assertEquals(KTV_INTRO_CARD_MAX_DURATION_MS, card!!.displayEndMs)
        assertEquals(5_000L, card.displayEndMs)
        assertEquals("天地龙鳞", card.title)
        assertEquals("王力宏", card.artist)
        assertEquals(listOf("词：方文山", "曲：王力宏", "编曲：唐达", "制作人：王力宏"), card.credits)

        // After 5.0s -> card is gone, countdown starts cleanly at T-3.5s (15_539ms)
        val cue = computeKaraokeClassicSlots(singable, 15_539L)
        assertEquals(0, cue.topLineIndex)
        assertEquals(0, cue.countdownTargetIndex)
        assertEquals(3_500L, cue.countdownRemainingMs)

        // Shorter intro (starts at 8.0s -> available window 3.5s before 4.5s preload)
        val shorterCard = computeKaraokeIntroCardData(
            allLines = creditLines + listOf(wordTimedLine(6, 8_000L, 12_000L)),
            singableLines = listOf(wordTimedLine(6, 8_000L, 12_000L)),
            trackTitle = "天地龙鳞",
            trackArtist = "王力宏",
        )
        assertEquals(3_500L, shorterCard?.displayEndMs)

        // Very short intro (starts at 5.0s -> available window 0.5s < 1.8s) -> hidden
        val tinyCard = computeKaraokeIntroCardData(
            allLines = listOf(wordTimedLine(0, 5_000L, 9_000L)),
            singableLines = listOf(wordTimedLine(0, 5_000L, 9_000L)),
            trackTitle = "天地龙鳞",
            trackArtist = "王力宏",
        )
        assertEquals(null, tinyCard)

        // Defensive burst filter even when isCredit=false
        val untaggedBurst = listOf(
            wordTimedLine(0, 0L, 200L),
            wordTimedLine(1, 200L, 400L),
            wordTimedLine(2, 400L, 600L),
            wordTimedLine(3, 10_000L, 14_000L),
        )
        val defensiveFiltered = filterKaraokeSingableLines(untaggedBurst)
        assertEquals(1, defensiveFiltered.size)
        assertEquals(3, defensiveFiltered[0].index)
    }

    @Test
    fun mixedLines_neverFlipFlopKaraokeMode_andComposerCreditFits() {
        val mixed = listOf(
            wordTimedLine(0, 272L, 2_290L, text = "DYNAMITE - 倉木麻衣"),
            lineTimedLine(1, 2_290L, 4_248L, text = "作词：倉木麻衣"),
            lineTimedLine(2, 4_248L, 6_077L, text = "作曲：Tesung Kim・Coach&Sendo・Katerina Bramley"),
            lineTimedLine(3, 6_077L, 7_975L, text = "编曲：Coach&Sendo"),
            wordTimedLine(4, 15_691L, 20_689L, text = "感情"),
        )
        // Even if a song somehow has line-timed lines mixed with word-timed lines, never flip-flop
        for (t in listOf(500L, 3_000L, 5_000L, 7_000L, 12_000L, 16_000L)) {
            assertFalse("Expected Karaoke mode at t=$t", computeKaraokeClassicSlots(mixed, t).isLineTimedMode)
        }

        // Composer list (42 chars) is preserved on the 5s intro card
        val taggedCredits = mixed.subList(0, 4).map { it.copy(isCredit = true, isWordTimed = false) }
        val singable = listOf(mixed[4])
        val card = computeKaraokeIntroCardData(
            allLines = taggedCredits + singable,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertTrue(card != null)
        assertEquals(5_000L, card!!.displayEndMs)
        assertEquals(3, card.credits.size)
        assertEquals("作曲：Tesung Kim・Coach&Sendo・Katerina Bramley", card.credits[1])
    }

    @Test
    fun tightGapAndDuetTieInIntros_behaveCleanlyInKaraoke() {
        // 雕琢: credits 0.456..2.578s, singing starts at 3.889s (no room for blocking intro card)
        val tightAll = listOf(
            LyricLine(0, 456L, 962L, listOf(LyricSegment("雕琢 - 杜婧荧", 456L, 962L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 962L, 1_764L, listOf(LyricSegment("词：刘昭", 962L, 1_764L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 1_764L, 2_578L, listOf(LyricSegment("曲：钱琦", 1_764L, 2_578L)), isWordTimed = false, isCredit = true),
            wordTimedLine(3, 3_889L, 5_086L, text = "岁月辽阔"),
            wordTimedLine(4, 5_086L, 8_982L, text = "漫天桃花燃尽沉默"),
        )
        val tightSingable = filterKaraokeSingableLines(tightAll)
        assertEquals(2, tightSingable.size)
        assertEquals(3_889L, tightSingable[0].startMs)
        assertEquals(
            null,
            computeKaraokeIntroCardData(tightAll, tightSingable, trackTitle = "雕琢", trackArtist = "杜婧荧"),
        )
        val cueAt389 = computeKaraokeClassicSlots(tightSingable, 389L)
        assertFalse(cueAt389.isLineTimedMode)
        assertEquals(0, cueAt389.topLineIndex)
        assertEquals(0, cueAt389.countdownTargetIndex)
        assertEquals(3_500L, cueAt389.countdownRemainingMs)

        // 穿越 (TV版): credits 0.343..5.317s, singing starts at 16.300s -> 5s intro card
        val tvAll = listOf(
            LyricLine(0, 343L, 1_971L, listOf(LyricSegment("穿越 (TV版) - 张萌/王海祥", 343L, 1_971L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 1_971L, 3_289L, listOf(LyricSegment("电视剧《神话》片头曲", 1_971L, 3_289L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 3_289L, 4_303L, listOf(LyricSegment("作词：严丹丹", 3_289L, 4_303L)), isWordTimed = false, isCredit = true),
            LyricLine(3, 4_303L, 5_317L, listOf(LyricSegment("作曲：刘佳/严丹丹", 4_303L, 5_317L)), isWordTimed = false, isCredit = true),
            wordTimedLine(4, 16_300L, 17_770L, text = "前世注定"),
            wordTimedLine(5, 17_970L, 19_750L, text = "逃不脱这命运"),
        )
        val tvSingable = filterKaraokeSingableLines(tvAll)
        assertEquals(2, tvSingable.size)
        val tvCard = computeKaraokeIntroCardData(tvAll, tvSingable, trackTitle = "", trackArtist = "")
        assertTrue(tvCard != null)
        assertEquals(5_000L, tvCard!!.displayEndMs)
        assertEquals("穿越", tvCard.title)
        assertEquals("TV版", tvCard.versionNote)
        assertEquals("张萌/王海祥", tvCard.artist)
        assertEquals(listOf("作词：严丹丹", "作曲：刘佳/严丹丹"), tvCard.credits)
    }

    @Test
    fun splitTitleAndVersionNote_handlesHalfFullWidthAndEdgeCases() {
        assertEquals("穿越" to "TV版", splitTitleAndVersionNote("穿越 (TV版)"))
        assertEquals("流れ星☆キラリ" to "TV Version", splitTitleAndVersionNote("流れ星☆キラリ（TV Version）"))
        assertEquals("Growing of my heart" to "TV Size · Remastered", splitTitleAndVersionNote("Growing of my heart (TV Size)（Remastered）"))
        assertEquals("Be Somewhere" to "Live", splitTitleAndVersionNote("Be Somewhere(Live)"))
        assertEquals("Growing of my heart" to "", splitTitleAndVersionNote("Growing of my heart"))
        assertEquals("(Title Only)" to "", splitTitleAndVersionNote("(Title Only)"))
        assertEquals("(I Can't Get No) Satisfaction" to "", splitTitleAndVersionNote("(I Can't Get No) Satisfaction"))
        assertEquals("Song ()" to "", splitTitleAndVersionNote("Song ()"))

        // If trackTitle omits the trailing parenthetical while TTML L1 header includes it for the same base title, pull the note
        val headerFallbackAll = listOf(
            LyricLine(0, 398L, 1_781L, listOf(LyricSegment("Growing of my heart（TV Size） - 倉木麻衣", 398L, 1_781L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 1_781L, 2_934L, listOf(LyricSegment("词：倉木麻衣", 1_781L, 2_934L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 2_934L, 4_089L, listOf(LyricSegment("曲：大野愛果", 2_934L, 4_089L)), isWordTimed = false, isCredit = true),
            wordTimedLine(3, 15_681L, 23_082L, text = "未来へ"),
        )
        val card = computeKaraokeIntroCardData(
            allLines = headerFallbackAll,
            singableLines = listOf(headerFallbackAll[3]),
            trackTitle = "Growing of my heart",
            trackArtist = "倉木麻衣",
        )
        assertEquals("Growing of my heart", card?.title)
        assertEquals("TV Size", card?.versionNote)
        assertEquals("倉木麻衣", card?.artist)
        assertEquals(listOf("词：倉木麻衣", "曲：大野愛果"), card?.credits)
        assertEquals(5_000L, card?.displayEndMs)
    }

    @Test
    fun effectiveAtomFeather_capsNarrowGlyphsAndPreservesWidePhrases() {
        // Narrow 100px CJK glyph caps large 72px feather to 38px so sweep stays responsive
        assertEquals(38f, computeEffectiveAtomFeatherPx(requestedFeatherPx = 72f, visibleWidthPx = 100f), 0.001f)
        // Small requested feather (12px) on 100px glyph is preserved
        assertEquals(12f, computeEffectiveAtomFeatherPx(requestedFeatherPx = 12f, visibleWidthPx = 100f), 0.001f)
        // Wide 400px phrase keeps the full 72px feather uncapped
        assertEquals(72f, computeEffectiveAtomFeatherPx(requestedFeatherPx = 72f, visibleWidthPx = 400f), 0.001f)

        // Without blur padding in sweep range, progress 0.5 hits exact glyph midpoint (50px)
        val clampedFeather = computeEffectiveAtomFeatherPx(requestedFeatherPx = 72f, visibleWidthPx = 100f)
        val (sMid, eMid) = computeKaraokeFeatherRange(progress = 0.5f, widthPx = 100f, bleedPx = 0f, featherPx = clampedFeather)
        val midPoint = (sMid + eMid) * 0.5f
        assertEquals(50f, midPoint, 0.001f)

        // And progress 0.15 already shows lit edge inside the glyph (no dead-air stall)
        val (_, eEarly) = computeKaraokeFeatherRange(progress = 0.15f, widthPx = 100f, bleedPx = 0f, featherPx = clampedFeather)
        assertTrue("Expected early feather edge well inside glyph, got $eEarly", eEarly > 15f)
    }

    @Test
    fun midSongInfoCards_showBrieflyWhenInterludeHasRoom() {
        // 《アイのシナリオ》: singing L1..L2 (ends 12.029s), mid-song credits L3..L5, singing L6 (starts 22.158s)
        val scenarioAll = listOf(
            wordTimedLine(0, 830L, 6_286L, text = "世界欺く"),
            wordTimedLine(1, 6_371L, 12_029L, text = "ほどいて真実"),
            LyricLine(2, 12_140L, 12_740L, listOf(LyricSegment("アイのシナリオ - CHiCO with HoneyWorks", 12_140L, 12_740L)), isWordTimed = false, isCredit = true),
            LyricLine(3, 12_740L, 13_471L, listOf(LyricSegment("词：HoneyWorks", 12_740L, 13_471L)), isWordTimed = false, isCredit = true),
            LyricLine(4, 13_471L, 14_079L, listOf(LyricSegment("曲：HoneyWorks", 13_471L, 14_079L)), isWordTimed = false, isCredit = true),
            wordTimedLine(5, 22_158L, 27_187L, text = "大胆不敵な"),
        )
        val scenarioSingable = filterKaraokeSingableLines(scenarioAll)
        assertEquals(3, scenarioSingable.size)

        val cards = computeKaraokeInfoCards(scenarioAll, scenarioSingable, trackTitle = "", trackArtist = "")
        assertEquals(1, cards.size)
        val mid = cards[0]
        assertEquals("アイのシナリオ", mid.title)
        assertEquals("CHiCO with HoneyWorks", mid.artist)
        assertEquals(listOf("词：HoneyWorks", "曲：HoneyWorks"), mid.credits)
        assertEquals(12_449L, mid.displayStartMs)
        assertEquals(KTV_MID_CARD_MAX_DURATION_MS, mid.displayEndMs - mid.displayStartMs)
        assertEquals(16_449L, mid.displayEndMs)
        // Leaves ample room before T-3.5s countdown (18_658ms)
        assertTrue(mid.displayEndMs < 22_158L - 3_500L)

        // Tighter interlude (gap 7.0s -> available 2.73s) shrinks cleanly
        val tightMidAll = listOf(
            wordTimedLine(0, 1_000L, 5_000L, text = "Verse 1"),
            LyricLine(1, 5_200L, 6_000L, listOf(LyricSegment("词：Test", 5_200L, 6_000L)), isWordTimed = false, isCredit = true),
            wordTimedLine(2, 12_000L, 16_000L, text = "Verse 2"),
        )
        val tightMidCards = computeKaraokeInfoCards(tightMidAll, filterKaraokeSingableLines(tightMidAll), "Song", "Artist")
        assertEquals(1, tightMidCards.size)
        assertEquals(5_420L, tightMidCards[0].displayStartMs)
        assertEquals(8_150L, tightMidCards[0].displayEndMs)

        // Too-short interlude (gap 4.5s) skips the mid-song card completely
        val shortMidAll = listOf(
            wordTimedLine(0, 1_000L, 5_000L, text = "Verse 1"),
            LyricLine(1, 5_200L, 6_000L, listOf(LyricSegment("词：Test", 5_200L, 6_000L)), isWordTimed = false, isCredit = true),
            wordTimedLine(2, 9_500L, 14_000L, text = "Verse 2"),
        )
        assertTrue(computeKaraokeInfoCards(shortMidAll, filterKaraokeSingableLines(shortMidAll), "Song", "Artist").isEmpty())

        // 《落花 - 李小璐》: L1 starts at 0.780s (no intro card), L4 ends 18.070s, credits 18.618..21.875s, L8 starts 41.380s -> 4.0s mid-song card
        val luoHuaAll = listOf(
            wordTimedLine(0, 780L, 4_710L, text = "花开的时候最珍贵"),
            wordTimedLine(1, 14_190L, 18_070L, text = "花需要人安慰"),
            LyricLine(2, 18_618L, 19_751L, listOf(LyricSegment("落花 - 李小璐", 18_618L, 19_751L)), isWordTimed = false, isCredit = true),
            LyricLine(3, 19_751L, 20_782L, listOf(LyricSegment("词：于正", 19_751L, 20_782L)), isWordTimed = false, isCredit = true),
            LyricLine(4, 20_782L, 21_875L, listOf(LyricSegment("曲：毛慧", 20_782L, 21_875L)), isWordTimed = false, isCredit = true),
            wordTimedLine(5, 41_380L, 43_930L, text = "一生要哭多少回"),
        )
        val luoHuaCards = computeKaraokeInfoCards(luoHuaAll, filterKaraokeSingableLines(luoHuaAll), trackTitle = "落花", trackArtist = "李小璐")
        assertEquals(1, luoHuaCards.size)
        val luoHuaCard = luoHuaCards[0]
        assertEquals("落花", luoHuaCard.title)
        assertEquals("李小璐", luoHuaCard.artist)
        assertEquals(listOf("词：于正", "曲：毛慧"), luoHuaCard.credits)
        assertEquals(18_618L, luoHuaCard.displayStartMs)
        assertEquals(22_618L, luoHuaCard.displayEndMs)
    }

    @Test
    fun unmatchedCreditLines_fallBackToDefaultKaraokeSweepWhileCardedCreditsStayHidden() {
        // 1. Tight intro (《雕琢》): no intro card generated -> leading credit lines MUST remain and sweep as Karaoke
        val tightAll = listOf(
            LyricLine(0, 456L, 962L, listOf(LyricSegment("雕琢 - 杜婧荧", 456L, 962L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 962L, 1_764L, listOf(LyricSegment("词：刘昭", 962L, 1_764L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 1_764L, 2_578L, listOf(LyricSegment("曲：钱琦", 1_764L, 2_578L)), isWordTimed = false, isCredit = true),
            wordTimedLine(3, 3_889L, 5_086L, text = "岁月辽阔"),
            wordTimedLine(4, 5_086L, 8_982L, text = "漫天桃花燃尽沉默"),
        )
        val tightSingable = filterKaraokeSingableLines(tightAll)
        val tightResult = computeKaraokeInfoCardsWithCoverage(tightAll, tightSingable, "雕琢", "杜婧荧")
        assertTrue(tightResult.cards.isEmpty())
        assertTrue(tightResult.coveredLineIndices.isEmpty())
        val tightDisplay = resolveKaraokeDisplayLines(tightAll, tightSingable, tightResult.coveredLineIndices)
        assertEquals(5, tightDisplay.size)
        assertTrue(tightDisplay.take(3).all { it.hasWordTiming })
        val slotDuringIntroCredit = computeKaraokeClassicSlots(tightDisplay, 600L)
        assertFalse(slotDuringIntroCredit.isLineTimedMode)
        assertEquals(0, slotDuringIntroCredit.topLineIndex)
        assertEquals(1, slotDuringIntroCredit.bottomLineIndex)

        // 2. Roomy intro with matched card: credit lines MUST stay hidden behind the info card
        val cardedAll = listOf(
            LyricLine(0, 1L, 534L, listOf(LyricSegment("天地龙鳞 - 王力宏", 1L, 534L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 534L, 710L, listOf(LyricSegment("词：方文山", 534L, 710L)), isWordTimed = false, isCredit = true),
            wordTimedLine(2, 19_039L, 23_500L, text = "这江山"),
        )
        val cardedSingable = filterKaraokeSingableLines(cardedAll)
        val cardedResult = computeKaraokeInfoCardsWithCoverage(cardedAll, cardedSingable, "", "")
        assertEquals(1, cardedResult.cards.size)
        assertEquals(setOf(0, 1), cardedResult.coveredLineIndices)
        val cardedDisplay = resolveKaraokeDisplayLines(cardedAll, cardedSingable, cardedResult.coveredLineIndices)
        assertEquals(listOf(2), cardedDisplay.map { it.index })

        // 3. Unmatched mid-song credit (gap 4.5s) AND unmatched outro credit MUST both remain in Karaoke timeline
        val mixedFallbackAll = listOf(
            wordTimedLine(0, 1_000L, 5_000L, text = "Verse 1"),
            LyricLine(1, 5_200L, 6_000L, listOf(LyricSegment("词：Test", 5_200L, 6_000L)), isWordTimed = false, isCredit = true),
            wordTimedLine(2, 9_500L, 14_000L, text = "Verse 2"),
            LyricLine(3, 14_500L, 16_000L, listOf(LyricSegment("曲：Test", 14_500L, 16_000L)), isWordTimed = false, isCredit = true),
        )
        val mixedSingable = filterKaraokeSingableLines(mixedFallbackAll)
        val mixedResult = computeKaraokeInfoCardsWithCoverage(mixedFallbackAll, mixedSingable, "Song", "Artist")
        assertTrue(mixedResult.cards.isEmpty())
        val mixedDisplay = resolveKaraokeDisplayLines(mixedFallbackAll, mixedSingable, mixedResult.coveredLineIndices)
        assertEquals(listOf(0, 1, 2, 3), mixedDisplay.map { it.index })
        assertTrue(mixedDisplay[1].hasWordTiming)
        assertTrue(mixedDisplay[3].hasWordTiming)

        // 4. Pure line-timed song stays line-timed even when unmatched credit lines are restored
        val lineOnlyAll = listOf(
            LyricLine(0, 200L, 1_200L, listOf(LyricSegment("词：Test", 200L, 1_200L)), isWordTimed = false, isCredit = true),
            lineTimedLine(1, 2_000L, 5_000L, text = "LRC 1"),
        )
        val lineOnlySingable = filterKaraokeSingableLines(lineOnlyAll)
        val lineOnlyDisplay = resolveKaraokeDisplayLines(lineOnlyAll, lineOnlySingable, emptySet())
        assertTrue(lineOnlyDisplay.none { it.hasWordTiming })
    }

    @Test
    fun enhancedLrcAndUntaggedBracketedMidTtml_produceKaraokeInfoCards() {
        // 1. Enhanced LRC with line-timed intro credits (《雨蝶 - 李翊君》)
        val yuDieLrc = """
            [00:00.76]雨蝶 - 李翊君
            [00:01.58]词：许常德/琼瑶
            [00:02.69]曲：张宇
            [00:03.37]
            [00:30.896]<00:30.896>爱到<00:31.564>心<00:32.244>破<00:32.546>碎<00:32.996> <00:33.105>也别去怪<00:34.361>谁<00:34.765>
            [00:38.360]<00:38.360>就算<00:39.082>流干泪<00:40.870>心成灰<00:42.821>
        """.trimIndent()
        val yuDieDoc = (com.example.parser.LyricFormatParser.parse(yuDieLrc) as com.example.model.TtmlParseResult.Success).document
        val yuDieSingable = filterKaraokeSingableLines(yuDieDoc.lines)
        val yuDieResult = computeKaraokeInfoCardsWithCoverage(
            allLines = yuDieDoc.lines,
            singableLines = yuDieSingable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, yuDieResult.cards.size)
        val introCard = yuDieResult.cards[0]
        assertEquals("雨蝶", introCard.title)
        assertEquals("李翊君", introCard.artist)
        assertEquals(listOf("词：许常德/琼瑶", "曲：张宇"), introCard.credits)
        assertEquals(0L, introCard.displayStartMs)
        assertEquals(5_000L, introCard.displayEndMs)
        assertEquals(setOf(0, 1, 2), yuDieResult.coveredLineIndices)
        val yuDieDisplay = resolveKaraokeDisplayLines(yuDieDoc.lines, yuDieSingable, yuDieResult.coveredLineIndices)
        assertEquals(listOf(3, 4), yuDieDisplay.map { it.index })

        // 2. Untagged mid-song TTML credit block with bracketed title (《セツナユメミシ》)
        val ttml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
              <body>
                <div begin="0:00.001" end="0:25.730">
                  <p begin="0:00.001" end="0:05.562" itunes:key="L1" ttm:agent="v1"><span begin="0:00.001" end="0:02.000">刹那</span><span begin="0:02.000" end="0:05.562">の憂い</span></p>
                  <p begin="0:05.868" end="0:10.968" itunes:key="L2" ttm:agent="v1"><span begin="0:05.868" end="0:08.000">ふたり</span><span begin="0:08.000" end="0:10.968">風に乗る</span></p>
                  <p begin="0:11.331" end="0:11.837" itunes:key="L3" ttm:agent="v1"><span begin="0:11.331" end="0:11.837">「セツナユメミシ」</span></p>
                  <p begin="0:11.837" end="0:12.374" itunes:key="L4" ttm:agent="v1"><span begin="0:11.837" end="0:12.374">作詞：首藤義勝</span></p>
                  <p begin="0:12.374" end="0:13.105" itunes:key="L5" ttm:agent="v1"><span begin="0:12.374" end="0:13.105">作曲：首藤義勝</span></p>
                  <p begin="0:13.105" end="0:13.806" itunes:key="L6" ttm:agent="v1"><span begin="0:13.105" end="0:13.806">編曲：KEYTALK &amp; NARASAKI</span></p>
                  <p begin="0:13.806" end="0:14.311" itunes:key="L7" ttm:agent="v1"><span begin="0:13.806" end="0:14.311">歌：KEYTALK</span></p>
                  <p begin="0:20.336" end="0:25.730" itunes:key="L8" ttm:agent="v1"><span begin="0:20.336" end="0:23.000">放課後は</span><span begin="0:23.000" end="0:25.730">奇想天外</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val ttmlDoc = (com.example.parser.LyricFormatParser.parse(ttml) as com.example.model.TtmlParseResult.Success).document
        assertTrue("Expected L3..L7 marked as credits: ${ttmlDoc.lines.map { it.plainText to it.isCredit }}", ttmlDoc.lines.subList(2, 7).all { it.isCredit })
        assertFalse(ttmlDoc.lines[0].isCredit)
        assertFalse(ttmlDoc.lines[1].isCredit)
        assertFalse(ttmlDoc.lines[7].isCredit)

        val ttmlSingable = filterKaraokeSingableLines(ttmlDoc.lines)
        val ttmlResult = computeKaraokeInfoCardsWithCoverage(
            allLines = ttmlDoc.lines,
            singableLines = ttmlSingable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, ttmlResult.cards.size)
        val midCard = ttmlResult.cards[0]
        assertEquals("セツナユメミシ", midCard.title)
        assertEquals("KEYTALK", midCard.artist)
        assertEquals(listOf("作詞：首藤義勝", "作曲：首藤義勝", "編曲：KEYTALK & NARASAKI"), midCard.credits)
        assertEquals(11_388L, midCard.displayStartMs)
        assertEquals(15_388L, midCard.displayEndMs)
        assertEquals(setOf(2, 3, 4, 5, 6), ttmlResult.coveredLineIndices)
        val ttmlDisplay = resolveKaraokeDisplayLines(ttmlDoc.lines, ttmlSingable, ttmlResult.coveredLineIndices)
        assertEquals(listOf(0, 1, 7), ttmlDisplay.map { it.index })
    }

    @Test
    fun languageQualifiedLyricCredits_areAllMarkedAndDisplayedOnKaraokeInfoCard() {
        val musicIsMyThingTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
              <body>
                <div begin="0:00.240" end="0:24.988">
                  <p begin="0:00.240" end="0:01.414" itunes:key="L1" ttm:agent="v1"><span begin="0:00.240" end="0:01.414">MUSIC IS MY THING - Dream</span></p>
                  <p begin="0:01.414" end="0:02.528" itunes:key="L2" ttm:agent="v1"><span begin="0:01.414" end="0:02.528">作詞：Fonny De Wulf・John Saull</span></p>
                  <p begin="0:02.528" end="0:03.665" itunes:key="L3" ttm:agent="v1"><span begin="0:02.528" end="0:03.665">日本語作詞：海老根祐子</span></p>
                  <p begin="0:03.665" end="0:04.565" itunes:key="L4" ttm:agent="v1"><span begin="0:03.665" end="0:04.565">作曲：Fonny De Wulf・John Saull</span></p>
                  <p begin="0:16.751" end="0:24.988" itunes:key="L5" ttm:agent="v1"><span begin="0:16.751" end="0:18.061">Ring</span> <span begin="0:18.061" end="0:19.995">my bell</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(musicIsMyThingTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.subList(0, 4).all { it.isCredit && !it.hasWordTiming })
        assertFalse(doc.lines[4].isCredit)
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("日本語作詞：海老根祐子"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("中国語歌詞：某某"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("中文歌詞：某某"))

        val singable = filterKaraokeSingableLines(doc.lines)
        val result = computeKaraokeInfoCardsWithCoverage(doc.lines, singable, "", "")
        assertEquals(1, result.cards.size)
        val card = result.cards[0]
        assertEquals("MUSIC IS MY THING", card.title)
        assertEquals("Dream", card.artist)
        assertEquals(
            listOf(
                "作詞：Fonny De Wulf・John Saull",
                "日本語作詞：海老根祐子",
                "作曲：Fonny De Wulf・John Saull",
            ),
            card.credits,
        )
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)

        // Mid-song untagged block with 中国語歌詞 / 中文歌詞 / 訳詞
        val midChineseTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
              <body>
                <div begin="0:00.000" end="0:25.000">
                  <p begin="0:00.000" end="0:05.000" ttm:agent="v1"><span begin="0:00.000" end="0:02.000">First</span> <span begin="0:02.000" end="0:05.000">verse</span></p>
                  <p begin="0:05.500" end="0:06.200" ttm:agent="v1"><span begin="0:05.500" end="0:06.200">作詞：Original Author</span></p>
                  <p begin="0:06.200" end="0:06.900" ttm:agent="v1"><span begin="0:06.200" end="0:06.900">中国語歌詞：Translated Author</span></p>
                  <p begin="0:06.900" end="0:07.600" ttm:agent="v1"><span begin="0:06.900" end="0:07.600">中文歌詞：TW Author</span></p>
                  <p begin="0:18.000" end="0:25.000" ttm:agent="v1"><span begin="0:18.000" end="0:21.000">Second</span> <span begin="0:21.000" end="0:25.000">verse</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val midDoc = (com.example.parser.LyricFormatParser.parse(midChineseTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(midDoc.lines.subList(1, 4).all { it.isCredit })
        val midResult = computeKaraokeInfoCardsWithCoverage(midDoc.lines, filterKaraokeSingableLines(midDoc.lines), "Song", "Artist")
        assertEquals(1, midResult.cards.size)
        assertEquals(
            listOf(
                "作詞：Original Author",
                "中国語歌詞：Translated Author",
                "中文歌詞：TW Author",
            ),
            midResult.cards[0].credits,
        )
    }

    @Test
    fun tieInThemesAndJapaneseOpEd_areShownOnKaraokeInfoCard() {
        // Chinese tie-in (《穿越 (TV版)》)
        val chuanyueAll = listOf(
            LyricLine(0, 343L, 1_971L, listOf(LyricSegment("穿越 (TV版) - 张萌/王海祥", 343L, 1_971L)), isWordTimed = false, isCredit = true),
            LyricLine(1, 1_971L, 3_289L, listOf(LyricSegment("电视剧《神话》片头曲", 1_971L, 3_289L)), isWordTimed = false, isCredit = true),
            LyricLine(2, 3_289L, 4_303L, listOf(LyricSegment("作词：严丹丹", 3_289L, 4_303L)), isWordTimed = false, isCredit = true),
            wordTimedLine(3, 16_300L, 19_000L, text = "前世注定"),
        )
        val chuanyueCard = computeKaraokeIntroCardData(chuanyueAll, filterKaraokeSingableLines(chuanyueAll), "", "")
        assertEquals("TV版", chuanyueCard?.versionNote)
        assertEquals("电视剧《神话》片头曲", chuanyueCard?.tieInNote)
        assertEquals(listOf("作词：严丹丹"), chuanyueCard?.credits)

        // Japanese work title + OP/ED (e.g. TVアニメ「名探偵コナン」OP / 境界のRINNE OP / 銀魂 ED2)
        val jpTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
              <body>
                <div begin="0:00.000" end="0:22.000">
                  <p begin="0:00.000" end="0:01.000" ttm:agent="v1"><span begin="0:00.000" end="0:01.000">Growing of my heart - 倉木麻衣</span></p>
                  <p begin="0:01.000" end="0:02.000" ttm:agent="v1"><span begin="0:01.000" end="0:02.000">名探偵コナン OP16</span></p>
                  <p begin="0:02.000" end="0:03.000" ttm:agent="v1"><span begin="0:02.000" end="0:03.000">作詞：倉木麻衣</span></p>
                  <p begin="0:16.000" end="0:22.000" ttm:agent="v1"><span begin="0:16.000" end="0:19.000">未来へ</span> <span begin="0:19.000" end="0:22.000">走ろう</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val jpDoc = (com.example.parser.LyricFormatParser.parse(jpTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(jpDoc.lines.subList(0, 3).all { it.isCredit })
        val jpCard = computeKaraokeIntroCardData(jpDoc.lines, filterKaraokeSingableLines(jpDoc.lines), "", "")
        assertEquals("名探偵コナン OP16", jpCard?.tieInNote)
        assertEquals(listOf("作詞：倉木麻衣"), jpCard?.credits)

        // Ensure regex recognizes diverse Chinese/Japanese tie-in variants without matching plain lyrics
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("TVアニメ「境界のRINNE」OPテーマ"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("劇場版『名探偵コナン』主題歌"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("銀魂 ED2"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("电影《你的名字。》片尾曲"))
        assertTrue(com.example.parser.TtmlParser.looksLikeCreditText("游戏《原神》主题曲"))
        assertFalse(com.example.parser.TtmlParser.looksLikeCreditText("I closed my eyes"))
        assertFalse(com.example.parser.TtmlParser.looksLikeCreditText("OPEN YOUR HEART"))
        assertFalse(com.example.parser.TtmlParser.looksLikeCreditText("Wake up ed"))
    }

    @Test
    fun wordTimedCredits_inEnhancedLrcAndTtml_areRecognizedAndBuildInfoCards() {
        // Enhanced LRC where intro credit lines themselves carry word-by-word <mm:ss.xx> tags
        val wordTimedElrc = """
            [00:00.50]<00:00.50>雨蝶<00:01.30> - <00:02.10>李翊君<00:03.20>
            [00:03.30]<00:03.30>词：<00:03.80>许常德/<00:04.80>琼瑶<00:06.10>
            [00:06.20]<00:06.20>曲：<00:06.70>张宇<00:08.00>
            [00:25.00]<00:25.00>爱到<00:25.60>心<00:26.20>碎<00:27.50>
        """.trimIndent()
        val elrcDoc = (com.example.parser.LyricFormatParser.parse(wordTimedElrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(elrcDoc.lines.take(3).all { it.isCredit && !it.hasWordTiming && it.segments.size == 1 })
        assertFalse(elrcDoc.lines[3].isCredit)
        val elrcCard = computeKaraokeIntroCardData(elrcDoc.lines, filterKaraokeSingableLines(elrcDoc.lines), "", "")
        assertEquals("雨蝶", elrcCard?.title)
        assertEquals("李翊君", elrcCard?.artist)
        assertEquals(listOf("词：许常德/琼瑶", "曲：张宇"), elrcCard?.credits)
        assertEquals(5_000L, elrcCard?.displayEndMs)

        // TTML where mid-song credit lines have multi-span word timing (2.0–3.2s each) and en-dash header
        val wordMidTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
              <body>
                <div begin="0:00.000" end="0:40.000">
                  <p begin="0:00.000" end="0:05.000" ttm:agent="v1"><span begin="0:00.000" end="0:02.000">First</span> <span begin="0:02.000" end="0:05.000">line</span></p>
                  <p begin="0:05.500" end="0:08.500" ttm:agent="v1"><span begin="0:05.500" end="0:06.800">Test Song</span> <span begin="0:06.800" end="0:07.200">–</span> <span begin="0:07.200" end="0:08.500">Artist Name</span></p>
                  <p begin="0:08.500" end="0:11.500" ttm:agent="v1"><span begin="0:08.500" end="0:09.200">作詞：</span><span begin="0:09.200" end="0:11.500">Author A</span></p>
                  <p begin="0:11.500" end="0:14.700" ttm:agent="v1"><span begin="0:11.500" end="0:12.200">作曲：</span><span begin="0:12.200" end="0:14.700">Author B</span></p>
                  <p begin="0:26.000" end="0:32.000" ttm:agent="v1"><span begin="0:26.000" end="0:29.000">Second</span> <span begin="0:29.000" end="0:32.000">line</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val midDoc = (com.example.parser.LyricFormatParser.parse(wordMidTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(midDoc.lines.subList(1, 4).all { it.isCredit && !it.hasWordTiming && it.segments.size == 1 })
        val midCards = computeKaraokeInfoCards(midDoc.lines, filterKaraokeSingableLines(midDoc.lines), "", "")
        assertEquals(1, midCards.size)
        assertEquals("Test Song", midCards[0].title)
        assertEquals("Artist Name", midCards[0].artist)
        assertEquals(listOf("作詞：Author A", "作曲：Author B"), midCards[0].credits)
    }

    @Test
    fun trackInfoAvoidance_usesHysteresisAndHandlesEmptyBounds() {
        val badge = Rect(left = 40f, top = 32f, right = 420f, bottom = 120f)
        val enterMargin = 20f
        val exitMargin = 44f

        // Null/empty badge or content never triggers avoidance
        assertFalse(computeTrackInfoAvoidance(null, listOf(badge), currentlyAvoiding = false, enterMargin, exitMargin))
        assertFalse(computeTrackInfoAvoidance(Rect.Zero, listOf(badge), currentlyAvoiding = true, enterMargin, exitMargin))
        assertFalse(computeTrackInfoAvoidance(badge, emptyList(), currentlyAvoiding = true, enterMargin, exitMargin))
        assertFalse(computeTrackInfoAvoidance(badge, listOf(Rect.Zero), currentlyAvoiding = true, enterMargin, exitMargin))

        // Clearly separated lyric well below badge stays visible
        val farBelow = Rect(left = 56f, top = 400f, right = 1800f, bottom = 700f)
        assertFalse(computeTrackInfoAvoidance(badge, listOf(farBelow), currentlyAvoiding = false, enterMargin, exitMargin))
        assertFalse(computeTrackInfoAvoidance(badge, listOf(farBelow), currentlyAvoiding = true, enterMargin, exitMargin))

        // Wrapped Slot 0 lyric overlapping the badge triggers avoidance
        val overlapping = Rect(left = 56f, top = 110f, right = 1800f, bottom = 700f)
        assertTrue(computeTrackInfoAvoidance(badge, listOf(overlapping), currentlyAvoiding = false, enterMargin, exitMargin))

        // Hysteresis band: top = 150f is outside enterMargin (120+20=140) but inside exitMargin (120+44=164)
        val inHysteresisBand = Rect(left = 56f, top = 150f, right = 1800f, bottom = 700f)
        assertFalse(computeTrackInfoAvoidance(badge, listOf(inHysteresisBand), currentlyAvoiding = false, enterMargin, exitMargin))
        assertTrue(computeTrackInfoAvoidance(badge, listOf(inHysteresisBand), currentlyAvoiding = true, enterMargin, exitMargin))

        // Once lyric clears beyond exitMargin (170f > 164f), badge re-expands
        val cleared = Rect(left = 56f, top = 170f, right = 1800f, bottom = 700f)
        assertFalse(computeTrackInfoAvoidance(badge, listOf(cleared), currentlyAvoiding = true, enterMargin, exitMargin))
    }

    @Test
    fun rapidBurstUnmatchedCredits_inTightIntro_areHiddenSoFirstLyricOwnsCountdown() {
        val tightKurakiTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head><metadata>
                <ttm:agent type="person" xml:id="v1"><ttm:name type="full">倉木麻衣</ttm:name></ttm:agent>
                <ttm:agent type="person" xml:id="v99"/>
              </metadata></head>
              <body>
                <div begin="0:00.171" end="1:20.560">
                  <p begin="0:00.171" end="0:00.467" itunes:key="L1" ttm:agent="v99"><span begin="0:00.171" end="0:00.467">きみと恋のままで終われない いつも夢のままじゃいられない - 倉木麻衣</span></p>
                  <p begin="0:00.467" end="0:00.876" itunes:key="L2" ttm:agent="v99"><span begin="0:00.467" end="0:00.876">詞：倉木麻衣</span></p>
                  <p begin="0:00.876" end="0:01.193" itunes:key="L3" ttm:agent="v99"><span begin="0:00.876" end="0:01.193">曲：中村泰輔</span></p>
                  <p begin="0:01.193" end="0:01.408" itunes:key="L4" ttm:agent="v99"><span begin="0:01.193" end="0:01.408">編曲：中村泰輔</span></p>
                  <p begin="0:02.730" end="0:07.423" itunes:key="L5" ttm:agent="v1"><span begin="0:02.730" end="0:03.575">二人</span><span begin="0:03.575" end="0:03.890">き</span><span begin="0:03.890" end="0:04.552">り</span></p>
                  <p begin="0:07.423" end="0:11.977" itunes:key="L6" ttm:agent="v1"><span begin="0:07.423" end="0:08.136">月</span><span begin="0:08.136" end="0:08.339">明</span><span begin="0:08.339" end="0:08.764">か</span><span begin="0:08.764" end="0:09.263">り</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(tightKurakiTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(4).all { it.isCredit })
        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(2, singable.size)
        assertEquals(2_730L, singable[0].startMs)

        // Not enough time before 2.730s for an intro card
        val infoResult = computeKaraokeInfoCardsWithCoverage(doc.lines, singable, "", "")
        assertTrue(infoResult.cards.isEmpty())

        // Rapid-fire burst (215–409ms each, avg 309ms) MUST stay hidden so L5 owns Slot 0 countdown immediately
        val displayLines = resolveKaraokeDisplayLines(doc.lines, singable, infoResult.coveredLineIndices)
        assertEquals(2, displayLines.size)
        assertEquals(listOf("二人きり", "月明かり"), displayLines.map { it.plainText })

        val slotAtStart = computeKaraokeClassicSlots(displayLines, 0L)
        assertFalse(slotAtStart.isLineTimedMode)
        assertEquals(0, slotAtStart.topLineIndex)
        assertEquals(1, slotAtStart.bottomLineIndex)
        assertEquals(0, slotAtStart.countdownTargetIndex)
        assertEquals(2_730L, slotAtStart.countdownRemainingMs)

        // Single ultra-short unmatched credit (< 460ms fade-in) is also hidden
        val singleShortCredit = listOf(
            LyricLine(0, 100L, 400L, listOf(LyricSegment("詞：Test", 100L, 400L)), isWordTimed = false, isCredit = true),
            wordTimedLine(1, 2_000L, 6_000L, text = "Real lyric"),
        )
        val singleShortDisplay = resolveKaraokeDisplayLines(singleShortCredit, filterKaraokeSingableLines(singleShortCredit), emptySet())
        assertEquals(listOf(1), singleShortDisplay.map { it.index })
    }

    @Test
    fun sanitizeKaraokeCreditText_stripsAtAffiliationAndPreservesValidText() {
        assertEquals("词：应晓璃", sanitizeKaraokeCreditText("词：应晓璃@SoundJoin词曲"))
        assertEquals("曲：应晓璃", sanitizeKaraokeCreditText("曲：应晓璃@SoundJoin词曲"))
        assertEquals("词：应晓璃", sanitizeKaraokeCreditText("词：应晓璃 @SoundJoin词曲"))
        assertEquals("词：张三/李四", sanitizeKaraokeCreditText("词：张三@索尼音乐/李四@海盗电台"))
        assertEquals("Lyrics: Alice", sanitizeKaraokeCreditText("Lyrics: Alice @Studio"))
        assertEquals("词：foo@bar.com", sanitizeKaraokeCreditText("词：foo@bar.com"))
        assertEquals("词：@SoundJoin", sanitizeKaraokeCreditText("词：@SoundJoin"))

        val ttml = """
            <?xml version="1.0" encoding="utf-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <body>
                <div>
                  <p begin="0:00.069" end="0:02.061" itunes:key="L1"><span>甲乙丙丁 (你怎么两清) - 李佳薇</span></p>
                  <p begin="0:02.204" end="0:03.197" itunes:key="L2"><span>词：应晓璃@SoundJoin词曲</span></p>
                  <p begin="0:03.340" end="0:04.349" itunes:key="L3"><span>曲：应晓璃@SoundJoin词曲</span></p>
                  <p begin="0:04.509" end="0:05.221" itunes:key="L4"><span>编曲：侯江浩</span></p>
                  <p begin="0:05.350" end="0:06.100" itunes:key="L5"><span>制作人：侯江浩</span></p>
                  <p begin="0:12.000" end="0:16.000" itunes:key="L6"><span begin="0:12.000" end="0:16.000">第一句歌词</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(ttml) as com.example.model.TtmlParseResult.Success).document
        val singable = filterKaraokeSingableLines(doc.lines)
        val card = checkNotNull(
            computeKaraokeIntroCardData(
                allLines = doc.lines,
                singableLines = singable,
                trackTitle = "",
                trackArtist = "",
            ),
        )
        assertEquals("甲乙丙丁", card.title)
        assertEquals("你怎么两清", card.versionNote)
        assertEquals("李佳薇", card.artist)
        assertEquals(
            listOf("词：应晓璃", "曲：应晓璃", "编曲：侯江浩", "制作人：侯江浩"),
            card.credits,
        )
    }

    @Test
    fun enhancedLrc_guangMangLongDashedIntroCredits_produceIntroInfoCard() {
        val lrc = """
            [00:00.00]光芒 - 凤凰传奇
            [00:06.94]词：郭永利
            [00:13.88]曲：郭永利
            [00:20.00]
            [00:29.82]<00:29.825>纯<00:30.376>净<00:30.441>天<00:31.006>空<00:31.316>上 <00:31.566>雄<00:31.876>鹰<00:32.001>在<00:32.376>飞<00:32.692>翔<00:33.126>
            [00:34.39]<00:34.391>守<00:34.874>望<00:35.066>着<00:35.626>那<00:35.876>片 <00:36.192>圣<00:36.441>洁<00:36.753>的<00:37.001>天<00:37.314>堂<00:38.501>
        """.trimIndent()

        val doc = (com.example.parser.LyricFormatParser.parse(lrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(3).all { it.isCredit })
        assertFalse(doc.lines[3].isCredit)
        assertEquals(20_000L, doc.lines[2].endMs)

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(2, singable.size)
        assertEquals(29_820L, singable[0].startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards.single()
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
        assertEquals("光芒", card.title)
        assertEquals("凤凰传奇", card.artist)
        assertEquals(listOf("词：郭永利", "曲：郭永利"), card.credits)
        assertEquals(setOf(0, 1, 2), result.coveredLineIndices)

        val displayLines = resolveKaraokeDisplayLines(doc.lines, singable, result.coveredLineIndices)
        assertEquals(listOf(3, 4), displayLines.map { it.index })
    }

    @Test
    fun enhancedLrc_woDeGeShengLiWordTimedCredits_produceIntroInfoCard() {
        val lrc = """
            [00:00.000]<00:00.000>我<00:00.335>的<00:00.670>歌<00:01.005>声<00:01.340>里<00:01.675> <00:02.010>-<00:02.345> <00:02.680>庄<00:03.015>心<00:03.350>妍<00:03.685> <00:04.020>(<00:04.355>Ada<00:04.690> <00:05.025>Zhuang<00:05.360>)<00:05.695>
            [00:05.710]<00:05.710>词<00:06.854>：<00:07.998>曲<00:09.142>婉<00:10.286>婷<00:11.430>
            [00:11.430]<00:11.430>曲<00:12.572>：<00:13.714>曲<00:14.856>婉<00:15.998>婷<00:17.140>
            [00:17.148]<00:17.148>没<00:17.343>有<00:17.530>一<00:17.715>点<00:17.910>点<00:18.138>防<00:18.303>备<00:18.653>
            [00:18.872]<00:18.872>也<00:19.065>没<00:19.246>有<00:19.469>一<00:19.632>丝<00:19.910>顾<00:20.086>虑<00:20.380>
        """.trimIndent()

        val doc = (com.example.parser.LyricFormatParser.parse(lrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(3).all { it.isCredit })
        assertFalse(doc.lines[3].isCredit)
        assertFalse(doc.lines[4].isCredit)

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(2, singable.size)
        assertEquals(17_148L, singable[0].startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards.single()
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
        assertEquals("我的歌声里", card.title)
        assertEquals("庄心妍 (Ada Zhuang)", card.artist)
        assertEquals(listOf("词：曲婉婷", "曲：曲婉婷"), card.credits)
        assertEquals(setOf(0, 1, 2), result.coveredLineIndices)

        val displayLines = resolveKaraokeDisplayLines(doc.lines, singable, result.coveredLineIndices)
        assertEquals(listOf(3, 4), displayLines.map { it.index })
    }

    @Test
    fun enhancedLrc_guYongZheParentheticalColonHeader_extractsTieInAndExcludesCopyrights() {
        val lrc = """
            [00:00.00]孤勇者 (《英雄联盟：双城之战》动画剧集中文主题曲) - 陈奕迅
            [00:02.43]词：唐恬
            [00:03.22]曲：钱雷
            [00:04.34]编曲：钱雷
            [00:05.55]吉他：高飞
            [00:08.07]混音/母带：周天澈@Studio 21A
            [00:08.63]词版权管理方：北京梦织音传媒有限公司
            [00:09.11]曲版权管理方：索尼音乐版权代理（北京）有限公司
            [00:09.87]录音作品及MV版权：EAS MUSIC LTD
            [00:10.40]出品监制：霍锦/卢泓宇
            [00:10.92]联合出品方：拳头游戏/腾讯游戏/腾讯视频
            [00:11.63]制作人：钱雷
            [00:12.52]
            [00:22.262]<00:22.262>都 <00:23.331><00:25.274>是<00:25.619>勇敢<00:26.056>的 <00:26.922>
            [00:28.600]<00:28.600>你<00:28.850>额头<00:29.318>的<00:29.516>伤<00:29.796>口 <00:30.376>
        """.trimIndent()

        val doc = (com.example.parser.LyricFormatParser.parse(lrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(12).all { it.isCredit })
        assertFalse(doc.lines[12].isCredit)
        assertFalse(doc.lines[13].isCredit)

        val singable = filterKaraokeSingableLines(doc.lines)
        val fromLyricHeader = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        ).cards.single()
        assertEquals("孤勇者", fromLyricHeader.title)
        assertEquals("", fromLyricHeader.versionNote)
        assertEquals("陈奕迅", fromLyricHeader.artist)
        assertEquals("《英雄联盟：双城之战》动画剧集中文主题曲", fromLyricHeader.tieInNote)
        assertEquals(listOf("词：唐恬", "曲：钱雷", "编曲：钱雷", "制作人：钱雷"), fromLyricHeader.credits)

        val fromBareTrackTitle = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "孤勇者",
            trackArtist = "陈奕迅",
        ).cards.single()
        assertEquals("孤勇者", fromBareTrackTitle.title)
        assertEquals("", fromBareTrackTitle.versionNote)
        assertEquals("陈奕迅", fromBareTrackTitle.artist)
        assertEquals("《英雄联盟：双城之战》动画剧集中文主题曲", fromBareTrackTitle.tieInNote)
        assertEquals(listOf("词：唐恬", "曲：钱雷", "编曲：钱雷", "制作人：钱雷"), fromBareTrackTitle.credits)
    }

    @Test
    fun enhancedLrc_splitWhitespaceForWrap_breaksPortraitKaraokeAtSpaces() {
        val lrc = "[00:29.82]<00:29.825>纯<00:30.376>净<00:30.441>天<00:31.006>空<00:31.316>上 <00:31.566>雄<00:31.876>鹰<00:32.001>在<00:32.376>飞<00:32.692>翔<00:33.126>"
        val doc = (com.example.parser.LyricFormatParser.parse(lrc) as com.example.model.TtmlParseResult.Success).document
        val line = doc.lines.single()

        // LrcParser keeps trailing space attached to "上 ", which must be split out for SpacePreferredWrapLayout
        val split = splitWhitespaceForWrap(line.segments)
        val spaceIdx = split.indexOfFirst { it.isWhitespace }
        assertTrue(spaceIdx > 0)
        assertEquals(" ", split[spaceIdx].text)
        assertEquals("上", split[spaceIdx - 1].text)
        assertEquals(31_316L, split[spaceIdx - 1].startMs)
        assertEquals(31_566L, split[spaceIdx - 1].endMs)
        assertEquals("雄", split[spaceIdx + 1].text)
        assertEquals(31_566L, split[spaceIdx + 1].startMs)

        // Simulate portrait viewport width fitting 7 chars per row (10 chars total -> must break at space)
        val specs = split.mapIndexed { idx, seg ->
            WrapItemSpec(index = idx, width = if (seg.isWhitespace) 34 else 100, isBreakSpace = seg.isWhitespace)
        }
        val rows = packIntoSpacePreferredRows(specs, maxWidth = 700)
        assertEquals(
            listOf("纯净天空上", "雄鹰在飞翔"),
            rows.map { row -> row.joinToString("") { split[it].text } },
        )

        // Leading space & internal space split cleanly while ruby segments stay untouched
        val mixed = listOf(
            LyricSegment(" 上", 1_000L, 1_500L),
            LyricSegment("汉", 1_500L, 2_000L, ruby = "かん"),
            LyricSegment("A B", 2_000L, 3_000L),
        )
        val mixedSplit = splitWhitespaceForWrap(mixed)
        assertEquals(listOf(" ", "上", "汉", "A", " ", "B"), mixedSplit.map { it.text })
        assertEquals(listOf(true, false, false, false, true, false), mixedSplit.map { it.isWhitespace })
        assertEquals("かん", mixedSplit[2].ruby)
        assertEquals(2_000L, mixedSplit[3].startMs)
        assertEquals(3_000L, mixedSplit[5].endMs)
    }

    @Test
    fun harmonyVocals_expandAsNormalWordTimedKaraokeLinesAndOverlapCleanly() {
        val leadWithHarmony = LyricLine(
            index = 0,
            startMs = 43_000L,
            endMs = 49_000L,
            segments = listOf(
                LyricSegment("恋", 43_310L, 44_030L, ruby = "こい"),
                LyricSegment("終", 45_122L, 45_395L, ruby = "お"),
                LyricSegment("夢", 48_080L, 48_680L, ruby = "ゆめ"),
            ),
            translation = "与你的爱恋永无终结",
            backgroundSegments = listOf(
                LyricSegment("終", 46_360L, 46_652L, ruby = "お"),
                LyricSegment("われない", 46_652L, 48_000L),
            ),
            backgroundTranslation = "永无终结 无法自拔",
            isWordTimed = true,
            agentLabel = "倉木麻衣",
        )
        val nextLine = wordTimedLine(1, 52_000L, 55_000L, text = "つぎのうた")
        val allLines = listOf(leadWithHarmony, nextLine)
        val singable = filterKaraokeSingableLines(allLines)

        val display = resolveKaraokeDisplayLines(allLines, singable, emptySet())
        assertEquals(3, display.size)

        // Lead keeps its own ruby & translation, trimmed to lead segments' max endMs
        val leadOut = display[0]
        assertEquals(43_000L, leadOut.startMs)
        assertEquals(48_680L, leadOut.endMs)
        assertEquals("与你的爱恋永无终结", leadOut.translation)
        assertTrue(leadOut.backgroundSegments.isEmpty())
        assertEquals(null, leadOut.backgroundTranslation)
        assertTrue(leadOut.hasWordTiming)

        // Harmony becomes a normal word-timed line with its own ruby, translation, and agentLabel
        val bgOut = display[1]
        assertTrue(bgOut.isBackground)
        assertTrue(bgOut.hasWordTiming)
        assertEquals(46_360L, bgOut.startMs)
        assertEquals(48_000L, bgOut.endMs)
        assertEquals("お", bgOut.segments[0].ruby)
        assertEquals("永无终结 无法自拔", bgOut.translation)
        assertEquals("倉木麻衣", bgOut.agentLabel)

        // While overlapping, lead stays top-left and harmony sweeps in bottom-right
        val overlapSlots = computeKaraokeClassicSlots(display, 47_000L)
        assertEquals(0, overlapSlots.topLineIndex)
        assertEquals(1, overlapSlots.bottomLineIndex)

        // Gap after 48_680ms to 52_000ms is 3_320ms (< 3_500ms countdown threshold),
        // so shorter bg ending at 48_000ms must NOT trigger a premature countdown
        val betweenGap = computeKaraokeClassicSlots(display, 49_000L)
        assertEquals(-1, betweenGap.countdownTargetIndex)
    }

    @Test
    fun enhancedLrc_roseBoyBilingualInstrumentCredits_showsIntroInfoCard() {
        val lrc = """
            [00:00.00]玫瑰少年 - 五月天
            [00:00.39]词：阿信/蔡依林
            [00:00.78]曲：剃刀蒋/蔡依林
            [00:01.22]制作：五月天
            [00:01.52]编曲：赖暐哲/五月天
            [00:02.01]乐器演奏：五月天
            [00:02.40]钢琴/合成器演奏：赖暐哲
            [00:02.99]弦乐编写：赖暐哲
            [00:03.38]弦乐监制：蔡曜宇
            [00:03.77]弦乐 Strings：曜爆甘音乐工作室
            [00:04.36]第一小提琴 First Violin：蔡曜宇/陈泱瑾/骆思云/陈奕勇
            [00:05.49]第二小提琴 Second Violin：卢思蒨/朱奕宁/黄雨柔/黄瑾诤
            [00:06.62]中提琴 Viola：甘威鹏/牟启东/张仁豪
            [00:07.41]大提琴 Cello：刘涵 （隐分子）/叶欲新
            [00:08.14]弦乐录音师：林尚伯
            [00:08.58]弦乐录音室：强力录音室
            [00:09.12]和声编写：张胜凯
            [00:09.52]和声演唱：邹謦蓬
            [00:09.91]录/混音：黄士杰 @五月天录音室
            [00:10.64]制作助理：江昆余/詹宏业
            [00:10.994]<00:10.994>谁<00:11.336>把<00:11.436>谁<00:11.829>的<00:12.115>灵<00:12.412>魂 <00:13.415><00:13.600>装进<00:13.840>谁<00:14.312>的<00:14.521>身<00:14.852>体 <00:15.917>
            [00:15.989]<00:15.989>谁<00:16.271>把<00:16.370>谁<00:16.758>的<00:16.977>身<00:17.411>体 <00:17.675>变成囹圄<00:18.269>囚<00:18.520>禁<00:18.928>自<00:19.203>己 <00:20.789>
        """.trimIndent()

        val doc = (com.example.parser.LyricFormatParser.parse(lrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(20).all { it.isCredit })
        assertFalse(doc.lines[20].isCredit)
        assertFalse(doc.lines[21].isCredit)

        // Ensure ordinary lyric dialogue with a colon past char 14 is NOT misclassified
        assertFalse(com.example.parser.TtmlParser.looksLikeCreditText("I just wanna tell you: baby"))

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(10_994L, singable.first().startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards.single()
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
        assertEquals("玫瑰少年", card.title)
        assertEquals("五月天", card.artist)
        assertTrue(card.credits.isNotEmpty())
        assertEquals((0 until 20).toSet(), result.coveredLineIndices)
    }

    @Test
    fun karaokeIntroCardLayoutMetrics_pairsShortCreditsAndScalesTallPortraitCards() {
        val longCredits = listOf(
            "词：阿信/蔡依林",
            "曲：剃刀蒋/蔡依林",
            "制作：五月天",
            "编曲：赖暐哲/五月天",
            "乐器演奏：五月天",
            "钢琴/合成器演奏：赖暐哲",
            "弦乐编写：赖暐哲",
            "弦乐监制：蔡曜宇",
            "弦乐 Strings：曜爆甘音乐工作室",
            "第一小提琴 First Violin：蔡曜宇/陈泱瑾/骆思云/陈奕勇",
            "第二小提琴 Second Violin：卢思蒨/朱奕宁/黄雨柔/黄瑾诤",
            "中提琴 Viola：甘威鹏/牟启东/张仁豪",
            "大提琴 Cello：刘涵 （隐分子）/叶欲新",
            "弦乐录音师：林尚伯",
            "弦乐录音室：强力录音室",
            "和声编写：张胜凯",
            "和声演唱：邹謦蓬",
            "录/混音：黄士杰 @五月天录音室",
            "制作助理：江昆余/詹宏业",
        )
        val longCard = com.example.ui.components.KaraokeIntroCardData(
            title = "玫瑰少年",
            artist = "五月天",
            credits = longCredits,
            displayStartMs = 0L,
            displayEndMs = 5_000L,
        )
        val portraitMetrics = com.example.ui.components.computeKaraokeIntroCardLayoutMetrics(
            data = longCard,
            heroFontSp = 44f,
            isCompactStage = false,
            availableWidthDp = 320f,
            availableHeightDp = 520f,
            fontScale = 1f,
        )
        // Long bilingual violin rows must each occupy their own row instead of pairing with "·"
        assertTrue(
            "Expected long violin credits on separate rows, got ${portraitMetrics.creditRows}",
            portraitMetrics.creditRows.none { row ->
                row.size > 1 && row.any { it.contains("First Violin") || it.contains("Second Violin") }
            },
        )
        // Short adjacent credits still pair cleanly to keep card balanced
        assertTrue(
            "Expected short credits to pair cleanly, got ${portraitMetrics.creditRows}",
            portraitMetrics.creditRows.any { row -> row == listOf("词：阿信/蔡依林", "曲：剃刀蒋/蔡依林") },
        )
        // Tall portrait card scales down smoothly when height is tight while respecting readable floors
        val tightPortraitMetrics = com.example.ui.components.computeKaraokeIntroCardLayoutMetrics(
            data = longCard,
            heroFontSp = 44f,
            isCompactStage = false,
            availableWidthDp = 320f,
            availableHeightDp = 280f,
            fontScale = 1f,
        )
        assertTrue("Expected fitScale < 1f for 19 credits on tight height", tightPortraitMetrics.fitScale < 1f)
        assertTrue(tightPortraitMetrics.creditSp >= 9.5f)
        assertTrue(tightPortraitMetrics.titleSp >= 18f)
        assertTrue(tightPortraitMetrics.artistSp >= 12f)

        // Short normal card keeps full unscaled sizes
        val shortCard = com.example.ui.components.KaraokeIntroCardData(
            title = "短歌",
            artist = "歌手",
            credits = listOf("词：甲", "曲：乙"),
            displayStartMs = 0L,
            displayEndMs = 5_000L,
        )
        val shortMetrics = com.example.ui.components.computeKaraokeIntroCardLayoutMetrics(
            data = shortCard,
            heroFontSp = 44f,
            isCompactStage = false,
            availableWidthDp = 320f,
            availableHeightDp = 520f,
            fontScale = 1f,
        )
        assertEquals(1.0f, shortMetrics.fitScale, 0.001f)
        assertEquals(listOf(listOf("词：甲", "曲：乙")), shortMetrics.creditRows)
    }

    @Test
    fun upcomingLinePreview_adaptiveFontSize_fitsLongNonSpaceCjkLineWithinBounds() {
        val longLine = LyricLine(
            index = 0,
            startMs = 10_000L,
            endMs = 15_000L,
            segments = listOf(
                LyricSegment(
                    text = "这是一句非常长而且完全没有空格的中文歌词用来测试非卡拉OK模式倒计时预览是否能够正常换行缩放",
                    startMs = 10_000L,
                    endMs = 15_000L,
                ),
            ),
            isWordTimed = false,
        )
        val requestedSp = 36f
        val effectiveSp = com.example.ui.components.computeAdaptiveLyricFontSizeSp(
            line = longLine,
            requestedSp = requestedSp,
            minSp = 13f,
            availableWidthDp = 328f,
            availableHeightDp = 220f,
            showRuby = false,
            rubySizeRatio = 0.39f,
            hasExtraSecondaryLine = false,
            maxPreferredRows = 3,
        )
        assertTrue("Expected adaptive font size to shrink below requestedSp, got $effectiveSp", effectiveSp < requestedSp)
        assertTrue("Expected adaptive font size >= minSp, got $effectiveSp", effectiveSp >= 13f)
    }

    @Test
    fun expandWrapUnitsForKaraoke_splitsNonWordTimedAndOversizedSegments() {
        val lineTimedSegments = listOf(
            LyricSegment(
                text = "这一句是非逐字的长歌词没有空格",
                startMs = 1_000L,
                endMs = 5_000L,
            ),
        )
        val expanded = com.example.ui.components.expandWrapUnitsForKaraoke(
            segments = lineTimedSegments,
            showRuby = true,
            lineHasWordTiming = false,
        )
        assertEquals("这一句是非逐字的长歌词没有空格".length, expanded.size)
        assertEquals(1_000L, expanded.first().startMs)
        assertEquals(5_000L, expanded.last().endMs)

        // Short word-timed segments stay untouched
        val shortWordTimed = listOf(
            LyricSegment("我們", 0L, 500L),
            LyricSegment("一起", 500L, 1_000L),
        )
        assertEquals(
            shortWordTimed,
            com.example.ui.components.expandWrapUnitsForKaraoke(
                segments = shortWordTimed,
                showRuby = true,
                lineHasWordTiming = true,
            ),
        )

        // Ruby-annotated segment stays atomic even on non-word-timed lines
        val withRuby = listOf(
            LyricSegment("東京", 0L, 1_000L, ruby = "とうきょう"),
            LyricSegment("の夜空はとても綺麗", 1_000L, 3_000L),
        )
        val expandedWithRuby = com.example.ui.components.expandWrapUnitsForKaraoke(
            segments = withRuby,
            showRuby = true,
            lineHasWordTiming = false,
        )
        assertEquals("東京", expandedWithRuby.first().text)
        assertEquals("とうきょう", expandedWithRuby.first().ruby)
        assertTrue(expandedWithRuby.size > withRuby.size)
    }

    @Test
    fun computeAdaptiveLyricFontSizeSp_accountsForSystemFontScale() {
        val line = LyricLine(
            index = 0,
            startMs = 10_000L,
            endMs = 14_000L,
            segments = listOf(
                LyricSegment("這是一句稍微長一點點需要配合系統字體縮放的歌詞", 10_000L, 14_000L),
            ),
            isWordTimed = false,
        )
        val normalSp = com.example.ui.components.computeAdaptiveLyricFontSizeSp(
            line = line,
            requestedSp = 32f,
            minSp = 12f,
            availableWidthDp = 320f,
            availableHeightDp = 220f,
            showRuby = false,
            maxPreferredRows = 3,
            fontScale = 1.0f,
        )
        val scaledSp = com.example.ui.components.computeAdaptiveLyricFontSizeSp(
            line = line,
            requestedSp = 32f,
            minSp = 12f,
            availableWidthDp = 320f,
            availableHeightDp = 220f,
            showRuby = false,
            maxPreferredRows = 3,
            fontScale = 1.4f,
        )
        assertTrue("Expected fontScale=1.4f ($scaledSp) < fontScale=1.0f ($normalSp)", scaledSp < normalSp)
    }

    @Test
    fun wrapTextPreferringSpaces_breaksAtHalfAndFullWidthSpacesFirst() {
        val measureLen: (String) -> Float = { it.length.toFloat() }

        // Fits on a single line -> unchanged
        assertEquals(
            listOf("短歌 名稱"),
            com.example.ui.components.wrapTextPreferringSpaces("短歌 名稱", maxWidth = 20f, measureWidth = measureLen),
        )

        // Long Japanese title with half-width space -> breaks cleanly at space boundary
        val halfWidthTitle = "きみと恋のままで終われない いつも夢のままじゃいられない"
        assertEquals(
            listOf("きみと恋のままで終われない", "いつも夢のままじゃいられない"),
            com.example.ui.components.wrapTextPreferringSpaces(halfWidthTitle, maxWidth = 18f, measureWidth = measureLen),
        )

        // Full-width space '\u3000' -> treated as break boundary
        assertEquals(
            listOf("光るなら", "君と僕"),
            com.example.ui.components.wrapTextPreferringSpaces("光るなら　君と僕", maxWidth = 6f, measureWidth = measureLen),
        )

        // Multiple phrases -> packs greedily while keeping breaks on spaces
        assertEquals(
            listOf("Part One", "Part Two", "Part Three"),
            com.example.ui.components.wrapTextPreferringSpaces("Part One Part Two Part Three", maxWidth = 10f, measureWidth = measureLen),
        )

        // Oversized space-free phrase after a space -> still breaks at space first, then wraps characters
        assertEquals(
            listOf("Intro", "一二三四五", "六七八"),
            com.example.ui.components.wrapTextPreferringSpaces("Intro 一二三四五六七八", maxWidth = 5f, measureWidth = measureLen),
        )
    }

    @Test
    fun dashedTitleBanner_allowsAsciiColonInArtistNameAndRejectsCredits() {
        assertEquals(
            "gravityWall" to "SawanoHiroyuki[nZk]: Tielle & Gemie",
            com.example.parser.TtmlParser.splitDashedTitleBanner("gravityWall - SawanoHiroyuki[nZk]: Tielle & Gemie"),
        )
        org.junit.Assert.assertNull(com.example.parser.TtmlParser.splitDashedTitleBanner("词：张三 - 李四"))
        org.junit.Assert.assertNull(com.example.parser.TtmlParser.splitDashedTitleBanner("Lyrics: Alice - Bob"))
        org.junit.Assert.assertNull(com.example.parser.TtmlParser.splitDashedTitleBanner("Title - 词：张三"))
        org.junit.Assert.assertNull(com.example.parser.TtmlParser.splitDashedTitleBanner("Title - Vocal: Alice"))
        org.junit.Assert.assertNull(com.example.parser.TtmlParser.splitDashedTitleBanner("Title - OP: Sony Music"))

        val rawLrc = """
            [00:00.00]gravityWall - SawanoHiroyuki[nZk]: Tielle & Gemie
            [00:05.94]词：澤野弘之/Tielle
            [00:07.24]曲：澤野弘之
            [00:16.82]交わる時間上にない
            [00:16.82]在错综复杂的时间上
            [00:18.51]涙腺曲がる快楽
            [00:18.51]不存在泪腺扭曲的愉悦
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(rawLrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.size >= 5)
        assertTrue("Line 0 header should be marked as credit", doc.lines[0].isCredit)
        assertTrue("Line 1 lyricist credit should be marked as credit", doc.lines[1].isCredit)
        assertTrue("Line 2 composer credit should be marked as credit", doc.lines[2].isCredit)
        assertFalse("First sung lyric line should not be marked as credit", doc.lines[3].isCredit)
        assertEquals("交わる時間上にない", doc.lines[3].plainText)

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(16_820L, singable.first().startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "gravityWall",
            trackArtist = "澤野弘之/Tielle/Gemie",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards[0]
        assertEquals("gravityWall", card.title)
        assertEquals("澤野弘之/Tielle/Gemie", card.artist)
        assertEquals(listOf("词：澤野弘之/Tielle", "曲：澤野弘之"), card.credits)
        assertEquals(setOf(0, 1, 2), result.coveredLineIndices)
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
    }

    @Test
    fun introCard_recognizesLongIntroDashedTitleBannerAndStripsNbspInCredits() {
        val rawLrc = """
            [00:00.50]乘风 - 星华
            [00:18.51]作词：吴梦知
            [00:18.81]作曲：唐汉霄
            [00:19.14]编曲：弋洋/郎梓朔
            [00:19.62]制作人：${'\u00A0'}荒井十一/唐汉霄
            [00:23.76]千帆过尽了雾依然浓
            [00:28.74]点一只萤火照亮凛冬
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(rawLrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue("Line 0 long-intro banner should be marked as credit", doc.lines[0].isCredit)
        assertTrue(doc.lines.take(5).all { it.isCredit })
        assertFalse(doc.lines[5].isCredit)
        assertEquals("千帆过尽了雾依然浓", doc.lines[5].plainText)

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(23_760L, singable.first().startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards[0]
        assertEquals("乘风", card.title)
        assertEquals("星华", card.artist)
        assertEquals(
            listOf(
                "作词：吴梦知",
                "作曲：唐汉霄",
                "编曲：弋洋/郎梓朔",
                "制作人：荒井十一/唐汉霄",
            ),
            card.credits,
        )
        assertEquals(setOf(0, 1, 2, 3, 4), result.coveredLineIndices)
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
    }

    @Test
    fun introCard_recognizesComposedByCreditWithLongIntroAndCopyrightTranslation() {
        val rawLrc = """
            [00:00.00]Children of the Dark (2021) - Mono Inc./Martin Engler
            [00:00.00]QQ音乐享有本翻译作品的著作权
            [00:18.54]Composed by：Martin Engler
            [00:37.09]We're nothing like you
            [00:37.09]我们跟你不是一类人
            [00:38.35]The wall in black
            [00:38.35]我们是阻挡去路的黑色屏障
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(rawLrc) as com.example.model.TtmlParseResult.Success).document
        assertTrue("Line 0 header should be marked as credit", doc.lines[0].isCredit)
        assertTrue("Line 1 Composed by credit should be marked as credit", doc.lines[1].isCredit)
        assertFalse("First sung line should not be marked as credit", doc.lines[2].isCredit)
        assertEquals("We're nothing like you", doc.lines[2].plainText)

        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(37_090L, singable.first().startMs)

        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals(1, result.cards.size)
        val card = result.cards[0]
        assertEquals("Children of the Dark", card.title)
        assertEquals("2021", card.versionNote)
        assertEquals("Mono Inc./Martin Engler", card.artist)
        assertEquals(listOf("Composed by：Martin Engler"), card.credits)
        assertEquals(setOf(0, 1), result.coveredLineIndices)
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)
    }

    @Test
    fun midSongInfoCard_recognizesJapaneseTieInCreditBlock() {
        val rawLrc = """
            [00:00.76]千年続く恋に落ちて
            [00:06.03]運命は巡りめぐり それでも
            [00:12.13]永遠に我愛你 宙の果て
            [00:17.04]赤い糸を手繰ろう (紅綫牽)
            [00:22.50]何度も巡り逢う 縁よ
            [00:30.36]あなたへと
            [00:36.80]
            [00:37.28]「縁 -YUÁN-」
            [00:38.15]映画「白蛇：縁起」 日本語吹替版主題歌
            [00:39.26]作詞：田中秀典
            [00:40.24]作曲：千佐真里奈
            [00:41.15]編曲：PRIMAGIC
            [00:42.50]歌：Snow Man
            [00:42.85]
            [00:48.19]後悔の傷を塞いでは
            [00:53.83]夜毎に忘れようとした
            [00:59.65]涙がとめどなく溢れて
            [01:05.35]ふたたび 悔いは舞い戻った
            [01:11.55]
            [01:12.15]花散る季節 あなたを夢に見る
            [01:22.80]瞼 閉じるたびに深く
            [01:28.87]心 捕らえる白き蛇
            [01:34.38]
            [01:35.70]千年続く恋に落ちて
            [01:40.34]運命は巡りめぐり それでも
            [01:46.59]永遠に我愛你 宙の果て
            [01:51.49]赤い糸を手繰ろう (紅綫牽)
            [01:56.71]何度も巡り逢う 縁よ
            [02:04.66]あなたへと
            [02:10.40](前世今生)
            [02:15.36](輪回轉世)
            [02:18.14]
            [02:23.00]たとえ別れを繰り返しても
            [02:28.17]憶えていようと誓った
            [02:34.10]命の灯火を焚べて
            [02:39.61]あなたを見つけ出すその日まで
            [02:45.76]
            [02:46.70]星の降る夜 彼方で繋がってる
            [02:57.12]何時かでも 何処かでもない
            [03:03.17]今も 此処にある慕情
            [03:09.01]
            [03:26.06]生まれ変わり 逢いに行くから
            [03:32.20]
            [03:35.70]千年之恋 いま時を超え
            [03:40.26]積もるこの想いすべて 伝えて
            [03:46.70]永遠に我愛你 旅の果て
            [03:51.50]同じ河を渡ろう (紅綫牽)
            [03:57.56]
            [03:57.82]千年続く恋に落ちて
            [04:03.20]運命は巡りめぐり それでも
            [04:09.29]永遠に我愛你 宙の果て
            [04:14.26]赤い糸を手繰ろう (紅綫牽)
            [04:19.57]無限に巡り逢う 縁よ
            [04:27.50]あなたへと 還ろう
            [04:32.82](前世今生)
            [04:37.82]
            [04:40.60]終わり
            [04:43.25]
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(rawLrc) as com.example.model.TtmlParseResult.Success).document
        val creditTexts = doc.lines.filter { it.isCredit }.map { "${it.index}:${it.plainText}" }
        assertEquals(
            "Expected lines 6..11 marked as credits, got $creditTexts",
            listOf(
                "6:「縁 -YUÁN-」",
                "7:映画「白蛇：縁起」 日本語吹替版主題歌",
                "8:作詞：田中秀典",
                "9:作曲：千佐真里奈",
                "10:編曲：PRIMAGIC",
                "11:歌：Snow Man",
            ),
            creditTexts,
        )
        val singable = filterKaraokeSingableLines(doc.lines)
        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals("Expected 1 mid-song info card, got ${result.cards}", 1, result.cards.size)
        val card = result.cards[0]
        assertEquals("縁 -YUÁN-", card.title)
        assertEquals("Snow Man", card.artist)
        assertEquals("映画「白蛇：縁起」 日本語吹替版主題歌", card.tieInNote)
        assertEquals(listOf("作詞：田中秀典", "作曲：千佐真里奈", "編曲：PRIMAGIC"), card.credits)
        assertEquals(setOf(6, 7, 8, 9, 10, 11), result.coveredLineIndices)
        assertEquals(37_280L, card.displayStartMs)
        assertEquals(41_280L, card.displayEndMs)
    }

    @Test
    fun introCard_treatsTvOpVersionAsVersionNoteNotTieIn() {
        val rawTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:tts="http://www.w3.org/ns/ttml#styling" xmlns:amll="http://www.example.com/ns/amll" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="organization" xml:id="v1"><ttm:name type="full">青鸟飞鱼</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal"></iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="0:00.277" end="1:28.684">
                  <p begin="0:00.277" end="0:01.309" itunes:key="L1" ttm:agent="v2"><span begin="0:00.277" end="0:01.309">勇闯天下 - 青鸟飞鱼</span></p>
                  <p begin="0:01.309" end="0:02.127" itunes:key="L2" ttm:agent="v2"><span begin="0:01.309" end="0:02.127">词：卢永强</span></p>
                  <p begin="0:02.127" end="0:03.133" itunes:key="L3" ttm:agent="v2"><span begin="0:02.127" end="0:03.133">曲：陈孟奇</span></p>
                  <p begin="0:11.596" end="0:14.642" itunes:key="L4" ttm:agent="v1"><span begin="0:11.596" end="0:11.696">风</span><span begin="0:11.696" end="0:11.890">儿</span><span begin="0:11.890" end="0:12.300">吹</span> <span begin="0:12.300" end="0:12.603">雨</span><span begin="0:12.603" end="0:12.908">儿</span><span begin="0:12.908" end="0:13.303">打</span> <span begin="0:13.303" end="0:13.509">才</span><span begin="0:13.509" end="0:13.712">见</span><span begin="0:13.712" end="0:14.120">潇</span><span begin="0:14.120" end="0:14.642">洒</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (com.example.parser.LyricFormatParser.parse(rawTtml) as com.example.model.TtmlParseResult.Success).document
        assertTrue(doc.lines.take(3).all { it.isCredit })
        assertFalse(doc.lines[3].isCredit)
        val singable = filterKaraokeSingableLines(doc.lines)
        assertEquals(listOf(3), singable.map { it.index })

        val card = checkNotNull(
            computeKaraokeInfoCardsWithCoverage(
                allLines = doc.lines,
                singableLines = singable,
                trackTitle = "勇闯天下 (TV OP Version)",
                trackArtist = "",
                metadataTitle = doc.metadata.title,
                metadataArtist = doc.metadata.artist,
            ).cards.singleOrNull(),
        )
        assertEquals("勇闯天下", card.title)
        assertEquals("TV OP Version", card.versionNote)
        assertEquals("青鸟飞鱼", card.artist)
        assertEquals("", card.tieInNote)
        assertEquals(listOf("词：卢永强", "曲：陈孟奇"), card.credits)
        assertEquals(0L, card.displayStartMs)
        assertEquals(5_000L, card.displayEndMs)

        // Related OP/ED version labels stay in versionNote
        for (variant in listOf("TV ED Version", "TV OP Ver.", "TV OP1 Size", "TV-OP Version", "Anime OP Ver.", "TV OP")) {
            val variantCard = checkNotNull(
                computeKaraokeIntroCardData(
                    allLines = doc.lines,
                    singableLines = singable,
                    trackTitle = "勇闯天下 ($variant)",
                    trackArtist = "青鸟飞鱼",
                ),
            )
            assertEquals("Expected versionNote for $variant", variant, variantCard.versionNote)
            assertEquals("Expected empty tieInNote for $variant", "", variantCard.tieInNote)
        }

        // Real tie-in notes still classify as tieInNote even alongside a TV OP Version note
        val bothCard = checkNotNull(
            computeKaraokeIntroCardData(
                allLines = doc.lines,
                singableLines = singable,
                trackTitle = "勇闯天下 (《某动画》主题曲) (TV OP Version)",
                trackArtist = "青鸟飞鱼",
            ),
        )
        assertEquals("TV OP Version", bothCard.versionNote)
        assertEquals("《某动画》主题曲", bothCard.tieInNote)
    }

    @Test
    fun featherSweepCurves_areMonotonicAndEliminateMidpointOpacityDip() {
        assertEquals(1f, com.example.ui.components.computeFeatherSungAlpha(0f), 0.0001f)
        assertEquals(0f, com.example.ui.components.computeFeatherSungAlpha(1f), 0.0001f)
        assertEquals(0f, com.example.ui.components.computeFeatherUnsungAlpha(0f), 0.0001f)
        assertEquals(1f, com.example.ui.components.computeFeatherUnsungAlpha(1f), 0.0001f)

        var prevSung = 1f
        var prevUnsung = 0f
        var minCombinedAlpha = 1f
        for (i in 0..100) {
            val t = i / 100f
            val sung = com.example.ui.components.computeFeatherSungAlpha(t)
            val unsung = com.example.ui.components.computeFeatherUnsungAlpha(t)
            assertTrue("Sung alpha must be monotonically non-increasing at t=$t", sung <= prevSung + 0.0001f)
            assertTrue("Unsung alpha must be monotonically non-decreasing at t=$t", unsung >= prevUnsung - 0.0001f)
            val combined = sung + unsung * (1f - sung)
            if (combined < minCombinedAlpha) minCombinedAlpha = combined
            prevSung = sung
            prevUnsung = unsung
        }
        assertTrue(
            "Expected combined SRC_OVER alpha >= 0.94 across feather transition (old linear dipped to 0.75), got $minCombinedAlpha",
            minCombinedAlpha >= 0.94f,
        )
        // Beyond t = 0.35 unsung stays fully opaque so midpoint transition is seamless
        assertEquals(1f, com.example.ui.components.computeFeatherUnsungAlpha(0.5f), 0.0001f)
        assertEquals(1f, com.example.ui.components.computeFeatherSungAlpha(0.5f) + 1f * (1f - com.example.ui.components.computeFeatherSungAlpha(0.5f)), 0.0001f)
    }

    @Test
    fun coldOpenWithLongIntroAndMidSongCredits_showsOnlyOneInfoCard() {
        val rawTtml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">吉岡亜衣加</ttm:name></ttm:agent>
                  <ttm:agent type="other" xml:id="v2"/>
                </metadata>
              </head>
              <body>
                <div begin="0:10.682" end="0:39.920">
                  <p begin="0:10.682" end="0:16.138" itunes:key="L1" ttm:agent="v1"><span begin="0:10.682" end="0:11.802">風</span><span begin="0:11.802" end="0:16.138">遙か</span></p>
                  <p begin="0:16.748" end="0:22.007" itunes:key="L2" ttm:agent="v1"><span begin="0:16.748" end="0:19.295">この魂</span><span begin="0:19.295" end="0:22.007">燃やす</span></p>
                  <p begin="0:22.374" end="0:23.180" itunes:key="L3" ttm:agent="v2"><span begin="0:22.374" end="0:23.180">「風遙か」</span></p>
                  <p begin="0:23.180" end="0:24.403" itunes:key="L4" ttm:agent="v2"><span begin="0:23.180" end="0:24.403">PS2用ソフト「薄桜鬼 黎明録」OPテーマ</span></p>
                  <p begin="0:24.403" end="0:25.619" itunes:key="L5" ttm:agent="v2"><span begin="0:24.403" end="0:25.619">作詞：上園彩結音</span></p>
                  <p begin="0:25.619" end="0:26.828" itunes:key="L6" ttm:agent="v2"><span begin="0:25.619" end="0:26.828">作曲：小野貴光</span></p>
                  <p begin="0:26.828" end="0:27.950" itunes:key="L7" ttm:agent="v2"><span begin="0:26.828" end="0:27.950">編曲：小野貴光</span></p>
                  <p begin="0:27.950" end="0:28.958" itunes:key="L8" ttm:agent="v2"><span begin="0:27.950" end="0:28.958">歌：吉岡亜衣加</span></p>
                  <p begin="0:35.174" end="0:39.920" itunes:key="L9" ttm:agent="v1"><span begin="0:35.174" end="0:36.183">夢が</span><span begin="0:36.183" end="0:39.920">火の粉</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val doc = (com.example.parser.LyricFormatParser.parse(rawTtml) as com.example.model.TtmlParseResult.Success).document
        val singable = filterKaraokeSingableLines(doc.lines)
        val result = computeKaraokeInfoCardsWithCoverage(
            allLines = doc.lines,
            singableLines = singable,
            trackTitle = "",
            trackArtist = "",
        )
        assertEquals("Expected only 1 mid-song info card (no duplicate intro card), got ${result.cards}", 1, result.cards.size)
        val card = result.cards.single()
        assertEquals("風遙か", card.title)
        assertEquals("吉岡亜衣加", card.artist)
        assertEquals("PS2用ソフト「薄桜鬼 黎明録」OPテーマ", card.tieInNote)
        assertEquals(22_427L, card.displayStartMs)
        assertEquals(setOf(2, 3, 4, 5, 6, 7), result.coveredLineIndices)
    }
}
