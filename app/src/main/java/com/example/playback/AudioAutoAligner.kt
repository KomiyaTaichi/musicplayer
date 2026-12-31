package com.example.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * High-precision two-stage onset + zero-phase bass waveform cross-correlator that estimates the
 * millisecond offset between an original vocal track and a linked instrumental track.
 *
 * - Stage 1 (Coarse): multi-band 10 ms onset/energy correlation across `[-maxOffsetMs, +maxOffsetMs]`
 *   emphasizing kick/bass (`< 180 Hz`) and percussion snap (`> 4.5 kHz`) where vocals are minimal.
 * - Stage 2 (Fine): sub-millisecond (`0.25 ms` grid) signed waveform cross-correlation on a
 *   zero-phase forward-backward `220 Hz` low-pass filtered `4 kHz` signal across the loudest active
 *   overlapping window (handles phase-inverted stems too!). Falls back to a `2 ms` onset refinement
 *   when waveforms are uncorrelated (e.g., heavily re-mastered or acoustic covers).
 * - Stage 3: compensates for MP3/AAC encoder priming delay trimmed by ExoPlayer during playback.
 *
 * Sign convention matches [InstrumentalSyncMath]:
 * `instrumentalPositionMs = mainPositionMs + offsetMs`
 * - Positive `offsetMs`: instrumental jumps ahead (instrumental has a longer intro).
 * - Negative `offsetMs`: instrumental waits before starting (instrumental has a shorter intro).
 */
object AudioAutoAligner {
    const val DEFAULT_FRAME_MS = 10
    const val MAX_SAMPLE_WINDOW_MS = 60_000L
    const val WAVEFORM_SAMPLE_RATE_HZ = 4_000

    private const val FINE_SEARCH_RADIUS_MS = 65L
    private const val FINE_WINDOW_SECONDS = 12
    private const val FINE_FALLBACK_BIN_MS = 2
    private const val MIN_WAVEFORM_CORR_FOR_LOCK = 0.28f

    data class AutoAlignResult(
        val offsetMs: Long,
        val correlation: Float,
        val confidence: Float,
        val usedFrames: Int,
        val refinedWithWaveform: Boolean = false,
    )

    data class MultiBandTrackSignature(
        val fullRms: FloatArray,
        val lowRms: FloatArray,
        val highRms: FloatArray,
        val frameMs: Int = DEFAULT_FRAME_MS,
        val pcm4k: FloatArray = FloatArray(0),
        val waveformSampleRateHz: Int = WAVEFORM_SAMPLE_RATE_HZ,
        val encoderDelayMs: Double = 0.0,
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
     * Single-band envelope estimator kept for simple callers and backwards compatibility.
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

        return searchLagScores(
            maxLag = maxLag,
            frameMs = frameMs,
            minLen = minLen,
            maxOffsetMs = maxOffsetMs,
            scoreAtLag = { lag ->
                val mainStart = max(0, -lag)
                val instStart = max(0, lag)
                val overlap = minOf(mainEnergy.size - mainStart, instEnergy.size - instStart)
                if (overlap < minOverlap) return@searchLagScores -2f
                val onsetCorr = pearsonCorrelation(mainOnset, mainStart, instOnset, instStart, overlap)
                val energyCorr = pearsonCorrelation(mainEnergy, mainStart, instEnergy, instStart, overlap)
                0.72f * onsetCorr + 0.28f * energyCorr
            },
        )
    }

