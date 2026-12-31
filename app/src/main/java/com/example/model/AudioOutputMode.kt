package com.example.model

import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * User-selectable audio output pipeline mode.
 *
 * - [STANDARD]: Classic 16-bit integer PCM output for maximum battery savings & compatibility.
 * - [HIGH_PRECISION_FLOAT]: 32-bit float PCM output with lossless software ReplayGain (default).
 *   Ideal for wired headphones, Bluetooth, built-in speakers, and USB dongles on Android 13 or older.
 * - [USB_DAC_BIT_PERFECT]: Targets a connected USB DAC directly. On Android 14+ (API 34+),
 *   requests system-level bit-perfect mixer attributes and bypasses ReplayGain scaling.
 *   On Android 13 and below (or unsupported DACs), cleanly falls back to [HIGH_PRECISION_FLOAT]
 *   routed to the USB device.
 */
enum class AudioOutputMode {
    STANDARD,
    HIGH_PRECISION_FLOAT,
    USB_DAC_BIT_PERFECT,
    ;

    val wantsFloatOutput: Boolean
        get() = this != STANDARD
}

/**
 * Actual runtime output path active inside [com.example.playback.YunmuMediaSessionService].
 * Always reflects real hardware/API capability rather than the requested preference alone.
 */
enum class AudioOutputRuntimeStatus {
    STANDARD_PCM,
    FLOAT_PRECISION,
    USB_BIT_PERFECT_ACTIVE,
    USB_FLOAT_FALLBACK_API_LEGACY,
    USB_FLOAT_FALLBACK_UNSUPPORTED,
    USB_WAITING_DEVICE,
}

@Immutable
data class AudioOutputTelemetry(
    val requestedMode: AudioOutputMode = AudioOutputMode.HIGH_PRECISION_FLOAT,
    val runtimeStatus: AudioOutputRuntimeStatus = AudioOutputRuntimeStatus.FLOAT_PRECISION,
    val floatPipelineActive: Boolean = false,
    val bitPerfectActive: Boolean = false,
    val usbConnected: Boolean = false,
    val usbDeviceName: String? = null,
    val inputSampleRateHz: Int = 0,
    val inputChannelCount: Int = 0,
    val inputPcmEncoding: Int = C.ENCODING_INVALID,
    val outputSampleRateHz: Int = 0,
    val outputChannelCount: Int = 0,
    val outputEncoding: Int = C.ENCODING_INVALID,
    val effectiveReplayGainDb: Float = 0f,
    val replayGainActive: Boolean = false,
    val replayGainBypassedForBitPerfect: Boolean = false,
    val instrumentalActive: Boolean = false,
    val instrumentalInputSampleRateHz: Int = 0,
    val instrumentalInputChannelCount: Int = 0,
    val instrumentalInputPcmEncoding: Int = C.ENCODING_INVALID,
    val bitPerfectBypassedForInstrumental: Boolean = false,
)

object AudioOutputFormatter {

    fun formatSampleRate(sampleRateHz: Int): String? {
        if (sampleRateHz <= 0) return null
        val khz = sampleRateHz / 1000.0
        val rounded = (khz * 10.0).roundToInt() / 10.0
        return if (abs(rounded - rounded.toInt()) < 0.01) {
            "${rounded.toInt()} kHz"
        } else {
            String.format(Locale.US, "%.1f kHz", rounded)
        }
    }

    fun formatEncoding(encoding: Int): String? {
        return when (encoding) {
            C.ENCODING_PCM_FLOAT -> "32-bit Float"
            C.ENCODING_PCM_32BIT -> "32-bit PCM"
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "24-bit PCM"
            C.ENCODING_PCM_16BIT -> "16-bit PCM"
            C.ENCODING_PCM_8BIT -> "8-bit PCM"
            else -> null
        }
    }

    fun formatChannels(channelCount: Int): String? {
        return when {
            channelCount <= 0 -> null
            channelCount == 1 -> "1ch"
            channelCount == 2 -> "2ch"
            else -> "${channelCount}ch"
        }
    }

    fun formatStreamSummary(sampleRateHz: Int, channelCount: Int, encoding: Int): String? {
        val parts = buildList {
            formatSampleRate(sampleRateHz)?.let(::add)
            formatEncoding(encoding)?.let(::add)
            formatChannels(channelCount)?.let(::add)
        }
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    /**
     * Ranks candidate bit-perfect mixer formats against the current track format.
     * Higher score is a better match.
     */
    fun scoreMixerCandidate(
        candidateSampleRate: Int,
        candidateChannelCount: Int,
        candidateEncoding: Int,
        preferredSampleRate: Int,
        preferredChannelCount: Int,
        preferredEncoding: Int,
    ): Int {
        var score = 0
        if (preferredSampleRate > 0 && candidateSampleRate == preferredSampleRate) {
            score += 1000
        } else if (preferredSampleRate > 0 && candidateSampleRate > preferredSampleRate) {
            score += 200
        } else if (candidateSampleRate in 44100..192000) {
            score += 50
        }

        if (preferredChannelCount > 0 && candidateChannelCount == preferredChannelCount) {
            score += 300
        } else if (candidateChannelCount == 2) {
            score += 100
        }

        if (preferredEncoding != C.ENCODING_INVALID && candidateEncoding == preferredEncoding) {
            score += 150
        }
        score += when (candidateEncoding) {
            C.ENCODING_PCM_FLOAT -> 40
            C.ENCODING_PCM_32BIT -> 35
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 30
            C.ENCODING_PCM_16BIT -> 20
            else -> 0
        }
        return score
    }
}
