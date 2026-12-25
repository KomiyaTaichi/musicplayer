package com.example.parser

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.LibraryCatalog
import com.example.model.ReplayGainCalculator
import com.example.model.ReplayGainInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset

data class ExtractedAudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val durationMs: Long = 180_000L,
    val coverUri: String? = null,
    val embeddedLyrics: String? = null,
    val audioFormat: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val replayGainDb: Float? = null,
    val replayGainPeak: Float? = null,
    val embeddedLyricsReadOk: Boolean = false,
)

/**
 * Extracts embedded cover artwork and embedded lyrics (TTML, enhanced word-by-word LRC,
 * word-by-word LRC, line-by-line LRC, plain text) directly from local audio containers
 * without broad storage permissions:
 * - MP3 / ID3v2.3 & ID3v2.4 (`USLT`, `SYLT`, `TXXX` LYRICS/TTML, `APIC`)
 * - FLAC (`VORBIS_COMMENT`: `LYRICS`, `TTML`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`; `PICTURE`)
 * - OGG Vorbis / Opus (`OggS` comment packet)
 * - M4A / MP4 (`©lyr` / `covr` atoms inside `moov/udta/meta/ilst`)
 */
object EmbeddedMediaMetadataExtractor {

    private const val MAX_SCAN_BYTES = 16 * 1024 * 1024 // 16 MB safety ceiling for header/tag parsing

    fun extract(context: Context, uri: Uri, trackId: String): ExtractedAudioMetadata {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var duration = 180_000L
        var trackNumber = 0
        var discNumber = 0
        var coverBytes: ByteArray? = null

        runCatching {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                duration = it.coerceAtLeast(0L)
            }
            trackNumber = LibraryCatalog.parseTagNumber(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            )
            discNumber = LibraryCatalog.parseTagNumber(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
            )
            coverBytes = retriever.embeddedPicture
        }
        runCatching { retriever.release() }

        var embeddedLyrics: String? = null
        var embeddedLyricsReadOk = false
        var fallbackCoverBytes: ByteArray? = null
        var replayGain = ReplayGainInfo()