    /**
     * Two-stage high-precision multi-band + zero-phase waveform offset estimator.
     */
    fun estimateOffsetMultiBand(
        main: MultiBandTrackSignature,
        inst: MultiBandTrackSignature,
        maxOffsetMs: Long = InstrumentalSyncMath.MAX_OFFSET_MS,
    ): AutoAlignResult? {
        val frameMs = main.frameMs
        if (frameMs <= 0 || frameMs != inst.frameMs) return null

        val mainFullE = toLogEnergyEnvelope(main.fullRms)
        val instFullE = toLogEnergyEnvelope(inst.fullRms)
        val mainLowE = toLogEnergyEnvelope(main.lowRms)
        val instLowE = toLogEnergyEnvelope(inst.lowRms)
        val mainHighE = toLogEnergyEnvelope(main.highRms)
        val instHighE = toLogEnergyEnvelope(inst.highRms)

        val minLen = minOf(mainFullE.size, instFullE.size)
        if (minLen < 120) return null

        val mainFullO = toOnsetEnvelope(mainFullE)
        val instFullO = toOnsetEnvelope(instFullE)
        val mainLowO = toOnsetEnvelope(mainLowE)
        val instLowO = toOnsetEnvelope(instLowE)
        val mainHighO = toOnsetEnvelope(mainHighE)
        val instHighO = toOnsetEnvelope(instHighE)

        val maxLag = ((abs(maxOffsetMs) / frameMs).toInt()).coerceAtMost(minLen - 60)
        if (maxLag <= 0) return null
        val minOverlap = minOf(max(120, minLen / 2), 800)

        // Stage 1: Coarse multi-band envelope search emphasizing vocal-light bands (kick/bass & air/snap).
        val coarse = searchLagScores(
            maxLag = maxLag,
            frameMs = frameMs,
            minLen = minLen,
            maxOffsetMs = maxOffsetMs,
            scoreAtLag = { lag ->
                val mainStart = max(0, -lag)
                val instStart = max(0, lag)
                val overlap = minOf(mainFullE.size - mainStart, instFullE.size - instStart)
                if (overlap < minOverlap) return@searchLagScores -2f
                val lowOnset = pearsonCorrelation(mainLowO, mainStart, instLowO, instStart, overlap)
                val highOnset = pearsonCorrelation(mainHighO, mainStart, instHighO, instStart, overlap)
                val fullOnset = pearsonCorrelation(mainFullO, mainStart, instFullO, instStart, overlap)
                val lowEnergy = pearsonCorrelation(mainLowE, mainStart, instLowE, instStart, overlap)
                0.42f * lowOnset + 0.30f * highOnset + 0.14f * fullOnset + 0.14f * lowEnergy
            },
        ) ?: return null

        var refinedOffsetMs = coarse.offsetMs.toDouble()
        var finalCorrelation = coarse.correlation
        var finalConfidence = coarse.confidence
        var usedWaveform = false

        // Stage 2: Sub-millisecond zero-phase bass waveform cross-correlation on the 4 kHz signal.
        val sr = main.waveformSampleRateHz
        if (sr > 0 && sr == inst.waveformSampleRateHz && main.pcm4k.size >= sr * 2 && inst.pcm4k.size >= sr * 2) {
            val coarseLagSamples = ((coarse.offsetMs.toDouble() * sr) / 1000.0).roundToLong().toInt()
            val windowSamples = minOf(
                FINE_WINDOW_SECONDS * sr,
                minOf(main.pcm4k.size, inst.pcm4k.size) - (FINE_SEARCH_RADIUS_MS.toInt() * sr / 500),
            )
            if (windowSamples >= sr * 2) {
                val activeStart = findLoudestActiveWindow(
                    mainLowRms = main.lowRms,
                    instLowRms = inst.lowRms,
                    frameMs = frameMs,
                    coarseOffsetMs = coarse.offsetMs,
                    windowMs = (windowSamples * 1000L) / sr,
                    mainTotalSamples = main.pcm4k.size,
                    instTotalSamples = inst.pcm4k.size,
                    sampleRateHz = sr,
                )
                if (activeStart != null) {
                    val (mainWinStart, instBaseStart) = activeStart
                    val radiusSamples = ((FINE_SEARCH_RADIUS_MS * sr) / 1000L).toInt()
                    val safeMainStart = mainWinStart.coerceIn(0, main.pcm4k.size - windowSamples)
                    val safeInstStart = (instBaseStart - radiusSamples).coerceAtLeast(0)
                    val safeInstEnd = (instBaseStart + windowSamples + radiusSamples).coerceAtMost(inst.pcm4k.size)
                    val instSliceLen = safeInstEnd - safeInstStart

                    if (instSliceLen >= windowSamples + 2 * 16) {
                        val mainBass = zeroPhaseLowPass(
                            main.pcm4k.copyOfRange(safeMainStart, safeMainStart + windowSamples),
                            sampleRateHz = sr,
                            cutoffHz = 220.0,
                        )
                        val instBass = zeroPhaseLowPass(
                            inst.pcm4k.copyOfRange(safeInstStart, safeInstEnd),
                            sampleRateHz = sr,
                            cutoffHz = 220.0,
                        )

                        // Map lag in samples relative to (safeInstStart - safeMainStart)
                        val centerShift = coarseLagSamples - (safeInstStart - safeMainStart)
                        val minShift = max(0, centerShift - radiusSamples)
                        val maxShift = minOf(instBass.size - windowSamples, centerShift + radiusSamples)

                        if (maxShift > minShift) {
                            val waveResult = fineWaveformSearch(
                                mainBass = mainBass,
                                instBass = instBass,
                                minShift = minShift,
                                maxShift = maxShift,
                            )
                            if (waveResult != null && waveResult.absCorr >= MIN_WAVEFORM_CORR_FOR_LOCK) {
                                val exactLagSamples = (safeInstStart - safeMainStart) + waveResult.refinedShift
                                refinedOffsetMs = (exactLagSamples * 1000.0) / sr
                                finalCorrelation = maxOf(finalCorrelation, waveResult.absCorr)
                                finalConfidence = maxOf(
                                    finalConfidence,
                                    (0.55f * waveResult.absCorr + 0.45f * waveResult.sharpness).coerceIn(0f, 1f),
                                )
                                usedWaveform = true
                            }
                        }
                    }
                }
            }

            // Stage 2 fallback: 2 ms high-resolution onset cross-correlation when waveform polarity/phase differs
            if (!usedWaveform) {
                val fineFallback = refineWithFineOnsetEnvelope(
                    mainPcm = main.pcm4k,
                    instPcm = inst.pcm4k,
                    sampleRateHz = sr,
                    coarseOffsetMs = coarse.offsetMs,
                    binMs = FINE_FALLBACK_BIN_MS,
                    searchRadiusMs = 80L,
                )
                if (fineFallback != null) {
                    refinedOffsetMs = fineFallback.first
                    finalCorrelation = maxOf(finalCorrelation, fineFallback.second)
                }
            }
        }

        // Stage 3: Compensate for MP3/AAC encoder priming delay trimmed by ExoPlayer during playback.
        val compensatedMs = refinedOffsetMs + main.encoderDelayMs - inst.encoderDelayMs
        val clampedOffsetMs = InstrumentalSyncMath.clampOffsetMs(compensatedMs.roundToLong())

        return AutoAlignResult(
            offsetMs = clampedOffsetMs,
            correlation = finalCorrelation.coerceIn(-1f, 1f),
            confidence = finalConfidence.coerceIn(0f, 1f),
            usedFrames = minLen,
            refinedWithWaveform = usedWaveform,
        )
    }

