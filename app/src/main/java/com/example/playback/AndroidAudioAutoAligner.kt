package com.example.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * On-device high-precision audio auto-aligner using Android's [MediaExtractor] and [MediaCodec].
 *
 * Performs a single sequential decode pass per track (supporting arbitrary sample rates, channel
 * counts, and bit depths) to capture:
 * 1. Three 10 ms RMS envelopes (`full`, `low < 180 Hz`, `high > 4.5 kHz`) for vocal-resistant
 *    coarse alignment.
 * 2. A boxcar-averaged, drift-free `4 kHz` mid waveform (`(L + R) / 2`) AND stereo side waveform
 *    (`(L - R) / 2`, which cancels center-panned lead vocals) for sub-millisecond alignment.
 * 3. Real container encoder priming delay metadata (`MP3 Xing/LAME`, `M4A iTunSMPB / elst`,
 *    `OpusHead preSkip`, with `MediaFormat` `encoder-delay` fallback) for ExoPlayer gapless parity.
 */
object AndroidAudioAutoAligner {

    private const val TAG = "AndroidAudioAutoAligner"
    private const val KEY_ENCODER_DELAY = "encoder-delay"
    private const val LOW_BAND_CUTOFF_HZ = 180.0
    private const val HIGH_BAND_CUTOFF_HZ = 4_500.0
    private const val MIN_SIDE_RMS_THRESHOLD = 0.005

    suspend fun alignTracks(
        context: Context,
        mainUriString: String,
        instrumentalUriString: String,
        maxWindowMs: Long = AudioAutoAligner.MAX_SAMPLE_WINDOW_MS,
    ): AudioAutoAligner.AutoAlignResult? = withContext(Dispatchers.IO) {
        val mainSig = decodeMultiBandSignature(context, Uri.parse(mainUriString), maxWindowMs)
            ?: return@withContext null
        coroutineContext.ensureActive()
        val instSig = decodeMultiBandSignature(context, Uri.parse(instrumentalUriString), maxWindowMs)
            ?: return@withContext null
        coroutineContext.ensureActive()
        withContext(Dispatchers.Default) {
            val result = AudioAutoAligner.estimateOffsetMultiBand(
                main = mainSig,
                inst = instSig,
                maxOffsetMs = InstrumentalSyncMath.MAX_OFFSET_MS,
            )
            Log.i(
                TAG,
                "alignTracks: mainFrames=${mainSig.fullRms.size}, instFrames=${instSig.fullRms.size}, " +
                    "mainSide=${mainSig.sidePcm4k.isNotEmpty()}, instSide=${instSig.sidePcm4k.isNotEmpty()}, " +
                    "mainDelay=${mainSig.encoderDelayMs}ms(${mainSig.encoderDelaySource}), " +
                    "instDelay=${instSig.encoderDelayMs}ms(${instSig.encoderDelaySource}) -> " +
                    "result=${result?.offsetMs}ms ch=${result?.alignChannel} corr=${result?.correlation} " +
                    "conf=${result?.confidence} wave=${result?.refinedWithWaveform}",
            )
            result
        }
    }

    private suspend fun decodeMultiBandSignature(
        context: Context,
        uri: Uri,
        maxWindowMs: Long,
    ): AudioAutoAligner.MultiBandTrackSignature? {
        val containerDelay = GaplessDelayParser.parseFromUri(context, uri)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (uri.scheme.isNullOrBlank()) {
                extractor.setDataSource(uri.path ?: uri.toString())
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrackIndex = -1
            var selectedFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    selectedFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || selectedFormat == null) return null
            val mime = selectedFormat.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrackIndex)

            val isOpus = mime.contains("opus", ignoreCase = true)
            val opusCodecDelayHandledByDecoder = isOpus && hasPositiveCodecDelayCsd1(selectedFormat)
            var mediaFormatDelaySamples = selectedFormat.getIntegerOrDefault(KEY_ENCODER_DELAY, 0)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(selectedFormat, null, null, 0)
            codec.start()