        // Parse container tags directly from stream to recover embedded lyrics (and fallback cover)
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = readUpTo(stream, MAX_SCAN_BYTES)
                when {
                    header.startsWithAscii("ID3") -> {
                        val parsed = parseId3v2(header)
                        embeddedLyrics = parsed.lyrics
                        fallbackCoverBytes = parsed.coverBytes
                        replayGain = parsed.replayGain
                        embeddedLyricsReadOk = parsed.lyrics != null || header.size < MAX_SCAN_BYTES
                    }
                    header.startsWithAscii("fLaC") -> {
                        val parsed = parseFlac(header)
                        val resolved = if (parsed.lyrics == null) {
                            parseFlacFromFileDescriptor(context, uri)?.let { fdParsed ->
                                parsed.copy(
                                    lyrics = fdParsed.lyrics ?: parsed.lyrics,
                                    replayGain = if (parsed.replayGain.gainDb != null) parsed.replayGain else fdParsed.replayGain,
                                )
                            } ?: parsed
                        } else {
                            parsed
                        }
                        embeddedLyrics = resolved.lyrics
                        fallbackCoverBytes = resolved.coverBytes
                        replayGain = resolved.replayGain
                        embeddedLyricsReadOk = resolved.lyrics != null || header.size < MAX_SCAN_BYTES
                    }
                    header.startsWithAscii("OggS") -> {
                        val parsed = parseOggComments(header)
                        embeddedLyrics = parsed.lyrics
                        replayGain = parsed.replayGain
                        embeddedLyricsReadOk = parsed.lyrics != null || header.size < MAX_SCAN_BYTES
                    }
                    header.size >= 12 &&
                        header[4] == 'f'.code.toByte() &&
                        header[5] == 't'.code.toByte() &&
                        header[6] == 'y'.code.toByte() &&
                        header[7] == 'p'.code.toByte() -> {
                        val parsed = parseMp4Atoms(header)
                        val resolved = if (parsed.lyrics == null && parsed.coverBytes == null && parsed.replayGain.gainDb == null) {
                            parseMp4FromFileDescriptor(context, uri) ?: parsed
                        } else {
                            parsed
                        }
                        embeddedLyrics = resolved.lyrics
                        fallbackCoverBytes = resolved.coverBytes
                        replayGain = resolved.replayGain
                        embeddedLyricsReadOk = resolved.lyrics != null || header.size < MAX_SCAN_BYTES
                    }
                }
            }
        }

        val finalCoverBytes = coverBytes ?: fallbackCoverBytes
        val savedCoverUri = finalCoverBytes?.let { saveCoverToFiles(context, trackId, it) }
        val specs = runCatching { AudioQualityInspector.inspectUriSpecs(context, uri) }
            .getOrDefault(AudioQualityInspector.RawAudioSpecs())

        return ExtractedAudioMetadata(
            title = title?.takeIf { it.isNotBlank() },
            artist = artist?.takeIf { it.isNotBlank() },
            albumArtist = albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" },
            album = album?.takeIf { it.isNotBlank() },
            durationMs = duration,
            coverUri = savedCoverUri,
            embeddedLyrics = embeddedLyrics?.takeIf { it.isNotBlank() },
            audioFormat = specs.format,
            bitrateKbps = specs.bitrateKbps,
            sampleRateHz = specs.sampleRateHz,
            bitDepth = specs.bitDepth,
            trackNumber = trackNumber,
            discNumber = discNumber,
            replayGainDb = replayGain.gainDb,
            replayGainPeak = replayGain.peak,
            embeddedLyricsReadOk = embeddedLyricsReadOk,
        )
    }

    /**
     * Reads embedded ReplayGain / Opus R128 tags without decoding artwork or writing cache files.
     */
    fun extractReplayGain(context: Context, uri: Uri): ReplayGainInfo {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = readUpTo(stream, MAX_SCAN_BYTES)
                when {
                    header.startsWithAscii("ID3") -> parseId3v2(header).replayGain
                    header.startsWithAscii("fLaC") -> parseFlac(header).replayGain
                    header.startsWithAscii("OggS") -> parseOggComments(header).replayGain
                    header.size >= 12 &&
                        header[4] == 'f'.code.toByte() &&
                        header[5] == 't'.code.toByte() &&
                        header[6] == 'y'.code.toByte() &&
                        header[7] == 'p'.code.toByte() -> {
                        val parsed = parseMp4Atoms(header)
                        if (parsed.replayGain.gainDb != null) parsed.replayGain
                        else parseMp4FromFileDescriptor(context, uri)?.replayGain ?: parsed.replayGain
                    }
                    else -> ReplayGainInfo()
                }
            } ?: ReplayGainInfo()
        }.getOrDefault(ReplayGainInfo())
    }

    /**
     * Reads embedded lyrics (TTML, enhanced/word/line LRC, or plain text) from the audio
     * container tags without decoding artwork or writing cache files.
     */
    fun extractEmbeddedLyrics(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = readUpTo(stream, MAX_SCAN_BYTES)
                val lyrics = when {
                    header.startsWithAscii("ID3") -> parseId3v2(header).lyrics
                    header.startsWithAscii("fLaC") -> {
                        parseFlac(header).lyrics ?: parseFlacFromFileDescriptor(context, uri)?.lyrics
                    }
                    header.startsWithAscii("OggS") -> parseOggComments(header).lyrics
                    header.size >= 12 &&
                        header[4] == 'f'.code.toByte() &&
                        header[5] == 't'.code.toByte() &&
                        header[6] == 'y'.code.toByte() &&
                        header[7] == 'p'.code.toByte() -> {
                        val parsed = parseMp4Atoms(header)
                        parsed.lyrics ?: parseMp4FromFileDescriptor(context, uri)?.lyrics
                    }
                    else -> null
                }
                lyrics?.trim()?.takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    /**
     * Extracts and caches raw embedded cover artwork bytes without downsampling or re-encoding,
     * used when the user enables original-resolution cover loading on MediaStore tracks.
     */
    fun extractOriginalCover(context: Context, uri: Uri, trackId: String): String? {
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val safeKey = "orig_${trackId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        for (ext in listOf("png", "jpg")) {
            val cached = File(dir, "$safeKey.$ext")
            if (cached.exists() && cached.length() > 0L) {
                return Uri.fromFile(cached).toString()
            }
        }

        val retriever = MediaMetadataRetriever()
        var coverBytes: ByteArray? = null
        runCatching {
            retriever.setDataSource(context, uri)
            coverBytes = retriever.embeddedPicture
        }
        runCatching { retriever.release() }

        if (coverBytes == null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val header = readUpTo(stream, MAX_SCAN_BYTES)
                    coverBytes = when {
                        header.startsWithAscii("ID3") -> parseId3v2(header).coverBytes
                        header.startsWithAscii("fLaC") -> parseFlac(header).coverBytes
                        header.size >= 12 &&
                            header[4] == 'f'.code.toByte() &&
                            header[5] == 't'.code.toByte() &&
                            header[6] == 'y'.code.toByte() &&
                            header[7] == 'p'.code.toByte() -> {
                            parseMp4Atoms(header).coverBytes ?: parseMp4FromFileDescriptor(context, uri)?.coverBytes
                        }
                        else -> null
                    }
                }
            }
        }

        return coverBytes?.let { saveCoverToFiles(context, safeKey, it) }
    }

    internal data class TagParseResult(
        val lyrics: String? = null,
        val coverBytes: ByteArray? = null,
        val replayGain: ReplayGainInfo = ReplayGainInfo(),
    )

    private class ReplayGainCollector {
        var trackGainDb: Float? = null
        var trackPeak: Float? = null
        var albumGainDb: Float? = null
        var albumPeak: Float? = null
        var r128TrackGainDb: Float? = null

        fun record(keyUpper: String, value: String) {
            when (keyUpper) {
                "REPLAYGAIN_TRACK_GAIN" -> if (trackGainDb == null) trackGainDb = ReplayGainCalculator.parseGainDb(value)
                "REPLAYGAIN_TRACK_PEAK" -> if (trackPeak == null) trackPeak = ReplayGainCalculator.parsePeak(value)
                "REPLAYGAIN_ALBUM_GAIN" -> if (albumGainDb == null) albumGainDb = ReplayGainCalculator.parseGainDb(value)
                "REPLAYGAIN_ALBUM_PEAK" -> if (albumPeak == null) albumPeak = ReplayGainCalculator.parsePeak(value)
                "R128_TRACK_GAIN" -> if (r128TrackGainDb == null) r128TrackGainDb = ReplayGainCalculator.parseR128GainDb(value)
            }
        }

        fun build(): ReplayGainInfo {
            val gain = trackGainDb ?: r128TrackGainDb ?: albumGainDb
            val peak = trackPeak ?: albumPeak
            return ReplayGainInfo(gainDb = gain, peak = peak)
        }
    }

    // --- ID3v2.3 / ID3v2.4 (MP3) ---
    internal fun parseId3v2(data: ByteArray): TagParseResult {
        if (data.size < 10) return TagParseResult()
        val majorVersion = data[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return TagParseResult()

        val flags = data[5].toInt() and 0xFF
        val tagSize = syncSafeInt(data, 6)
        val rawTagEnd = (10 + tagSize).coerceAtMost(data.size)
        val globalUnsync = (flags and 0x80) != 0
        val effectiveData = if (globalUnsync && majorVersion == 3) {
            val header = data.copyOfRange(0, 10)
            val body = removeUnsynchronisation(data, 10, rawTagEnd)
            header + body
        } else {
            data
        }
        val tagEnd = if (globalUnsync && majorVersion == 3) effectiveData.size else rawTagEnd

        var pos = 10
        // Skip ID3v2.3 / v2.4 extended header if present
        if ((flags and 0x40) != 0 && pos + 4 <= tagEnd) {
            val extSize = if (majorVersion == 4) syncSafeInt(effectiveData, pos) else bigEndianInt(effectiveData, pos) + 4
            if (extSize > 0 && pos + extSize <= tagEnd) {
                pos += extSize
            }
        }
        val lyricsCandidates = mutableListOf<String>()
        val rgCollector = ReplayGainCollector()
        var syltFallback: String? = null
        var coverBytes: ByteArray? = null

        while (pos + 10 <= tagEnd) {
            val frameId = String(effectiveData, pos, 4, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break

            val frameSize = if (majorVersion == 4) {
                val syncSize = syncSafeInt(effectiveData, pos + 4)
                val rawSize = bigEndianInt(effectiveData, pos + 4)
                val syncNext = pos + 10 + syncSize
                val isValidSync = syncSize > 0 && syncNext <= tagEnd &&
                    (syncNext == tagEnd || (syncNext + 4 <= tagEnd && looksLikeFrameId(effectiveData, syncNext)))
                if (isValidSync) {
                    syncSize
                } else if (rawSize > 0 && pos + 10 + rawSize <= effectiveData.size) {
                    rawSize
                } else {
                    syncSize
                }
            } else {
                bigEndianInt(effectiveData, pos + 4)
            }
            if (frameSize <= 0 || pos + 10 + frameSize > effectiveData.size) break

            val frameFlags2 = effectiveData[pos + 9].toInt() and 0xFF
            val rawPayloadStart = pos + 10
            val rawPayloadEnd = rawPayloadStart + frameSize
            pos = rawPayloadEnd

            // Skip compressed/encrypted frames we don't inflate
            val isCompressed = if (majorVersion == 4) (frameFlags2 and 0x08) != 0 else (frameFlags2 and 0x80) != 0
            val isEncrypted = if (majorVersion == 4) (frameFlags2 and 0x04) != 0 else (frameFlags2 and 0x40) != 0
            if (isCompressed || isEncrypted) continue

            val frameUnsync = majorVersion == 4 && (frameFlags2 and 0x02) != 0
            val frameBytes: ByteArray
            var payloadStart: Int
            val payloadEnd: Int
            if (frameUnsync) {
                frameBytes = removeUnsynchronisation(effectiveData, rawPayloadStart, rawPayloadEnd)
                payloadStart = 0
                payloadEnd = frameBytes.size
            } else {
                frameBytes = effectiveData
                payloadStart = rawPayloadStart
                payloadEnd = rawPayloadEnd
            }
            if (majorVersion == 4 && (frameFlags2 and 0x01) != 0) {
                if (payloadStart + 4 > payloadEnd) continue
                payloadStart += 4
            }

            when (frameId) {
                "USLT" -> {
                    parseUsltFrame(frameBytes, payloadStart, payloadEnd)?.let { lyricsCandidates.add(it) }
                }
                "TXXX" -> {
                    val pair = parseTxxxFrame(frameBytes, payloadStart, payloadEnd)
                    if (pair != null) {
                        val descUpper = pair.first.uppercase()
                        if (descUpper.contains("TTML") || descUpper.contains("LYRIC") ||
                            descUpper.contains("ELRC") || descUpper.contains("LRC")
                        ) {
                            lyricsCandidates.add(pair.second)
                        } else if (descUpper.startsWith("REPLAYGAIN_") || descUpper == "R128_TRACK_GAIN") {
                            rgCollector.record(descUpper, pair.second)
                        }
                    }
                }
                "SYLT" -> {
                    if (syltFallback == null) {
                        syltFallback = parseSyltFrame(frameBytes, payloadStart, payloadEnd)
                    }
                }
                "APIC" -> {
                    if (coverBytes == null) {
                        coverBytes = parseApicFrame(frameBytes, payloadStart, payloadEnd)
                    }
                }
            }
        }

        val bestLyrics = pickBestLyrics(lyricsCandidates, syltFallback)
        return TagParseResult(lyrics = bestLyrics, coverBytes = coverBytes, replayGain = rgCollector.build())
    }

    private fun parseUsltFrame(data: ByteArray, start: Int, end: Int): String? {
        if (end - start < 5) return null
        val encoding = data[start].toInt() and 0xFF
        // Skip 1 byte encoding + 3 bytes language
        val descStart = start + 4
        val textStart = skipNullTerminated(data, descStart, end, encoding) ?: return null
        if (textStart >= end) return null
        return decodeId3Text(data, textStart, end - textStart, encoding)
            .removePrefix("\uFEFF")
            .trim('\u0000', ' ', '\r', '\n', '\t')
            .takeIf { it.isNotEmpty() }
    }

    private fun parseTxxxFrame(data: ByteArray, start: Int, end: Int): Pair<String, String>? {
        if (end - start < 2) return null
        val encoding = data[start].toInt() and 0xFF
        val descStart = start + 1
        val textStart = skipNullTerminated(data, descStart, end, encoding) ?: return null
        val termSize = if (encoding == 1 || encoding == 2) 2 else 1
        val descLen = (textStart - termSize - descStart).coerceAtLeast(0)
        val desc = decodeId3Text(data, descStart, descLen, encoding)
            .removePrefix("\uFEFF")
            .trim('\u0000', ' ', '\r', '\n', '\t')
        val value = decodeId3Text(data, textStart, end - textStart, encoding)
            .removePrefix("\uFEFF")
            .trim('\u0000', ' ', '\r', '\n', '\t')
        return if (value.isNotEmpty()) desc to value else null
    }

    private fun parseSyltFrame(data: ByteArray, start: Int, end: Int): String? {
        if (end - start < 7) return null
        val encoding = data[start].toInt() and 0xFF
        val charset = id3Charset(encoding)
        val timestampFormat = data[start + 4].toInt() and 0xFF // 2 = milliseconds
        if (timestampFormat != 2) return null
        // Skip 1 encoding + 3 language + 1 tsFormat + 1 contentType
        var cursor = skipNullTerminated(data, start + 6, end, encoding) ?: return null
        val termSize = if (encoding == 1 || encoding == 2) 2 else 1
        val sb = StringBuilder()

        while (cursor < end) {
            val nextNull = findNullTerminator(data, cursor, end, encoding) ?: break
            val lineText = decodeString(data, cursor, nextNull - cursor, charset).replace("\n", " ").trim()
            val tsPos = nextNull + termSize
            if (tsPos + 4 > end) break
            val ms = bigEndianInt(data, tsPos).toLong() and 0xFFFFFFFFL
            if (lineText.isNotEmpty()) {
                val mins = ms / 60_000L
                val secs = (ms % 60_000L) / 1000L
                val millis = ms % 1000L
                sb.append("[%02d:%02d.%03d]%s\n".format(mins, secs, millis, lineText))
            }
            cursor = tsPos + 4
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun parseApicFrame(data: ByteArray, start: Int, end: Int): ByteArray? {
        if (end - start < 4) return null
        val encoding = data[start].toInt() and 0xFF
        val mimeEnd = findNullTerminator(data, start + 1, end, 0) ?: return null
        val picTypePos = mimeEnd + 1
        if (picTypePos + 1 >= end) return null
        val imgStart = skipNullTerminated(data, picTypePos + 1, end, encoding) ?: return null
        if (imgStart >= end) return null
        return data.copyOfRange(imgStart, end)
    }

    // --- FLAC Metadata Blocks ---
    internal fun parseFlac(data: ByteArray): TagParseResult {
        var pos = 4
        val lyricsCandidates = mutableListOf<String>()
        val rgCollector = ReplayGainCollector()
        var coverBytes: ByteArray? = null

        while (pos + 4 <= data.size) {
            val headerByte = data[pos].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val blockType = headerByte and 0x7F
            val length = ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            val blockStart = pos + 4
            val blockEnd = blockStart + length
            if (blockEnd > data.size) break

            when (blockType) {
                4 -> parseVorbisComments(data, blockStart, blockEnd, lyricsCandidates, rgCollector)
                6 -> if (coverBytes == null) coverBytes = parseFlacPicture(data, blockStart, blockEnd)
            }
            if (isLast) break
            pos = blockEnd
        }

        return TagParseResult(
            lyrics = pickBestLyrics(lyricsCandidates, null),
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
    }

    /**
     * Seeks through FLAC metadata blocks via [FileChannel] skipping oversized `PICTURE` blocks
     * so `VORBIS_COMMENT` tags (e.g. `TTMLLYRIC`) remain readable even when cover art > 16 MB.
     */
    private fun parseFlacFromFileDescriptor(context: Context, uri: Uri): TagParseResult? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                    val fileSize = ch.size()
                    if (fileSize < 8L) return@use null
                    val sigBuf = ByteBuffer.allocate(4)
                    if (ch.read(sigBuf, 0L) < 4) return@use null
                    if (!sigBuf.array().startsWithAscii("fLaC")) return@use null

                    val lyricsCandidates = mutableListOf<String>()
                    val rgCollector = ReplayGainCollector()
                    val hdrBuf = ByteBuffer.allocate(4)
                    var pos = 4L

                    while (pos + 4L <= fileSize) {
                        hdrBuf.clear()
                        if (ch.read(hdrBuf, pos) < 4) break
                        val h = hdrBuf.array()
                        val headerByte = h[0].toInt() and 0xFF
                        val isLast = (headerByte and 0x80) != 0
                        val blockType = headerByte and 0x7F
                        val length = ((h[1].toInt() and 0xFF) shl 16) or
                            ((h[2].toInt() and 0xFF) shl 8) or
                            (h[3].toInt() and 0xFF)
                        val blockStart = pos + 4L
                        val blockEnd = blockStart + length.toLong()
                        if (length < 0 || blockEnd > fileSize) break

                        if (blockType == 4 && length <= 8 * 1024 * 1024) {
                            val blockBuf = ByteBuffer.allocate(length)
                            var readTotal = 0
                            while (readTotal < length) {
                                val r = ch.read(blockBuf, blockStart + readTotal)
                                if (r <= 0) break
                                readTotal += r
                            }
                            if (readTotal == length) {
                                parseVorbisComments(blockBuf.array(), 0, length, lyricsCandidates, rgCollector)
                            }
                        }
                        if (isLast) break
                        pos = blockEnd
                    }

                    TagParseResult(
                        lyrics = pickBestLyrics(lyricsCandidates, null),
                        replayGain = rgCollector.build(),
                    )
                }
            }
        }.getOrNull()
    }

    private fun parseVorbisComments(
        data: ByteArray,
        start: Int,
        end: Int,
        outLyrics: MutableList<String>,
        rgCollector: ReplayGainCollector,
    ) {
        var pos = start
        if (pos + 4 > end) return
        val vendorLen = littleEndianInt(data, pos)
        pos += 4 + vendorLen
        if (pos + 4 > end) return
        val commentCount = littleEndianInt(data, pos)
        pos += 4

        repeat(commentCount.coerceAtLeast(0).coerceAtMost(2000)) {
            if (pos + 4 > end) return
            val len = littleEndianInt(data, pos)
            pos += 4
            if (len < 0 || pos + len > end) return
            val entry = String(data, pos, len, Charsets.UTF_8)
            pos += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase().trim()
                val value = entry.substring(eq + 1).removePrefix("\uFEFF").trim('\u0000', ' ', '\r', '\n', '\t')
                if (value.isNotEmpty()) {
                    if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS" ||
                        key == "TTML" || key == "ELRC" || key.contains("LYRIC") || key.contains("TTML")
                    ) {
                        outLyrics.add(value)
                    } else if (key.startsWith("REPLAYGAIN_") || key == "R128_TRACK_GAIN") {
                        rgCollector.record(key, value)
                    }
                }
            }
        }
    }

    private fun parseFlacPicture(data: ByteArray, start: Int, end: Int): ByteArray? {
        var pos = start
        if (pos + 8 > end) return null
        pos += 4 // picture type
        val mimeLen = bigEndianInt(data, pos)
        if (mimeLen < 0 || pos + 4 + mimeLen > end) return null
        pos += 4 + mimeLen
        if (pos + 4 > end) return null
        val descLen = bigEndianInt(data, pos)
        if (descLen < 0 || pos + 4 + descLen > end) return null
        pos += 4 + descLen
        pos += 16 // width, height, color depth, indexed colors
        if (pos + 4 > end) return null
        val picLen = bigEndianInt(data, pos); pos += 4
        if (picLen <= 0 || pos + picLen > end) return null
        return data.copyOfRange(pos, pos + picLen)
    }

    // --- OGG Vorbis / Opus ---
    private fun parseOggComments(data: ByteArray): TagParseResult {
        val candidates = mutableListOf<String>()
        val rgCollector = ReplayGainCollector()
        val vorbisMarker = "\u0003vorbis".toByteArray(Charsets.ISO_8859_1)
        val opusMarker = "OpusTags".toByteArray(Charsets.ISO_8859_1)

        val vIdx = indexOfBytes(data, vorbisMarker)
        if (vIdx >= 0) {
            parseVorbisComments(data, vIdx + vorbisMarker.size, data.size, candidates, rgCollector)
        } else {
            val oIdx = indexOfBytes(data, opusMarker)
            if (oIdx >= 0) {
                parseVorbisComments(data, oIdx + opusMarker.size, data.size, candidates, rgCollector)
            }
        }
        return TagParseResult(
            lyrics = pickBestLyrics(candidates, null),
            replayGain = rgCollector.build(),
        )
    }

    // --- MP4 / M4A (`moov` -> `udta` -> `meta` -> `ilst`) ---
    private fun parseMp4Atoms(data: ByteArray): TagParseResult {
        val lyricsCandidates = mutableListOf<String>()
        val rgCollector = ReplayGainCollector()
        var coverBytes: ByteArray? = null

        fun walk(start: Int, end: Int, parentName: String = "") {
            var pos = start
            while (pos + 8 <= end) {
                var size = bigEndianInt(data, pos).toLong() and 0xFFFFFFFFL
                val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
                var headerSize = 8
                if (size == 1L) {
                    if (pos + 16 > end) break
                    size = ByteBuffer.wrap(data, pos + 8, 8).order(ByteOrder.BIG_ENDIAN).long
                    headerSize = 16
                } else if (size == 0L) {
                    size = (end - pos).toLong()
                }
                val boxEnd = (pos + size).coerceAtMost(end.toLong()).toInt()
                val contentStart = pos + headerSize
                if (size < headerSize || contentStart > boxEnd) break

                when (type) {
                    "moov", "udta", "ilst" -> walk(contentStart, boxEnd, type)
                    "meta" -> if (contentStart + 4 <= boxEnd) walk(contentStart + 4, boxEnd, type)
                    "\u00A9lyr" -> {
                        extractMp4DataText(data, contentStart, boxEnd)?.let { lyricsCandidates.add(it) }
                    }
                    "covr" -> {
                        if (coverBytes == null) {
                            coverBytes = extractMp4DataBytes(data, contentStart, boxEnd)
                        }
                    }
                    "----" -> {
                        if (parentName == "ilst") {
                            extractMp4FreeformTag(data, contentStart, boxEnd)?.let { (nameUpper, text) ->
                                if (nameUpper.contains("LYRIC") || nameUpper.contains("TTML")) {
                                    lyricsCandidates.add(text)
                                } else if (nameUpper.startsWith("REPLAYGAIN_") || nameUpper == "R128_TRACK_GAIN") {
                                    rgCollector.record(nameUpper, text)
                                }
                            }
                        }
                    }
                }
                pos = boxEnd
            }
        }

        walk(0, data.size)
        return TagParseResult(
            lyrics = pickBestLyrics(lyricsCandidates, null),
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
    }

    /**
     * Seeks through top-level MP4 boxes via [FileChannel] to locate a trailing `moov` atom
     * (common in non-faststart M4A/ALAC files larger than [MAX_SCAN_BYTES]).
     */
    private fun parseMp4FromFileDescriptor(context: Context, uri: Uri): TagParseResult? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                    val fileSize = ch.size()
                    val headerBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
                    var pos = 0L
                    while (pos + 8L <= fileSize) {
                        headerBuf.clear()
                        headerBuf.limit(8)
                        if (ch.read(headerBuf, pos) < 8) break
                        headerBuf.flip()
                        var size = headerBuf.int.toLong() and 0xFFFFFFFFL
                        val typeBytes = ByteArray(4)
                        headerBuf.get(typeBytes)
                        val type = String(typeBytes, Charsets.ISO_8859_1)
                        var headerLen = 8L
                        if (size == 1L) {
                            if (pos + 16L > fileSize) break
                            headerBuf.clear()
                            headerBuf.limit(8)
                            if (ch.read(headerBuf, pos + 8L) < 8) break
                            headerBuf.flip()
                            size = headerBuf.long
                            headerLen = 16L
                        } else if (size == 0L) {
                            size = fileSize - pos
                        }
                        if (size < headerLen || pos + size > fileSize) break
                        if (type == "moov" && size <= MAX_SCAN_BYTES) {
                            val moovBuf = ByteBuffer.allocate(size.toInt())
                            var readTotal = 0
                            while (readTotal < size.toInt()) {
                                val r = ch.read(moovBuf, pos + readTotal)
                                if (r <= 0) break
                                readTotal += r
                            }
                            if (readTotal == size.toInt()) {
                                return@use parseMp4Atoms(moovBuf.array())
                            }
                            return@use null
                        }
                        pos += size
                    }
                    null
                }
            }
        }.getOrNull()
    }

    private fun extractMp4DataText(data: ByteArray, start: Int, end: Int): String? {
        val raw = extractMp4DataBytes(data, start, end) ?: return null
        return String(raw, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
    }

    private fun extractMp4DataBytes(data: ByteArray, start: Int, end: Int): ByteArray? {
        var pos = start
        while (pos + 16 <= end) {
            val size = bigEndianInt(data, pos)
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (size < 16 || pos + size > end) break
            if (type == "data") {
                return data.copyOfRange(pos + 16, pos + size)
            }
            pos += size
        }
        return null
    }

    private fun extractMp4FreeformTag(data: ByteArray, start: Int, end: Int): Pair<String, String>? {
        var pos = start
        var name = ""
        var text: String? = null
        while (pos + 8 <= end) {
            val size = bigEndianInt(data, pos)
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || pos + size > end) break
            when (type) {
                "name" -> if (pos + 12 <= pos + size) {
                    name = String(data, pos + 12, size - 12, Charsets.UTF_8).uppercase()
                }
                "data" -> if (pos + 16 <= pos + size) {
                    text = String(data, pos + 16, size - 16, Charsets.UTF_8).trim()
                }
            }
            pos += size
        }
        return if (!text.isNullOrBlank() && name.isNotBlank()) name to text else null
    }

    /**
     * Prefer richest lyric format when multiple tags exist:
     * TTML XML > Enhanced Word LRC > Word-by-Word LRC > Line-by-Line LRC / SYLT > Plain Text.
     */
    internal fun pickBestLyrics(candidates: List<String>, syltFallback: String?): String? {
        val all = buildList {
            addAll(candidates.map { it.removePrefix("\uFEFF").trim('\u0000', ' ', '\r', '\n', '\t') }.filter { it.isNotEmpty() })
            if (!syltFallback.isNullOrBlank()) add(syltFallback.trim())
        }
        if (all.isEmpty()) return null
        return all.maxByOrNull { text ->
            when {
                LyricFormatParser.isTtmlContent(text) -> 500
                Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""").containsMatchIn(text) -> 400
                Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?][^\]\r\n]+\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]""").containsMatchIn(text) -> 350
                LrcParser.looksLikeLrc(text) -> 250
                else -> 100
            }
        }
    }

    private fun saveCoverToFiles(context: Context, trackId: String, bytes: ByteArray): String? {
        return runCatching {
            val ext = if (bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'N'.code.toByte() &&
                bytes[3] == 'G'.code.toByte()
            ) "png" else "jpg"
            val dir = File(context.filesDir, "covers").apply { mkdirs() }
            val outFile = File(dir, "$trackId.$ext")
            FileOutputStream(outFile).use { it.write(bytes) }
            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    private fun id3Charset(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun findNullTerminator(data: ByteArray, start: Int, end: Int, encoding: Int): Int? {
        val isTwoByte = encoding == 1 || encoding == 2
        var i = start
        while (i < end) {
            if (isTwoByte) {
                if (i + 1 < end && data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i
                i += 2
            } else {
                if (data[i] == 0.toByte()) return i
                i++
            }
        }
        return null
    }

    private fun skipNullTerminated(data: ByteArray, start: Int, end: Int, encoding: Int): Int? {
        val nullPos = findNullTerminator(data, start, end, encoding) ?: return null
        return nullPos + if (encoding == 1 || encoding == 2) 2 else 1
    }

    private fun decodeString(data: ByteArray, offset: Int, length: Int, charset: Charset): String {
        if (length <= 0) return ""
        return String(data, offset, length, charset).removePrefix("\uFEFF")
    }

    private fun decodeId3Text(data: ByteArray, offset: Int, length: Int, encoding: Int): String {
        if (length <= 0) return ""
        return when (encoding) {
            1 -> {
                if (length >= 2 && data[offset] == 0xFF.toByte() && data[offset + 1] == 0xFE.toByte()) {
                    String(data, offset + 2, length - 2, Charsets.UTF_16LE)
                } else if (length >= 2 && data[offset] == 0xFE.toByte() && data[offset + 1] == 0xFF.toByte()) {
                    String(data, offset + 2, length - 2, Charsets.UTF_16BE)
                } else {
                    String(data, offset, length, Charsets.UTF_16LE)
                }
            }
            2 -> String(data, offset, length, Charsets.UTF_16BE)
            3 -> String(data, offset, length, Charsets.UTF_8)
            else -> {
                val hasHighBytes = (offset until (offset + length)).any { (data[it].toInt() and 0x80) != 0 }
                if (hasHighBytes) {
                    val utf8 = String(data, offset, length, Charsets.UTF_8)
                    if (!utf8.contains('\uFFFD')) utf8 else String(data, offset, length, Charsets.ISO_8859_1)
                } else {
                    String(data, offset, length, Charsets.ISO_8859_1)
                }
            }
        }.removePrefix("\uFEFF")
    }

    private fun looksLikeFrameId(data: ByteArray, offset: Int): Boolean {
        if (offset + 4 > data.size) return false
        for (i in 0 until 4) {
            val c = data[offset + i].toInt() and 0xFF
            val isUpperOrDigit = (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code)
            if (!isUpperOrDigit) return false
        }
        return true
    }

    private fun removeUnsynchronisation(data: ByteArray, start: Int, end: Int): ByteArray {
        val out = ByteArrayOutputStream((end - start).coerceAtLeast(0))
        var i = start
        while (i < end) {
            val b = data[i].toInt() and 0xFF
            out.write(b)
            if (b == 0xFF && i + 1 < end && (data[i + 1].toInt() and 0xFF) == 0x00) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    private fun syncSafeInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)
    }

    private fun bigEndianInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun littleEndianInt(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun ByteArray.startsWithAscii(prefix: String): Boolean {
        if (size < prefix.length) return false
        for (i in prefix.indices) {
            if (this[i] != prefix[i].code.toByte()) return false
        }
        return true
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }
}