    private data class WaveMatch(
        val refinedShift: Double,
        val absCorr: Float,
        val sharpness: Float,
    )

    private fun fineWaveformSearch(
        mainBass: FloatArray,
        instBass: FloatArray,
        minShift: Int,
        maxShift: Int,
    ): WaveMatch? {
        val len = mainBass.size
        // First pass: stride-2 lag scan with stride-2 inner product for speed (~5–8 ms on mobile CPU)
        var bestShift = minShift
        var bestAbsCorr = -1f
        var sumAbsCorr = 0.0
        var countCorr = 0

        var shift = minShift
        while (shift <= maxShift) {
            val c = abs(pearsonCorrelationStrided(mainBass, 0, instBass, shift, len, stride = 2))
            sumAbsCorr += c
            countCorr++
            if (c > bestAbsCorr) {
                bestAbsCorr = c
                bestShift = shift
            }
            shift += 2
        }
        if (countCorr == 0) return null

        // Second pass: full 1-sample resolution (±6 samples = ±1.5 ms) around best lag
        val fineMin = max(minShift, bestShift - 6)
        val fineMax = minOf(maxShift, bestShift + 6)
        val fineScores = FloatArray(fineMax - fineMin + 1)
        var exactIdx = 0
        var exactBest = -1f
        for (s in fineMin..fineMax) {
            val c = abs(pearsonCorrelation(mainBass, 0, instBass, s, len))
            val idx = s - fineMin
            fineScores[idx] = c
            if (c > exactBest) {
                exactBest = c
                exactIdx = idx
            }
        }

        // Parabolic sub-sample refinement (< 0.1 ms precision on clean stems!)
        var refinedShift = (fineMin + exactIdx).toDouble()
        if (exactIdx > 0 && exactIdx < fineScores.lastIndex) {
            val y0 = fineScores[exactIdx - 1]
            val y1 = fineScores[exactIdx]
            val y2 = fineScores[exactIdx + 1]
            val denom = (y0 - 2f * y1 + y2)
            if (abs(denom) > 1e-6f) {
                val delta = (0.5f * (y0 - y2) / denom).coerceIn(-0.5f, 0.5f)
                refinedShift += delta
            }
        }

        val meanAbsCorr = (sumAbsCorr / countCorr).toFloat()
        val sharpness = ((exactBest - meanAbsCorr) / (1f - meanAbsCorr).coerceAtLeast(0.15f)).coerceIn(0f, 1f)
        return WaveMatch(
            refinedShift = refinedShift,
            absCorr = exactBest,
            sharpness = sharpness,
        )
    }

