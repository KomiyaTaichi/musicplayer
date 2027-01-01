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
    const val CROSSFADE_DURATION_MS = 45L
    const val DRIFT_DEADBAND_MS = 25L
    const val DRIFT_ENGAGE_AUDIBLE_MS = 65L
    const val DRIFT_ENGAGE_MUTED_MS = 35L
    const val DRIFT_HARD_SEEK_MS = 450L
    const val DRIFT_MUTED_SEEK_MS = 150L
    const val DRIFT_GATE_TOLERANCE_MS = 18L
    const val DEFAULT_INST_SEEK_LATENCY_MS = 220L
    const val INSTRUMENTAL_SEEK_COOLDOWN_MS = 5_000L
    const val INSTRUMENTAL_MUTED_SEEK_COOLDOWN_MS = 1_200L
    const val SPEED_UPDATE_COOLDOWN_MS = 900L
    const val SPEED_UPDATE_MIN_DELTA = 0.01f
    const val AUDIBLE_MAX_SPEED_DELTA = 0.025f
    const val MUTED_MAX_SPEED_DELTA = 0.06f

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
     * Computes a lead overshoot target for seeking the instrumental player while the main player
     * keeps playing, so the instrumental lands slightly ahead and can start cleanly on a zero-latency
     * playWhenReady gate instead of permanently lagging by seek/buffer latency (~250–500 ms).
     */
    fun computeOvershootSeekLeadMs(
        measuredSeekLatencyMs: Long,
        baseSpeed: Float,
        extraMarginMs: Long = 140L,
    ): Long {
        val safeSpeed = if (baseSpeed.isFinite() && baseSpeed > 0.1f) baseSpeed else 1f
        val raw = ((measuredSeekLatencyMs.coerceIn(40L, 600L) + extraMarginMs.coerceAtLeast(0L)) * safeSpeed).toLong()
        return raw.coerceIn(180L, 750L)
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

    fun shouldPerformInstrumentalSeek(
        forceSeek: Boolean,
        isReady: Boolean,
        expectedPosMs: Long,
        actualPosMs: Long,
        elapsedSinceLastSeekMs: Long,
        isAudible: Boolean = true,
        thresholdMs: Long = if (isAudible) DRIFT_HARD_SEEK_MS else DRIFT_MUTED_SEEK_MS,
        cooldownMs: Long = if (isAudible) INSTRUMENTAL_SEEK_COOLDOWN_MS else INSTRUMENTAL_MUTED_SEEK_COOLDOWN_MS,
    ): Boolean {
        if (forceSeek) return true
        if (!isReady) return false
        if (elapsedSinceLastSeekMs < cooldownMs) return false
        return shouldHardSync(expectedPosMs, actualPosMs, thresholdMs)
    }

    /**
     * Smooth proportional PLL speed servo used **only while the instrumental track is muted**
     * (listening to Original) so the user never hears Sonic time-stretching distortion or
     * overlap-add stuttering on the active instrumental stream. When locked at `baseSpeed`,
     * ExoPlayer bypasses Sonic completely for pure Hi-Fi playback.
     */
    fun computeDriftCorrectionSpeed(
        baseSpeed: Float,
        expectedPosMs: Long,
        actualPosMs: Long,
        isAudible: Boolean,
        currentlyCorrecting: Boolean = true,
    ): Float {
        val safeBase = if (baseSpeed.isFinite() && baseSpeed > 0.1f) baseSpeed else 1f
        if (isAudible) return safeBase
        val driftMs = expectedPosMs - actualPosMs
        val absDrift = abs(driftMs)
        if (absDrift <= DRIFT_DEADBAND_MS) return safeBase
        if (!currentlyCorrecting && absDrift < DRIFT_ENGAGE_MUTED_MS) return safeBase
        val delta = (driftMs * 0.0006f).coerceIn(-MUTED_MAX_SPEED_DELTA, MUTED_MAX_SPEED_DELTA)
        return (safeBase * (1f + delta)).coerceIn(0.25f, 4f)
    }

    fun targetBlendFor(mode: InstrumentalAuditionMode): Float = when (mode) {
        InstrumentalAuditionMode.ORIGINAL -> 0f
        InstrumentalAuditionMode.BOTH -> 0.5f
        InstrumentalAuditionMode.INSTRUMENTAL -> 1f
    }

    fun isInstrumentalAudible(mode: InstrumentalAuditionMode): Boolean =
        mode != InstrumentalAuditionMode.ORIGINAL

    fun fromWireName(raw: String?, fallbackEnabled: Boolean): InstrumentalAuditionMode {
        return InstrumentalAuditionMode.entries.firstOrNull { it.name == raw }
            ?: if (fallbackEnabled) InstrumentalAuditionMode.INSTRUMENTAL else InstrumentalAuditionMode.ORIGINAL
    }

    /**
     * Android 14+ exclusive `MIXER_BEHAVIOR_BIT_PERFECT` bypasses software mixing, so two
     * concurrent AudioTracks (especially with mismatched sample rates or bit depths) cannot
     * safely crossfade while bit-perfect mode is engaged.
     */
    fun shouldBypassBitPerfectForDualStream(dualStreamActive: Boolean): Boolean = dualStreamActive
}

enum class InstrumentalAuditionMode {
    ORIGINAL,
    BOTH,
    INSTRUMENTAL,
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

