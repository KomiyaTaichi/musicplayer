package com.example.playback

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Lightweight, read-only container parser that extracts real encoder priming delay metadata
 * trimmed by ExoPlayer during gapless playback, covering gaps where Android's [android.media.MediaExtractor]
 * omits `encoder-delay`:
 *
 * - **MP3**: skips leading ID3v2 tags (including large embedded cover art) and reads `Xing`/`Info`
 *   + `LAME`/`Lavf`/`Lavc` 12-bit encoder delay.
 * - **MP4 / M4A (AAC / ALAC)**: reads Apple `iTunSMPB` freeform metadata first, falling back to
 *   the audio track's `edts`/`elst` edit-list `mediaTime`.
 * - **OGG / Opus**: reads `OpusHead` `preSkip` (defined at 48 kHz per RFC 7845).
 */
internal object GaplessDelayParser {

    private const val HEADER_PROBE_BYTES = 16 * 1024
    private const val MAX_MOOV_READ_BYTES = 4 * 1024 * 1024
    private const val MAX_DELAY_FRACTION_DIVISOR = 8 // cap sanity check at 125 ms

    enum class Source {
        NONE,
        MEDIA_FORMAT,
        MP3_LAME,
        MP4_ITUNSMPB,
        MP4_ELST,
        OPUS_PRESKIP,
    }

    data class DelayInfo(
        val delaySamples: Int,
        val delaySampleRateHz: Int,
        val source: Source,
    ) {
        fun delayMs(fallbackSampleRateHz: Int): Double {
            val sr = if (delaySampleRateHz > 0) delaySampleRateHz else fallbackSampleRateHz
            if (delaySamples <= 0 || sr <= 0) return 0.0
            if (delaySamples > sr / MAX_DELAY_FRACTION_DIVISOR) return 0.0
            return (delaySamples * 1_000.0) / sr.toDouble()
        }
    }

    val NONE = DelayInfo(0, 0, Source.NONE)

