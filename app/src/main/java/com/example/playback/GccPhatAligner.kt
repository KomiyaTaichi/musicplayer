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
 * Improvements over naive mono GCC-PHAT:
 * - **Stereo side-channel (`L - R`) vocal cancellation**: runs a dedicated high-resolution
 *   (`2 kHz` FFT, `100..920 Hz`) correlator on the stereo side signal whenever both tracks carry
 *   real stereo energy, cancelling center-panned lead vocals by 15–30 dB.
 * - **Vocal-resistant mid-channel (`L + R`) bass lock**: focuses the mid channel on `35..340 Hz`
 *   (`1 kHz` FFT) so kick/bass/snare body dominate over upper vocal formants.
 * - **Multi-window zero-phase sub-millisecond refinement**: searches `±40 ms` across the two
 *   loudest well-separated overlapping sections (instead of a single center window) at full
 *   `4 kHz` (`0.25 ms` grid + parabolic interpolation), and cross-checks polarity and agreement.
 * - **Dual-channel consensus**: fuses `mid` and `side` when they agree within `±3 ms`, or selects
 *   the decisively stronger consistent channel when loud vocals corrupt `mid`.
 */
internal object GccPhatAligner {

    private const val MID_DECIMATE_FACTOR = 4   // 4,000 Hz -> 1,000 Hz (Nyquist 500 Hz)
    private const val SIDE_DECIMATE_FACTOR = 2  // 4,000 Hz -> 2,000 Hz (Nyquist 1,000 Hz)

    private const val MID_MIN_FREQ_HZ = 35.0
    private const val MID_MAX_FREQ_HZ = 340.0
    private const val SIDE_MIN_FREQ_HZ = 100.0
    private const val SIDE_MAX_FREQ_HZ = 920.0

    private const val PHAT_BETA = 0.78
    private const val MIN_Z_SCORE = 6.2
    private const val MIN_PEAK_TO_SIDELOBE_RATIO = 1.35
    private const val EXCLUSION_MS = 12

    private const val FINE_SEARCH_RADIUS_MS = 40L
    private const val FINE_WINDOW_SECONDS = 16
    private const val FINE_MID_LOW_HZ = 45.0
    private const val FINE_MID_HIGH_HZ = 240.0
    private const val FINE_SIDE_LOW_HZ = 140.0
    private const val FINE_SIDE_HIGH_HZ = 1_600.0
    private const val FINE_MIN_ABS_CORR = 0.25
    private const val FINE_TWO_WINDOW_AGREE_MS = 2.5
    private const val CHANNEL_AGREE_MS = 3.0
    private const val MIN_SIDE_RMS = 0.005

    data class GccResult(
        val offsetMs: Double,
        val zScore: Double,
        val peakRatio: Double,
        val confidence: Float,
        val channel: String = "mid",
        val twoWindowAgreed: Boolean = false,
    )

    private data class ChannelSpec(
        val name: String,
        val decimateFactor: Int,
        val minFreqHz: Double,
        val maxFreqHz: Double,
        val fineLowHz: Double,
        val fineHighHz: Double,
        val isVocalCancelled: Boolean,
    )

    private val MID_SPEC = ChannelSpec(
        name = "mid",
        decimateFactor = MID_DECIMATE_FACTOR,
        minFreqHz = MID_MIN_FREQ_HZ,
        maxFreqHz = MID_MAX_FREQ_HZ,
        fineLowHz = FINE_MID_LOW_HZ,
        fineHighHz = FINE_MID_HIGH_HZ,
        isVocalCancelled = false,
    )

    private val SIDE_SPEC = ChannelSpec(
        name = "side",
        decimateFactor = SIDE_DECIMATE_FACTOR,
        minFreqHz = SIDE_MIN_FREQ_HZ,
        maxFreqHz = SIDE_MAX_FREQ_HZ,
        fineLowHz = FINE_SIDE_LOW_HZ,
        fineHighHz = FINE_SIDE_HIGH_HZ,
        isVocalCancelled = true,
    )