    private fun refineWithFineOnsetEnvelope(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        sampleRateHz: Int,
        coarseOffsetMs: Long,
        binMs: Int,
        searchRadiusMs: Long,
    ): Pair<Double, Float>? {
        val samplesPerBin = (sampleRateHz * binMs / 1000).coerceAtLeast(1)
        val mainBins = toOnsetEnvelope(toLogEnergyEnvelope(computeRmsBins(mainPcm, samplesPerBin)))
        val instBins = toOnsetEnvelope(toLogEnergyEnvelope(computeRmsBins(instPcm, samplesPerBin)))
        val minLen = minOf(mainBins.size, instBins.size)
        if (minLen < 100) return null

        val centerLag = (coarseOffsetMs / binMs).toInt()
        val radius = (searchRadiusMs / binMs).toInt().coerceAtLeast(2)
        var bestLag = centerLag
        var bestCorr = -2f
        val scores = FloatArray(radius * 2 + 1)

        for (d in -radius..radius) {
            val lag = centerLag + d
            val mainStart = max(0, -lag)
            val instStart = max(0, lag)
            val overlap = minOf(mainBins.size - mainStart, instBins.size - instStart)
            val score = if (overlap >= minLen / 2) {
                pearsonCorrelation(mainBins, mainStart, instBins, instStart, overlap)
            } else {
                -2f
            }
            scores[d + radius] = score
            if (score > bestCorr) {
                bestCorr = score
                bestLag = lag
            }
        }
        if (bestCorr <= -1.5f) return null

        val idx = bestLag - (centerLag - radius)
        var refinedLag = bestLag.toDouble()
        if (idx > 0 && idx < scores.lastIndex) {
            val y0 = scores[idx - 1]
            val y1 = scores[idx]
            val y2 = scores[idx + 1]
            if (y0 > -1.5f && y2 > -1.5f) {
                val denom = y0 - 2f * y1 + y2
                if (abs(denom) > 1e-6f) {
                    refinedLag += (0.5f * (y0 - y2) / denom).coerceIn(-0.5f, 0.5f)
                }
            }
        }
        return (refinedLag * binMs) to bestCorr
    }

    private fun computeRmsBins(pcm: FloatArray, samplesPerBin: Int): FloatArray {
        val bins = pcm.size / samplesPerBin
        if (bins <= 0) return FloatArray(0)
        val out = FloatArray(bins)
        var src = 0
        for (b in 0 until bins) {
            var sumSq = 0.0
            for (k in 0 until samplesPerBin) {
                val s = pcm[src + k].toDouble()
                sumSq += s * s
            }
            out[b] = sqrt(sumSq / samplesPerBin).toFloat()
            src += samplesPerBin
        }
        return out
    }

    private fun findLoudestActiveWindow(
        mainLowRms: FloatArray,
        instLowRms: FloatArray,
        frameMs: Int,
        coarseOffsetMs: Long,
        windowMs: Long,
        mainTotalSamples: Int,
        instTotalSamples: Int,
        sampleRateHz: Int,
    ): Pair<Int, Int>? {
        val coarseLagFrames = (coarseOffsetMs / frameMs).toInt()
        val windowFrames = (windowMs / frameMs).toInt().coerceAtLeast(1)
        val minStart = max(0, -coarseLagFrames)
        val maxEndMain = minOf(mainLowRms.size, instLowRms.size - coarseLagFrames)
        val maxStart = maxEndMain - windowFrames
        if (maxStart < minStart) {
            val m0 = max(0, ((-(coarseOffsetMs * sampleRateHz) / 1000L)).toInt())
            val i0 = max(0, ((coarseOffsetMs * sampleRateHz) / 1000L).toInt())
            val winSamples = (windowMs * sampleRateHz / 1000L).toInt()
            return if (m0 + winSamples <= mainTotalSamples && i0 + winSamples <= instTotalSamples) {
                m0 to i0
            } else {
                null
            }
        }

        // Sliding energy sum picks the richest musical section (avoiding quiet intros/outros)
        var bestFrame = minStart
        var bestEnergy = -1.0
        var sum = 0.0
        for (i in minStart until minStart + windowFrames) {
            sum += instLowRms[i + coarseLagFrames].toDouble() * mainLowRms[i].toDouble()
        }
        bestEnergy = sum
        for (start in (minStart + 1)..maxStart) {
            val outIdx = start - 1
            val inIdx = start + windowFrames - 1
            sum -= instLowRms[outIdx + coarseLagFrames].toDouble() * mainLowRms[outIdx].toDouble()
            sum += instLowRms[inIdx + coarseLagFrames].toDouble() * mainLowRms[inIdx].toDouble()
            if (sum > bestEnergy) {
                bestEnergy = sum
                bestFrame = start
            }
        }

        val mainSampleStart = ((bestFrame.toLong() * frameMs) * sampleRateHz / 1000L).toInt()
            .coerceIn(0, (mainTotalSamples - 1).coerceAtLeast(0))
        val instSampleStart = (((bestFrame.toLong() * frameMs) + coarseOffsetMs) * sampleRateHz / 1000L).toInt()
            .coerceIn(0, (instTotalSamples - 1).coerceAtLeast(0))
        return mainSampleStart to instSampleStart
    }