    fun parseFromUri(context: Context, uri: Uri): DelayInfo {
        if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
            val path = uri.path ?: uri.toString()
            val file = File(path)
            if (file.isFile && file.canRead()) {
                return runCatching {
                    FileInputStream(file).use { fis ->
                        parseFromChannel(fis.channel, fis.channel.size())
                    }
                }.getOrDefault(NONE)
            }
        }
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val ch = fis.channel
                    val size = ch.size()
                    if (size <= 0L) NONE else parseFromChannel(ch, size)
                }
            } ?: NONE
        }.getOrDefault(NONE)
    }

    private fun parseFromChannel(ch: FileChannel, fileSize: Long): DelayInfo {
        if (fileSize < 16L) return NONE
        val sig = readChannelBytes(ch, 0L, minOf(16L, fileSize).toInt()) ?: return NONE

        if (sig.sliceStartsWithAscii(4, "ftyp")) {
            return parseMp4DelayFromChannel(ch, fileSize)
        }

        var baseOffset = 0L
        if (sig.startsWithAscii("ID3") && sig.size >= 10) {
            val id3Size = syncSafeInt(sig, 6).toLong()
            val hasFooter = (sig[5].toInt() and 0x10) != 0
            val afterId3 = 10L + id3Size + if (hasFooter) 10L else 0L
            if (afterId3 in 10L until fileSize) {
                baseOffset = afterId3
            }
        }

        val headLen = minOf(HEADER_PROBE_BYTES.toLong(), fileSize - baseOffset).toInt()
        if (headLen < 16) return NONE
        val probe = readChannelBytes(ch, baseOffset, headLen) ?: return NONE

        if (probe.startsWithAscii("OggS")) {
            return parseOpusPreSkip(probe)
        }
        if (probe.startsWithAscii("fLaC") || probe.startsWithAscii("RIFF") || probe.startsWithAscii("RF64")) {
            return NONE
        }
        return parseMp3LameDelay(probe)
    }

    /**
     * Parses `Xing`/`Info` + `LAME` encoder priming delay from the beginning of an MP3 audio stream
     * (after ID3v2 tags have been stripped).
     */
    internal fun parseMp3LameDelay(data: ByteArray, startOffset: Int = 0): DelayInfo {
        var offset = startOffset.coerceAtLeast(0)
        // Skip optional inline ID3v2 header if passed raw bytes directly (e.g. unit tests).
        if (offset + 10 <= data.size && data.sliceStartsWithAscii(offset, "ID3")) {
            val id3Size = syncSafeInt(data, offset + 6)
            val hasFooter = (data[offset + 5].toInt() and 0x10) != 0
            val afterId3 = offset + 10 + id3Size + if (hasFooter) 10 else 0
            if (afterId3 in (offset + 10) until data.size) {
                offset = afterId3
            }
        }

        val scanLimit = minOf(data.size - 4, offset + 8 * 1024)
        var pos = offset
        while (pos <= scanLimit) {
            val b0 = data[pos].toInt() and 0xFF
            val b1 = data[pos + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                val parsed = parseMp3HeaderAt(data, pos)
                if (parsed != null) {
                    return parsed
                }
            }
            pos++
        }
        return NONE
    }

    private fun parseMp3HeaderAt(data: ByteArray, frameStart: Int): DelayInfo? {
        if (frameStart + 4 > data.size) return null
        val b1 = data[frameStart + 1].toInt() and 0xFF
        val b2 = data[frameStart + 2].toInt() and 0xFF
        val b3 = data[frameStart + 3].toInt() and 0xFF

        val versionBits = (b1 ushr 3) and 0x03 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5
        val layerBits = (b1 ushr 1) and 0x03   // 1=Layer III
        val bitrateIdx = (b2 ushr 4) and 0x0F
        val srIdx = (b2 ushr 2) and 0x03
        if (versionBits == 1 || layerBits != 1 || bitrateIdx == 0 || bitrateIdx == 15 || srIdx == 3) {
            return null
        }

        val sampleRate = when (versionBits) {
            3 -> MP3_SR_MPEG1[srIdx]
            2 -> MP3_SR_MPEG2[srIdx]
            0 -> MP3_SR_MPEG25[srIdx]
            else -> return null
        }
        val channelMode = (b3 ushr 6) and 0x03
        val isMono = channelMode == 3
        val sideInfoSize = when {
            versionBits == 3 && isMono -> 17
            versionBits == 3 -> 32
            isMono -> 9
            else -> 17
        }

        val xingPos = frameStart + 4 + sideInfoSize
        if (xingPos + 8 > data.size) return NONE
        val isXing = data.sliceStartsWithAscii(xingPos, "Xing") || data.sliceStartsWithAscii(xingPos, "Info")
        if (!isXing) {
            // Valid MPEG frame without Xing/Info header -> no LAME delay tag present.
            return NONE
        }

        val flags = readIntBE(data, xingPos + 4)
        var cursor = xingPos + 8
        if ((flags and 0x01) != 0) cursor += 4   // frames
        if ((flags and 0x02) != 0) cursor += 4   // bytes
        if ((flags and 0x04) != 0) cursor += 100 // TOC
        if ((flags and 0x08) != 0) cursor += 4   // quality indicator

        // LAME/Lavf/Lavc extension tag holds 12-bit delay + 12-bit padding at bytes +21..+23.
        if (cursor + 24 > data.size) return NONE
        val hasKnownEncoderTag = data.sliceStartsWithAscii(cursor, "LAME") ||
            data.sliceStartsWithAscii(cursor, "Lavf") ||
            data.sliceStartsWithAscii(cursor, "Lavc") ||
            data.sliceStartsWithAscii(cursor, "Gogo") ||
            isPrintableEncoderTag(data, cursor)
        if (!hasKnownEncoderTag) return NONE

        val d0 = data[cursor + 21].toInt() and 0xFF
        val d1 = data[cursor + 22].toInt() and 0xFF
        val d2 = data[cursor + 23].toInt() and 0xFF
        val encoderDelay = (d0 shl 4) or (d1 ushr 4)
        val encoderPadding = ((d1 and 0x0F) shl 8) or d2

        // Guard against corrupt tags: standard LAME delay is 576..1152 samples (<= 125 ms).
        val maxReasonable = sampleRate / MAX_DELAY_FRACTION_DIVISOR
        if (encoderDelay !in 1..maxReasonable || encoderPadding !in 0..(sampleRate / 2)) {
            return NONE
        }
        return DelayInfo(
            delaySamples = encoderDelay,
            delaySampleRateHz = sampleRate,
            source = Source.MP3_LAME,
        )
    }

    private fun isPrintableEncoderTag(data: ByteArray, offset: Int): Boolean {
        if (offset + 4 > data.size) return false
        for (i in 0 until 4) {
            val c = data[offset + i].toInt() and 0xFF
            if (c !in 0x20..0x7E) return false
        }
        return true
    }

    private fun parseMp4DelayFromChannel(ch: FileChannel, fileSize: Long): DelayInfo {
        var pos = 0L
        var moovOffset = -1L
        var moovSize = 0L
        var boxCount = 0
        while (pos + 8L <= fileSize && boxCount < 128) {
            val hdr = readChannelBytes(ch, pos, 8) ?: break
            var size = readUInt32BE(hdr, 0)
            val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (size == 1L) {
                if (pos + 16L > fileSize) break
                val ext = readChannelBytes(ch, pos + 8L, 8) ?: break
                size = ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long
                headerLen = 16L
            } else if (size == 0L) {
                size = fileSize - pos
            }
            if (size < headerLen) break
            if (type == "moov") {
                moovOffset = pos + headerLen
                moovSize = minOf(size - headerLen, fileSize - moovOffset, MAX_MOOV_READ_BYTES.toLong())
                break
            }
            pos += size
            boxCount++
        }
        if (moovOffset < 0L || moovSize <= 0L) return NONE
        val moov = readChannelBytes(ch, moovOffset, moovSize.toInt()) ?: return NONE
        return parseMp4MoovDelay(moov)
    }

    /**
     * Parses `iTunSMPB` priming delay (priority) or audio `edts`/`elst` edit-list `mediaTime` from
     * an MP4 `moov` box payload (excluding the outer `moov` 8-byte header).
     */
    internal fun parseMp4MoovDelay(moov: ByteArray): DelayInfo {
        val sampleRate = parseMp4AudioSampleRate(moov)
        parseItunSmpbDelay(moov, sampleRate)?.let { return it }
        parseMp4AudioElstDelay(moov, sampleRate)?.let { return it }
        return NONE
    }

    private fun parseMp4AudioSampleRate(moov: ByteArray): Int {
        val mp4aIdx = indexOfAscii(moov, "mp4a", 0)
        if (mp4aIdx >= 0 && mp4aIdx + 32 <= moov.size) {
            val sr = (readUInt32BE(moov, mp4aIdx + 28) ushr 16).toInt()
            if (sr in 8_000..384_000) return sr
        }
        val alacIdx = indexOfAscii(moov, "alac", 0)
        if (alacIdx >= 4 && alacIdx + 32 <= moov.size) {
            val boxSize = readIntBE(moov, alacIdx - 4)
            if (boxSize == 36) {
                val sr = readUInt32BE(moov, alacIdx + 28).toInt()
                if (sr in 8_000..384_000) return sr
            }
        }
        return 0
    }

    private fun parseItunSmpbDelay(moov: ByteArray, sampleRate: Int): DelayInfo? {
        var searchFrom = 0
        while (searchFrom < moov.size) {
            val idx = indexOfAscii(moov, "iTunSMPB", searchFrom)
            if (idx < 0) return null
            val windowEnd = minOf(moov.size, idx + 512)
            val dataIdx = indexOfAscii(moov, "data", idx + 8, windowEnd)
            if (dataIdx >= 4 && dataIdx + 12 <= moov.size) {
                val boxSize = readIntBE(moov, dataIdx - 4)
                val payloadStart = dataIdx + 12 // skip "data"[4] + type[4] + locale[4]
                val payloadEnd = if (boxSize >= 16 && (dataIdx - 4 + boxSize) <= moov.size) {
                    dataIdx - 4 + boxSize
                } else {
                    windowEnd
                }
                if (payloadEnd > payloadStart) {
                    val value = String(moov, payloadStart, payloadEnd - payloadStart, Charsets.ISO_8859_1)
                    val delaySamples = parseItunSmpbString(value)
                    if (delaySamples > 0) {
                        val effectiveSr = if (sampleRate > 0) sampleRate else 44_100
                        if (delaySamples <= effectiveSr / MAX_DELAY_FRACTION_DIVISOR) {
                            return DelayInfo(
                                delaySamples = delaySamples,
                                delaySampleRateHz = sampleRate,
                                source = Source.MP4_ITUNSMPB,
                            )
                        }
                    }
                }
            }
            searchFrom = idx + 8
        }
        return null
    }

    internal fun parseItunSmpbString(value: String): Int {
        val match = ITUNSMPB_REGEX.find(value) ?: return 0
        return match.groupValues[1].toLongOrNull(16)?.toInt()?.takeIf { it > 0 } ?: 0
    }

    private fun parseMp4AudioElstDelay(moov: ByteArray, audioSampleRate: Int): DelayInfo? {
        var result: DelayInfo? = null
        iterateChildBoxes(moov, 0, moov.size) { type, start, end ->
            if (type != "trak" || result != null) return@iterateChildBoxes
            var isAudio = false
            var mdhdTimescale = 0L
            var elstMediaTime = -1L

            iterateChildBoxes(moov, start, end) { trakChild, cStart, cEnd ->
                when (trakChild) {
                    "mdia" -> iterateChildBoxes(moov, cStart, cEnd) { mdiaChild, mStart, mEnd ->
                        when (mdiaChild) {
                            "hdlr" -> if (mStart + 12 <= mEnd) {
                                val handler = String(moov, mStart + 8, 4, Charsets.ISO_8859_1)
                                if (handler == "soun") isAudio = true
                            }
                            "mdhd" -> if (mStart + 16 <= mEnd) {
                                val version = moov[mStart].toInt() and 0xFF
                                mdhdTimescale = if (version == 1 && mStart + 24 <= mEnd) {
                                    readUInt32BE(moov, mStart + 20)
                                } else if (version == 0) {
                                    readUInt32BE(moov, mStart + 12)
                                } else {
                                    0L
                                }
                            }
                        }
                    }
                    "edts" -> iterateChildBoxes(moov, cStart, cEnd) { edtsChild, eStart, eEnd ->
                        if (edtsChild == "elst" && eStart + 8 <= eEnd) {
                            elstMediaTime = parseFirstActiveElstMediaTime(moov, eStart, eEnd)
                        }
                    }
                }
            }

            if (isAudio && elstMediaTime > 0L && mdhdTimescale > 0L) {
                val targetSr = if (audioSampleRate > 0) audioSampleRate else mdhdTimescale.toInt()
                val delaySamples = ((elstMediaTime * targetSr.toLong()) / mdhdTimescale).toInt()
                if (delaySamples in 1..(targetSr / MAX_DELAY_FRACTION_DIVISOR)) {
                    result = DelayInfo(
                        delaySamples = delaySamples,
                        delaySampleRateHz = targetSr,
                        source = Source.MP4_ELST,
                    )
                }
            }
        }
        return result
    }

    private fun parseFirstActiveElstMediaTime(moov: ByteArray, start: Int, end: Int): Long {
        val version = moov[start].toInt() and 0xFF
        val entryCount = readUInt32BE(moov, start + 4).toInt().coerceAtMost(8)
        var pos = start + 8
        for (i in 0 until entryCount) {
            if (version == 1) {
                if (pos + 20 > end) break
                val mediaTime = ByteBuffer.wrap(moov, pos + 8, 8).order(ByteOrder.BIG_ENDIAN).long
                val mediaRate = readIntBE(moov, pos + 16)
                pos += 20
                if (mediaTime >= 0L) {
                    return if (mediaRate == 0x00010000) mediaTime else -1L
                }
            } else {
                if (pos + 12 > end) break
                val mediaTime = readIntBE(moov, pos + 4).toLong()
                val mediaRate = readIntBE(moov, pos + 8)
                pos += 12
                if (mediaTime >= 0L) {
                    return if (mediaRate == 0x00010000) mediaTime else -1L
                }
            }
        }
        return -1L
    }

    private inline fun iterateChildBoxes(
        data: ByteArray,
        start: Int,
        end: Int,
        onBox: (type: String, contentStart: Int, contentEnd: Int) -> Unit,
    ) {
        var pos = start
        var count = 0
        while (pos + 8 <= end && count < 256) {
            var size = readUInt32BE(data, pos)
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8
            if (size == 1L) {
                if (pos + 16 > end) break
                size = ByteBuffer.wrap(data, pos + 8, 8).order(ByteOrder.BIG_ENDIAN).long
                headerLen = 16
            } else if (size == 0L) {
                size = (end - pos).toLong()
            }
            if (size < headerLen) break
            val next = (pos + size).coerceAtMost(end.toLong()).toInt()
            if (next <= pos) break
            onBox(type, pos + headerLen, next)
            pos = next
            count++
        }
    }

    /**
     * Parses `OpusHead` `preSkip` (always defined in 48 kHz samples per RFC 7845).
     */
    internal fun parseOpusPreSkip(data: ByteArray): DelayInfo {
        val opusIdx = indexOfAscii(data, "OpusHead", 0)
        if (opusIdx < 0 || opusIdx + 12 > data.size) return NONE
        val version = data[opusIdx + 8].toInt() and 0xFF
        if (version != 1) return NONE
        val preSkip = (data[opusIdx + 10].toInt() and 0xFF) or
            ((data[opusIdx + 11].toInt() and 0xFF) shl 8)
        if (preSkip !in 1..(48_000 / MAX_DELAY_FRACTION_DIVISOR)) return NONE
        return DelayInfo(
            delaySamples = preSkip,
            delaySampleRateHz = 48_000,
            source = Source.OPUS_PRESKIP,
        )
    }

    private fun readChannelBytes(ch: FileChannel, position: Long, length: Int): ByteArray? {
        if (length <= 0 || position < 0L) return null
        val buf = ByteBuffer.allocate(length)
        var offset = position
        while (buf.hasRemaining()) {
            val read = ch.read(buf, offset)
            if (read <= 0) break
            offset += read
        }
        val count = buf.position()
        return if (count > 0) buf.array().copyOf(count) else null
    }

    private fun readIntBE(data: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun readUInt32BE(data: ByteArray, offset: Int): Long =
        readIntBE(data, offset).toLong() and 0xFFFFFFFFL

    private fun syncSafeInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)

    private fun ByteArray.startsWithAscii(prefix: String): Boolean = sliceStartsWithAscii(0, prefix)

    private fun ByteArray.sliceStartsWithAscii(offset: Int, prefix: String): Boolean {
        if (offset < 0 || offset + prefix.length > size) return false
        for (i in prefix.indices) {
            if (this[offset + i] != prefix[i].code.toByte()) return false
        }
        return true
    }

    private fun indexOfAscii(
        data: ByteArray,
        needle: String,
        startIndex: Int,
        endIndex: Int = data.size,
    ): Int {
        val bytes = needle.toByteArray(Charsets.ISO_8859_1)
        val limit = minOf(endIndex, data.size) - bytes.size
        if (bytes.isEmpty() || startIndex < 0 || startIndex > limit) return -1
        outer@ for (i in startIndex..limit) {
            for (j in bytes.indices) {
                if (data[i + j] != bytes[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private val ITUNSMPB_REGEX = Regex(
        """[0-9a-fA-F]{8}\s+([0-9a-fA-F]{8})\s+([0-9a-fA-F]{8})\s+[0-9a-fA-F]{16}""",
    )

    private val MP3_SR_MPEG1 = intArrayOf(44_100, 48_000, 32_000)
    private val MP3_SR_MPEG2 = intArrayOf(22_050, 24_000, 16_000)
    private val MP3_SR_MPEG25 = intArrayOf(11_025, 12_000, 8_000)
}
