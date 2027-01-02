package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.isRapidCreditLine
import com.example.ui.components.computeSweepBlurEnvelope
import com.example.ui.components.computeSweepGlowEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricFlickerGuardTest {

    @Test
    fun rapidCreditLinesAreDetectedForShortCrossfade() {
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
    fun sweepGlowEnvelopeRampsSmoothlyWithoutHardPop() {
        assertEquals(0f, computeSweepGlowEnvelope(0f), 0.0001f)
        val mid = computeSweepGlowEnvelope(0.08f)
        assertTrue(mid in 0.45f..0.55f)
        assertEquals(1f, computeSweepGlowEnvelope(0.16f), 0.0001f)
        assertEquals(1f, computeSweepGlowEnvelope(1f), 0.0001f)
    }

    @Test
    fun sweepBlurEnvelopeIsZeroAtBoundariesAndOneAtMidpoint() {
        assertEquals(0f, computeSweepBlurEnvelope(0f), 0.0001f)
        assertEquals(1f, computeSweepBlurEnvelope(0.5f), 0.0001f)
        assertEquals(0f, computeSweepBlurEnvelope(1f), 0.0001f)
    }
}
