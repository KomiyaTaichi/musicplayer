package com.example.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Global phase-whitened cross-correlator (GCC-PHAT-beta) for aligning an original vocal track
 * with a linked instrumental stem.
 *
 * Unlike RMS-envelope alignment, GCC-PHAT normalizes frequency magnitudes so it is naturally
 * robust to:
 * - Loudness/gain mismatch and brickwall mastering compression.
 * - Repetitive drum/beat loops (e.g., 120 BPM ±500 ms ambiguities).
 * - Phase-inverted instrumental stems (`-1x`).
 * - Sustained vocal energy in the midrange (via band-limited weighting `35..460 Hz`).
 */
internal object GccPhatAligner {

    private const val DECIMATE_FACTOR = 4 // 4,000 Hz -> 1,000 Hz (1 ms resolution)
    private const val MIN_FREQ_HZ = 35.0
    private const val MAX_FREQ_HZ = 460.0
    private const val PHAT_BETA = 0.78
    private const val MIN_Z_SCORE = 6.5
    private const val MIN_PEAK_TO_SIDELOBE_RATIO = 1.38
    private const val EXCLUSION_MS = 12
    private const val FINE_SEARCH_RADIUS_MS = 20L
    private const val FINE_BAND_LOW_HZ = 40.0
    private const val FINE_BAND_HIGH_HZ = 420.0

    data class GccResult(
        val offsetMs: Double,
        val zScore: Double,
        val peakRatio: Double,
        val confidence: Float,
    )

