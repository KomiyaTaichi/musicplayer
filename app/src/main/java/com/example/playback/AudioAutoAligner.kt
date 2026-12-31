package com.example.playback

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure Kotlin onset & energy envelope cross-correlator that estimates the millisecond offset
 * between an original vocal track and a linked instrumental track.
 *
 * Sign convention matches [InstrumentalSyncMath]:
 * `instrumentalPositionMs = mainPositionMs + offsetMs`
 * - Positive `offsetMs`: instrumental jumps ahead (instrumental has a longer intro).
 * - Negative `offsetMs`: instrumental waits before starting (instrumental has a shorter intro).
 */
object AudioAutoAligner {
    const val DEFAULT_FRAME_MS = 10
    const val MAX_SAMPLE_WINDOW_MS = 60_000L

    data class AutoAlignResult(
        val offsetMs: Long,
        val correlation: Float,
        val confidence: Float,
        val usedFrames: Int,
    )

    /**
     * Converts a raw mono RMS envelope (one entry per [frameMs]) into a smoothed log-RMS energy
     * envelope. Log compression prevents loud choruses from drowning out quieter intros/verses.
     */
    fun toLogEnergyEnvelope(rmsEnvelope: FloatArray): FloatArray {
        if (rmsEnvelope.isEmpty()) return FloatArray(0)
        val out = FloatArray(rmsEnvelope.size)
        for (i in rmsEnvelope.indices) {
            val v = rmsEnvelope[i].coerceAtLeast(0f)
            out[i] = ln(1f + 12f * v)
        }
        return smooth3(out)
    }

    /**
     * Computes a half-wave rectified positive derivative (onset strength) of a log-RMS envelope.
     * Percussive transients and chord attacks share almost identical timing between Original and
     * Instrumental even when vocals dominate the sustained midrange.
     */
    fun toOnsetEnvelope(logEnergy: FloatArray): FloatArray {
        if (logEnergy.isEmpty()) return FloatArray(0)
        val out = FloatArray(logEnergy.size)
        for (i in 1 until logEnergy.size) {
            val diff = logEnergy[i] - logEnergy[i - 1]
            out[i] = if (diff > 0f) diff else 0f
        }
        return smooth3(out)
    }

    /**
     * Estimates the best alignment lag between [mainRms] and [instrumentalRms] within
     * `[-maxOffsetMs, +maxOffsetMs]`.
     */
    fun estimateOffset(
        mainRms: FloatArray,
        instrumentalRms: FloatArray,
        frameMs: Int = DEFAULT_FRAME_MS,
        maxOffsetMs: Long = InstrumentalSyncMath.MAX_OFFSET_MS,
    ): AutoAlignResult? {
        if (frameMs <= 0) return null
        val mainEnergy = toLogEnergyEnvelope(mainRms)
        val instEnergy = toLogEnergyEnvelope(instrumentalRms)
        val minLen = minOf(mainEnergy.size, instEnergy.size)
        if (minLen < 120) return null

        val mainOnset = toOnsetEnvelope(mainEnergy)
        val instOnset = toOnsetEnvelope(instEnergy)

        val maxLag = ((abs(maxOffsetMs) / frameMs).toInt()).coerceAtMost(minLen - 60)
        if (maxLag <= 0) return null
        val minOverlap = minOf(max(120, minLen / 2), 800)

        val scores = FloatArray(maxLag * 2 + 1)
        var bestIdx = -1
        var bestScore = -2f

        for (lag in -maxLag..maxLag) {
            val mainStart = max(0, -lag)
            val instStart = max(0, lag)
            val overlap = minOf(mainEnergy.size - mainStart, instEnergy.size - instStart)
            if (overlap < minOverlap) {
                scores[lag + maxLag] = -2f
                continue
            }
            val onsetCorr = pearsonCorrelation(mainOnset, mainStart, instOnset, instStart, overlap)
            val energyCorr = pearsonCorrelation(mainEnergy, mainStart, instEnergy, instStart, overlap)
            val combined = 0.72f * onsetCorr + 0.28f * energyCorr
            val idx = lag + maxLag
            scores[idx] = combined
            if (combined > bestScore) {
                bestScore = combined
                bestIdx = idx
            }
        }

        if (bestIdx < 0 || bestScore <= -1.5f) return null

        // Parabolic sub-frame refinement for ~2–3 ms precision
        var refinedLag = (bestIdx - maxLag).toFloat()
        if (bestIdx > 0 && bestIdx < scores.lastIndex) {
            val y0 = scores[bestIdx - 1]
            val y1 = scores[bestIdx]
            val y2 = scores[bestIdx + 1]
            if (y0 > -1.5f && y2 > -1.5f) {
                val denom = (y0 - 2f * y1 + y2)
                if (abs(denom) > 1e-6f) {
                    val delta = (0.5f * (y0 - y2) / denom).coerceIn(-0.5f, 0.5f)
                    refinedLag += delta
                }
            }
        }

        // Measure peak uniqueness outside a ±150 ms exclusion zone around the winner
        val exclusionRadius = max(10, 150 / frameMs)
        var secondBest = -1f
        for (i in scores.indices) {
            if (abs(i - bestIdx) <= exclusionRadius) continue
            val s = scores[i]
            if (s > secondBest) secondBest = s
        }
        val margin = if (secondBest > -1f) (bestScore - secondBest).coerceAtLeast(0f) else bestScore.coerceAtLeast(0f)
        val rawConfidence = (0.65f * bestScore.coerceIn(0f, 1f) + 0.35f * (margin * 3f).coerceIn(0f, 1f))
        val offsetMs = InstrumentalSyncMath.clampOffsetMs(Math.round(refinedLag * frameMs).toLong())

        return AutoAlignResult(
            offsetMs = offsetMs,
            correlation = bestScore.coerceIn(-1f, 1f),
            confidence = rawConfidence.coerceIn(0f, 1f),
            usedFrames = minLen,
        )
    }

    private fun pearsonCorrelation(
        a: FloatArray,
        aStart: Int,
        b: FloatArray,
        bStart: Int,
        length: Int,
    ): Float {
        if (length <= 1) return 0f
        var sumA = 0.0
        var sumB = 0.0
        for (i in 0 until length) {
            sumA += a[aStart + i]
            sumB += b[bStart + i]
        }
        val meanA = sumA / length
        val meanB = sumB / length

        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in 0 until length) {
            val da = a[aStart + i] - meanA
            val db = b[bStart + i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        return if (denom <= 1e-12) 0f else (num / denom).toFloat()
    }

    private fun smooth3(src: FloatArray): FloatArray {
        if (src.size < 3) return src.copyOf()
        val out = FloatArray(src.size)
        out[0] = src[0]
        for (i in 1 until src.lastIndex) {
            out[i] = 0.25f * src[i - 1] + 0.5f * src[i] + 0.25f * src[i + 1]
        }
        out[src.lastIndex] = src[src.lastIndex]
        return out
    }
}