    /**
     * Zero-phase (forward + backward) single-pole low-pass filter removing vocal energy above
     * [cutoffHz] with **exact 0.000 ms group delay** on both tracks.
     */
    internal fun zeroPhaseLowPass(input: FloatArray, sampleRateHz: Int, cutoffHz: Double): FloatArray {
        if (input.size < 4) return input.copyOf()
        val alpha = (1.0 - exp(-2.0 * PI * cutoffHz / sampleRateHz.toDouble())).toFloat()
        val work = FloatArray(input.size)

        // Forward pass
        var y = input[0]
        for (i in input.indices) {
            y += alpha * (input[i] - y)
            work[i] = y
        }
        // Backward pass cancels phase shift completely
        y = work[work.lastIndex]
        for (i in work.lastIndex downTo 0) {
            y += alpha * (work[i] - y)
            work[i] = y
        }
        // Remove DC offset so Pearson correlation is well-conditioned
        var mean = 0.0
        for (v in work) mean += v
        val meanF = (mean / work.size).toFloat()
        for (i in work.indices) work[i] -= meanF
        return work
    }

    private inline fun searchLagScores(
        maxLag: Int,
        frameMs: Int,
        minLen: Int,
        maxOffsetMs: Long,
        scoreAtLag: (lag: Int) -> Float,
    ): AutoAlignResult? {
        val scores = FloatArray(maxLag * 2 + 1)
        var bestIdx = -1
        var bestScore = -2f

        for (lag in -maxLag..maxLag) {
            val combined = scoreAtLag(lag)
            val idx = lag + maxLag
            scores[idx] = combined
            if (combined > bestScore) {
                bestScore = combined
                bestIdx = idx
            }
        }

        if (bestIdx < 0 || bestScore <= -1.5f) return null

        // Parabolic sub-frame refinement
        var refinedLag = (bestIdx - maxLag).toFloat()
        if (bestIdx > 0 && bestIdx < scores.lastIndex) {
            val y0 = scores[bestIdx - 1]
            val y1 = scores[bestIdx]
            val y2 = scores[bestIdx + 1]
            if (y0 > -1.5f && y2 > -1.5f) {
                val denom = y0 - 2f * y1 + y2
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
        val rawConfidence = 0.65f * bestScore.coerceIn(0f, 1f) + 0.35f * (margin * 3f).coerceIn(0f, 1f)
        val clampedMs = (refinedLag * frameMs).roundToLong()
            .coerceIn(-abs(maxOffsetMs), abs(maxOffsetMs))
            .let { InstrumentalSyncMath.clampOffsetMs(it) }

        return AutoAlignResult(
            offsetMs = clampedMs,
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
    ): Float = pearsonCorrelationStrided(a, aStart, b, bStart, length, stride = 1)

    private fun pearsonCorrelationStrided(
        a: FloatArray,
        aStart: Int,
        b: FloatArray,
        bStart: Int,
        length: Int,
        stride: Int,
    ): Float {
        if (length <= 1 || stride <= 0) return 0f
        var sumA = 0.0
        var sumB = 0.0
        var count = 0
        var i = 0
        while (i < length) {
            sumA += a[aStart + i]
            sumB += b[bStart + i]
            count++
            i += stride
        }
        if (count <= 1) return 0f
        val meanA = sumA / count
        val meanB = sumB / count

        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        i = 0
        while (i < length) {
            val da = a[aStart + i] - meanA
            val db = b[bStart + i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
            i += stride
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
