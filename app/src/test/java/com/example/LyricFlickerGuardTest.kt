package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.RAPID_LYRIC_LINE_MS
import com.example.model.isRapidCreditLine
import com.example.model.shouldForceWordTimingForLine
import com.example.ui.components.computeStageTransitionColorGain
import com.example.ui.components.computeWordBloomDurationGain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricFlickerGuardTest {

    @Test
    fun rapidCreditLinesAreClassifiedCalm() {
        val rapidCredit = LyricLine(
            index = 1,
            startMs = 534L,
            endMs = 710L, // 176ms, similar to 天地龙鳞 L2
            segments = listOf(LyricSegment("词：方文山", 534L, 710L)),
            isWordTimed = false,
            isCredit = true,
        )
        val slowCredit = LyricLine(
            index = 0,
            startMs = 0L,
            endMs = 2_400L,
            segments = listOf(LyricSegment("天地龙鳞 - 王力宏", 0L, 2_400L)),
            isWordTimed = false,
            isCredit = true,
        )
        val normalSungLine = LyricLine(
            index = 66,
            startMs = 19_039L,
            endMs = 26_500L,
            segments = listOf(
                LyricSegment("这", 19_039L, 19_400L),
                LyricSegment("江", 19_400L, 20_100L),
            ),
            isWordTimed = true,
            isCredit = false,
        )

        assertTrue(isRapidCreditLine(rapidCredit))
        assertFalse(isRapidCreditLine(slowCredit))
        assertFalse(isRapidCreditLine(normalSungLine))
    }

    @Test
    fun shouldForceWordTimingSkipsCreditsAndRapidLines() {
        val rapidCredit = LyricLine(
            index = 2,
            startMs = 710L,
            endMs = 877L,
            segments = listOf(LyricSegment("曲：王力宏", 710L, 877L)),
            isWordTimed = false,
            isCredit = true,
        )
        val slowCredit = LyricLine(
            index = 0,
            startMs = 0L,
            endMs = 3_000L,
            segments = listOf(LyricSegment("作词：方文山", 0L, 3_000L)),
            isWordTimed = false,
            isCredit = true,
        )
        val rapidSingleSpanLyric = LyricLine(
            index = 10,
            startMs = 5_000L,
            endMs = 5_350L,
            segments = listOf(LyricSegment("啊", 5_000L, 5_350L)),
            isWordTimed = false,
            isCredit = false,
        )
        val normalSingleSpanLyric = LyricLine(
            index = 11,
            startMs = 6_000L,
            endMs = 6_000L + RAPID_LYRIC_LINE_MS,
            segments = listOf(LyricSegment("你好", 6_000L, 6_000L + RAPID_LYRIC_LINE_MS)),
            isWordTimed = false,
            isCredit = false,
        )

        assertFalse(shouldForceWordTimingForLine(rapidCredit, docHasWordTiming = true))
        assertFalse(shouldForceWordTimingForLine(slowCredit, docHasWordTiming = true))
        assertFalse(shouldForceWordTimingForLine(rapidSingleSpanLyric, docHasWordTiming = true))
        assertTrue(shouldForceWordTimingForLine(normalSingleSpanLyric, docHasWordTiming = true))
        assertFalse(shouldForceWordTimingForLine(normalSingleSpanLyric, docHasWordTiming = false))
    }

    @Test
    fun wordBloomDurationGainSuppressesRapidFlashes() {
        assertEquals(0f, computeWordBloomDurationGain(15L), 0.0001f)
        assertEquals(0f, computeWordBloomDurationGain(120L), 0.0001f)

        val midShort = computeWordBloomDurationGain(180L)
        val midLong = computeWordBloomDurationGain(280L)
        assertTrue(midShort > 0f && midShort < midLong)
        assertTrue(midLong < 1f)

        assertEquals(1f, computeWordBloomDurationGain(360L), 0.0001f)
        assertEquals(1f, computeWordBloomDurationGain(900L), 0.0001f)
    }

    @Test
    fun stageTransitionColorGainSuppressesEnterExitFlash() {
        assertEquals(0f, computeStageTransitionColorGain(0f), 0.0001f)
        assertEquals(0f, computeStageTransitionColorGain(0.25f), 0.0001f)
        assertEquals(0f, computeStageTransitionColorGain(0.35f), 0.0001f)

        val mid = computeStageTransitionColorGain(0.635f)
        assertTrue(mid in 0.45f..0.55f)

        assertEquals(1f, computeStageTransitionColorGain(0.92f), 0.0001f)
        assertEquals(1f, computeStageTransitionColorGain(1f), 0.0001f)
    }
}