            var sampleRate = selectedFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44_100).coerceAtLeast(8_000)
            var channelCount = selectedFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceAtLeast(1)
            var pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                selectedFormat.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            val maxFrames = (maxWindowMs / AudioAutoAligner.DEFAULT_FRAME_MS).toInt().coerceAtLeast(1)
            val targetSr = AudioAutoAligner.WAVEFORM_SAMPLE_RATE_HZ
            val maxPcmSamples = ((maxWindowMs * targetSr) / 1_000L).toInt().coerceAtLeast(1)

            val state = SignatureDecoderState(
                fullRms = FloatArray(maxFrames),
                lowRms = FloatArray(maxFrames),
                highRms = FloatArray(maxFrames),
                pcm4k = FloatArray(maxPcmSamples),
                sidePcm4k = FloatArray(maxPcmSamples),
                targetSampleRateHz = targetSr,
            )
            state.reconfigure(sampleRate)

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var tryAgainCount = 0
            var firstOutputPtsUs: Long? = null

            while (!outputDone && state.writtenFrames < maxFrames) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            val rawPtsUs = extractor.sampleTime
                            val ptsUs = rawPtsUs.coerceAtLeast(0L)
                            if (size < 0 || ptsUs > maxWindowMs * 1_000L + 1_000_000L) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, ptsUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        tryAgainCount = 0
                        val outFmt = codec.outputFormat
                        sampleRate = outFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(8_000)
                        channelCount = outFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount).coerceAtLeast(1)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            pcmEncoding = outFmt.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
                        }
                        val fmtDelay = outFmt.getIntegerOrDefault(KEY_ENCODER_DELAY, 0)
                        if (mediaFormatDelaySamples <= 0 && fmtDelay > 0) {
                            mediaFormatDelaySamples = fmtDelay
                        }
                        state.reconfigure(sampleRate)
                    }
                    outIdx >= 0 -> {
                        tryAgainCount = 0
                        val outBuf = codec.getOutputBuffer(outIdx)
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isCodecConfig && outBuf != null && bufferInfo.size > 0) {
                            if (firstOutputPtsUs == null) {
                                firstOutputPtsUs = bufferInfo.presentationTimeUs
                            }
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            state.consume(
                                buffer = outBuf,
                                encoding = pcmEncoding,
                                channelCount = channelCount,
                            )
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputDone) {
                            tryAgainCount++
                            if (tryAgainCount >= 30 || state.writtenFrames >= maxFrames) {
                                outputDone = true
                            }
                        }
                    }
                }
            }

            if (state.writtenFrames < 120) return null

            val resolvedDelay = resolveEncoderDelayMs(
                containerDelay = containerDelay,
                mediaFormatDelaySamples = mediaFormatDelaySamples,
                sampleRate = sampleRate,
                opusCodecDelayHandledByDecoder = opusCodecDelayHandledByDecoder,
                firstOutputPtsUs = firstOutputPtsUs ?: 0L,
            )

            val sideOut = if (state.hasUsefulSideEnergy()) {
                state.sidePcm4k.copyOf(state.writtenPcmSamples)
            } else {
                FloatArray(0)
            }

            return AudioAutoAligner.MultiBandTrackSignature(
                fullRms = state.fullRms.copyOf(state.writtenFrames),
                lowRms = state.lowRms.copyOf(state.writtenFrames),
                highRms = state.highRms.copyOf(state.writtenFrames),
                frameMs = AudioAutoAligner.DEFAULT_FRAME_MS,
                pcm4k = state.pcm4k.copyOf(state.writtenPcmSamples),
                waveformSampleRateHz = targetSr,
                encoderDelayMs = resolvedDelay.first,
                sidePcm4k = sideOut,
                encoderDelaySource = resolvedDelay.second,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resolveEncoderDelayMs(
        containerDelay: GaplessDelayParser.DelayInfo,
        mediaFormatDelaySamples: Int,
        sampleRate: Int,
        opusCodecDelayHandledByDecoder: Boolean,
        firstOutputPtsUs: Long,
    ): Pair<Double, String> {
        // If MediaCodec already emitted a positive initial PTS matching trimming, avoid double-counting.
        if (firstOutputPtsUs > 1_000L && firstOutputPtsUs < 150_000L) {
            return 0.0 to "decoder_pts"
        }
        val containerMs = if (containerDelay.source == GaplessDelayParser.Source.OPUS_PRESKIP &&
            opusCodecDelayHandledByDecoder
        ) {
            0.0
        } else {
            containerDelay.delayMs(sampleRate)
        }
        if (containerMs > 0.0) {
            return containerMs to containerDelay.source.name.lowercase()
        }
        if (mediaFormatDelaySamples in 1..(sampleRate / 8)) {
            return ((mediaFormatDelaySamples * 1_000.0) / sampleRate.toDouble()) to "media_format"
        }
        return 0.0 to "none"
    }

    private fun hasPositiveCodecDelayCsd1(format: MediaFormat): Boolean {
        if (!format.containsKey("csd-1")) return false
        val buf = format.getByteBuffer("csd-1") ?: return false
        if (buf.remaining() < 8) return false
        val dup = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val delayNs = dup.long
        return delayNs > 0L && delayNs < 125_000_000L
    }

    private class SignatureDecoderState(
        val fullRms: FloatArray,
        val lowRms: FloatArray,
        val highRms: FloatArray,
        val pcm4k: FloatArray,
        val sidePcm4k: FloatArray,
        private val targetSampleRateHz: Int,
    ) {
        var writtenFrames = 0
        var writtenPcmSamples = 0

        private var framePhase = 0.0
        private var framePhaseStep = 1_000.0 / (44_100.0 * AudioAutoAligner.DEFAULT_FRAME_MS)
        private var lowAlpha = 0.025
        private var highAlpha = 0.65
        private var phaseStep = 4_000.0 / 44_100.0

        private var lowState = 0.0
        private var highLpState = 0.0

        private var fullSumSq = 0.0
        private var lowSumSq = 0.0
        private var highSumSq = 0.0
        private var frameSampleCount = 0

        private var dsPhase = 0.0
        private var dsMidSum = 0.0
        private var dsSideSum = 0.0
        private var dsCount = 0

        private var sideTotalSumSq = 0.0
        private var sideTotalSamples = 0L

        fun reconfigure(sampleRate: Int) {
            val sr = sampleRate.coerceAtLeast(8_000)
            framePhaseStep = 1_000.0 / (sr.toDouble() * AudioAutoAligner.DEFAULT_FRAME_MS)
            lowAlpha = 1.0 - exp(-2.0 * PI * LOW_BAND_CUTOFF_HZ / sr.toDouble())
            highAlpha = 1.0 - exp(-2.0 * PI * HIGH_BAND_CUTOFF_HZ / sr.toDouble())
            phaseStep = targetSampleRateHz.toDouble() / sr.toDouble()
        }

        fun hasUsefulSideEnergy(): Boolean {
            if (sideTotalSamples < 4_000L) return false
            return sqrt(sideTotalSumSq / sideTotalSamples.toDouble()) >= MIN_SIDE_RMS_THRESHOLD
        }

        fun consume(
            buffer: ByteBuffer,
            encoding: Int,
            channelCount: Int,
        ) {
            val bytesPerSample = when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> 4
                AudioFormat.ENCODING_PCM_32BIT -> 4
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val frameBytes = bytesPerSample * channelCount
            while (buffer.remaining() >= frameBytes && writtenFrames < fullRms.size) {
                var mono = 0.0
                var ch0 = 0.0
                var ch1 = 0.0
                for (ch in 0 until channelCount) {
                    val s = readNormalizedSample(buffer, encoding)
                    if (ch == 0) ch0 = s
                    if (ch == 1) ch1 = s
                    mono += s
                }
                mono /= channelCount
                val side = if (channelCount >= 2) (ch0 - ch1) * 0.5 else 0.0

                // Simple 1-pole IIR band splitting for vocal-resistant coarse envelopes
                lowState += lowAlpha * (mono - lowState)
                val lowSample = lowState
                highLpState += highAlpha * (mono - highLpState)
                val highSample = mono - highLpState

                fullSumSq += mono * mono
                lowSumSq += lowSample * lowSample
                highSumSq += highSample * highSample
                frameSampleCount++
                framePhase += framePhaseStep

                if (framePhase >= 1.0) {
                    framePhase -= 1.0
                    val inv = 1.0 / frameSampleCount.coerceAtLeast(1)
                    fullRms[writtenFrames] = sqrt(fullSumSq * inv).toFloat()
                    lowRms[writtenFrames] = sqrt(lowSumSq * inv).toFloat()
                    highRms[writtenFrames] = sqrt(highSumSq * inv).toFloat()
                    writtenFrames++
                    fullSumSq = 0.0
                    lowSumSq = 0.0
                    highSumSq = 0.0
                    frameSampleCount = 0
                }

                // Boxcar-averaged fractional downsampling of both mid & side to exact 4 kHz grid
                if (writtenPcmSamples < pcm4k.size) {
                    dsMidSum += mono
                    dsSideSum += side
                    dsCount++
                    dsPhase += phaseStep
                    if (dsPhase >= 1.0) {
                        dsPhase -= 1.0
                        val midVal = if (dsCount > 0) dsMidSum / dsCount else mono
                        val sideVal = if (dsCount > 0) dsSideSum / dsCount else side
                        pcm4k[writtenPcmSamples] = midVal.toFloat()
                        sidePcm4k[writtenPcmSamples] = sideVal.toFloat()
                        if (channelCount >= 2) {
                            sideTotalSumSq += sideVal * sideVal
                            sideTotalSamples++
                        }
                        writtenPcmSamples++
                        dsMidSum = 0.0
                        dsSideSum = 0.0
                        dsCount = 0
                    }
                }
            }
        }
    }

    private fun readNormalizedSample(buffer: ByteBuffer, encoding: Int): Double {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val f = buffer.float.toDouble()
                if (f.isFinite()) f.coerceIn(-1.0, 1.0) else 0.0
            }
            AudioFormat.ENCODING_PCM_32BIT -> buffer.int.toDouble() / 2_147_483_648.0
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val b0 = buffer.get().toInt() and 0xFF
                val b1 = buffer.get().toInt() and 0xFF
                val b2 = buffer.get().toInt()
                val raw = b0 or (b1 shl 8) or (b2 shl 16)
                raw.toDouble() / 8_388_608.0
            }
            AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128) / 128.0
            else -> buffer.short.toDouble() / 32_768.0
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, defaultValue: Int): Int {
        return if (containsKey(key)) getInteger(key) else defaultValue
    }
}
