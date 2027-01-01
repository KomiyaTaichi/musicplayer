package com.example

import com.example.model.TrackItem
import com.example.playback.AudioAutoAligner
import com.example.playback.FormatMismatchKind
import com.example.playback.InstrumentalAuditionMode
import com.example.playback.InstrumentalSyncMath
import com.example.playback.StreamAudioFormat
import com.example.util.InstrumentalCandidateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class InstrumentalFeatureTest {

    @Test
    fun clampOffsetRespectsWideFifteenSecondBounds() {
        assertEquals(-15_000L, InstrumentalSyncMath.clampOffsetMs(-40_000L))
        assertEquals(15_000L, InstrumentalSyncMath.clampOffsetMs(25_500L))
        assertEquals(1_250L, InstrumentalSyncMath.clampOffsetMs(1_250L))
        assertEquals(-3_400L, InstrumentalSyncMath.clampOffsetMs(-3_400L))
    }

    @Test
    fun waitForStartHandlesNegativeOffsetUntilMainReachesThreshold() {
        assertTrue(InstrumentalSyncMath.shouldWaitForStart(mainPosMs = 0L, offsetMs = -2_000L))
        assertTrue(InstrumentalSyncMath.shouldWaitForStart(mainPosMs = 1_999L, offsetMs = -2_000L))
        assertFalse(InstrumentalSyncMath.shouldWaitForStart(mainPosMs = 2_000L, offsetMs = -2_000L))
        assertEquals(0L, InstrumentalSyncMath.computeTargetInstrumentalPositionMs(1_500L, -2_000L))
        assertEquals(500L, InstrumentalSyncMath.computeTargetInstrumentalPositionMs(2_500L, -2_000L))
    }

    @Test
    fun positiveOffsetJumpsAheadAndClampsToInstrumentalDuration() {
        assertEquals(5_000L, InstrumentalSyncMath.computeTargetInstrumentalPositionMs(2_000L, 3_000L, 180_000L))
        assertEquals(180_000L, InstrumentalSyncMath.computeTargetInstrumentalPositionMs(178_000L, 5_000L, 180_000L))
    }

    @Test
    fun equalPowerCrossfadeConservesEnergyAcrossSweep() {
        val (m0, i0) = InstrumentalSyncMath.computeCrossfadeVolumes(0f)
        assertEquals(1f, m0, 0.0001f)
        assertEquals(0f, i0, 0.0001f)

        val (m1, i1) = InstrumentalSyncMath.computeCrossfadeVolumes(1f)
        assertEquals(0f, m1, 0.0001f)
        assertEquals(1f, i1, 0.0001f)

        val (mMid, iMid) = InstrumentalSyncMath.computeCrossfadeVolumes(0.5f)
        assertTrue(abs((mMid * mMid + iMid * iMid) - 1f) < 0.001f)
    }

    @Test
    fun auditionModeTargetsAndWireDecodingWorkAsExpected() {
        assertEquals(0f, InstrumentalSyncMath.targetBlendFor(InstrumentalAuditionMode.ORIGINAL), 0.0001f)
        assertEquals(0.5f, InstrumentalSyncMath.targetBlendFor(InstrumentalAuditionMode.BOTH), 0.0001f)
        assertEquals(1f, InstrumentalSyncMath.targetBlendFor(InstrumentalAuditionMode.INSTRUMENTAL), 0.0001f)

        assertFalse(InstrumentalSyncMath.isInstrumentalAudible(InstrumentalAuditionMode.ORIGINAL))
        assertTrue(InstrumentalSyncMath.isInstrumentalAudible(InstrumentalAuditionMode.BOTH))
        assertTrue(InstrumentalSyncMath.isInstrumentalAudible(InstrumentalAuditionMode.INSTRUMENTAL))

        assertEquals(InstrumentalAuditionMode.BOTH, InstrumentalSyncMath.fromWireName("BOTH", fallbackEnabled = false))
        assertEquals(InstrumentalAuditionMode.ORIGINAL, InstrumentalSyncMath.fromWireName("ORIGINAL", fallbackEnabled = true))
        assertEquals(InstrumentalAuditionMode.INSTRUMENTAL, InstrumentalSyncMath.fromWireName(null, fallbackEnabled = true))
        assertEquals(InstrumentalAuditionMode.ORIGINAL, InstrumentalSyncMath.fromWireName("UNKNOWN", fallbackEnabled = false))

        val (mainVol, instVol) = InstrumentalSyncMath.computeCrossfadeVolumes(
            InstrumentalSyncMath.targetBlendFor(InstrumentalAuditionMode.BOTH),
        )
        assertEquals(mainVol, instVol, 0.0001f)
        assertTrue(mainVol > 0.7f && mainVol < 0.72f)
    }

    @Test
    fun detectFormatMismatchesFlagsSampleRateBitDepthAndChannels() {
        val main = StreamAudioFormat(sampleRateHz = 48_000, channelCount = 2, bitDepthOrEncoding = 24)
        val same = StreamAudioFormat(sampleRateHz = 48_000, channelCount = 2, bitDepthOrEncoding = 24)
        val differentAll = StreamAudioFormat(sampleRateHz = 44_100, channelCount = 1, bitDepthOrEncoding = 16)
        val unknown = StreamAudioFormat(sampleRateHz = 0, channelCount = 0, bitDepthOrEncoding = 0)

        assertTrue(InstrumentalSyncMath.detectFormatMismatches(main, same).isEmpty())
        assertTrue(InstrumentalSyncMath.detectFormatMismatches(main, unknown).isEmpty())
        assertEquals(
            setOf(
                FormatMismatchKind.SAMPLE_RATE,
                FormatMismatchKind.BIT_DEPTH,
                FormatMismatchKind.CHANNEL_COUNT,
            ),
            InstrumentalSyncMath.detectFormatMismatches(main, differentAll),
        )
        assertTrue(InstrumentalSyncMath.shouldBypassBitPerfectForDualStream(dualStreamActive = true))
        assertFalse(InstrumentalSyncMath.shouldBypassBitPerfectForDualStream(dualStreamActive = false))
    }

    @Test
    fun candidateMatcherFindsAndRanksInstrumentalsWithoutIncludingSelfOrUnrelated() {
        val vocal = TrackItem(
            id = "v1",
            title = "薔薇色の人生",
            artist = "Mai Kuraki",
            album = "Single",
            durationMs = 240_000L,
            accentHex = 0xFF000000,
            secondaryAccentHex = 0xFF000000,
            audioUri = "content://music/single/bara.flac",
            filePath = "/Music/Single/bara.flac",
        )
        val instSameFolder = TrackItem(
            id = "i1",
            title = "薔薇色の人生 (Off Vocal)",
            artist = "Mai Kuraki",
            album = "Single",
            durationMs = 240_500L,
            accentHex = 0xFF000000,
            secondaryAccentHex = 0xFF000000,
            audioUri = "content://music/single/bara_offvocal.flac",
            filePath = "/Music/Single/bara_offvocal.flac",
        )
        val instOtherFolder = TrackItem(
            id = "i2",
            title = "薔薇色の人生 - 伴奏",
            artist = "Mai Kuraki",
            album = "Other",
            durationMs = 241_000L,
            accentHex = 0xFF000000,
            secondaryAccentHex = 0xFF000000,
            audioUri = "content://music/other/bara_inst.mp3",
            filePath = "/Music/Other/bara_inst.mp3",
        )
        val unrelated = TrackItem(
            id = "u1",
            title = "Completely Different Song",
            artist = "Someone Else",
            album = "Other",
            durationMs = 190_000L,
            accentHex = 0xFF000000,
            secondaryAccentHex = 0xFF000000,
            audioUri = "content://music/other/diff.flac",
            filePath = "/Music/Other/diff.flac",
        )

        // Forward match: Original -> Instrumental
        val candidates = InstrumentalCandidateMatcher.findCandidates(
            currentTrack = vocal,
            libraryTracks = listOf(vocal, instOtherFolder, unrelated, instSameFolder),
        )
        assertEquals(2, candidates.size)
        assertEquals("i1", candidates[0].track.id)
        assertTrue(candidates[0].isCandidateInstrumental)
        assertEquals(InstrumentalCandidateMatcher.MatchReason.SAME_FOLDER_TAGGED, candidates[0].reason)
        assertEquals("i2", candidates[1].track.id)
        assertTrue(candidates[1].isCandidateInstrumental)
        assertTrue(candidates.none { it.track.id == "v1" || it.track.id == "u1" })

        // Reverse match: Instrumental -> Original
        val reverseCandidates = InstrumentalCandidateMatcher.findCandidates(
            currentTrack = instSameFolder,
            libraryTracks = listOf(vocal, instOtherFolder, unrelated, instSameFolder),
        )
        assertTrue(reverseCandidates.isNotEmpty())
        assertEquals("v1", reverseCandidates[0].track.id)
        assertFalse(reverseCandidates[0].isCandidateInstrumental)
    }

    @Test
    fun autoAlignerRecoversPositiveAndNegativeOffsetsWithHighConfidence() {
        val totalFrames = 3_000 // 30 seconds at 10 ms/frame
        val base = buildRhythmicPattern(totalFrames)

        // Instrumental has a +2,400 ms (240-frame) longer intro -> inst[t + 240] == main[t]
        val instDelayed = shiftPattern(base, introPadFrames = 240, totalFrames = totalFrames)
        val posResult = AudioAutoAligner.estimateOffset(
            mainRms = addVocalSustainedEnergy(base),
            instrumentalRms = instDelayed,
            frameMs = 10,
            maxOffsetMs = 15_000L,
        )
        assertNotNull(posResult)
        assertTrue("Expected ~+2400 ms, got ${posResult!!.offsetMs}", abs(posResult.offsetMs - 2_400L) <= 20L)
        assertTrue("Expected strong confidence, got ${posResult.confidence}", posResult.confidence >= 0.55f)

        // Original has a +1,800 ms (180-frame) longer intro -> expected offset ~ -1,800 ms
        val mainDelayed = shiftPattern(base, introPadFrames = 180, totalFrames = totalFrames)
        val negResult = AudioAutoAligner.estimateOffset(
            mainRms = addVocalSustainedEnergy(mainDelayed),
            instrumentalRms = base,
            frameMs = 10,
            maxOffsetMs = 15_000L,
        )
        assertNotNull(negResult)
        assertTrue("Expected ~-1800 ms, got ${negResult!!.offsetMs}", abs(negResult.offsetMs - (-1_800L)) <= 20L)
        assertTrue("Expected strong confidence, got ${negResult.confidence}", negResult.confidence >= 0.55f)
    }

    @Test
    fun periodicSeekSkipsWhileBufferingAndRespectsCooldown() {
        // Must NOT seek while buffering (prevents infinite seek/buffer silence loop)
        assertFalse(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = false,
                isReady = false,
                expectedPosMs = 5_000L,
                actualPosMs = 0L,
                elapsedSinceLastSeekMs = 5_000L,
                isAudible = true,
            )
        )
        // Must NOT seek again inside cooldown window
        assertFalse(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = false,
                isReady = true,
                expectedPosMs = 5_000L,
                actualPosMs = 4_000L,
                elapsedSinceLastSeekMs = 400L,
                isAudible = true,
            )
        )
        // While AUDIBLE, small/medium drift (< 450 ms) must NOT hard-seek
        assertFalse(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = false,
                isReady = true,
                expectedPosMs = 5_000L,
                actualPosMs = 4_600L,
                elapsedSinceLastSeekMs = 5_000L,
                isAudible = true,
            )
        )
        // While AUDIBLE, drift >= 450 ms past cooldown recovers via lead-and-gate seek
        assertEquals(450L, InstrumentalSyncMath.DRIFT_HARD_SEEK_MS)
        assertTrue(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = false,
                isReady = true,
                expectedPosMs = 5_000L,
                actualPosMs = 4_540L,
                elapsedSinceLastSeekMs = 5_500L,
                isAudible = true,
            )
        )
        // While MUTED, medium drift (>= 150 ms) CAN silently seek once past cooldown so switch starts locked
        assertTrue(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = false,
                isReady = true,
                expectedPosMs = 5_000L,
                actualPosMs = 4_600L,
                elapsedSinceLastSeekMs = 2_500L,
                isAudible = false,
            )
        )
        // Explicit user seek (forceSeek = true) always seeks immediately
        assertTrue(
            InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                forceSeek = true,
                isReady = false,
                expectedPosMs = 12_000L,
                actualPosMs = 12_000L,
                elapsedSinceLastSeekMs = 0L,
                isAudible = true,
            )
        )
    }

    @Test
    fun overshootSeekLeadMsScalesWithSpeedAndClampsSafely() {
        assertEquals(
            360L,
            InstrumentalSyncMath.computeOvershootSeekLeadMs(
                measuredSeekLatencyMs = 220L,
                baseSpeed = 1.0f,
                extraMarginMs = 140L,
            ),
        )
        // Scales proportionally with playback speed
        assertEquals(
            540L,
            InstrumentalSyncMath.computeOvershootSeekLeadMs(
                measuredSeekLatencyMs = 220L,
                baseSpeed = 1.5f,
                extraMarginMs = 140L,
            ),
        )
        // Clamps low and high extremes
        assertEquals(
            180L,
            InstrumentalSyncMath.computeOvershootSeekLeadMs(
                measuredSeekLatencyMs = 0L,
                baseSpeed = 0.5f,
                extraMarginMs = 0L,
            ),
        )
        assertEquals(
            750L,
            InstrumentalSyncMath.computeOvershootSeekLeadMs(
                measuredSeekLatencyMs = 900L,
                baseSpeed = 2.0f,
                extraMarginMs = 500L,
            ),
        )
        // Non-finite / zero speed falls back to 1.0f safely
        assertEquals(
            360L,
            InstrumentalSyncMath.computeOvershootSeekLeadMs(
                measuredSeekLatencyMs = 220L,
                baseSpeed = Float.NaN,
                extraMarginMs = 140L,
            ),
        )
    }

    @Test
    fun driftServoLocksSmoothlyWithoutSeeking() {
        // While AUDIBLE, instrumental MUST stay strictly at exact baseSpeed (Sonic completely bypassed — zero distortion/stutter)
        assertEquals(
            1f,
            InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 10_200L, 10_000L, isAudible = true, currentlyCorrecting = true),
            0.0001f,
        )
        assertEquals(
            1f,
            InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 9_800L, 10_000L, isAudible = true, currentlyCorrecting = false),
            0.0001f,
        )
        // While MUTED, inside ±25 ms deadband stays at exact base speed
        assertEquals(
            1f,
            InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 10_000L, 9_978L, isAudible = false, currentlyCorrecting = true),
            0.0001f,
        )
        // While MUTED, not yet correcting and drift < 35 ms stays locked at 1.0f
        assertEquals(
            1f,
            InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 10_030L, 10_000L, isAudible = false, currentlyCorrecting = false),
            0.0001f,
        )
        // While MUTED, sustained drift silently pulls instrumental into sync within ±6%
        val catchUpMuted = InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 10_200L, 10_000L, isAudible = false, currentlyCorrecting = false)
        assertTrue(catchUpMuted > 1.02f && catchUpMuted <= 1.0601f)
        val slowDownMuted = InstrumentalSyncMath.computeDriftCorrectionSpeed(1f, 9_800L, 10_000L, isAudible = false, currentlyCorrecting = false)
        assertTrue(slowDownMuted < 0.98f && slowDownMuted >= 0.9399f)
    }

    @Test
    fun multiBandWaveformAlignerAchievesSubMillisecondAccuracyAndHandlesInversionAndEncoderDelay() {
        val sr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ // 4,000 Hz (0.25 ms/sample)
        val durationSec = 24
        val totalSamples = durationSec * sr
        val basePcm = buildMusicalBassWaveform(totalSamples, sr)

        // Odd sub-frame offset: +2,437 ms (9,748 samples at 4 kHz)
        val instDelayMs = 2_437L
        val instDelaySamples = ((instDelayMs * sr) / 1_000L).toInt()
        val instPcm = FloatArray(totalSamples)
        for (i in 0 until (totalSamples - instDelaySamples)) {
            // Also phase-invert the instrumental stem (-1x) to verify polarity-agnostic locking!
            instPcm[i + instDelaySamples] = -basePcm[i]
        }

        // Add strong loud vocal-band interference (650 Hz sine burst) to the Original track
        val mainPcm = FloatArray(totalSamples)
        for (i in 0 until totalSamples) {
            val vocalTone = if (i in (sr * 3)..(sr * 18)) {
                (0.45 * kotlin.math.sin(2.0 * Math.PI * 650.0 * i / sr)).toFloat()
            } else {
                0f
            }
            mainPcm[i] = basePcm[i] + vocalTone
        }

        val frameMs = 10
        val mainFull = computeFrameRms(mainPcm, sr, frameMs)
        val mainLow = computeFrameRms(basePcm, sr, frameMs) // bass unaffected by 650 Hz vocal
        val instFull = computeFrameRms(instPcm, sr, frameMs)
        val instLow = computeFrameRms(instPcm, sr, frameMs)

        val result = AudioAutoAligner.estimateOffsetMultiBand(
            main = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = mainFull,
                lowRms = mainLow,
                highRms = mainLow,
                frameMs = frameMs,
                pcm4k = mainPcm,
                waveformSampleRateHz = sr,
                encoderDelayMs = 0.0,
            ),
            inst = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = instFull,
                lowRms = instLow,
                highRms = instLow,
                frameMs = frameMs,
                pcm4k = instPcm,
                waveformSampleRateHz = sr,
                encoderDelayMs = 25.0, // simulate MP3 priming silence trimmed by ExoPlayer
            ),
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertTrue("Expected Stage-2 waveform lock", result!!.refinedWithWaveform)
        val expectedCompensated = instDelayMs - 25L
        assertTrue(
            "Expected $expectedCompensated ms (±1 ms), got ${result.offsetMs} ms",
            abs(result.offsetMs - expectedCompensated) <= 1L,
        )
        assertTrue("Expected high confidence, got ${result.confidence}", result.confidence >= 0.7f)
    }

    @Test
    fun multiBandAlignerHandlesLoudnessMismatchAndLargeOffsetWindowClamping() {
        val sr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ
        val durationSec = 24
        val totalSamples = durationSec * sr
        val basePcm = buildMusicalBassWaveform(totalSamples, sr)

        // Large offset (+13,215 ms) leaves only ~10.8 s overlap (< 12 s default fine window)
        // AND main is 4x louder than the quieter instrumental stem.
        val instDelayMs = 13_215L
        val instDelaySamples = ((instDelayMs * sr) / 1_000L).toInt()
        val mainPcm = FloatArray(totalSamples) { i -> basePcm[i] * 1.2f }
        val instPcm = FloatArray(totalSamples)
        for (i in 0 until (totalSamples - instDelaySamples)) {
            instPcm[i + instDelaySamples] = basePcm[i] * 0.25f
        }

        val frameMs = 10
        val mainRms = computeFrameRms(mainPcm, sr, frameMs)
        val instRms = computeFrameRms(instPcm, sr, frameMs)

        val result = AudioAutoAligner.estimateOffsetMultiBand(
            main = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = mainRms,
                lowRms = mainRms,
                highRms = mainRms,
                frameMs = frameMs,
                pcm4k = mainPcm,
                waveformSampleRateHz = sr,
            ),
            inst = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = instRms,
                lowRms = instRms,
                highRms = instRms,
                frameMs = frameMs,
                pcm4k = instPcm,
                waveformSampleRateHz = sr,
            ),
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertTrue("Expected Stage-2 waveform lock on large offset overlap", result!!.refinedWithWaveform)
        assertTrue(
            "Expected ~$instDelayMs ms (±2 ms), got ${result.offsetMs} ms",
            abs(result.offsetMs - instDelayMs) <= 2L,
        )
    }

    @Test
    fun multiBandAlignerRejectsAmbiguousPurePeriodicSineWaveformLock() {
        val sr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ
        val durationSec = 20
        val totalSamples = durationSec * sr
        // Pure 80 Hz sine wave (12.5 ms period): every cycle inside ±40 ms looks identical.
        val basePcm = FloatArray(totalSamples) { i ->
            (0.5 * kotlin.math.sin(2.0 * Math.PI * 80.0 * i / sr)).toFloat()
        }
        val instDelayMs = 1_500L
        val instDelaySamples = ((instDelayMs * sr) / 1_000L).toInt()
        val instPcm = FloatArray(totalSamples)
        for (i in 0 until (totalSamples - instDelaySamples)) {
            instPcm[i + instDelaySamples] = basePcm[i]
        }

        val frameMs = 10
        val mainRms = computeFrameRms(basePcm, sr, frameMs)
        val instRms = computeFrameRms(instPcm, sr, frameMs)

        val result = AudioAutoAligner.estimateOffsetMultiBand(
            main = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = mainRms,
                lowRms = mainRms,
                highRms = FloatArray(mainRms.size), // simulate dead high band
                frameMs = frameMs,
                pcm4k = basePcm,
                waveformSampleRateHz = sr,
            ),
            inst = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = instRms,
                lowRms = instRms,
                highRms = FloatArray(instRms.size),
                frameMs = frameMs,
                pcm4k = instPcm,
                waveformSampleRateHz = sr,
            ),
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertFalse(
            "Pure periodic sine wave must NOT pass sidelobe check as a waveform lock",
            result!!.refinedWithWaveform,
        )
    }

    @Test
    fun multiBandAlignerDisambiguatesRepetitiveBeatGridViaMultiPeakWaveformCheck() {
        val sr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ
        val durationSec = 28
        val totalSamples = durationSec * sr
        val beatSamples = sr / 2 // 120 BPM (500 ms per beat)

        // Identical RMS kick envelope every 500 ms, but distinct pitch per bar position
        // so coarse envelopes peak strongly at every ±500 ms while waveform uniquely locks.
        val basePcm = FloatArray(totalSamples)
        var beatIdx = 0
        var start = sr // start at 1 s
        val bassFreqs = doubleArrayOf(62.0, 82.0, 98.0, 110.0, 73.4, 92.5, 123.5, 69.3)
        while (start + (0.28 * sr).toInt() < totalSamples - sr) {
            val freq = bassFreqs[beatIdx % bassFreqs.size]
            val len = (0.28 * sr).toInt()
            for (k in 0 until len) {
                val t = k.toDouble() / sr
                val env = kotlin.math.exp(-t * 11.0)
                val instFreq = freq + 95.0 * kotlin.math.exp(-t * 40.0)
                basePcm[start + k] += (0.65 * env * kotlin.math.sin(2.0 * Math.PI * instFreq * t)).toFloat()
            }
            start += beatSamples
            beatIdx++
        }

        val instDelayMs = 2_137L
        val instDelaySamples = ((instDelayMs * sr) / 1_000L).toInt()
        val instPcm = FloatArray(totalSamples)
        for (i in 0 until (totalSamples - instDelaySamples)) {
            instPcm[i + instDelaySamples] = basePcm[i]
        }

        // Inject vocal-like high-frequency sibilant bias on one bar in main to disturb coarse high band
        val frameMs = 10
        val mainFull = computeFrameRms(basePcm, sr, frameMs)
        val mainLow = mainFull.copyOf()
        val mainHigh = mainFull.copyOf()
        for (f in 200 until minOf(mainHigh.size, 700)) {
            mainHigh[f] += if ((f / 50) % 2 == 0) 0.35f else 0.05f
        }
        val instFull = computeFrameRms(instPcm, sr, frameMs)

        val result = AudioAutoAligner.estimateOffsetMultiBand(
            main = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = mainFull,
                lowRms = mainLow,
                highRms = mainHigh,
                frameMs = frameMs,
                pcm4k = basePcm,
                waveformSampleRateHz = sr,
            ),
            inst = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = instFull,
                lowRms = instFull,
                highRms = instFull,
                frameMs = frameMs,
                pcm4k = instPcm,
                waveformSampleRateHz = sr,
            ),
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertTrue("Expected Stage-2 waveform lock on beat grid", result!!.refinedWithWaveform)
        assertTrue(
            "Expected ~$instDelayMs ms (±1 ms), got ${result.offsetMs} ms",
            abs(result.offsetMs - instDelayMs) <= 1L,
        )
    }

    @Test
    fun estimateOffsetHandlesFourfoldGainDifference() {
        val totalFrames = 3_000
        val base = buildRhythmicPattern(totalFrames)
        val instDelayed = shiftPattern(base, introPadFrames = 240, totalFrames = totalFrames)
        val louderMain = addVocalSustainedEnergy(base).let { arr ->
            FloatArray(arr.size) { i -> arr[i] * 3.5f }
        }
        val quieterInst = FloatArray(instDelayed.size) { i -> instDelayed[i] * 0.2f }

        val result = AudioAutoAligner.estimateOffset(
            mainRms = louderMain,
            instrumentalRms = quieterInst,
            frameMs = 10,
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertTrue("Expected ~2400 ms, got ${result!!.offsetMs}", abs(result.offsetMs - 2_400L) <= 20L)
        assertTrue("Expected strong confidence, got ${result.confidence}", result.confidence >= 0.55f)
    }

    @Test
    fun zeroOffsetBrickwallMasteredRepetitiveSongLocksAtExactZero() {
        val sr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ
        val durationSec = 40
        val totalSamples = durationSec * sr
        val beatSamples = sr / 2 // 120 BPM (500 ms per beat)
        val rng = java.util.Random(42L)

        // Build a dense 120 BPM backing track with repeated kicks + bassline + mild broadband noise/synth
        val instPcm = FloatArray(totalSamples)
        var start = 0
        var beat = 0
        val chordRoots = doubleArrayOf(55.0, 65.4, 73.4, 82.4, 61.7, 73.4, 87.3, 65.4)
        while (start < totalSamples) {
            val root = chordRoots[(beat / 4) % chordRoots.size]
            val kickLen = minOf((0.25 * sr).toInt(), totalSamples - start)
            for (k in 0 until kickLen) {
                val t = k.toDouble() / sr
                val env = kotlin.math.exp(-t * 10.0)
                val f = 52.0 + 110.0 * kotlin.math.exp(-t * 38.0)
                instPcm[start + k] += (0.7 * env * kotlin.math.sin(2.0 * Math.PI * f * t)).toFloat()
            }
            val barEnd = minOf(beatSamples, totalSamples - start)
            for (k in 0 until barEnd) {
                val t = (start + k).toDouble() / sr
                val bass = 0.25 * kotlin.math.sin(2.0 * Math.PI * root * t) +
                    0.12 * kotlin.math.sin(2.0 * Math.PI * root * 2.0 * t)
                val texture = 0.08 * (rng.nextDouble() * 2.0 - 1.0)
                instPcm[start + k] += (bass + texture).toFloat()
            }
            start += beatSamples
            beat++
        }

        // Main = soft-clipped (brickwall-mastered) + louder + continuous vocal-band energy (250-900 Hz)
        val mainPcm = FloatArray(totalSamples) { i ->
            val t = i.toDouble() / sr
            val vocalFreq = 320.0 + 180.0 * kotlin.math.sin(2.0 * Math.PI * 0.7 * t)
            val vocal = if (i in (sr * 4)..(sr * 36)) {
                0.55 * kotlin.math.sin(2.0 * Math.PI * vocalFreq * t)
            } else {
                0.0
            }
            val mixed = instPcm[i] * 1.8 + vocal
            kotlin.math.tanh(mixed).toFloat()
        }

        val frameMs = 10
        val mainRms = computeFrameRms(mainPcm, sr, frameMs)
        val instRms = computeFrameRms(instPcm, sr, frameMs)

        val result = AudioAutoAligner.estimateOffsetMultiBand(
            main = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = mainRms,
                lowRms = mainRms,
                highRms = mainRms,
                frameMs = frameMs,
                pcm4k = mainPcm,
                waveformSampleRateHz = sr,
            ),
            inst = AudioAutoAligner.MultiBandTrackSignature(
                fullRms = instRms,
                lowRms = instRms,
                highRms = instRms,
                frameMs = frameMs,
                pcm4k = instPcm,
                waveformSampleRateHz = sr,
            ),
            maxOffsetMs = 15_000L,
        )
        assertNotNull(result)
        assertTrue("Expected waveform/GCC-PHAT lock", result!!.refinedWithWaveform)
        assertTrue(
            "Expected exact 0 ms (±1 ms) on brickwall-mastered aligned track, got ${result.offsetMs} ms",
            abs(result.offsetMs) <= 1L,
        )
        assertTrue("Expected high confidence, got ${result.confidence}", result.confidence >= 0.65f)
    }


    private fun buildMusicalBassWaveform(totalSamples: Int, sr: Int): FloatArray {
        val out = FloatArray(totalSamples)
        val beatTimesSec = listOf(0.5, 1.13, 1.78, 2.41, 3.05, 3.68, 4.32, 5.1, 5.75, 6.4, 7.2, 7.9, 8.65, 9.4, 10.1, 10.85, 11.6, 12.35, 13.1, 13.9, 14.7, 15.5, 16.25, 17.0, 17.8, 18.6, 19.4, 20.2)
        for ((idx, tSec) in beatTimesSec.withIndex()) {
            val start = (tSec * sr).toInt()
            val len = (0.35 * sr).toInt()
            val freq = 65.0 + (idx % 4) * 17.0
            for (k in 0 until len) {
                val p = start + k
                if (p >= totalSamples) break
                val t = k.toDouble() / sr
                val env = kotlin.math.exp(-t * 9.0)
                // Pitch-drop kick transient + bass harmonic
                val instFreq = freq + 90.0 * kotlin.math.exp(-t * 35.0)
                out[p] += (0.65 * env * kotlin.math.sin(2.0 * Math.PI * instFreq * t)).toFloat()
            }
        }
        return out
    }

    private fun computeFrameRms(pcm: FloatArray, sr: Int, frameMs: Int): FloatArray {
        val spf = (sr * frameMs / 1_000).coerceAtLeast(1)
        val frames = pcm.size / spf
        val out = FloatArray(frames)
        for (f in 0 until frames) {
            var sumSq = 0.0
            val base = f * spf
            for (k in 0 until spf) {
                val s = pcm[base + k].toDouble()
                sumSq += s * s
            }
            out[f] = kotlin.math.sqrt(sumSq / spf).toFloat()
        }
        return out
    }

    private fun buildRhythmicPattern(frames: Int): FloatArray {
        val out = FloatArray(frames)
        val hitPositions = listOf(120, 187, 263, 390, 441, 560, 612, 745, 880, 995, 1130, 1290, 1410, 1580, 1720, 1890, 2030, 2210, 2390, 2540)
        for ((idx, pos) in hitPositions.withIndex()) {
            val amp = 0.35f + (idx % 5) * 0.12f
            for (k in 0 until 22) {
                if (pos + k < frames) {
                    val decay = (1f - k / 22f)
                    out[pos + k] += amp * decay * decay
                }
            }
        }
        return out
    }

    private fun shiftPattern(src: FloatArray, introPadFrames: Int, totalFrames: Int): FloatArray {
        val out = FloatArray(totalFrames)
        for (i in 0 until (totalFrames - introPadFrames).coerceAtLeast(0)) {
            out[i + introPadFrames] = src[i]
        }
        return out
    }

    private fun addVocalSustainedEnergy(src: FloatArray): FloatArray {
        val out = src.copyOf()
        // Smooth sustained energy mimicking a vocal phrase that differs from the backing track
        for (i in 500 until minOf(1_900, out.size)) {
            out[i] += 0.14f
        }
        return out
    }
}
