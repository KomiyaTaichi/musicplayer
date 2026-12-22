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
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, read-only inspector that extracts real codec, bitrate, sample rate,
 * and bit depth from local audio URIs (fast container header sniffing for FLAC/WAV/DSD/OGG/M4A
 * with MediaExtractor/MediaMetadataRetriever fallback) and caches results in memory.
 */
object AudioQualityInspector {
    private const val HEADER_READ_BYTES = 64 * 1024
    private val cache = ConcurrentHashMap<String, CachedResult>()

    private data class CachedResult(val info: AudioQualityInfo?)

    data class RawAudioSpecs(
        val format: String = "",
        val bitrateKbps: Int = 0,
        val sampleRateHz: Int = 0,
        val bitDepth: Int = 0,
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

    private fun inspectUri(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null,
        existingFormat: String? = null,
        existingBitrateKbps: Int? = null,
        existingSampleRateHz: Int? = null,
        existingBitDepth: Int? = null,
    ): AudioQualityInfo? {
        var displayName: String? = displayNameHint
        var mimeType: String? = null
        var bitrateKbps: Int? = existingBitrateKbps
        var sampleRateHz: Int? = existingSampleRateHz
        var bitDepth: Int? = existingBitDepth
        var codecOverride: String? = existingFormat

        // 1. Fast ContentResolver query (display name, mime type, MediaStore bitrate on API 30+)
        runCatching {
            val cols = buildList {
                add(OpenableColumns.DISPLAY_NAME)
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
            }
        }

        val provisionalCodec = AudioQualityClassifier.normalizeCodecLabel(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
        )
        val isLossless = provisionalCodec in setOf("FLAC", "ALAC", "WAV", "APE", "AIFF", "DSD")
        val needsExtractor = provisionalCodec == null ||
            (isLossless && sampleRateHz == null) ||
            (!isLossless && bitrateKbps == null)

        // 3. MediaExtractor fallback for exact sample rate / bitrate / ALAC / MIME on API 24+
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
                        }
                        if (sampleRateHz == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val sr = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (sr > 0) sampleRateHz = sr
                        }
                        if (bitrateKbps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val bps = format.getInteger(MediaFormat.KEY_BIT_RATE)
                            if (bps > 0) bitrateKbps = bps / 1000
                        }
                        break
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }
        }

        // 4. MediaMetadataRetriever fallback if still missing codec/bitrate/sampleRate/bitDepth
        val stillMissing = (codecOverride == null && mimeType == null) ||
            (isLossless && (sampleRateHz == null || bitDepth == null)) ||
            (!isLossless && bitrateKbps == null)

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

        return AudioQualityClassifier.classify(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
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
                    val bps = (((header[20].toInt() and 0x01) shl 4) or
                        ((header[21].toInt() and 0xF0) ushr 4)) + 1
                    return RawAudioSpecs(
                        format = "FLAC",
                        sampleRateHz = sr.takeIf { it in 8_000..768_000 } ?: 0,
                        bitDepth = bps.takeIf { it in 8..32 } ?: 0,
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
            return RawAudioSpecs(format = "DSD", sampleRateHz = sr, bitDepth = 1)
        }

        // DFF (DSDIFF)
        if (header.startsWithAscii("FRM8") && header.sliceStartsWithAscii(12, "DSD ")) {
            return RawAudioSpecs(format = "DSD", bitDepth = 1)
        }

        // OGG (Opus vs Vorbis)
        if (header.startsWithAscii("OggS")) {
            val isOpus = containsAscii(header, "OpusHead")
            val isVorbis = containsAscii(header, "vorbis")
            return RawAudioSpecs(format = when {
                isOpus -> "OPUS"
                isVorbis -> "OGG"
                else -> "OGG"
            })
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

    private fun containsAscii(data: ByteArray, needle: String): Boolean {
        val bytes = needle.toByteArray(Charsets.ISO_8859_1)
        if (bytes.isEmpty() || data.size < bytes.size) return false
        outer@ for (i in 0..(data.size - bytes.size)) {
            for (j in bytes.indices) {
                if (data[i + j] != bytes[j]) continue@outer
            }
            return true
        }
        return false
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