    fun estimateOffset(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        maxOffsetMs: Long,
    ): GccResult? {
        if (sampleRateHz < 1_000) return null
        if (mainPcm.size < sampleRateHz * 2 || instPcm.size < sampleRateHz * 2) return null

        val lowSr = sampleRateHz / DECIMATE_FACTOR
        if (lowSr < 250) return null

        val mainLow = decimateBoxcar(mainPcm, DECIMATE_FACTOR)
        val instLow = decimateBoxcar(instPcm, DECIMATE_FACTOR)
        removeMeanInPlace(mainLow)
        removeMeanInPlace(instLow)

        val maxLagLow = ((abs(maxOffsetMs) * lowSr) / 1_000L).toInt()
            .coerceAtMost((minOf(mainLow.size, instLow.size) * 3) / 4)
        if (maxLagLow <= 0) return null

        val minN = max(mainLow.size, instLow.size) + maxLagLow
        val nFft = nextPowerOfTwo(minN.coerceAtLeast(1024))

        val xRe = DoubleArray(nFft)
        val xIm = DoubleArray(nFft)
        val yRe = DoubleArray(nFft)
        val yIm = DoubleArray(nFft)

        applyEdgeTaperCopy(mainLow, xRe)
        applyEdgeTaperCopy(instLow, yRe)

        fft(xRe, xIm, inverse = false)
        fft(yRe, yIm, inverse = false)

        val cRe = DoubleArray(nFft)
        val cIm = DoubleArray(nFft)
        val freqPerBin = lowSr.toDouble() / nFft.toDouble()
        val minBin = max(1, (MIN_FREQ_HZ / freqPerBin).toInt())
        val maxBin = ((MAX_FREQ_HZ / freqPerBin).toInt()).coerceAtMost(nFft / 2 - 1)
        if (maxBin <= minBin) return null

        // Cross-power spectrum Y * conj(X) with partial PHAT whitening inside the musical band.
        // Only compute conjugate-symmetric half and mirror it.
        var maxMag = 0.0
        for (k in minBin..maxBin) {
            val re = yRe[k] * xRe[k] + yIm[k] * xIm[k]
            val im = yIm[k] * xRe[k] - yRe[k] * xIm[k]
            val mag = sqrt(re * re + im * im)
            if (mag > maxMag) maxMag = mag
        }
        val magFloor = (maxMag * 1e-4).coerceAtLeast(1e-12)

        for (k in minBin..maxBin) {
            val re = yRe[k] * xRe[k] + yIm[k] * xIm[k]
            val im = yIm[k] * xRe[k] - yRe[k] * xIm[k]
            val mag = sqrt(re * re + im * im)
            if (mag <= magFloor) continue

            // Gentle cosine taper at band edges to avoid ringing
            val bandPos = (k - minBin).toDouble() / (maxBin - minBin).coerceAtLeast(1)
            val edgeWeight = when {
                bandPos < 0.08 -> 0.5 * (1.0 - cos(PI * bandPos / 0.08))
                bandPos > 0.92 -> 0.5 * (1.0 - cos(PI * (1.0 - bandPos) / 0.08))
                else -> 1.0
            }

            val weight = edgeWeight / mag.pow(PHAT_BETA)
            val wr = re * weight
            val wi = im * weight
            cRe[k] = wr
            cIm[k] = wi
            val mirror = nFft - k
            cRe[mirror] = wr
            cIm[mirror] = -wi
        }

        fft(cRe, cIm, inverse = true)

        // Scan lags in [-maxLagLow, +maxLagLow] using |cRe| so phase-inverted stems work equally well.
        var bestLag = 0
        var bestAbs = -1.0
        var sum = 0.0
        var sumSq = 0.0
        var count = 0

        for (lag in -maxLagLow..maxLagLow) {
            val idx = if (lag >= 0) lag else nFft + lag
            val v = abs(cRe[idx])
            sum += v
            sumSq += v * v
            count++
            if (v > bestAbs) {
                bestAbs = v
                bestLag = lag
            }
        }
        if (count < 10 || bestAbs <= 1e-12) return null

        val mean = sum / count
        val variance = (sumSq / count - mean * mean).coerceAtLeast(1e-24)
        val std = sqrt(variance)
        val zScore = (bestAbs - mean) / std

        val exclusionLags = max(4, (EXCLUSION_MS * lowSr) / 1_000)
        var secondAbs = 0.0
        for (lag in -maxLagLow..maxLagLow) {
            if (abs(lag - bestLag) <= exclusionLags) continue
            val idx = if (lag >= 0) lag else nFft + lag
            val v = abs(cRe[idx])
            if (v > secondAbs) secondAbs = v
        }
        val peakRatio = if (secondAbs > 1e-12) bestAbs / secondAbs else 10.0

        // Reject ambiguous periodic signals (e.g., pure sine waves) or uncorrelated audio.
        if (zScore < MIN_Z_SCORE || peakRatio < MIN_PEAK_TO_SIDELOBE_RATIO) {
            return null
        }

        // Parabolic interpolation on the 1 kHz GCC peak
        var refinedLagLow = bestLag.toDouble()
        val prevIdx = if (bestLag - 1 >= 0) bestLag - 1 else nFft + bestLag - 1
        val nextIdx = if (bestLag + 1 >= 0) bestLag + 1 else nFft + bestLag + 1
        if (bestLag > -maxLagLow && bestLag < maxLagLow) {
            val y0 = abs(cRe[prevIdx])
            val y1 = bestAbs
            val y2 = abs(cRe[nextIdx])
            val denom = y0 - 2.0 * y1 + y2
            if (abs(denom) > 1e-12) {
                refinedLagLow += (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
            }
        }

        val coarseOffsetMs = (refinedLagLow * 1_000.0) / lowSr.toDouble()

        // Sub-millisecond refinement on the full 4 kHz signal in a tight ±20 ms window.
        val refinedOffsetMs = refineAtFullRate(
            mainPcm = mainPcm,
            instPcm = instPcm,
            sampleRateHz = sampleRateHz,
            centerOffsetMs = coarseOffsetMs,
        ) ?: coarseOffsetMs

        val zNorm = ((zScore - 4.0) / 14.0).coerceIn(0.0, 1.0)
        val rNorm = ((peakRatio - 1.1) / 2.2).coerceIn(0.0, 1.0)
        val confidence = (0.55 * zNorm + 0.45 * rNorm).toFloat().coerceIn(0f, 1f)

        return GccResult(
            offsetMs = refinedOffsetMs,
            zScore = zScore,
            peakRatio = peakRatio,
            confidence = confidence,
        )
    }

    private fun refineAtFullRate(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        centerOffsetMs: Double,
    ): Double? {
        val centerLag = ((centerOffsetMs * sampleRateHz) / 1_000.0).roundToLong().toInt()
        val radius = ((FINE_SEARCH_RADIUS_MS * sampleRateHz) / 1_000L).toInt()
        val mainStart = max(0, -centerLag)
        val instStart = max(0, centerLag)
        val overlap = minOf(mainPcm.size - mainStart, instPcm.size - instStart)
        if (overlap < sampleRateHz * 2) return null

        // Use up to 16 s from the middle/loudest portion of the overlap for crisp < 0.25 ms locking.
        val winLen = minOf(overlap - 2 * radius, sampleRateHz * 16)
        if (winLen < sampleRateHz) return null
        val centerShift = max(0, (overlap - winLen) / 2)
        val m0 = mainStart + centerShift
        val iBase = instStart + centerShift
        val iSliceStart = (iBase - radius).coerceAtLeast(0)
        val iSliceEnd = (iBase + winLen + radius).coerceAtMost(instPcm.size)
        if (iSliceEnd - iSliceStart < winLen + 8) return null

        val mainBand = AudioAutoAligner.zeroPhaseBandPass(
            mainPcm.copyOfRange(m0, m0 + winLen),
            sampleRateHz = sampleRateHz,
            lowCutHz = FINE_BAND_LOW_HZ,
            highCutHz = FINE_BAND_HIGH_HZ,
        )
        val instBand = AudioAutoAligner.zeroPhaseBandPass(
            instPcm.copyOfRange(iSliceStart, iSliceEnd),
            sampleRateHz = sampleRateHz,
            lowCutHz = FINE_BAND_LOW_HZ,
            highCutHz = FINE_BAND_HIGH_HZ,
        )

        val minShift = max(0, (centerLag - (iSliceStart - m0)) - radius)
        val maxShift = minOf(instBand.size - winLen, (centerLag - (iSliceStart - m0)) + radius)
        if (maxShift <= minShift) return null

        var bestShift = minShift
        var bestSigned = 0.0
        var bestAbs = -1.0
        val scores = DoubleArray(maxShift - minShift + 1)

        // Compute mean/energy of main once
        var mainEn = 0.0
        for (i in 0 until winLen) {
            val v = mainBand[i].toDouble()
            mainEn += v * v
        }
        if (mainEn <= 1e-12) return null

        for (s in minShift..maxShift) {
            var num = 0.0
            var instEn = 0.0
            for (i in 0 until winLen) {
                val a = mainBand[i].toDouble()
                val b = instBand[s + i].toDouble()
                num += a * b
                instEn += b * b
            }
            val denom = sqrt(mainEn * instEn)
            val c = if (denom > 1e-12) num / denom else 0.0
            scores[s - minShift] = c
            val ac = abs(c)
            if (ac > bestAbs) {
                bestAbs = ac
                bestSigned = c
                bestShift = s
            }
        }

        if (bestAbs < 0.25) return null

        val idx = bestShift - minShift
        val sign = if (bestSigned >= 0.0) 1.0 else -1.0
        var refinedShift = bestShift.toDouble()
        if (idx > 0 && idx < scores.lastIndex) {
            val y0 = sign * scores[idx - 1]
            val y1 = sign * scores[idx]
            val y2 = sign * scores[idx + 1]
            val denom = y0 - 2.0 * y1 + y2
            if (abs(denom) > 1e-12) {
                refinedShift += (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
            }
        }

        val exactLagSamples = (iSliceStart - m0) + refinedShift
        return (exactLagSamples * 1_000.0) / sampleRateHz.toDouble()
    }

    private fun decimateBoxcar(src: FloatArray, factor: Int): DoubleArray {
        val outLen = src.size / factor
        val out = DoubleArray(outLen)
        val inv = 1.0 / factor.toDouble()
        var idx = 0
        for (i in 0 until outLen) {
            var sum = 0.0
            for (k in 0 until factor) {
                sum += src[idx + k]
            }
            out[i] = sum * inv
            idx += factor
        }
        return out
    }

    private fun removeMeanInPlace(arr: DoubleArray) {
        if (arr.isEmpty()) return
        var sum = 0.0
        for (v in arr) sum += v
        val mean = sum / arr.size
        for (i in arr.indices) arr[i] -= mean
    }

    private fun applyEdgeTaperCopy(src: DoubleArray, dst: DoubleArray) {
        val n = minOf(src.size, dst.size)
        val taper = minOf(256, n / 8)
        for (i in 0 until n) {
            val w = when {
                taper > 0 && i < taper -> 0.5 * (1.0 - cos(PI * i / taper))
                taper > 0 && i >= n - taper -> 0.5 * (1.0 - cos(PI * (n - 1 - i) / taper))
                else -> 1.0
            }
            dst[i] = src[i] * w
        }
    }

    private fun nextPowerOfTwo(v: Int): Int {
        var n = 1
        while (n < v) n = n shl 1
        return n
    }

    /**
     * In-place iterative Cooley-Tukey radix-2 FFT. [re] and [im] must have equal power-of-two length.
     */
    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        // Bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        val sign = if (inverse) 2.0 * PI else -2.0 * PI
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val angle = sign / len.toDouble()
            val wLenRe = cos(angle)
            val wLenIm = sin(angle)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until half) {
                    val uIdx = i + k
                    val vIdx = uIdx + half
                    val uRe = re[uIdx]
                    val uIm = im[uIdx]
                    val vRe = re[vIdx] * wRe - im[vIdx] * wIm
                    val vIm = re[vIdx] * wIm + im[vIdx] * wRe
                    re[uIdx] = uRe + vRe
                    im[uIdx] = uIm + vIm
                    re[vIdx] = uRe - vRe
                    im[vIdx] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1.0 / n.toDouble()
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }
}