    fun estimateOffset(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        maxOffsetMs: Long,
        mainSidePcm: FloatArray = FloatArray(0),
        instSidePcm: FloatArray = FloatArray(0),
    ): GccResult? {
        if (sampleRateHz < 1_000) return null

        val midResult = if (mainPcm.size >= sampleRateHz * 2 && instPcm.size >= sampleRateHz * 2) {
            estimateSingleChannel(mainPcm, instPcm, sampleRateHz, maxOffsetMs, MID_SPEC)
        } else {
            null
        }

        val sideUsable = mainSidePcm.size >= sampleRateHz * 2 &&
            instSidePcm.size >= sampleRateHz * 2 &&
            computeRms(mainSidePcm) >= MIN_SIDE_RMS &&
            computeRms(instSidePcm) >= MIN_SIDE_RMS
        val sideResult = if (sideUsable) {
            estimateSingleChannel(mainSidePcm, instSidePcm, sampleRateHz, maxOffsetMs, SIDE_SPEC)
        } else {
            null
        }

        return fuseChannelResults(midResult, sideResult)
    }

    private fun fuseChannelResults(mid: GccResult?, side: GccResult?): GccResult? {
        if (mid == null) return side
        if (side == null) return mid

        val deltaMs = abs(mid.offsetMs - side.offsetMs)
        if (deltaMs <= CHANNEL_AGREE_MS) {
            val wMid = mid.confidence.toDouble().coerceAtLeast(0.1)
            val wSide = (side.confidence.toDouble().coerceAtLeast(0.1)) * 1.25 // favor vocal-free side
            val blendedOffset = (mid.offsetMs * wMid + side.offsetMs * wSide) / (wMid + wSide)
            val boostedConf = (maxOf(mid.confidence, side.confidence) + 0.08f).coerceIn(0f, 1f)
            return GccResult(
                offsetMs = blendedOffset,
                zScore = maxOf(mid.zScore, side.zScore),
                peakRatio = maxOf(mid.peakRatio, side.peakRatio),
                confidence = boostedConf,
                channel = "mid+side",
                twoWindowAgreed = true,
            )
        }

        // Disagreement: prefer a decisively stronger, multi-window-consistent channel.
        val midQuality = channelQualityScore(mid, vocalBonus = 0.0)
        val sideQuality = channelQualityScore(side, vocalBonus = 0.14)
        return when {
            side.twoWindowAgreed && !mid.twoWindowAgreed -> side
            mid.twoWindowAgreed && !side.twoWindowAgreed -> mid
            sideQuality >= midQuality + 0.12 -> side
            midQuality >= sideQuality + 0.12 -> mid
            // Both mediocre and contradictory: let Stage 1+2 multi-peak search arbitrate.
            else -> null
        }
    }

    private fun channelQualityScore(result: GccResult, vocalBonus: Double): Double {
        val agreeBonus = if (result.twoWindowAgreed) 0.25 else 0.0
        val zPart = ((result.zScore - 6.0) / 16.0).coerceIn(0.0, 1.0) * 0.40
        val rPart = ((result.peakRatio - 1.2) / 2.5).coerceIn(0.0, 1.0) * 0.35
        return zPart + rPart + agreeBonus + vocalBonus
    }

