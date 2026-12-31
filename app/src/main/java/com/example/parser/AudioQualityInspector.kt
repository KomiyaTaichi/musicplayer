package com.example.parser

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.model.AudioQualityClassifier
import com.example.model.AudioQualityInfo
import com.example.model.TrackItem
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Lightweight, read-only inspector that extracts real codec, bitrate, sample rate,
 * and bit depth from local audio URIs (fast container header sniffing for FLAC/WAV/DSD/OGG/M4A
 * with MediaExtractor/MediaMetadataRetriever fallback) and caches results in memory.
 */
object AudioQualityInspector {
    private const val HEADER_READ_BYTES = 32 * 1024
    private const val MAX_CACHE_ENTRIES = 512
    private val cache: MutableMap<String, CachedResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedResult>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResult>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    private data class CachedResult(val info: AudioQualityInfo?)
    private data class DetailedCachedResult(val details: AudioQualityDetails)

    private val detailedCache: MutableMap<String, DetailedCachedResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, DetailedCachedResult>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailedCachedResult>?): Boolean {
                return size > 128
            }
        }
    )

    data class RawAudioSpecs(
        val format: String = "",
        val bitrateKbps: Int = 0,
        val sampleRateHz: Int = 0,
        val bitDepth: Int = 0,
        val channels: Int = 0,
    )

    data class AudioQualityDetails(
        val info: AudioQualityInfo?,
        val mimeType: String? = null,
        val containerOrFormat: String? = null,
        val sampleRateHz: Int? = null,
        val bitrateKbps: Int? = null,
        val bitDepth: Int? = null,
        val channels: Int? = null,
        val durationMs: Long = 0L,
        val fileSizeBytes: Long = 0L,
        val fileName: String? = null,
    )

    private fun cacheKey(track: TrackItem): String =
        "${track.id}|${track.audioUri.orEmpty()}|${track.audioFormat}|${track.bitrateKbps}|${track.sampleRateHz}|${track.bitDepth}"

    fun getCached(track: TrackItem): AudioQualityInfo? {
        if (AudioQualityClassifier.hasDetailedSpecs(track)) {
            return AudioQualityClassifier.fromTrack(track)
        }
        return cache[cacheKey(track)]?.info ?: AudioQualityClassifier.fromTrack(track)
    }

    fun inspect(context: Context, track: TrackItem): AudioQualityInfo? {
        if (AudioQualityClassifier.hasDetailedSpecs(track)) {
            return AudioQualityClassifier.fromTrack(track)
        }
        val key = cacheKey(track)
        cache[key]?.let { return it.info }

        val uriStr = track.audioUri?.takeIf { it.isNotBlank() }
        val resolved = if (uriStr != null) {
            inspectUri(
                context = context,
                uri = Uri.parse(uriStr),
                existingFormat = track.audioFormat.takeIf { it.isNotBlank() },
                existingBitrateKbps = track.bitrateKbps.takeIf { it > 0 },
                existingSampleRateHz = track.sampleRateHz.takeIf { it > 0 },
                existingBitDepth = track.bitDepth.takeIf { it > 0 },
            )
        } else {
            AudioQualityClassifier.fromTrack(track)
        }

        cache[key] = CachedResult(resolved)
        return resolved
    }

    fun inspectUriSpecs(context: Context, uri: Uri, displayNameHint: String? = null): RawAudioSpecs {
        val info = inspectUri(context, uri, displayNameHint = displayNameHint) ?: return RawAudioSpecs()
        return RawAudioSpecs(
            format = info.codecLabel,
            bitrateKbps = info.bitrateKbps ?: 0,
            sampleRateHz = info.sampleRateHz ?: 0,
            bitDepth = info.bitDepth ?: 0,
        )
    }

    fun inspectDetailed(context: Context, track: TrackItem, fallbackInfo: AudioQualityInfo? = null): AudioQualityDetails {
        val key = cacheKey(track)
        detailedCache[key]?.let { return it.details }

        val uriStr = track.audioUri?.takeIf { it.isNotBlank() }
        val details = if (uriStr != null) {
            inspectUriDetailed(
                context = context,
                uri = Uri.parse(uriStr),
                existingFormat = track.audioFormat.takeIf { it.isNotBlank() } ?: fallbackInfo?.codecLabel,
                existingBitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: fallbackInfo?.bitrateKbps,
                existingSampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: fallbackInfo?.sampleRateHz,
                existingBitDepth = track.bitDepth.takeIf { it > 0 } ?: fallbackInfo?.bitDepth,
                existingChannels = fallbackInfo?.channels,
                requireChannels = true,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        } else {
            val info = fallbackInfo ?: AudioQualityClassifier.fromTrack(track)
            AudioQualityDetails(
                info = info,
                containerOrFormat = track.audioFormat.ifBlank { info?.codecLabel },
                sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: info?.sampleRateHz,
                bitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: info?.bitrateKbps,
                bitDepth = track.bitDepth.takeIf { it > 0 } ?: info?.bitDepth,
                channels = info?.channels,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        }
        detailedCache[key] = DetailedCachedResult(details)
        return details
    }

    /**
     * Inspects a standalone audio [uri] (e.g. a linked external instrumental/original file not
     * present in the library) and caches its detailed format, bitrate, sample rate, bit depth,
     * channels, duration, file size, and display name.
     */
    fun inspectUriDetailed(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null,
    ): AudioQualityDetails {
        val key = "uri|$uri|${displayNameHint.orEmpty()}"
        detailedCache[key]?.let { return it.details }
        val details = inspectUriDetailed(
            context = context,
            uri = uri,
            displayNameHint = displayNameHint,
            requireChannels = true,
            durationMs = 0L,
            fileSizeBytes = 0L,
        )
        detailedCache[key] = DetailedCachedResult(details)
        return details
    }

    private fun inspectUri(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null,
        existingFormat: String? = null,
        existingBitrateKbps: Int? = null,
        existingSampleRateHz: Int? = null,
        existingBitDepth: Int? = null,
    ): AudioQualityInfo? {
        return inspectUriDetailed(
            context = context,
            uri = uri,
            displayNameHint = displayNameHint,
            existingFormat = existingFormat,
            existingBitrateKbps = existingBitrateKbps,
            existingSampleRateHz = existingSampleRateHz,
            existingBitDepth = existingBitDepth,
            existingChannels = null,
            requireChannels = false,
            durationMs = 0L,
            fileSizeBytes = 0L,
        ).info
    }

    private fun inspectUriDetailed(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null,
        existingFormat: String? = null,
        existingBitrateKbps: Int? = null,
        existingSampleRateHz: Int? = null,
        existingBitDepth: Int? = null,
        existingChannels: Int? = null,
        requireChannels: Boolean = false,
        durationMs: Long = 0L,
        fileSizeBytes: Long = 0L,
    ): AudioQualityDetails {
        var displayName: String? = displayNameHint
        var mimeType: String? = null
        var bitrateKbps: Int? = existingBitrateKbps
        var sampleRateHz: Int? = existingSampleRateHz
        var bitDepth: Int? = existingBitDepth
        var channels: Int? = existingChannels
        var codecOverride: String? = existingFormat
        var resolvedDurationMs: Long = durationMs
        var resolvedFileSizeBytes: Long = fileSizeBytes

        // 1. Fast ContentResolver query (display name, file size, mime type, MediaStore bitrate on API 30+)
        runCatching {
            val cols = buildList {
                add(OpenableColumns.DISPLAY_NAME)
                if (resolvedFileSizeBytes <= 0L) {
                    add(OpenableColumns.SIZE)
                }
                if (uri.scheme == "content") {
                    add(MediaStore.MediaColumns.MIME_TYPE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                        uri.authority == MediaStore.AUTHORITY
                    ) {
                        add(MediaStore.Audio.Media.BITRATE)
                    }
                }
            }.toTypedArray()

            context.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (resolvedFileSizeBytes <= 0L) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            val sizeVal = cursor.getLong(sizeIdx)
                            if (sizeVal > 0L) resolvedFileSizeBytes = sizeVal
                        }
                    }
                    val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) {
                        mimeType = cursor.getString(mimeIdx)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val brIdx = cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                        if (brIdx >= 0 && !cursor.isNull(brIdx)) {
                            val bps = cursor.getInt(brIdx)
                            if (bps > 0 && bitrateKbps == null) {
                                bitrateKbps = bps / 1000
                            }
                        }
                    }
                }
            }
        }
        if (mimeType == null) {
            mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        }

        // 2. Fast container header probe (first 64 KB) for exact FLAC / WAV / DSD / OGG / ALAC info
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = readUpTo(stream, HEADER_READ_BYTES)
                val parsed = parseContainerHeader(header)
                if (parsed.format.isNotEmpty()) codecOverride = parsed.format
                if (parsed.sampleRateHz > 0 && sampleRateHz == null) sampleRateHz = parsed.sampleRateHz
                if (parsed.bitDepth > 0 && bitDepth == null) bitDepth = parsed.bitDepth
                if (parsed.bitrateKbps > 0 && bitrateKbps == null) bitrateKbps = parsed.bitrateKbps
                if (parsed.channels > 0 && channels == null) channels = parsed.channels
            }
        }

        val provisionalCodec = AudioQualityClassifier.normalizeCodecLabel(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
        )
        val isLossless = provisionalCodec in setOf("FLAC", "ALAC", "WAV", "APE", "AIFF", "DSD")
        val needsExtractor = provisionalCodec == null ||
            (isLossless && sampleRateHz == null) ||
            (!isLossless && bitrateKbps == null) ||
            (requireChannels && channels == null) ||
            (requireChannels && sampleRateHz == null) ||
            (requireChannels && bitrateKbps == null) ||
            (requireChannels && resolvedDurationMs <= 0L)

        // 3. MediaExtractor fallback for exact sample rate / bitrate / channels / ALAC / MIME on API 24+
        if (needsExtractor) {
            runCatching {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, uri, null)
                    for (i in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(i)
                        val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                        if (!trackMime.startsWith("audio/", ignoreCase = true)) continue
                        if (codecOverride == null || codecOverride == "M4A") {
                            if (trackMime.contains("alac", ignoreCase = true)) {
                                codecOverride = "ALAC"
                            } else if (mimeType == null) {
                                mimeType = trackMime
                            }
                        } else if (mimeType == null) {
                            mimeType = trackMime
                        }
                        if (sampleRateHz == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val sr = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (sr > 0) sampleRateHz = sr
                        }
                        if (bitrateKbps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val bps = format.getInteger(MediaFormat.KEY_BIT_RATE)
                            if (bps > 0) bitrateKbps = bps / 1000
                        }
                        if (channels == null && format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            val ch = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (ch > 0) channels = ch
                        }
                        if (resolvedDurationMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            val durUs = format.getLong(MediaFormat.KEY_DURATION)
                            if (durUs > 0L) resolvedDurationMs = durUs / 1000L
                        }
                        break
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }
        }

        // 4. MediaMetadataRetriever fallback if still missing codec/bitrate/sampleRate/bitDepth/duration
        val stillMissing = (codecOverride == null && mimeType == null) ||
            (isLossless && (sampleRateHz == null || bitDepth == null)) ||
            (!isLossless && bitrateKbps == null) ||
            (requireChannels && (bitrateKbps == null || sampleRateHz == null || mimeType == null || resolvedDurationMs <= 0L))

        if (stillMissing) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    if (mimeType == null) {
                        mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    }
                    if (bitrateKbps == null) {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                            ?.toIntOrNull()
                            ?.takeIf { it > 0 }
                            ?.let { bitrateKbps = it / 1000 }
                    }
                    if (resolvedDurationMs <= 0L) {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                            ?.let { resolvedDurationMs = it }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (sampleRateHz == null) {
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                                ?.toIntOrNull()
                                ?.takeIf { it > 0 }
                                ?.let { sampleRateHz = it }
                        }
                        if (bitDepth == null) {
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                                ?.toIntOrNull()
                                ?.takeIf { it > 0 }
                                ?.let { bitDepth = it }
                        }
                    }
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }

        // Estimate bitrate for lossless PCM/FLAC if still unavailable and size+duration are known
        if (requireChannels && bitrateKbps == null && resolvedFileSizeBytes > 0L && resolvedDurationMs > 0L) {
            val est = ((resolvedFileSizeBytes * 8L) / resolvedDurationMs).toInt()
            if (est > 0) bitrateKbps = est
        }

        val info = AudioQualityClassifier.classify(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channels = channels,
        )
        return AudioQualityDetails(
            info = info,
            mimeType = mimeType,
            containerOrFormat = codecOverride ?: info?.codecLabel,
            sampleRateHz = sampleRateHz,
            bitrateKbps = bitrateKbps,
            bitDepth = bitDepth,
            channels = channels,
            durationMs = resolvedDurationMs,
            fileSizeBytes = resolvedFileSizeBytes,
            fileName = displayName,
        )
    }

    /**
     * Parses raw container header bytes directly (pure Kotlin, safe to unit test).
     */
    internal fun parseContainerHeader(header: ByteArray): RawAudioSpecs {
        if (header.size < 12) return RawAudioSpecs()

        // FLAC STREAMINFO block (offset 4: block header, offset 8..41: 34-byte STREAMINFO)
        if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
            header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
        ) {
            if (header.size >= 26) {
                val blockType = header[4].toInt() and 0x7F
                if (blockType == 0) {
                    // Bytes 18..20: sample rate (20 bits)
                    // Byte 20 bit 0..2: channels-1 (3 bits)
                    // Byte 20 bit 3..4 + Byte 21 bits 4..7: bits per sample - 1 (5 bits)
                    val sr = ((header[18].toInt() and 0xFF) shl 12) or
                        ((header[19].toInt() and 0xFF) shl 4) or
                        ((header[20].toInt() and 0xF0) ushr 4)
                    val ch = ((header[20].toInt() and 0x0E) ushr 1) + 1
                    val bps = (((header[20].toInt() and 0x01) shl 4) or
                        ((header[21].toInt() and 0xF0) ushr 4)) + 1
                    return RawAudioSpecs(
                        format = "FLAC",
                        sampleRateHz = sr.takeIf { it in 8_000..768_000 } ?: 0,
                        bitDepth = bps.takeIf { it in 8..32 } ?: 0,
                        channels = ch.takeIf { it in 1..16 } ?: 0,
                    )
                }
            }
            return RawAudioSpecs(format = "FLAC")
        }

        // WAV RIFF....WAVE fmt chunk
        if (header.startsWithAscii("RIFF") && header.sliceStartsWithAscii(8, "WAVE")) {
            var pos = 12
            while (pos + 8 <= header.size) {
                val chunkId = String(header, pos, 4, Charsets.ISO_8859_1)
                val chunkSize = ByteBuffer.wrap(header, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                if (chunkSize < 0) break
                if (chunkId == "fmt " && pos + 24 <= header.size) {
                    val buf = ByteBuffer.wrap(header, pos + 8, 16).order(ByteOrder.LITTLE_ENDIAN)
                    buf.short // audioFormat
                    val channels = buf.short.toInt() and 0xFFFF
                    val sampleRate = buf.int
                    val byteRate = buf.int
                    buf.short // blockAlign
                    val bitsPerSample = buf.short.toInt() and 0xFFFF
                    val kbps = if (byteRate > 0) (byteRate * 8) / 1000 else {
                        (sampleRate * channels * bitsPerSample) / 1000
                    }
                    return RawAudioSpecs(
                        format = "WAV",
                        bitrateKbps = kbps.coerceAtLeast(0),
                        sampleRateHz = sampleRate.takeIf { it in 8_000..768_000 } ?: 0,
                        bitDepth = bitsPerSample.takeIf { it in 8..64 } ?: 0,
                        channels = channels.takeIf { it in 1..32 } ?: 0,
                    )
                }
                val next = pos + 8 + chunkSize + (chunkSize and 1)
                if (next <= pos) break
                pos = next
            }
            return RawAudioSpecs(format = "WAV")
        }

        // DSF (DSD Stream File)
        if (header.startsWithAscii("DSD ")) {
            val sr = if (header.size >= 60 && header.sliceStartsWithAscii(28, "fmt ")) {
                ByteBuffer.wrap(header, 56, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceAtLeast(0)
            } else 0
            val ch = if (header.size >= 56 && header.sliceStartsWithAscii(28, "fmt ")) {
                ByteBuffer.wrap(header, 52, 4).order(ByteOrder.LITTLE_ENDIAN).int.takeIf { it in 1..16 } ?: 0
            } else 0
            return RawAudioSpecs(format = "DSD", sampleRateHz = sr, bitDepth = 1, channels = ch)
        }

        // DFF (DSDIFF)
        if (header.startsWithAscii("FRM8") && header.sliceStartsWithAscii(12, "DSD ")) {
            return RawAudioSpecs(format = "DSD", bitDepth = 1)
        }

        // OGG (Opus vs Vorbis)
        if (header.startsWithAscii("OggS")) {
            val opusIdx = indexOfAscii(header, "OpusHead")
            val vorbisIdx = indexOfAscii(header, "\u0001vorbis")
            val isOpus = opusIdx >= 0
            val isVorbis = vorbisIdx >= 0
            val ch = when {
                isOpus && opusIdx + 9 < header.size -> header[opusIdx + 9].toInt() and 0xFF
                isVorbis && vorbisIdx + 11 < header.size -> header[vorbisIdx + 11].toInt() and 0xFF
                else -> 0
            }.takeIf { it in 1..16 } ?: 0
            val sr = when {
                isOpus -> 48_000
                isVorbis && vorbisIdx + 16 <= header.size ->
                    ByteBuffer.wrap(header, vorbisIdx + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int.takeIf { it in 8_000..384_000 } ?: 0
                else -> 0
            }
            return RawAudioSpecs(
                format = if (isOpus) "OPUS" else "OGG",
                sampleRateHz = sr,
                channels = ch,
            )
        }

        // MP4 / M4A: distinguish ALAC when "alac" atom appears in header
        if (header.sliceStartsWithAscii(4, "ftyp")) {
            return if (containsAscii(header, "alac")) {
                RawAudioSpecs(format = "ALAC")
            } else {
                RawAudioSpecs(format = "M4A")
            }
        }

        // Monkey's Audio (APE)
        if (header.startsWithAscii("MAC ")) {
            return RawAudioSpecs(format = "APE")
        }

        // ID3 / MP3
        if (header.startsWithAscii("ID3")) {
            return RawAudioSpecs(format = "MP3")
        }

        return RawAudioSpecs()
    }

    private fun ByteArray.startsWithAscii(prefix: String): Boolean = sliceStartsWithAscii(0, prefix)

    private fun ByteArray.sliceStartsWithAscii(offset: Int, prefix: String): Boolean {
        if (offset < 0 || offset + prefix.length > size) return false
        for (i in prefix.indices) {
            if (this[offset + i] != prefix[i].code.toByte()) return false
        }
        return true
    }

    private fun containsAscii(data: ByteArray, needle: String): Boolean = indexOfAscii(data, needle) >= 0

    private fun indexOfAscii(data: ByteArray, needle: String): Int {
        val bytes = needle.toByteArray(Charsets.ISO_8859_1)
        if (bytes.isEmpty() || data.size < bytes.size) return -1
        outer@ for (i in 0..(data.size - bytes.size)) {
            for (j in bytes.indices) {
                if (data[i + j] != bytes[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readUpTo(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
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
