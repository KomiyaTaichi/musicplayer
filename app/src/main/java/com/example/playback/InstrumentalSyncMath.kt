package com.example.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure synchronization and equal-power crossfade helpers for seamless Original / Instrumental
 * dual-player playback.
 *
 * Sign convention:
 * `instrumentalPositionMs = mainPositionMs + offsetMs`
 * - Positive `offsetMs`: instrumental jumps ahead (use when instrumental has a longer intro).
 * - Negative `offsetMs`: instrumental starts later (use when instrumental has a shorter intro).
 */
object InstrumentalSyncMath {
    const val MIN_OFFSET_MS = -15_000L
    const val MAX_OFFSET_MS = 15_000L
    const val CROSSFADE_DURATION_MS = 90L
    const val DRIFT_HARD_SEEK_MS = 180L

    fun clampOffsetMs(offsetMs: Long): Long = offsetMs.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)

    /**
     * Returns the raw expected playback position in the instrumental stream for a given master
     * position and offset. May be negative when the instrumental should wait before starting.
     */
    fun computeRawInstrumentalPositionMs(mainPosMs: Long, offsetMs: Long): Long {
        return mainPosMs + clampOffsetMs(offsetMs)
    }

    /**
     * Returns a seek position clamped within `[0, instDurationMs]` (or `[0, Long.MAX_VALUE]` when
     * duration is unknown).
     */
    fun computeTargetInstrumentalPositionMs(
        mainPosMs: Long,
        offsetMs: Long,
        instDurationMs: Long = 0L,
    ): Long {
        val raw = computeRawInstrumentalPositionMs(mainPosMs, offsetMs).coerceAtLeast(0L)
        return if (instDurationMs > 0L) {
            raw.coerceAtMost(instDurationMs)
        } else {
            raw
        }
    }

    /**
     * Returns whether the instrumental player should remain paused at `0 ms` because the master
     * track hasn't reached the instrumental's aligned start time yet.
     */
    fun shouldWaitForStart(mainPosMs: Long, offsetMs: Long): Boolean {
        return computeRawInstrumentalPositionMs(mainPosMs, offsetMs) < 0L
    }

    /**
     * Returns whether the drift between expected and actual instrumental playback position is
     * large enough to justify a corrective seek.
     */
    fun shouldHardSync(
        expectedPosMs: Long,
        actualPosMs: Long,
        thresholdMs: Long = DRIFT_HARD_SEEK_MS,
    ): Boolean = abs(expectedPosMs - actualPosMs) >= thresholdMs

    /**
     * Equal-power crossfade gains `(mainVolume, instrumentalVolume)` for blend in `[0f, 1f]`.
     * `blend = 0f` plays original only; `blend = 1f` plays instrumental only.
     */
    fun computeCrossfadeVolumes(blend: Float): Pair<Float, Float> {
        val clamped = blend.coerceIn(0f, 1f)
        val angle = clamped * (PI.toFloat() * 0.5f)
        return cos(angle) to sin(angle)
    }

    fun formatOffsetLabel(offsetMs: Long): String {
        val clamped = clampOffsetMs(offsetMs)
        return when {
            clamped == 0L -> "0 ms"
            clamped > 0L -> "+$clamped ms"
            else -> "$clamped ms"
        }
    }

    /**
     * Detects differences in sample rate, PCM encoding/bit depth, or channel count between the
     * primary vocal track and its linked instrumental track. Unknown values (`<= 0`) are ignored.
     */
    fun detectFormatMismatches(
        main: StreamAudioFormat,
        instrumental: StreamAudioFormat,
    ): Set<FormatMismatchKind> {
        val mismatches = mutableSetOf<FormatMismatchKind>()
        if (main.sampleRateHz > 0 && instrumental.sampleRateHz > 0 &&
            main.sampleRateHz != instrumental.sampleRateHz
        ) {
            mismatches += FormatMismatchKind.SAMPLE_RATE
        }
        if (main.channelCount > 0 && instrumental.channelCount > 0 &&
            main.channelCount != instrumental.channelCount
        ) {
            mismatches += FormatMismatchKind.CHANNEL_COUNT
        }
        if (main.bitDepthOrEncoding > 0 && instrumental.bitDepthOrEncoding > 0 &&
            main.bitDepthOrEncoding != instrumental.bitDepthOrEncoding
        ) {
            mismatches += FormatMismatchKind.BIT_DEPTH
        }
        return mismatches
    }

    const val INSTRUMENTAL_SEEK_COOLDOWN_MS = 1_200L

    fun shouldPerformInstrumentalSeek(
        forceSeek: Boolean,
        isReady: Boolean,
        expectedPosMs: Long,
        actualPosMs: Long,
        elapsedSinceLastSeekMs: Long,
        thresholdMs: Long = DRIFT_HARD_SEEK_MS,
        cooldownMs: Long = INSTRUMENTAL_SEEK_COOLDOWN_MS,
    ): Boolean {
        if (forceSeek) return true
        if (!isReady) return false
        if (elapsedSinceLastSeekMs < cooldownMs) return false
        return shouldHardSync(expectedPosMs, actualPosMs, thresholdMs)
    }

    /**
     * Android 14+ exclusive `MIXER_BEHAVIOR_BIT_PERFECT` bypasses software mixing, so two
     * concurrent AudioTracks (especially with mismatched sample rates or bit depths) cannot
     * safely crossfade while bit-perfect mode is engaged.
     */
    fun shouldBypassBitPerfectForDualStream(dualStreamActive: Boolean): Boolean = dualStreamActive
}

data class StreamAudioFormat(
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val bitDepthOrEncoding: Int = 0,
)

enum class FormatMismatchKind {
    SAMPLE_RATE,
    BIT_DEPTH,
    CHANNEL_COUNT,
}

