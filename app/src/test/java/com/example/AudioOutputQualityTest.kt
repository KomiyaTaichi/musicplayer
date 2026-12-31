package com.example

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.example.model.AudioOutputFormatter
import com.example.model.AudioOutputMode
import com.example.playback.FloatReplayGainAudioProcessor
import com.example.playback.UsbDacAudioHelper
import com.example.playback.UsbMixerConfigKey
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AudioOutputQualityTest {

    @Test
    fun floatOutputPreferenceFlagsAreAccurate() {
        assertFalse(AudioOutputMode.STANDARD.wantsFloatOutput)
        assertTrue(AudioOutputMode.HIGH_PRECISION_FLOAT.wantsFloatOutput)
        assertTrue(AudioOutputMode.USB_DAC_BIT_PERFECT.wantsFloatOutput)
    }

    @Test
    fun formatHelpersRenderCleanStreamSummaries() {
        assertEquals("44.1 kHz", AudioOutputFormatter.formatSampleRate(44100))
        assertEquals("96 kHz", AudioOutputFormatter.formatSampleRate(96000))
        assertEquals("32-bit Float", AudioOutputFormatter.formatEncoding(C.ENCODING_PCM_FLOAT))
        assertEquals("24-bit PCM", AudioOutputFormatter.formatEncoding(C.ENCODING_PCM_24BIT))
        assertEquals("16-bit PCM", AudioOutputFormatter.formatEncoding(C.ENCODING_PCM_16BIT))
        assertEquals(
            "48 kHz · 32-bit Float · 2ch",
            AudioOutputFormatter.formatStreamSummary(48000, 2, C.ENCODING_PCM_FLOAT),
        )
    }

    @Test
    fun mixerCandidateScorerPrefersExactTrackSampleRateAndChannels() {
        val exact = AudioOutputFormatter.scoreMixerCandidate(
            candidateSampleRate = 96000,
            candidateChannelCount = 2,
            candidateEncoding = C.ENCODING_PCM_24BIT,
            preferredSampleRate = 96000,
            preferredChannelCount = 2,
            preferredEncoding = C.ENCODING_PCM_24BIT,
        )
        val resampled = AudioOutputFormatter.scoreMixerCandidate(
            candidateSampleRate = 48000,
            candidateChannelCount = 2,
            candidateEncoding = C.ENCODING_PCM_24BIT,
            preferredSampleRate = 96000,
            preferredChannelCount = 2,
            preferredEncoding = C.ENCODING_PCM_24BIT,
        )
        assertTrue(exact > resampled)
    }

    @Test
    fun floatProcessorPassesThroughBitExactWhenBypassed() {
        val processor = FloatReplayGainAudioProcessor()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.setGainDb(-6f)
        processor.setBypass(true)

        val input = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.25f)
        input.putFloat(-0.75f)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.25f, output.float, 0f)
        assertEquals(-0.75f, output.float, 0f)
    }

    @Test
    fun floatProcessorAttenuatesAccuratelyInDb() {
        val processor = FloatReplayGainAudioProcessor()
        processor.configure(AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.setBypass(false)
        processor.setGainDb(-6f)

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.8f)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        val expected = (0.8 * 10.0.pow(-6.0 / 20.0)).toFloat()
        assertEquals(expected, output.float, 1e-5f)
    }

    @Test
    fun floatProcessorSoftLimitsPositiveBoostWithoutClipping() {
        val processor = FloatReplayGainAudioProcessor()
        processor.configure(AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.setBypass(false)
        processor.setGainDb(12f)

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.9f)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        val result = output.float
        assertTrue("Expected boosted sample <= 1.0f, got $result", result <= 1.0f)
        assertTrue("Expected boosted sample > 0.92f, got $result", result > 0.92f)
    }

    @Test
    fun pcm16ProcessorScalesAndPreservesSign() {
        val processor = FloatReplayGainAudioProcessor()
        processor.configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.setBypass(false)
        processor.setGainDb(-6.0206f) // ~0.5x linear

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(20000)
        input.putShort(-20000)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        val first = output.short.toInt()
        val second = output.short.toInt()
        assertTrue("Expected ~10000, got $first", abs(first - 10000) <= 5)
        assertTrue("Expected ~-10000, got $second", abs(second + 10000) <= 5)
    }

    @Test
    fun mixerConfigDeduplicationSkipsIdenticalReapply() {
        val base = UsbMixerConfigKey(
            deviceId = 7,
            sampleRateHz = 96000,
            channelCount = 2,
            encoding = C.ENCODING_PCM_24BIT,
            mixerBehavior = 1,
        )
        assertTrue(UsbDacAudioHelper.shouldReapplyMixerAttributes(false, null, base))
        assertTrue(UsbDacAudioHelper.shouldReapplyMixerAttributes(true, null, base))
        assertFalse(UsbDacAudioHelper.shouldReapplyMixerAttributes(true, base, base))
        assertTrue(UsbDacAudioHelper.shouldReapplyMixerAttributes(true, base, base.copy(sampleRateHz = 48000)))
        assertTrue(UsbDacAudioHelper.shouldReapplyMixerAttributes(true, base, base.copy(deviceId = 8)))
        assertTrue(UsbDacAudioHelper.shouldReapplyMixerAttributes(true, base, base.copy(encoding = C.ENCODING_PCM_16BIT)))
    }

    @Test
    fun floatProcessorRampsMidStreamGainChangesSmoothly() {
        val processor = FloatReplayGainAudioProcessor()
        processor.configure(AudioFormat(48000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.setBypass(false)
        processor.setGainDb(0f)

        val first = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        first.putFloat(1.0f)
        first.flip()
        processor.queueInput(first)
        assertEquals(1.0f, processor.output.order(ByteOrder.LITTLE_ENDIAN).float, 1e-5f)

        // Change gain mid-stream: first sample of the next buffer must ramp gradually instead of jumping to 0.5
        processor.setGainDb(-6.0206f)
        val count = 256
        val second = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count) { second.putFloat(1.0f) }
        second.flip()
        processor.queueInput(second)
        val out = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        val startSample = out.getFloat(0)
        val endSample = out.getFloat((count - 1) * 4)
        assertTrue("Expected gradual ramp start near 1.0, got $startSample", startSample > 0.95f)
        assertTrue("Expected gradual ramp end near 0.5, got $endSample", abs(endSample - 0.5f) < 0.02f)
    }
}