    private fun estimateSingleChannel(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        maxOffsetMs: Long,
        spec: ChannelSpec,
    ): GccResult? {
        val lowSr = sampleRateHz / spec.decimateFactor
        if (lowSr < 250) return null

        val mainLow = decimateBoxcar(mainPcm, spec.decimateFactor)
        val instLow = decimateBoxcar(instPcm, spec.decimateFactor)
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
        val minBin = max(1, (spec.minFreqHz / freqPerBin).toInt())
        val effectiveMaxFreq = minOf(spec.maxFreqHz, lowSr * 0.46)
        val maxBin = ((effectiveMaxFreq / freqPerBin).toInt()).coerceAtMost(nFft / 2 - 1)
        if (maxBin <= minBin) return null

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

        if (zScore < MIN_Z_SCORE || peakRatio < MIN_PEAK_TO_SIDELOBE_RATIO) {
            return null
        }

        // Parabolic interpolation on the GCC peak
        var refinedLagLow = bestLag.toDouble()
        if (bestLag > -maxLagLow && bestLag < maxLagLow) {
            val prevIdx = if (bestLag - 1 >= 0) bestLag - 1 else nFft + bestLag - 1
            val nextIdx = if (bestLag + 1 >= 0) bestLag + 1 else nFft + bestLag + 1
            val y0 = abs(cRe[prevIdx])
            val y1 = bestAbs
            val y2 = abs(cRe[nextIdx])
            val denom = y0 - 2.0 * y1 + y2
            if (abs(denom) > 1e-12) {
                refinedLagLow += (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
            }
        }

        val coarseOffsetMs = (refinedLagLow * 1_000.0) / lowSr.toDouble()

        val fine = refineMultiWindowAtFullRate(
            mainPcm = mainPcm,
            instPcm = instPcm,
            sampleRateHz = sampleRateHz,
            centerOffsetMs = coarseOffsetMs,
            fineLowHz = spec.fineLowHz,
            fineHighHz = spec.fineHighHz,
        )

        // If two well-separated windows actively contradicted each other on a weak GCC peak,
        // avoid returning a misleading Stage-0 short-circuit result.
        if (fine != null && fine.rejectedByConflict && zScore < 9.5) {
            return null
        }

        val finalOffsetMs = fine?.offsetMs ?: coarseOffsetMs
        val twoWindowAgreed = fine?.twoWindowAgreed == true

        val zNorm = ((zScore - 4.0) / 14.0).coerceIn(0.0, 1.0)
        val rNorm = ((peakRatio - 1.1) / 2.2).coerceIn(0.0, 1.0)
        val agreeBoost = if (twoWindowAgreed) 0.06 else 0.0
        val vocalBoost = if (spec.isVocalCancelled && twoWindowAgreed) 0.04 else 0.0
        val confidence = (0.52 * zNorm + 0.42 * rNorm + agreeBoost + vocalBoost)
            .toFloat()
            .coerceIn(0f, 1f)

        return GccResult(
            offsetMs = finalOffsetMs,
            zScore = zScore,
            peakRatio = peakRatio,
            confidence = confidence,
            channel = spec.name,
            twoWindowAgreed = twoWindowAgreed,
        )
    }

    private data class FineWindowMatch(
        val offsetMs: Double,
        val absCorr: Double,
        val polarity: Int,
        val sidelobeMargin: Double,
    )

    private data class MultiWindowFineResult(
        val offsetMs: Double,
        val twoWindowAgreed: Boolean,
        val rejectedByConflict: Boolean = false,
    )

    private fun refineMultiWindowAtFullRate(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        centerOffsetMs: Double,
        fineLowHz: Double,
        fineHighHz: Double,
    ): MultiWindowFineResult? {
        val centerLag = ((centerOffsetMs * sampleRateHz) / 1_000.0).roundToLong().toInt()
        val radius = ((FINE_SEARCH_RADIUS_MS * sampleRateHz) / 1_000L).toInt()
        val mainStart = max(0, -centerLag)
        val instStart = max(0, centerLag)
        val overlap = minOf(mainPcm.size - mainStart, instPcm.size - instStart)
        if (overlap < sampleRateHz * 2) return null

        val maxWinLen = overlap - 2 * radius
        val winLen = minOf(maxWinLen, sampleRateHz * FINE_WINDOW_SECONDS)
        if (winLen < sampleRateHz) return null

        val windows = selectLoudestOverlappingWindows(
            mainPcm = mainPcm,
            instPcm = instPcm,
            mainStart = mainStart,
            instStart = instStart,
            overlap = overlap,
            winLen = winLen,
            sampleRateHz = sampleRateHz,
        )
        if (windows.isEmpty()) return null

        val primary = refineSingleWindow(
            mainPcm = mainPcm,
            instPcm = instPcm,
            m0 = windows[0].first,
            iBase = windows[0].second,
            winLen = winLen,
            radius = radius,
            centerLag = centerLag,
            sampleRateHz = sampleRateHz,
            fineLowHz = fineLowHz,
            fineHighHz = fineHighHz,
        ) ?: return null

        if (windows.size < 2) {
            return MultiWindowFineResult(offsetMs = primary.offsetMs, twoWindowAgreed = false)
        }

        val secondary = refineSingleWindow(
            mainPcm = mainPcm,
            instPcm = instPcm,
            m0 = windows[1].first,
            iBase = windows[1].second,
            winLen = winLen,
            radius = radius,
            centerLag = centerLag,
            sampleRateHz = sampleRateHz,
            fineLowHz = fineLowHz,
            fineHighHz = fineHighHz,
        ) ?: return MultiWindowFineResult(offsetMs = primary.offsetMs, twoWindowAgreed = false)

        val deltaMs = abs(secondary.offsetMs - primary.offsetMs)
        val samePolarity = secondary.polarity == primary.polarity
        return when {
            samePolarity && deltaMs <= FINE_TWO_WINDOW_AGREE_MS -> {
                val w1 = primary.absCorr.coerceAtLeast(0.05)
                val w2 = secondary.absCorr.coerceAtLeast(0.05)
                val blended = (primary.offsetMs * w1 + secondary.offsetMs * w2) / (w1 + w2)
                MultiWindowFineResult(offsetMs = blended, twoWindowAgreed = true)
            }
            primary.absCorr >= 0.65 && primary.sidelobeMargin >= 0.14 && secondary.absCorr < 0.45 ->
                MultiWindowFineResult(offsetMs = primary.offsetMs, twoWindowAgreed = false)
            secondary.absCorr >= 0.65 && secondary.sidelobeMargin >= 0.14 && primary.absCorr < 0.45 ->
                MultiWindowFineResult(offsetMs = secondary.offsetMs, twoWindowAgreed = false)
            else ->
                MultiWindowFineResult(
                    offsetMs = if (primary.absCorr >= secondary.absCorr) primary.offsetMs else secondary.offsetMs,
                    twoWindowAgreed = false,
                    rejectedByConflict = true,
                )
        }
    }

    /**
     * Picks up to two well-separated loudest overlapping windows using 250 ms block energies
     * so quiet intros/breakdowns or vocal-heavy middle sections do not dominate refinement.
     */
    private fun selectLoudestOverlappingWindows(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        mainStart: Int,
        instStart: Int,
        overlap: Int,
        winLen: Int,
        sampleRateHz: Int,
    ): List<Pair<Int, Int>> {
        val blockLen = (sampleRateHz / 4).coerceAtLeast(250) // 250 ms blocks
        val numBlocks = overlap / blockLen
        val winBlocks = (winLen / blockLen).coerceAtLeast(1)
        if (numBlocks <= winBlocks) {
            val shift = max(0, (overlap - winLen) / 2)
            return listOf((mainStart + shift) to (instStart + shift))
        }

        val blockScore = DoubleArray(numBlocks)
        for (b in 0 until numBlocks) {
            val mBase = mainStart + b * blockLen
            val iBase = instStart + b * blockLen
            var mSq = 0.0
            var iSq = 0.0
            var k = 0
            while (k < blockLen) {
                val mv = mainPcm[mBase + k].toDouble()
                val iv = instPcm[iBase + k].toDouble()
                mSq += mv * mv
                iSq += iv * iv
                k += 2
            }
            blockScore[b] = sqrt(mSq * iSq)
        }

        val maxStartBlock = numBlocks - winBlocks
        val winScores = DoubleArray(maxStartBlock + 1)
        var sum = 0.0
        for (b in 0 until winBlocks) sum += blockScore[b]
        winScores[0] = sum
        var bestIdx = 0
        for (s in 1..maxStartBlock) {
            sum += blockScore[s + winBlocks - 1] - blockScore[s - 1]
            winScores[s] = sum
            if (sum > winScores[bestIdx]) bestIdx = s
        }

        val results = ArrayList<Pair<Int, Int>>(2)
        val firstOff = (bestIdx * blockLen).coerceAtMost(overlap - winLen)
        results.add((mainStart + firstOff) to (instStart + firstOff))

        val minSepBlocks = max(4, (winBlocks * 3) / 4)
        var secondIdx = -1
        var secondScore = -1.0
        for (s in 0..maxStartBlock) {
            if (abs(s - bestIdx) < minSepBlocks) continue
            if (winScores[s] > secondScore) {
                secondScore = winScores[s]
                secondIdx = s
            }
        }
        if (secondIdx >= 0 && secondScore > winScores[bestIdx] * 0.25) {
            val secondOff = (secondIdx * blockLen).coerceAtMost(overlap - winLen)
            results.add((mainStart + secondOff) to (instStart + secondOff))
        }
        return results
    }

    private fun refineSingleWindow(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        m0: Int,
        iBase: Int,
        winLen: Int,
        radius: Int,
        centerLag: Int,
        sampleRateHz: Int,
        fineLowHz: Double,
        fineHighHz: Double,
    ): FineWindowMatch? {
        val iSliceStart = (iBase - radius).coerceAtLeast(0)
        val iSliceEnd = (iBase + winLen + radius).coerceAtMost(instPcm.size)
        if (iSliceEnd - iSliceStart < winLen + 8) return null

        val mainBand = AudioAutoAligner.zeroPhaseBandPass(
            mainPcm.copyOfRange(m0, m0 + winLen),
            sampleRateHz = sampleRateHz,
            lowCutHz = fineLowHz,
            highCutHz = fineHighHz,
        )
        val instBand = AudioAutoAligner.zeroPhaseBandPass(
            instPcm.copyOfRange(iSliceStart, iSliceEnd),
            sampleRateHz = sampleRateHz,
            lowCutHz = fineLowHz,
            highCutHz = fineHighHz,
        )

        val minShift = max(0, (centerLag - (iSliceStart - m0)) - radius)
        val maxShift = minOf(instBand.size - winLen, (centerLag - (iSliceStart - m0)) + radius)
        if (maxShift <= minShift) return null

        var mainEn = 0.0
        var i = 0
        while (i < winLen) {
            val v = mainBand[i].toDouble()
            mainEn += v * v
            i += 2
        }
        if (mainEn <= 1e-12) return null

        // Stride-2 coarse scan tracking positive and negative polarities separately.
        val scanCount = ((maxShift - minShift) / 2) + 1
        val scanShifts = IntArray(scanCount)
        val scanCorrs = DoubleArray(scanCount)
        var bestPosShift = minShift
        var bestPosCorr = -1.0
        var bestNegShift = minShift
        var bestNegCorr = -1.0
        var idxCount = 0

        var s = minShift
        while (s <= maxShift && idxCount < scanCount) {
            var num = 0.0
            var instEn = 0.0
            var k = 0
            while (k < winLen) {
                val a = mainBand[k].toDouble()
                val b = instBand[s + k].toDouble()
                num += a * b
                instEn += b * b
                k += 2
            }
            val denom = sqrt(mainEn * instEn)
            val c = if (denom > 1e-12) num / denom else 0.0
            scanShifts[idxCount] = s
            scanCorrs[idxCount] = c
            idxCount++
            if (c > bestPosCorr) {
                bestPosCorr = c
                bestPosShift = s
            }
            if (-c > bestNegCorr) {
                bestNegCorr = -c
                bestNegShift = s
            }
            s += 2
        }
        if (idxCount == 0) return null

        // Full stride-1 refinement around the winning peak (check negative peak too if close).
        var fullMainEn = 0.0
        for (k in 0 until winLen) {
            val v = mainBand[k].toDouble()
            fullMainEn += v * v
        }
        if (fullMainEn <= 1e-12) return null

        val posPeak = refinePeakAtFullStride(mainBand, instBand, fullMainEn, minShift, maxShift, bestPosShift, 1)
        val negPeak = if (bestNegCorr >= bestPosCorr - 0.12) {
            refinePeakAtFullStride(mainBand, instBand, fullMainEn, minShift, maxShift, bestNegShift, -1)
        } else {
            null
        }
        val (bestAbs, refinedShift, polarity) = if (negPeak != null && negPeak.first > posPeak.first) {
            negPeak
        } else {
            posPeak
        }
        if (bestAbs < FINE_MIN_ABS_CORR) return null

        val exclSamples = max(12, (4L * sampleRateHz / 1_000L).toInt())
        var secondBest = 0.0
        for (idx in 0 until idxCount) {
            if (abs(scanShifts[idx] - refinedShift) <= exclSamples) continue
            val ac = abs(scanCorrs[idx])
            if (ac > secondBest) secondBest = ac
        }
        val sidelobeMargin = (bestAbs - secondBest).coerceAtLeast(0.0)
        val exactLagSamples = (iSliceStart - m0) + refinedShift
        return FineWindowMatch(
            offsetMs = (exactLagSamples * 1_000.0) / sampleRateHz.toDouble(),
            absCorr = bestAbs,
            polarity = polarity,
            sidelobeMargin = sidelobeMargin,
        )
    }

    private fun refinePeakAtFullStride(
        mainBand: FloatArray,
        instBand: FloatArray,
        mainEn: Double,
        minShift: Int,
        maxShift: Int,
        centerShift: Int,
        polarity: Int,
    ): Triple<Double, Double, Int> {
        val winLen = mainBand.size
        val lo = max(minShift, centerShift - 6)
        val hi = minOf(maxShift, centerShift + 6)
        val scores = DoubleArray(hi - lo + 1)
        val sign = polarity.toDouble()
        var bestIdx = 0
        var bestSigned = -1.0

        for (s in lo..hi) {
            var num = 0.0
            var instEn = 0.0
            for (k in 0 until winLen) {
                val a = mainBand[k].toDouble()
                val b = instBand[s + k].toDouble()
                num += a * b
                instEn += b * b
            }
            val denom = sqrt(mainEn * instEn)
            val c = if (denom > 1e-12) sign * (num / denom) else 0.0
            val idx = s - lo
            scores[idx] = c
            if (c > bestSigned) {
                bestSigned = c
                bestIdx = idx
            }
        }

        var refinedShift = (lo + bestIdx).toDouble()
        if (bestIdx > 0 && bestIdx < scores.lastIndex) {
            val y0 = scores[bestIdx - 1]
            val y1 = scores[bestIdx]
            val y2 = scores[bestIdx + 1]
            val denom = y0 - 2.0 * y1 + y2
            if (abs(denom) > 1e-12) {
                refinedShift += (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
            }
        }
        return Triple(bestSigned.coerceAtLeast(0.0), refinedShift, polarity)
    }

    private fun computeRms(pcm: FloatArray): Double {
        if (pcm.isEmpty()) return 0.0
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i < pcm.size) {
            val v = pcm[i].toDouble()
            sumSq += v * v
            count++
            i += 4
        }
        return if (count == 0) 0.0 else sqrt(sumSq / count)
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
