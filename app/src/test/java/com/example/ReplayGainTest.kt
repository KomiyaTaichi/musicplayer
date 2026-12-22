package com.example

import com.example.model.ReplayGainCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

    @Test
    fun parseGainDb_parsesStandardFormats() {
        assertEquals(-6.45f, ReplayGainCalculator.parseGainDb("-6.45 dB")!!, 0.001f)
        assertEquals(2.3f, ReplayGainCalculator.parseGainDb("+2.3 dB")!!, 0.001f)
        assertEquals(-3.0f, ReplayGainCalculator.parseGainDb("  -3  ")!!, 0.001f)
        assertNull(ReplayGainCalculator.parseGainDb("invalid"))
        assertNull(ReplayGainCalculator.parseGainDb(""))
        assertNull(ReplayGainCalculator.parseGainDb(null))
    }

    @Test
    fun parseR128GainDb_appliesPlusFiveShift() {
        // 0 Q7.8 = 0 dB relative to -23 LUFS -> +5.0 dB relative to -18 LUFS
        assertEquals(5.0f, ReplayGainCalculator.parseR128GainDb("0")!!, 0.001f)
        // -256 Q7.8 = -1.0 dB relative to -23 LUFS -> +4.0 dB relative to -18 LUFS
        assertEquals(4.0f, ReplayGainCalculator.parseR128GainDb("-256")!!, 0.001f)
        assertNull(ReplayGainCalculator.parseR128GainDb("abc"))
    }

    @Test
    fun parsePeak_validatesPositiveFiniteValues() {
        assertEquals(0.985f, ReplayGainCalculator.parsePeak("0.985")!!, 0.0001f)
        assertNull(ReplayGainCalculator.parsePeak("0"))
        assertNull(ReplayGainCalculator.parsePeak("-0.5"))
        assertNull(ReplayGainCalculator.parsePeak("NaN"))
        assertNull(ReplayGainCalculator.parsePeak(null))
    }

    @Test
    fun computeEffectiveGainDb_appliesPeakLimitingAndClamping() {
        assertEquals(0f, ReplayGainCalculator.computeEffectiveGainDb(null, null), 0.001f)
        // Peak = 0.5 -> max safe boost is ~ +6.02 dB
        assertEquals(6.0206f, ReplayGainCalculator.computeEffectiveGainDb(10f, 0.5f), 0.01f)
        // Negative gain stays untouched when within clamp bounds
        assertEquals(-5.5f, ReplayGainCalculator.computeEffectiveGainDb(-5.5f, 0.99f), 0.001f)
        // Clamping extreme values
        assertEquals(ReplayGainCalculator.MIN_GAIN_DB, ReplayGainCalculator.computeEffectiveGainDb(-30f, null), 0.001f)
        assertEquals(ReplayGainCalculator.MAX_GAIN_DB, ReplayGainCalculator.computeEffectiveGainDb(25f, null), 0.001f)
    }

    @Test
    fun splitGainForPlayback_handlesNegativeZeroAndPositive() {
        val (negVol, negBoost) = ReplayGainCalculator.splitGainForPlayback(-6.0206f)
        assertEquals(0.5f, negVol, 0.01f)
        assertEquals(0, negBoost)

        val (zeroVol, zeroBoost) = ReplayGainCalculator.splitGainForPlayback(0f)
        assertEquals(1f, zeroVol, 0.001f)
        assertEquals(0, zeroBoost)

        val (posVol, posBoost) = ReplayGainCalculator.splitGainForPlayback(3.5f)
        assertEquals(1f, posVol, 0.001f)
        assertEquals(350, posBoost)
    }

    @Test
    fun formatHelpers_returnReadableLabels() {
        assertEquals("0.00 dB", ReplayGainCalculator.formatGainDb(-0.001f))
        assertEquals("-4.20 dB", ReplayGainCalculator.formatGainDb(-4.2f))
        assertEquals("+2.50 dB", ReplayGainCalculator.formatGainDb(2.5f))
        assertEquals("0.9850", ReplayGainCalculator.formatPeak(0.985f))

        assertEquals("RG 無標籤", ReplayGainCalculator.formatCompactStatus(null, null))
        assertEquals("RG -4.20 dB · 0.98", ReplayGainCalculator.formatCompactStatus(-4.2f, 0.984f))
        assertTrue(ReplayGainCalculator.formatCompactStatus(6f, 0.9f).contains("限幅"))

        assertEquals("無標籤", ReplayGainCalculator.formatDetailValue(null, null))
        assertEquals("-4.20 dB", ReplayGainCalculator.formatDetailValue(-4.2f, 0.984f))
        assertTrue(ReplayGainCalculator.formatDetailValue(6f, 0.9f).contains("已限幅"))
    }
}
