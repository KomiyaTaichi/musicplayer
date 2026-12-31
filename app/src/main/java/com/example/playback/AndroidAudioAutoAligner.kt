package com.example.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

/**
 * On-device audio auto-aligner using Android's [MediaExtractor] and [MediaCodec] to decode
 * mono 10 ms RMS envelopes from up to 60 seconds of each track (supporting arbitrary sample rates,
 * channel counts, and bit depths), then runs [AudioAutoAligner.estimateOffset].
 */
object AndroidAudioAutoAligner {

    suspend fun alignTracks(
        context: Context,
        mainUriString: String,
        instrumentalUriString: String,
        maxWindowMs: Long = AudioAutoAligner.MAX_SAMPLE_WINDOW_MS,
    ): AudioAutoAligner.AutoAlignResult? = withContext(Dispatchers.IO) {
        val mainRms = decodeMonoRmsEnvelope(context, Uri.parse(mainUriString), maxWindowMs)
            ?: return@withContext null
        coroutineContext.ensureActive()
        val instRms = decodeMonoRmsEnvelope(context, Uri.parse(instrumentalUriString), maxWindowMs)
            ?: return@withContext null
        coroutineContext.ensureActive()
        withContext(Dispatchers.Default) {
            AudioAutoAligner.estimateOffset(
                mainRms = mainRms,
                instrumentalRms = instRms,
                frameMs = AudioAutoAligner.DEFAULT_FRAME_MS,
                maxOffsetMs = InstrumentalSyncMath.MAX_OFFSET_MS,
            )
        }
    }

    private suspend fun decodeMonoRmsEnvelope(
        context: Context,
        uri: Uri,
        maxWindowMs: Long,
    ): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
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

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(selectedFormat, null, null, 0)
            codec.start()

            var sampleRate = selectedFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var channelCount = selectedFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceAtLeast(1)
            var pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                selectedFormat.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            val maxFrames = (maxWindowMs / AudioAutoAligner.DEFAULT_FRAME_MS).toInt().coerceAtLeast(1)
            val rmsOut = FloatArray(maxFrames)
            var writtenFrames = 0
            var samplesPerFrame = (sampleRate * AudioAutoAligner.DEFAULT_FRAME_MS / 1000).coerceAtLeast(1)
            var accSumSq = 0.0
            var accCount = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && writtenFrames < maxFrames) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIdx, 0, size, ptsUs, 0)
                                if (ptsUs > maxWindowMs * 1_000L + 1_000_000L) {
                                    inputDone = true
                                } else {
                                    extractor.advance()
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        sampleRate = outFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                        channelCount = outFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount).coerceAtLeast(1)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            pcmEncoding = outFmt.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
                        }
                        samplesPerFrame = (sampleRate * AudioAutoAligner.DEFAULT_FRAME_MS / 1000).coerceAtLeast(1)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)

                            val result = consumePcmIntoRms(
                                buffer = outBuf,
                                encoding = pcmEncoding,
                                channelCount = channelCount,
                                samplesPerFrame = samplesPerFrame,
                                rmsOut = rmsOut,
                                startFrame = writtenFrames,
                                initSumSq = accSumSq,
                                initCount = accCount,
                            )
                            writtenFrames = result.writtenFrames
                            accSumSq = result.sumSq
                            accCount = result.sampleCount
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputDone) {
                            // Keep waiting briefly for codec flush
                            outputDone = writtenFrames >= maxFrames
                        }
                    }
                }
            }

            if (writtenFrames < 120) return null
            return rmsOut.copyOf(writtenFrames)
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

    private data class ConsumeState(
        val writtenFrames: Int,
        val sumSq: Double,
        val sampleCount: Int,
    )

    private fun consumePcmIntoRms(
        buffer: ByteBuffer,
        encoding: Int,
        channelCount: Int,
        samplesPerFrame: Int,
        rmsOut: FloatArray,
        startFrame: Int,
        initSumSq: Double,
        initCount: Int,
    ): ConsumeState {
        var frameIdx = startFrame
        var sumSq = initSumSq
        var count = initCount
        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_8BIT -> 1
            else -> 2
        }
        val frameBytes = bytesPerSample * channelCount
        while (buffer.remaining() >= frameBytes && frameIdx < rmsOut.size) {
            var mono = 0.0
            for (ch in 0 until channelCount) {
                mono += readNormalizedSample(buffer, encoding)
            }
            mono /= channelCount
            sumSq += mono * mono
            count++
            if (count >= samplesPerFrame) {
                rmsOut[frameIdx] = sqrt(sumSq / count).toFloat()
                frameIdx++
                sumSq = 0.0
                count = 0
            }
        }
        return ConsumeState(frameIdx, sumSq, count)
    }

    private fun readNormalizedSample(buffer: ByteBuffer, encoding: Int): Double {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val f = buffer.float.toDouble()
                if (f.isFinite()) f.coerceIn(-1.0, 1.0) else 0.0
            }
            AudioFormat.ENCODING_PCM_32BIT -> buffer.int.toDouble() / 2147483648.0
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val b0 = buffer.get().toInt() and 0xFF
                val b1 = buffer.get().toInt() and 0xFF
                val b2 = buffer.get().toInt()
                val raw = b0 or (b1 shl 8) or (b2 shl 16)
                raw.toDouble() / 8388608.0
            }
            AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128) / 128.0
            else -> buffer.short.toDouble() / 32768.0
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, defaultValue: Int): Int {
        return if (containsKey(key)) getInteger(key) else defaultValue
    }
}
