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
    const val MAX_SAMPLE_WINDOW_MS = 90_000L
    const val WAVEFORM_SAMPLE_RATE_HZ = 4_000

    private const val FINE_SEARCH_RADIUS_MS = 40L
    private const val FINE_WINDOW_SECONDS = 12
    private const val FINE_FALLBACK_BIN_MS = 2
    private const val FINE_FALLBACK_RADIUS_MS = 45L
    private const val MIN_WAVEFORM_CORR_FOR_LOCK = 0.42f
    private const val MIN_SIDELOBE_MARGIN = 0.06f
    private const val MAIN_LOBE_EXCLUSION_MS = 4L
    private const val MAX_COARSE_CANDIDATES = 12
    private const val PEAK_SEPARATION_MS = 150
    private const val TWO_WINDOW_AGREE_MS = 2.5
    private const val WAVEFORM_ONSET_AGREE_MS = 18.0
    private const val BANDPASS_LOW_CUT_HZ = 55.0
    private const val BANDPASS_HIGH_CUT_HZ = 195.0
    private const val SIDE_BANDPASS_LOW_CUT_HZ = 140.0
    private const val SIDE_BANDPASS_HIGH_CUT_HZ = 1_600.0
    private const val NORM_RMS_FLOOR = 0.02f
    private const val OVERLAP_REF_FRAMES = 2_000f

    data class AutoAlignResult(
        val offsetMs: Long,
        val correlation: Float,
        val confidence: Float,
        val usedFrames: Int,
        val refinedWithWaveform: Boolean = false,
        val alignChannel: String = "mid",
    )

    data class MultiBandTrackSignature(
        val fullRms: FloatArray,
        val lowRms: FloatArray,
        val highRms: FloatArray,
        val frameMs: Int = DEFAULT_FRAME_MS,
        val pcm4k: FloatArray = FloatArray(0),
        val waveformSampleRateHz: Int = WAVEFORM_SAMPLE_RATE_HZ,
        val encoderDelayMs: Double = 0.0,
        val sidePcm4k: FloatArray = FloatArray(0),
        val encoderDelaySource: String = "none",
    )

    /**
     * Converts a raw mono RMS envelope (one entry per [frameMs]) into a smoothed,
     * loudness-normalized log-RMS energy envelope. Normalization prevents volume differences
     * between mastered originals and quieter stems from skewing the log compression curve.
     */
    fun toLogEnergyEnvelope(rmsEnvelope: FloatArray): FloatArray {
        if (rmsEnvelope.isEmpty()) return FloatArray(0)
        val scale = computeActiveP90(rmsEnvelope).coerceAtLeast(NORM_RMS_FLOOR)
        val invScale = 1f / scale
        val out = FloatArray(rmsEnvelope.size)
        for (i in rmsEnvelope.indices) {
            val v = (rmsEnvelope[i].coerceAtLeast(0f)) * invScale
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
                val raw = 0.72f * onsetCorr + 0.28f * energyCorr
                applyOverlapWeight(raw, overlap, minLen)
            },
        )
    }

    /**
     * Two-stage high-precision multi-band + zero-phase band-pass waveform offset estimator.
     */
    fun estimateOffsetMultiBand(
        main: MultiBandTrackSignature,
        inst: MultiBandTrackSignature,
        maxOffsetMs: Long = InstrumentalSyncMath.MAX_OFFSET_MS,
    ): AutoAlignResult? {
        val frameMs = main.frameMs
        if (frameMs <= 0 || frameMs != inst.frameMs) return null

        val minLen = minOf(main.fullRms.size, inst.fullRms.size)
        if (minLen < 120) return null

        // Stage 0 (Global GCC-PHAT): Single-pass band-limited phase-whitened cross-correlation
        // searches the entire [-maxOffsetMs, +maxOffsetMs] range directly without envelope
        // compression or Stage-1 beat-grid failure.
        val srGlobal = main.waveformSampleRateHz
        if (srGlobal > 0 &&
            srGlobal == inst.waveformSampleRateHz &&
            main.pcm4k.size >= srGlobal * 2 &&
            inst.pcm4k.size >= srGlobal * 2
        ) {
            val gcc = GccPhatAligner.estimateOffset(
                mainPcm = main.pcm4k,
                instPcm = inst.pcm4k,
                sampleRateHz = srGlobal,
                maxOffsetMs = maxOffsetMs,
                mainSidePcm = main.sidePcm4k,
                instSidePcm = inst.sidePcm4k,
            )
            if (gcc != null) {
                val compensatedMs = gcc.offsetMs + main.encoderDelayMs - inst.encoderDelayMs
                val clampedOffsetMs = InstrumentalSyncMath.clampOffsetMs(compensatedMs.roundToLong())
                val corrProxy = (gcc.confidence * 0.95f).coerceIn(0f, 1f)
                return AutoAlignResult(
                    offsetMs = clampedOffsetMs,
                    correlation = corrProxy,
                    confidence = gcc.confidence,
                    usedFrames = minLen,
                    refinedWithWaveform = true,
                    alignChannel = gcc.channel,
                )
            }
        }

        val mainFullE = toLogEnergyEnvelope(main.fullRms)
        val instFullE = toLogEnergyEnvelope(inst.fullRms)
        val mainLowE = toLogEnergyEnvelope(main.lowRms)
        val instLowE = toLogEnergyEnvelope(inst.lowRms)
        val mainHighE = toLogEnergyEnvelope(main.highRms)
        val instHighE = toLogEnergyEnvelope(inst.highRms)

        val mainFullO = toOnsetEnvelope(mainFullE)
        val instFullO = toOnsetEnvelope(instFullE)
        val mainLowO = toOnsetEnvelope(mainLowE)
        val instLowO = toOnsetEnvelope(instLowE)
        val mainHighO = toOnsetEnvelope(mainHighE)
        val instHighO = toOnsetEnvelope(instHighE)

        val maxLag = ((abs(maxOffsetMs) / frameMs).toInt()).coerceAtMost(minLen - 60)
        if (maxLag <= 0) return null
        val minOverlap = minOf(max(120, minLen / 2), 800)

        // Normalize weights across bands that carry signal energy on both tracks.
        val lowActive = hasSignalVariance(mainLowE) && hasSignalVariance(instLowE)
        val fullActive = hasSignalVariance(mainFullE) && hasSignalVariance(instFullE)
        val highActive = hasSignalVariance(mainHighE) && hasSignalVariance(instHighE)
        val wLowOnset = if (lowActive) 0.34f else 0f
        val wFullOnset = if (fullActive) 0.24f else 0f
        val wLowEnergy = if (lowActive) 0.20f else 0f
        val wFullEnergy = if (fullActive) 0.12f else 0f
        val wHighOnset = if (highActive) 0.10f else 0f
        val weightSum = wLowOnset + wFullOnset + wLowEnergy + wFullEnergy + wHighOnset
        if (weightSum <= 1e-4f) return null
        val invWeightSum = 1f / weightSum

        // Stage 1: Coarse multi-band search returning the top K distinct peaks so repetitive
        // beat grids can be disambiguated by Stage 2 waveform verification.
        val candidates = searchTopLagCandidates(
            maxLag = maxLag,
            frameMs = frameMs,
            maxOffsetMs = maxOffsetMs,
            maxCandidates = MAX_COARSE_CANDIDATES,
            scoreAtLag = { lag ->
                val mainStart = max(0, -lag)
                val instStart = max(0, lag)
                val overlap = minOf(mainFullE.size - mainStart, instFullE.size - instStart)
                if (overlap < minOverlap) return@searchTopLagCandidates -2f
                var score = 0f
                if (wLowOnset > 0f) {
                    score += wLowOnset * pearsonCorrelation(mainLowO, mainStart, instLowO, instStart, overlap)
                }
                if (wFullOnset > 0f) {
                    score += wFullOnset * pearsonCorrelation(mainFullO, mainStart, instFullO, instStart, overlap)
                }
                if (wLowEnergy > 0f) {
                    score += wLowEnergy * pearsonCorrelation(mainLowE, mainStart, instLowE, instStart, overlap)
                }
                if (wFullEnergy > 0f) {
                    score += wFullEnergy * pearsonCorrelation(mainFullE, mainStart, instFullE, instStart, overlap)
                }
                if (wHighOnset > 0f) {
                    score += wHighOnset * pearsonCorrelation(mainHighO, mainStart, instHighO, instStart, overlap)
                }
                applyOverlapWeight(score * invWeightSum, overlap, minLen)
            },
        )
        if (candidates.isEmpty()) return null

        val bestCoarse = candidates.first()
        val sr = main.waveformSampleRateHz
        val hasWaveform = sr > 0 &&
            sr == inst.waveformSampleRateHz &&
            main.pcm4k.size >= sr * 2 &&
            inst.pcm4k.size >= sr * 2

        val mainFineOnsetBins = if (hasWaveform) {
            buildFineOnsetEnvelope(main.pcm4k, sr, FINE_FALLBACK_BIN_MS)
        } else {
            FloatArray(0)
        }
        val instFineOnsetBins = if (hasWaveform) {
            buildFineOnsetEnvelope(inst.pcm4k, sr, FINE_FALLBACK_BIN_MS)
        } else {
            FloatArray(0)
        }

        // Only run Stage 2 on plausible coarse candidates (saves CPU on noisy/unrelated lags).
        val scoreFloor = (bestCoarse.score * 0.45f).coerceAtLeast(0.08f)
        var bestEval: CandidateEvaluation? = null
        var runnerUpRank = -1f

        for ((idx, candidate) in candidates.withIndex()) {
            if (idx > 0 && candidate.score < scoreFloor) continue

            val eval = evaluateCandidate(
                candidate = candidate,
                main = main,
                inst = inst,
                frameMs = frameMs,
                hasWaveform = hasWaveform,
                sampleRateHz = sr,
                mainFineOnsetBins = mainFineOnsetBins,
                instFineOnsetBins = instFineOnsetBins,
            )

            val prevBest = bestEval
            if (prevBest == null || eval.rankScore > prevBest.rankScore) {
                if (prevBest != null) {
                    runnerUpRank = max(runnerUpRank, prevBest.rankScore)
                }
                bestEval = eval
            } else {
                runnerUpRank = max(runnerUpRank, eval.rankScore)
            }
        }

        val winner = bestEval ?: return null
        var finalConfidence = winner.confidence
        if (winner.usedWaveform && winner.twoWindowAgreed) {
            finalConfidence = maxOf(
                finalConfidence,
                (0.55f * winner.waveCorr + 0.30f * winner.sidelobeSharpness + 0.15f).coerceIn(0f, 1f),
            )
        } else if (!winner.usedWaveform && candidates.size > 1) {
            val coarseMargin = if (runnerUpRank > -0.5f) {
                (winner.rankScore - runnerUpRank).coerceAtLeast(0f)
            } else {
                bestCoarse.margin
            }
            val rawConf = 0.65f * winner.coarseScore.coerceIn(0f, 1f) + 0.35f * (coarseMargin * 3f).coerceIn(0f, 1f)
            finalConfidence = maxOf(finalConfidence, rawConf.coerceIn(0f, 1f))
        }

        // Stage 3: Compensate for encoder priming delay trimmed by ExoPlayer during playback.
        val compensatedMs = winner.refinedOffsetMs + main.encoderDelayMs - inst.encoderDelayMs
        val clampedOffsetMs = InstrumentalSyncMath.clampOffsetMs(compensatedMs.roundToLong())

        return AutoAlignResult(
            offsetMs = clampedOffsetMs,
            correlation = winner.correlation.coerceIn(-1f, 1f),
            confidence = finalConfidence.coerceIn(0f, 1f),
            usedFrames = minLen,
            refinedWithWaveform = winner.usedWaveform,
            alignChannel = winner.channel,
        )
    }

    private data class CoarseCandidate(
        val offsetMs: Long,
        val score: Float,
        val margin: Float,
        val confidence: Float,
    )

    private data class CandidateEvaluation(
        val refinedOffsetMs: Double,
        val correlation: Float,
        val confidence: Float,
        val usedWaveform: Boolean,
        val twoWindowAgreed: Boolean,
        val waveCorr: Float,
        val sidelobeSharpness: Float,
        val coarseScore: Float,
        val rankScore: Float,
        val channel: String = "mid",
    )

    private data class WaveMatch(
        val refinedShift: Double,
        val absCorr: Float,
        val polarity: Int,
        val sidelobeMargin: Float,
        val sharpness: Float,
    )

    private fun evaluateCandidate(
        candidate: CoarseCandidate,
        main: MultiBandTrackSignature,
        inst: MultiBandTrackSignature,
        frameMs: Int,
        hasWaveform: Boolean,
        sampleRateHz: Int,
        mainFineOnsetBins: FloatArray,
        instFineOnsetBins: FloatArray,
    ): CandidateEvaluation {
        var refinedOffsetMs = candidate.offsetMs.toDouble()
        var finalCorrelation = candidate.score
        var finalConfidence = candidate.confidence
        var usedWaveform = false
        var twoWindowAgreed = false
        var waveCorr = 0f
        var sidelobeSharpness = 0f
        var fineOnsetCorr = 0f

        var alignChannel = "mid"
        if (hasWaveform) {
            val fineOnset = refineWithFineOnsetBins(
                mainBins = mainFineOnsetBins,
                instBins = instFineOnsetBins,
                coarseOffsetMs = candidate.offsetMs,
                binMs = FINE_FALLBACK_BIN_MS,
                searchRadiusMs = FINE_FALLBACK_RADIUS_MS,
            )
            if (fineOnset != null) {
                fineOnsetCorr = fineOnset.second.coerceAtLeast(0f)
            }

            val waveEval = verifyWaveformForCandidate(
                main = main,
                inst = inst,
                frameMs = frameMs,
                sampleRateHz = sampleRateHz,
                coarseOffsetMs = candidate.offsetMs,
                fineOnsetOffsetMs = fineOnset?.first,
            )

            if (waveEval != null) {
                refinedOffsetMs = waveEval.offsetMs
                waveCorr = waveEval.absCorr
                sidelobeSharpness = waveEval.sharpness
                twoWindowAgreed = waveEval.twoWindowAgreed
                alignChannel = waveEval.channel
                usedWaveform = true
                finalCorrelation = maxOf(finalCorrelation, waveEval.absCorr)
                finalConfidence = maxOf(
                    finalConfidence,
                    (0.55f * waveEval.absCorr + 0.45f * waveEval.sharpness).coerceIn(0f, 1f),
                )
            } else if (fineOnset != null) {
                refinedOffsetMs = fineOnset.first
                finalCorrelation = maxOf(finalCorrelation, fineOnset.second)
            }
        }

        val coarsePart = candidate.score.coerceIn(0f, 1f)
        val fineBonus = when {
            usedWaveform && twoWindowAgreed -> 0.35f * waveCorr + 0.15f * sidelobeSharpness
            usedWaveform -> 0.22f * waveCorr + 0.10f * sidelobeSharpness
            else -> 0.12f * fineOnsetCorr
        }

        return CandidateEvaluation(
            refinedOffsetMs = refinedOffsetMs,
            correlation = finalCorrelation,
            confidence = finalConfidence,
            usedWaveform = usedWaveform,
            twoWindowAgreed = twoWindowAgreed,
            waveCorr = waveCorr,
            sidelobeSharpness = sidelobeSharpness,
            coarseScore = candidate.score,
            rankScore = coarsePart + fineBonus,
            channel = alignChannel,
        )
    }

    private data class VerifiedWaveformResult(
        val offsetMs: Double,
        val absCorr: Float,
        val sharpness: Float,
        val twoWindowAgreed: Boolean,
        val channel: String = "mid",
    )

    private fun verifyWaveformForCandidate(
        main: MultiBandTrackSignature,
        inst: MultiBandTrackSignature,
        frameMs: Int,
        sampleRateHz: Int,
        coarseOffsetMs: Long,
        fineOnsetOffsetMs: Double?,
    ): VerifiedWaveformResult? {
        val midEval = verifyWaveformOnChannel(
            mainPcm = main.pcm4k,
            instPcm = inst.pcm4k,
            mainLowRms = main.lowRms,
            instLowRms = inst.lowRms,
            frameMs = frameMs,
            sampleRateHz = sampleRateHz,
            coarseOffsetMs = coarseOffsetMs,
            fineOnsetOffsetMs = fineOnsetOffsetMs,
            lowCutHz = BANDPASS_LOW_CUT_HZ,
            highCutHz = BANDPASS_HIGH_CUT_HZ,
            channel = "mid",
        )
        val hasSide = main.sidePcm4k.size >= sampleRateHz * 2 && inst.sidePcm4k.size >= sampleRateHz * 2
        val sideEval = if (hasSide) {
            verifyWaveformOnChannel(
                mainPcm = main.sidePcm4k,
                instPcm = inst.sidePcm4k,
                mainLowRms = main.fullRms,
                instLowRms = inst.fullRms,
                frameMs = frameMs,
                sampleRateHz = sampleRateHz,
                coarseOffsetMs = coarseOffsetMs,
                fineOnsetOffsetMs = null,
                lowCutHz = SIDE_BANDPASS_LOW_CUT_HZ,
                highCutHz = SIDE_BANDPASS_HIGH_CUT_HZ,
                channel = "side",
            )
        } else {
            null
        }
        return when {
            midEval == null -> sideEval
            sideEval == null -> midEval
            abs(midEval.offsetMs - sideEval.offsetMs) <= 3.0 -> {
                val wMid = midEval.absCorr.toDouble().coerceAtLeast(0.1)
                val wSide = sideEval.absCorr.toDouble().coerceAtLeast(0.1) * 1.2
                VerifiedWaveformResult(
                    offsetMs = (midEval.offsetMs * wMid + sideEval.offsetMs * wSide) / (wMid + wSide),
                    absCorr = maxOf(midEval.absCorr, sideEval.absCorr),
                    sharpness = maxOf(midEval.sharpness, sideEval.sharpness),
                    twoWindowAgreed = true,
                    channel = "mid+side",
                )
            }
            sideEval.twoWindowAgreed && !midEval.twoWindowAgreed -> sideEval
            sideEval.absCorr > midEval.absCorr + 0.08f -> sideEval
            else -> midEval
        }
    }

    private fun verifyWaveformOnChannel(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        mainLowRms: FloatArray,
        instLowRms: FloatArray,
        frameMs: Int,
        sampleRateHz: Int,
        coarseOffsetMs: Long,
        fineOnsetOffsetMs: Double?,
        lowCutHz: Double,
        highCutHz: Double,
        channel: String,
    ): VerifiedWaveformResult? {
        val radiusSamples = ((FINE_SEARCH_RADIUS_MS * sampleRateHz) / 1000L).toInt()
        val coarseLagSamples = ((coarseOffsetMs.toDouble() * sampleRateHz) / 1000.0).roundToLong().toInt()
        val overlapSamples = minOf(
            mainPcm.size - max(0, -coarseLagSamples),
            instPcm.size - max(0, coarseLagSamples),
        )
        val windowSamples = minOf(
            FINE_WINDOW_SECONDS * sampleRateHz,
            overlapSamples - 2 * radiusSamples,
        )
        if (windowSamples < sampleRateHz * 2) return null

        val activeWindows = findTopActiveWindows(
            mainLowRms = mainLowRms,
            instLowRms = instLowRms,
            frameMs = frameMs,
            coarseOffsetMs = coarseOffsetMs,
            windowMs = (windowSamples * 1000L) / sampleRateHz,
            mainTotalSamples = mainPcm.size,
            instTotalSamples = instPcm.size,
            sampleRateHz = sampleRateHz,
            windowSamples = windowSamples,
        )
        if (activeWindows.isEmpty()) return null

        val primaryMatch = matchWaveformWindow(
            mainPcm = mainPcm,
            instPcm = instPcm,
            mainStart = activeWindows[0].first,
            instBaseStart = activeWindows[0].second,
            windowSamples = windowSamples,
            radiusSamples = radiusSamples,
            coarseLagSamples = coarseLagSamples,
            sampleRateHz = sampleRateHz,
            lowCutHz = lowCutHz,
            highCutHz = highCutHz,
        ) ?: return null

        if (primaryMatch.match.absCorr < MIN_WAVEFORM_CORR_FOR_LOCK) return null

        var agreed = false
        var bestMatch = primaryMatch
        if (activeWindows.size >= 2) {
            val secondaryMatch = matchWaveformWindow(
                mainPcm = mainPcm,
                instPcm = instPcm,
                mainStart = activeWindows[1].first,
                instBaseStart = activeWindows[1].second,
                windowSamples = windowSamples,
                radiusSamples = radiusSamples,
                coarseLagSamples = coarseLagSamples,
                sampleRateHz = sampleRateHz,
                lowCutHz = lowCutHz,
                highCutHz = highCutHz,
            )
            if (secondaryMatch != null) {
                val deltaMs = abs(secondaryMatch.offsetMs - primaryMatch.offsetMs)
                val samePolarity = secondaryMatch.match.polarity == primaryMatch.match.polarity
                if (samePolarity && deltaMs <= TWO_WINDOW_AGREE_MS && secondaryMatch.match.absCorr >= MIN_WAVEFORM_CORR_FOR_LOCK * 0.85f) {
                    agreed = true
                    val blendedOffset = (primaryMatch.offsetMs + secondaryMatch.offsetMs) * 0.5
                    val blendedCorr = maxOf(primaryMatch.match.absCorr, secondaryMatch.match.absCorr)
                    val blendedSharp = maxOf(primaryMatch.match.sharpness, secondaryMatch.match.sharpness)
                    bestMatch = WindowWaveResult(
                        offsetMs = blendedOffset,
                        match = primaryMatch.match.copy(absCorr = blendedCorr, sharpness = blendedSharp),
                    )
                } else if (!samePolarity || deltaMs > 6.0) {
                    val primaryStrong = primaryMatch.match.absCorr >= 0.52f && primaryMatch.match.sidelobeMargin >= 0.09f
                    val secondaryStrong = secondaryMatch.match.absCorr >= 0.45f && secondaryMatch.match.sidelobeMargin >= 0.06f
                    val primaryDominates = primaryMatch.match.absCorr >= 0.78f && primaryMatch.match.sidelobeMargin >= 0.16f
                    val secondaryDominates = secondaryMatch.match.absCorr >= 0.78f && secondaryMatch.match.sidelobeMargin >= 0.16f
                    bestMatch = when {
                        primaryDominates && !secondaryDominates -> primaryMatch
                        secondaryDominates && !primaryDominates -> secondaryMatch
                        primaryStrong && !secondaryStrong -> primaryMatch
                        else -> return null
                    }
                }
            }
        }

        val passesSidelobe = bestMatch.match.sidelobeMargin >= MIN_SIDELOBE_MARGIN ||
            (agreed && bestMatch.match.absCorr >= 0.50f)
        if (!passesSidelobe) return null

        if (fineOnsetOffsetMs != null) {
            val onsetDeltaMs = abs(bestMatch.offsetMs - fineOnsetOffsetMs)
            if (onsetDeltaMs > WAVEFORM_ONSET_AGREE_MS) {
                val strongWaveform = (bestMatch.match.absCorr >= 0.70f && bestMatch.match.sidelobeMargin >= 0.12f) ||
                    (agreed && bestMatch.match.absCorr >= 0.52f)
                if (!strongWaveform) return null
            }
        }

        return VerifiedWaveformResult(
            offsetMs = bestMatch.offsetMs,
            absCorr = bestMatch.match.absCorr,
            sharpness = bestMatch.match.sharpness,
            twoWindowAgreed = agreed,
            channel = channel,
        )
    }

    private data class WindowWaveResult(
        val offsetMs: Double,
        val match: WaveMatch,
    )

    private fun matchWaveformWindow(
        mainPcm: FloatArray,
        instPcm: FloatArray,
        mainStart: Int,
        instBaseStart: Int,
        windowSamples: Int,
        radiusSamples: Int,
        coarseLagSamples: Int,
        sampleRateHz: Int,
        lowCutHz: Double,
        highCutHz: Double,
    ): WindowWaveResult? {
        val safeMainStart = mainStart.coerceIn(0, mainPcm.size - windowSamples)
        val safeInstStart = (instBaseStart - radiusSamples).coerceAtLeast(0)
        val safeInstEnd = (instBaseStart + windowSamples + radiusSamples).coerceAtMost(instPcm.size)
        val instSliceLen = safeInstEnd - safeInstStart
        if (instSliceLen < windowSamples + 32) return null

        val mainBand = zeroPhaseBandPass(
            mainPcm.copyOfRange(safeMainStart, safeMainStart + windowSamples),
            sampleRateHz = sampleRateHz,
            lowCutHz = lowCutHz,
            highCutHz = highCutHz,
        )
        val instBand = zeroPhaseBandPass(
            instPcm.copyOfRange(safeInstStart, safeInstEnd),
            sampleRateHz = sampleRateHz,
            lowCutHz = lowCutHz,
            highCutHz = highCutHz,
        )

        val centerShift = coarseLagSamples - (safeInstStart - safeMainStart)
        val minShift = max(0, centerShift - radiusSamples)
        val maxShift = minOf(instBand.size - windowSamples, centerShift + radiusSamples)
        if (maxShift <= minShift) return null

        val match = fineWaveformSearch(
            mainBand = mainBand,
            instBand = instBand,
            minShift = minShift,
            maxShift = maxShift,
            sampleRateHz = sampleRateHz,
        ) ?: return null

        val exactLagSamples = (safeInstStart - safeMainStart) + match.refinedShift
        return WindowWaveResult(
            offsetMs = (exactLagSamples * 1000.0) / sampleRateHz,
            match = match,
        )
    }

    private fun fineWaveformSearch(
        mainBand: FloatArray,
        instBand: FloatArray,
        minShift: Int,
        maxShift: Int,
        sampleRateHz: Int,
    ): WaveMatch? {
        val len = mainBand.size
        val scanCount = ((maxShift - minShift) / 2) + 1
        if (scanCount <= 0) return null

        val scanShifts = IntArray(scanCount)
        val scanCorrs = FloatArray(scanCount)
        var bestPosShift = minShift
        var bestPosCorr = -1f
        var bestNegShift = minShift
        var bestNegCorr = -1f
        var idxCount = 0

        // First pass: stride-2 lag scan keeping signed polarity separated
        var shift = minShift
        while (shift <= maxShift && idxCount < scanCount) {
            val c = pearsonCorrelationStrided(mainBand, 0, instBand, shift, len, stride = 2)
            scanShifts[idxCount] = shift
            scanCorrs[idxCount] = c
            idxCount++
            if (c > bestPosCorr) {
                bestPosCorr = c
                bestPosShift = shift
            }
            if (-c > bestNegCorr) {
                bestNegCorr = -c
                bestNegShift = shift
            }
            shift += 2
        }
        if (idxCount == 0) return null

        val posCandidate = refineSignedPeak(mainBand, instBand, minShift, maxShift, bestPosShift, polarity = 1)
        val negCandidate = if (bestNegCorr >= bestPosCorr - 0.12f) {
            refineSignedPeak(mainBand, instBand, minShift, maxShift, bestNegShift, polarity = -1)
        } else {
            null
        }

        val winner = when {
            negCandidate == null -> posCandidate
            negCandidate.first > posCandidate.first -> negCandidate
            else -> posCandidate
        }
        val (exactBestAbs, refinedShift, polarity) = winner

        // True sidelobe check: runner-up |corr| outside the main lobe (±4 ms)
        val exclusionSamples = max(12, ((MAIN_LOBE_EXCLUSION_MS * sampleRateHz) / 1000L).toInt())
        var secondBestAbs = 0f
        for (i in 0 until idxCount) {
            if (abs(scanShifts[i] - refinedShift) <= exclusionSamples) continue
            val ac = abs(scanCorrs[i])
            if (ac > secondBestAbs) secondBestAbs = ac
        }

        val sidelobeMargin = (exactBestAbs - secondBestAbs).coerceAtLeast(0f)
        val sharpness = (sidelobeMargin / 0.35f).coerceIn(0f, 1f)
        return WaveMatch(
            refinedShift = refinedShift,
            absCorr = exactBestAbs,
            polarity = polarity,
            sidelobeMargin = sidelobeMargin,
            sharpness = sharpness,
        )
    }

    private fun refineSignedPeak(
        mainBand: FloatArray,
        instBand: FloatArray,
        minShift: Int,
        maxShift: Int,
        centerShift: Int,
        polarity: Int,
    ): Triple<Float, Double, Int> {
        val len = mainBand.size
        val fineMin = max(minShift, centerShift - 6)
        val fineMax = minOf(maxShift, centerShift + 6)
        val fineScores = FloatArray(fineMax - fineMin + 1)
        val sign = polarity.toFloat()
        var exactIdx = 0
        var exactBest = -1f
        for (s in fineMin..fineMax) {
            val c = sign * pearsonCorrelation(mainBand, 0, instBand, s, len)
            val idx = s - fineMin
            fineScores[idx] = c
            if (c > exactBest) {
                exactBest = c
                exactIdx = idx
            }
        }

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
        return Triple(exactBest.coerceAtLeast(0f), refinedShift, polarity)
    }

    private fun buildFineOnsetEnvelope(pcm: FloatArray, sampleRateHz: Int, binMs: Int): FloatArray {
        val samplesPerBin = (sampleRateHz * binMs / 1000).coerceAtLeast(1)
        return toOnsetEnvelope(toLogEnergyEnvelope(computeRmsBins(pcm, samplesPerBin)))
    }

    private fun refineWithFineOnsetBins(
        mainBins: FloatArray,
        instBins: FloatArray,
        coarseOffsetMs: Long,
        binMs: Int,
        searchRadiusMs: Long,
    ): Pair<Double, Float>? {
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

    private fun findTopActiveWindows(
        mainLowRms: FloatArray,
        instLowRms: FloatArray,
        frameMs: Int,
        coarseOffsetMs: Long,
        windowMs: Long,
        mainTotalSamples: Int,
        instTotalSamples: Int,
        sampleRateHz: Int,
        windowSamples: Int,
    ): List<Pair<Int, Int>> {
        val coarseLagFrames = (coarseOffsetMs / frameMs).toInt()
        val windowFrames = (windowMs / frameMs).toInt().coerceAtLeast(1)
        val minStart = max(0, -coarseLagFrames)
        val maxEndMain = minOf(mainLowRms.size, instLowRms.size - coarseLagFrames)
        val maxStart = maxEndMain - windowFrames
        if (maxStart < minStart) {
            val m0 = max(0, ((-(coarseOffsetMs * sampleRateHz) / 1000L)).toInt())
            val i0 = max(0, ((coarseOffsetMs * sampleRateHz) / 1000L).toInt())
            return if (m0 + windowSamples <= mainTotalSamples && i0 + windowSamples <= instTotalSamples) {
                listOf(m0 to i0)
            } else {
                emptyList()
            }
        }

        val count = maxStart - minStart + 1
        val energies = DoubleArray(count)
        var sum = 0.0
        for (i in minStart until minStart + windowFrames) {
            sum += instLowRms[i + coarseLagFrames].toDouble() * mainLowRms[i].toDouble()
        }
        energies[0] = sum
        var bestIdx = 0
        for (start in (minStart + 1)..maxStart) {
            val outIdx = start - 1
            val inIdx = start + windowFrames - 1
            sum -= instLowRms[outIdx + coarseLagFrames].toDouble() * mainLowRms[outIdx].toDouble()
            sum += instLowRms[inIdx + coarseLagFrames].toDouble() * mainLowRms[inIdx].toDouble()
            val idx = start - minStart
            energies[idx] = sum
            if (sum > energies[bestIdx]) {
                bestIdx = idx
            }
        }

        val results = ArrayList<Pair<Int, Int>>(2)
        val firstFrame = minStart + bestIdx
        frameToSamplePair(firstFrame, frameMs, coarseOffsetMs, sampleRateHz, windowSamples, mainTotalSamples, instTotalSamples)
            ?.let { results.add(it) }

        // Second well-separated active window to confirm waveform consistency across song sections
        val minSeparationFrames = max(400 / frameMs, (windowFrames * 3) / 4)
        var secondIdx = -1
        var secondEnergy = -1.0
        for (i in energies.indices) {
            if (abs(i - bestIdx) < minSeparationFrames) continue
            if (energies[i] > secondEnergy) {
                secondEnergy = energies[i]
                secondIdx = i
            }
        }
        if (secondIdx >= 0 && secondEnergy > energies[bestIdx] * 0.25) {
            val secondFrame = minStart + secondIdx
            frameToSamplePair(secondFrame, frameMs, coarseOffsetMs, sampleRateHz, windowSamples, mainTotalSamples, instTotalSamples)
                ?.let { results.add(it) }
        }

        return results
    }

    private fun frameToSamplePair(
        frameIndex: Int,
        frameMs: Int,
        coarseOffsetMs: Long,
        sampleRateHz: Int,
        windowSamples: Int,
        mainTotalSamples: Int,
        instTotalSamples: Int,
    ): Pair<Int, Int>? {
        val mainStart = ((frameIndex.toLong() * frameMs) * sampleRateHz / 1000L).toInt()
        val instStart = (((frameIndex.toLong() * frameMs) + coarseOffsetMs) * sampleRateHz / 1000L).toInt()
        if (mainStart < 0 || instStart < 0) return null
        if (mainStart + windowSamples > mainTotalSamples || instStart + windowSamples > instTotalSamples) return null
        return mainStart to instStart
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

    /**
     * Zero-phase band-pass filter (`lowCutHz..highCutHz`) constructed as the difference of two
     * exact zero-phase low-pass filters. Retains kick/bass/snare body transients while attenuating
     * sub-bass rumble and sustained vocal formants with **0.000 ms group delay**.
     */
    internal fun zeroPhaseBandPass(
        input: FloatArray,
        sampleRateHz: Int,
        lowCutHz: Double,
        highCutHz: Double,
    ): FloatArray {
        if (input.size < 4) return input.copyOf()
        val highLp = zeroPhaseLowPass(input, sampleRateHz, highCutHz)
        val lowLp = zeroPhaseLowPass(input, sampleRateHz, lowCutHz)
        val out = FloatArray(input.size)
        var mean = 0.0
        for (i in out.indices) {
            val v = highLp[i] - lowLp[i]
            out[i] = v
            mean += v
        }
        val meanF = (mean / out.size).toFloat()
        for (i in out.indices) out[i] -= meanF
        return out
    }

    private fun computeActiveP90(rms: FloatArray): Float {
        if (rms.isEmpty()) return 0f
        var maxVal = 0f
        for (v in rms) {
            if (v > maxVal) maxVal = v
        }
        if (maxVal <= 1e-6f) return 0f
        val threshold = maxVal * 0.02f
        val active = FloatArray(rms.size)
        var count = 0
        for (v in rms) {
            if (v > threshold) {
                active[count++] = v
            }
        }
        if (count == 0) return maxVal
        val slice = active.copyOf(count)
        slice.sort()
        val idx = ((count - 1) * 9) / 10
        return slice[idx]
    }

    private fun hasSignalVariance(env: FloatArray): Boolean {
        if (env.size < 8) return false
        var minV = env[0]
        var maxV = env[0]
        for (v in env) {
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        return (maxV - minV) > 1e-3f
    }

    private fun applyOverlapWeight(rawScore: Float, overlap: Int, minLen: Int): Float {
        if (rawScore <= 0f) return rawScore
        val ref = minOf(minLen.toFloat(), OVERLAP_REF_FRAMES)
        if (ref <= 0f) return rawScore
        val ratio = (overlap.toFloat() / ref).coerceIn(0.25f, 1f)
        return rawScore * sqrt(ratio)
    }

    private inline fun searchLagScores(
        maxLag: Int,
        frameMs: Int,
        minLen: Int,
        maxOffsetMs: Long,
        scoreAtLag: (lag: Int) -> Float,
    ): AutoAlignResult? {
        val top = searchTopLagCandidates(
            maxLag = maxLag,
            frameMs = frameMs,
            maxOffsetMs = maxOffsetMs,
            maxCandidates = 1,
            scoreAtLag = scoreAtLag,
        )
        val best = top.firstOrNull() ?: return null
        return AutoAlignResult(
            offsetMs = best.offsetMs,
            correlation = best.score.coerceIn(-1f, 1f),
            confidence = best.confidence.coerceIn(0f, 1f),
            usedFrames = minLen,
        )
    }

    private inline fun searchTopLagCandidates(
        maxLag: Int,
        frameMs: Int,
        maxOffsetMs: Long,
        maxCandidates: Int,
        scoreAtLag: (lag: Int) -> Float,
    ): List<CoarseCandidate> {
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
        if (bestIdx < 0 || bestScore <= -1.5f) return emptyList()

        val exclusionRadius = max(10, PEAK_SEPARATION_MS / frameMs)
        val selectedIndices = ArrayList<Int>(maxCandidates)
        val suppressed = BooleanArray(scores.size)

        for (pick in 0 until maxCandidates) {
            var peakIdx = -1
            var peakScore = -1.5f
            for (i in scores.indices) {
                if (suppressed[i]) continue
                val s = scores[i]
                if (s > peakScore) {
                    peakScore = s
                    peakIdx = i
                }
            }
            if (peakIdx < 0 || peakScore <= -1.5f) break
            selectedIndices.add(peakIdx)
            val lo = (peakIdx - exclusionRadius).coerceAtLeast(0)
            val hi = (peakIdx + exclusionRadius).coerceAtMost(suppressed.lastIndex)
            for (j in lo..hi) suppressed[j] = true
        }

        val runnerUpScore = if (selectedIndices.size >= 2) {
            scores[selectedIndices[1]]
        } else {
            var secondBest = -1f
            for (i in scores.indices) {
                if (abs(i - bestIdx) <= exclusionRadius) continue
                val s = scores[i]
                if (s > secondBest) secondBest = s
            }
            secondBest
        }

        return selectedIndices.mapIndexed { rank, idx ->
            val score = scores[idx]
            var refinedLag = (idx - maxLag).toFloat()
            if (idx > 0 && idx < scores.lastIndex) {
                val y0 = scores[idx - 1]
                val y1 = scores[idx]
                val y2 = scores[idx + 1]
                if (y0 > -1.5f && y2 > -1.5f) {
                    val denom = y0 - 2f * y1 + y2
                    if (abs(denom) > 1e-6f) {
                        val delta = (0.5f * (y0 - y2) / denom).coerceIn(-0.5f, 0.5f)
                        refinedLag += delta
                    }
                }
            }
            val margin = if (rank == 0 && runnerUpScore > -1f) {
                (score - runnerUpScore).coerceAtLeast(0f)
            } else {
                0f
            }
            val rawConfidence = 0.65f * score.coerceIn(0f, 1f) + 0.35f * (margin * 3f).coerceIn(0f, 1f)
            val clampedMs = (refinedLag * frameMs).roundToLong()
                .coerceIn(-abs(maxOffsetMs), abs(maxOffsetMs))
                .let { InstrumentalSyncMath.clampOffsetMs(it) }

            CoarseCandidate(
                offsetMs = clampedMs,
                score = score,
                margin = margin,
                confidence = rawConfidence.coerceIn(0f, 1f),
            )
        }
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
