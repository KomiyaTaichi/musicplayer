package com.example.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Lossless software ReplayGain processor operating in Double/Float precision.
 * Replaces Android's OEM-dependent [android.media.audiofx.LoudnessEnhancer] to avoid
 * dynamic compression artifacts during wireless (Bluetooth) or USB DAC playback.
 *
 * When [setGainDb] is 0 dB or [setBypass] is true (e.g., USB Bit-Perfect active),
 * PCM bytes pass through untouched.
 */
@UnstableApi
class FloatReplayGainAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var linearGain: Double = 1.0

    @Volatile
    private var bypass: Boolean = false

    fun setGainDb(gainDb: Float) {
        linearGain = if (!gainDb.isFinite() || abs(gainDb) < 0.001f) {
            1.0
        } else {
            10.0.pow(gainDb.toDouble() / 20.0).coerceIn(0.05, 4.0)
        }
    }

    fun setBypass(shouldBypass: Boolean) {
        bypass = shouldBypass
    }

    fun currentLinearGain(): Double = if (bypass) 1.0 else linearGain

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT,
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            -> inputAudioFormat
            else -> throw UnhandledAudioFormatException(inputAudioFormat)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val output = replaceOutputBuffer(remaining)
        val gain = if (bypass) 1.0 else linearGain
        val isUnity = abs(gain - 1.0) < 1e-4

        if (isUnity) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        val prevOrder = inputBuffer.order()
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, output, gain)
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, output, gain)
            C.ENCODING_PCM_24BIT -> processPcm24(inputBuffer, output, gain)
            C.ENCODING_PCM_32BIT -> processPcm32(inputBuffer, output, gain)
            else -> output.put(inputBuffer)
        }

        inputBuffer.order(prevOrder)
        output.flip()
    }

    private fun processPcmFloat(input: ByteBuffer, output: ByteBuffer, gain: Double) {
        val applySoftLimit = gain > 1.0
        while (input.remaining() >= 4) {
            val sample = input.float.toDouble()
            val scaled = applyGainWithSafety(sample, gain, applySoftLimit)
            output.putFloat(scaled.toFloat())
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun processPcm16(input: ByteBuffer, output: ByteBuffer, gain: Double) {
        val applySoftLimit = gain > 1.0
        val scale = 32768.0
        while (input.remaining() >= 2) {
            val normalized = input.short.toDouble() / scale
            val scaled = applyGainWithSafety(normalized, gain, applySoftLimit)
            val quantized = (scaled * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output.putShort(quantized.toShort())
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun processPcm24(input: ByteBuffer, output: ByteBuffer, gain: Double) {
        val applySoftLimit = gain > 1.0
        val maxVal = 8388607.0
        val scale = 8388608.0
        while (input.remaining() >= 3) {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt()
            val raw = b0 or (b1 shl 8) or (b2 shl 16)
            val scaled = applyGainWithSafety(raw.toDouble() / scale, gain, applySoftLimit)
            val quantized = (scaled * maxVal).toInt().coerceIn(-8388608, 8388607)
            output.put((quantized and 0xFF).toByte())
            output.put(((quantized shr 8) and 0xFF).toByte())
            output.put(((quantized shr 16) and 0xFF).toByte())
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun processPcm32(input: ByteBuffer, output: ByteBuffer, gain: Double) {
        val applySoftLimit = gain > 1.0
        val maxVal = Int.MAX_VALUE.toDouble()
        val scale = 2147483648.0
        while (input.remaining() >= 4) {
            val normalized = input.int.toDouble() / scale
            val scaled = applyGainWithSafety(normalized, gain, applySoftLimit)
            val quantized = (scaled * maxVal).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            output.putInt(quantized)
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun applyGainWithSafety(sample: Double, gain: Double, applySoftLimit: Boolean): Double {
        if (!sample.isFinite()) return 0.0
        val amplified = sample * gain
        if (!applySoftLimit) {
            return amplified.coerceIn(-1.0, 1.0)
        }
        // Gentle knee limiter only above 0.92 FS when boosting tracks without peak metadata.
        val absVal = abs(amplified)
        if (absVal <= 0.92) return amplified
        val excess = (absVal - 0.92) / 0.08
        val limited = 0.92 + 0.08 * tanh(excess)
        return if (amplified < 0.0) -limited else limited
    }
}
