package com.example.parser

import android.content.Context
import android.media.AudioFormat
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
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Lightweight, read-only inspector that extracts real codec, bitrate, sample rate,
 * bit depth, and channels from local audio URIs (seekable FileChannel container probing
 * for FLAC/WAV/RF64/AIFF/DSD/OGG/MP3/APE/WV/MP4/ALAC with MediaExtractor and
 * MediaMetadataRetriever fallbacks) and caches results in memory.
 */
object AudioQualityInspector {
    private const val HEADER_READ_BYTES = 32 * 1024
    private const val MAX_MOOV_READ_BYTES = 4 * 1024 * 1024
    private const val MAX_CACHE_ENTRIES = 512
    private const val INCOMPLETE_CACHE_TTL_MS = 30_000L

    private val losslessFormats = setOf("FLAC", "ALAC", "WAV", "APE", "AIFF", "DSD", "WV", "TAK")

    private val cache: MutableMap<String, CachedResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedResult>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResult>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    private data class CachedResult(
        val info: AudioQualityInfo?,
        val complete: Boolean,
        val cachedAtMs: Long,
    )

    private data class DetailedCachedResult(
        val details: AudioQualityDetails,
        val complete: Boolean,
        val cachedAtMs: Long,
    )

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
        val durationMs: Long = 0L,
        val payloadBytes: Long = 0L,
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

    private fun isEntryFresh(complete: Boolean, cachedAtMs: Long): Boolean =
        complete || (System.currentTimeMillis() - cachedAtMs) < INCOMPLETE_CACHE_TTL_MS

    fun hasCompleteCached(track: TrackItem): Boolean {
        if (AudioQualityClassifier.hasDetailedSpecs(track)) return true
        val entry = cache[cacheKey(track)] ?: return false
        return entry.complete
    }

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
        cache[key]?.let { cached ->
            if (isEntryFresh(cached.complete, cached.cachedAtMs)) {
                return cached.info
            }
        }

        val uriStr = track.audioUri?.takeIf { it.isNotBlank() }
        val resolved = if (uriStr != null) {
            inspectUri(
                context = context,
                uri = Uri.parse(uriStr),
                existingFormat = track.audioFormat.takeIf { it.isNotBlank() },
                existingBitrateKbps = track.bitrateKbps.takeIf { it > 0 },
                existingSampleRateHz = track.sampleRateHz.takeIf { it > 0 },
                existingBitDepth = track.bitDepth.takeIf { it > 0 },
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        } else {
            AudioQualityClassifier.fromTrack(track)
        }

        cache[key] = CachedResult(
            info = resolved,
            complete = AudioQualityClassifier.hasDetailedSpecs(resolved),
            cachedAtMs = System.currentTimeMillis(),
        )
        return resolved
    }

    fun inspectUriSpecs(context: Context, uri: Uri, displayNameHint: String? = null): RawAudioSpecs {
        val details = inspectUriDetailed(
            context = context,
            uri = uri,
            displayNameHint = displayNameHint,
            requireChannels = true,
        )
        val info = details.info ?: return RawAudioSpecs(
            format = details.containerOrFormat.orEmpty(),
            bitrateKbps = details.bitrateKbps ?: 0,
            sampleRateHz = details.sampleRateHz ?: 0,
            bitDepth = details.bitDepth ?: 0,
            channels = details.channels ?: 0,
            durationMs = details.durationMs,
        )
        return RawAudioSpecs(
            format = info.codecLabel,
            bitrateKbps = info.bitrateKbps ?: details.bitrateKbps ?: 0,
            sampleRateHz = info.sampleRateHz ?: details.sampleRateHz ?: 0,
            bitDepth = info.bitDepth ?: details.bitDepth ?: 0,
            channels = info.channels ?: details.channels ?: 0,
            durationMs = details.durationMs,
        )
    }

    fun inspectDetailed(context: Context, track: TrackItem, fallbackInfo: AudioQualityInfo? = null): AudioQualityDetails {
        val key = cacheKey(track)
        detailedCache[key]?.let { cached ->
            if (isEntryFresh(cached.complete, cached.cachedAtMs)) {
                return cached.details
            }
        }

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
        val complete = AudioQualityClassifier.hasDetailedSpecs(details.info) &&
            details.channels != null && details.channels > 0
        detailedCache[key] = DetailedCachedResult(details, complete, System.currentTimeMillis())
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
        detailedCache[key]?.let { cached ->
            if (isEntryFresh(cached.complete, cached.cachedAtMs)) {
                return cached.details
            }
        }
        val details = inspectUriDetailed(
            context = context,
            uri = uri,
            displayNameHint = displayNameHint,
            requireChannels = true,
            durationMs = 0L,
            fileSizeBytes = 0L,
        )
        val complete = AudioQualityClassifier.hasDetailedSpecs(details.info) &&
            details.channels != null && details.channels > 0
        detailedCache[key] = DetailedCachedResult(details, complete, System.currentTimeMillis())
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
        durationMs: Long = 0L,
        fileSizeBytes: Long = 0L,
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
            durationMs = durationMs,
            fileSizeBytes = fileSizeBytes,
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
        var payloadBytes: Long = 0L

        // 1. Fast ContentResolver / File metadata query
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists()) {
                if (displayName.isNullOrBlank()) displayName = file.name
                if (resolvedFileSizeBytes <= 0L) {
                    val len = file.length()
                    if (len > 0L) resolvedFileSizeBytes = len
                }
            }
        } else {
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
        }
        if (mimeType == null) {
            mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        }

        // 2. Seekable container probe (handles large ID3v2 tags, trailing MP4 moov atoms,
        //    RF64/WAV chunks past 32 KB, FLAC totalSamples, AIFF/DSF/DFF/APE/WV/OGG/MP3)
        var channelProbed = false
        val probedSpecs = probeContainerFromUri(context, uri) { sizeFromChannel ->
            channelProbed = true
            if (resolvedFileSizeBytes <= 0L && sizeFromChannel > 0L) {
                resolvedFileSizeBytes = sizeFromChannel
            }
        } ?: if (!channelProbed) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    parseContainerHeader(readUpTo(stream, HEADER_READ_BYTES))
                }
            }.getOrNull()
        } else {
            null
        }

        if (probedSpecs != null) {
            val existingNorm = AudioQualityClassifier.normalizeCodecLabel(codecOverride, displayName)
            val existingIsLossless = existingNorm in losslessFormats
            val shouldOverrideFormat = probedSpecs.format.isNotEmpty() &&
                !(existingIsLossless && (probedSpecs.format == "MP3" || probedSpecs.format == "M4A"))
            if (shouldOverrideFormat) {
                codecOverride = probedSpecs.format
            }
            if (probedSpecs.sampleRateHz > 0 && sampleRateHz == null) sampleRateHz = probedSpecs.sampleRateHz
            if (probedSpecs.bitDepth > 0 && bitDepth == null) bitDepth = probedSpecs.bitDepth
            if (probedSpecs.bitrateKbps > 0 && bitrateKbps == null) bitrateKbps = probedSpecs.bitrateKbps
            if (probedSpecs.channels > 0 && channels == null) channels = probedSpecs.channels
            if (probedSpecs.durationMs > 0L && resolvedDurationMs <= 0L) resolvedDurationMs = probedSpecs.durationMs
            if (probedSpecs.payloadBytes > 0L) payloadBytes = probedSpecs.payloadBytes
        }

        val provisionalCodec = AudioQualityClassifier.normalizeCodecLabel(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
        )
        val isLossless = provisionalCodec in losslessFormats
        val canEstimateBitrate = (payloadBytes > 0L || resolvedFileSizeBytes > 0L) && resolvedDurationMs > 0L
        val needsExtractor = provisionalCodec == null ||
            (isLossless && (sampleRateHz == null || bitDepth == null)) ||
            (!isLossless && sampleRateHz == null) ||
            (bitrateKbps == null && !canEstimateBitrate) ||
            (requireChannels && (channels == null || sampleRateHz == null || bitrateKbps == null || resolvedDurationMs <= 0L))

        // 3. MediaExtractor fallback for exact sample rate / bit depth / bitrate / channels / ALAC / MIME
        if (needsExtractor) {
            runCatching {
                val extractor = MediaExtractor()
                try {
                    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                        extractor.setDataSource(uri.path!!)
                    } else {
                        extractor.setDataSource(context, uri, null)
                    }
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
                        if (trackMime.contains("alac", ignoreCase = true) && format.containsKey("csd-0")) {
                            format.getByteBuffer("csd-0")?.let { csd ->
                                val rem = csd.remaining()
                                if (rem > 0 && rem <= 4096) {
                                    val csdBytes = ByteArray(rem)
                                    csd.duplicate().get(csdBytes)
                                    parseAlacConfigFromBytes(csdBytes)?.let { alacSpecs ->
                                        if (bitDepth == null && alacSpecs.bitDepth > 0) bitDepth = alacSpecs.bitDepth
                                        if (sampleRateHz == null && alacSpecs.sampleRateHz > 0) sampleRateHz = alacSpecs.sampleRateHz
                                        if (channels == null && alacSpecs.channels > 0) channels = alacSpecs.channels
                                        if (bitrateKbps == null && alacSpecs.bitrateKbps > 0) bitrateKbps = alacSpecs.bitrateKbps
                                    }
                                }
                            }
                        }
                        if (bitDepth == null && format.containsKey("bits-per-sample")) {
                            val bps = runCatching { format.getInteger("bits-per-sample") }.getOrDefault(0)
                            if (bps in 8..64) bitDepth = bps
                        }
                        if (bitDepth == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            val enc = runCatching { format.getInteger(MediaFormat.KEY_PCM_ENCODING) }.getOrDefault(-1)
                            bitDepth = pcmEncodingToBitDepth(enc)
                        }
                        if (sampleRateHz == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val sr = runCatching { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(0)
                            if (sr > 0) sampleRateHz = sr
                        }
                        if (bitrateKbps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val bps = runCatching { format.getInteger(MediaFormat.KEY_BIT_RATE) }.getOrDefault(0)
                            if (bps > 0) bitrateKbps = bps / 1000
                        }
                        if (channels == null && format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            val ch = runCatching { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(0)
                            if (ch > 0) channels = ch
                        }
                        if (resolvedDurationMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            val durUs = runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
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
        val effectiveCodec = AudioQualityClassifier.normalizeCodecLabel(
            rawFormat = codecOverride ?: mimeType,
            displayName = displayName,
        )
        val effectiveIsLossless = effectiveCodec in losslessFormats
        val canEstimateNow = (payloadBytes > 0L || resolvedFileSizeBytes > 0L) && resolvedDurationMs > 0L
        val stillMissing = (codecOverride == null && mimeType == null) ||
            (effectiveIsLossless && (sampleRateHz == null || bitDepth == null)) ||
            (!effectiveIsLossless && sampleRateHz == null) ||
            (bitrateKbps == null && !canEstimateNow) ||
            (requireChannels && (bitrateKbps == null || sampleRateHz == null || mimeType == null || resolvedDurationMs <= 0L))

        if (stillMissing) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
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

        // Compute uncompressed PCM/DSD bitrate or estimate from audio payload / file size + duration
        if (bitrateKbps == null) {
            val sr = sampleRateHz ?: 0
            val ch = channels ?: 0
            val bd = bitDepth ?: 0
            val isUncompressed = effectiveCodec in setOf("WAV", "AIFF", "DSD")
            if (isUncompressed && sr > 0 && ch > 0 && bd > 0) {
                val pcmKbps = ((sr.toLong() * ch.toLong() * bd.toLong()) / 1000L).toInt()
                if (pcmKbps > 0) bitrateKbps = pcmKbps
            } else if (resolvedDurationMs > 0L) {
                val bytesForEstimate = if (payloadBytes > 0L) payloadBytes else resolvedFileSizeBytes
                if (bytesForEstimate > 0L) {
                    val est = ((bytesForEstimate * 8L) / resolvedDurationMs).toInt()
                    if (est > 0) bitrateKbps = est
                }
            }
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

    private fun probeContainerFromUri(
        context: Context,
        uri: Uri,
        onFileSize: (Long) -> Unit,
    ): RawAudioSpecs? {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (file.isFile && file.canRead()) {
                return runCatching {
                    FileInputStream(file).use { fis ->
                        val ch = fis.channel
                        val size = ch.size()
                        onFileSize(size)
                        parseContainerFromChannel(ch, size)
                    }
                }.getOrNull()
            }
        }
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val ch = fis.channel
                    val size = ch.size()
                    if (size <= 0L) return@use null
                    onFileSize(size)
                    parseContainerFromChannel(ch, size)
                }
            }
        }.getOrNull()
    }

    private fun parseContainerFromChannel(ch: FileChannel, fileSize: Long): RawAudioSpecs? {
        if (fileSize < 12L) return null
        val sig = readChannelBytes(ch, 0L, minOf(16L, fileSize).toInt()) ?: return null
        var baseOffset = 0L
        var hadLeadingId3 = false
        if (sig.startsWithAscii("ID3") && sig.size >= 10) {
            hadLeadingId3 = true
            val id3Size = syncSafeInt(sig, 6).toLong()
            val hasFooter = (sig[5].toInt() and 0x10) != 0
            val afterId3 = 10L + id3Size + if (hasFooter) 10L else 0L
            if (afterId3 in 10L until fileSize) {
                baseOffset = afterId3
            }
        }

        val head = readChannelBytes(ch, baseOffset, minOf(16L, fileSize - baseOffset).toInt()) ?: return null
        return when {
            head.startsWithAscii("fLaC") -> parseFlacFromChannel(ch, baseOffset, fileSize)
            (head.startsWithAscii("RIFF") || head.startsWithAscii("RF64")) && head.sliceStartsWithAscii(8, "WAVE") ->
                parseWavFromChannel(ch, baseOffset, fileSize)
            head.startsWithAscii("FORM") && (head.sliceStartsWithAscii(8, "AIFF") || head.sliceStartsWithAscii(8, "AIFC")) ->
                parseAiffFromChannel(ch, baseOffset, fileSize)
            head.startsWithAscii("DSD ") -> {
                val dsfHead = readChannelBytes(ch, baseOffset, minOf(92L, fileSize - baseOffset).toInt()) ?: head
                parseDsfHeader(dsfHead, 0)
            }
            head.startsWithAscii("FRM8") && head.sliceStartsWithAscii(12, "DSD ") ->
                parseDffFromChannel(ch, baseOffset, fileSize)
            head.startsWithAscii("OggS") -> {
                val oggHead = readChannelBytes(ch, baseOffset, minOf(HEADER_READ_BYTES.toLong(), fileSize - baseOffset).toInt()) ?: head
                parseContainerHeader(oggHead)
            }
            sig.sliceStartsWithAscii(4, "ftyp") -> parseMp4FromChannel(ch, fileSize)
            head.startsWithAscii("MAC ") -> {
                val apeHead = readChannelBytes(ch, baseOffset, minOf(128L, fileSize - baseOffset).toInt()) ?: head
                parseApeHeader(apeHead, 0)
            }
            head.startsWithAscii("wvpk") -> {
                val wvHead = readChannelBytes(ch, baseOffset, minOf(64L, fileSize - baseOffset).toInt()) ?: head
                parseWavPackHeader(wvHead, 0)
            }
            else -> {
                // Check for MP3 audio frame sync after optional ID3v2 header
                val probe = readChannelBytes(ch, baseOffset, minOf(HEADER_READ_BYTES.toLong(), fileSize - baseOffset).toInt())
                if (probe != null) {
                    val audioBytes = (fileSize - baseOffset).coerceAtLeast(0L)
                    parseMp3FrameHeader(probe, 0, audioBytes)
                        ?: if (hadLeadingId3) RawAudioSpecs(format = "MP3", payloadBytes = audioBytes) else null
                } else if (hadLeadingId3) {
                    RawAudioSpecs(format = "MP3")
                } else {
                    null
                }
            }
        }
    }

    private fun parseFlacFromChannel(ch: FileChannel, baseOffset: Long, fileSize: Long): RawAudioSpecs {
        var pos = baseOffset + 4L
        var sampleRate = 0
        var channels = 0
        var bitDepth = 0
        var totalSamples = 0L
        var metadataEnd = baseOffset + 4L
        var blockCount = 0
        while (pos + 4L <= fileSize && blockCount < 64) {
            val blkHdr = readChannelBytes(ch, pos, 4) ?: break
            val isLast = (blkHdr[0].toInt() and 0x80) != 0
            val blockType = blkHdr[0].toInt() and 0x7F
            val blockLen = ((blkHdr[1].toInt() and 0xFF) shl 16) or
                ((blkHdr[2].toInt() and 0xFF) shl 8) or
                (blkHdr[3].toInt() and 0xFF)
            pos += 4L
            if (blockType == 0 && blockLen >= 18 && pos + 18L <= fileSize) {
                val si = readChannelBytes(ch, pos, 18)
                if (si != null) {
                    val sr = ((si[10].toInt() and 0xFF) shl 12) or
                        ((si[11].toInt() and 0xFF) shl 4) or
                        ((si[12].toInt() and 0xF0) ushr 4)
                    val chCount = ((si[12].toInt() and 0x0E) ushr 1) + 1
                    val bps = (((si[12].toInt() and 0x01) shl 4) or
                        ((si[13].toInt() and 0xF0) ushr 4)) + 1
                    val ts = ((si[13].toLong() and 0x0FL) shl 32) or
                        ((si[14].toLong() and 0xFFL) shl 24) or
                        ((si[15].toLong() and 0xFFL) shl 16) or
                        ((si[16].toLong() and 0xFFL) shl 8) or
                        (si[17].toLong() and 0xFFL)
                    if (sr in 8_000..768_000) sampleRate = sr
                    if (chCount in 1..16) channels = chCount
                    if (bps in 8..32) bitDepth = bps
                    if (ts > 0L) totalSamples = ts
                }
            }
            pos += blockLen.toLong()
            metadataEnd = pos
            blockCount++
            if (isLast) break
        }
        val durationMs = if (sampleRate > 0 && totalSamples > 0L) (totalSamples * 1000L) / sampleRate else 0L
        val payloadBytes = if (metadataEnd in baseOffset until fileSize) fileSize - metadataEnd else 0L
        val estKbps = if (payloadBytes > 0L && durationMs > 0L) ((payloadBytes * 8L) / durationMs).toInt() else 0
        return RawAudioSpecs(
            format = "FLAC",
            bitrateKbps = estKbps.coerceAtLeast(0),
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
            durationMs = durationMs,
            payloadBytes = payloadBytes,
        )
    }

    private fun parseWavFromChannel(ch: FileChannel, baseOffset: Long, fileSize: Long): RawAudioSpecs {
        var pos = baseOffset + 12L
        var sampleRate = 0
        var channels = 0
        var bitDepth = 0
        var byteRate = 0L
        var dataSize = 0L
        var ds64DataSize = 0L
        var chunks = 0
        while (pos + 8L <= fileSize && chunks < 128) {
            val hdr = readChannelBytes(ch, pos, 8) ?: break
            val chunkId = String(hdr, 0, 4, Charsets.ISO_8859_1)
            val chunkSizeRaw = ByteBuffer.wrap(hdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            val actualSize = if (chunkId == "data" && chunkSizeRaw == 0xFFFFFFFFL && ds64DataSize > 0L) {
                ds64DataSize
            } else {
                chunkSizeRaw
            }
            when (chunkId) {
                "ds64" -> if (chunkSizeRaw >= 16L && pos + 24L <= fileSize) {
                    readChannelBytes(ch, pos + 8L, 16)?.let { ds ->
                        ds64DataSize = ByteBuffer.wrap(ds, 8, 8).order(ByteOrder.LITTLE_ENDIAN).long.coerceAtLeast(0L)
                    }
                }
                "fmt " -> if (chunkSizeRaw >= 16L && pos + 24L <= fileSize) {
                    val toRead = minOf(chunkSizeRaw, 40L, fileSize - (pos + 8L)).toInt()
                    readChannelBytes(ch, pos + 8L, toRead)?.let { fmt ->
                        val parsed = parseWavFmtBytes(fmt)
                        sampleRate = parsed.sampleRateHz
                        channels = parsed.channels
                        bitDepth = parsed.bitDepth
                        byteRate = parsed.bitrateKbps.toLong() * 1000L / 8L
                    }
                }
                "data" -> dataSize = actualSize
            }
            if (sampleRate > 0 && dataSize > 0L) break
            val next = pos + 8L + actualSize + (actualSize and 1L)
            if (next <= pos || next > fileSize) break
            pos = next
            chunks++
        }
        val kbps = when {
            byteRate > 0L -> ((byteRate * 8L) / 1000L).toInt()
            sampleRate > 0 && channels > 0 && bitDepth > 0 -> ((sampleRate.toLong() * channels * bitDepth) / 1000L).toInt()
            else -> 0
        }
        val durationMs = if (dataSize > 0L && byteRate > 0L) (dataSize * 1000L) / byteRate else 0L
        return RawAudioSpecs(
            format = "WAV",
            bitrateKbps = kbps.coerceAtLeast(0),
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
            durationMs = durationMs,
            payloadBytes = dataSize,
        )
    }

    private fun parseAiffFromChannel(ch: FileChannel, baseOffset: Long, fileSize: Long): RawAudioSpecs {
        var pos = baseOffset + 12L
        var chunks = 0
        while (pos + 8L <= fileSize && chunks < 64) {
            val hdr = readChannelBytes(ch, pos, 8) ?: break
            val chunkId = String(hdr, 0, 4, Charsets.ISO_8859_1)
            val chunkSize = ByteBuffer.wrap(hdr, 4, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
            if (chunkId == "COMM" && chunkSize >= 18L && pos + 26L <= fileSize) {
                val comm = readChannelBytes(ch, pos + 8L, 18) ?: break
                val buf = ByteBuffer.wrap(comm).order(ByteOrder.BIG_ENDIAN)
                val channels = buf.short.toInt() and 0xFFFF
                val frames = buf.int.toLong() and 0xFFFFFFFFL
                val sampleSize = buf.short.toInt() and 0xFFFF
                val sampleRate = parseIeee80BitExtended(comm, 8)
                val validSr = sampleRate.takeIf { it in 8_000..768_000 } ?: 0
                val validCh = channels.takeIf { it in 1..32 } ?: 0
                val validBits = sampleSize.takeIf { it in 8..64 } ?: 0
                val kbps = if (validSr > 0 && validCh > 0 && validBits > 0) {
                    ((validSr.toLong() * validCh * validBits) / 1000L).toInt()
                } else 0
                val durationMs = if (validSr > 0 && frames > 0L) (frames * 1000L) / validSr else 0L
                return RawAudioSpecs(
                    format = "AIFF",
                    bitrateKbps = kbps,
                    sampleRateHz = validSr,
                    bitDepth = validBits,
                    channels = validCh,
                    durationMs = durationMs,
                )
            }
            val next = pos + 8L + chunkSize + (chunkSize and 1L)
            if (next <= pos || next > fileSize) break
            pos = next
            chunks++
        }
        return RawAudioSpecs(format = "AIFF")
    }

    private fun parseDsfHeader(data: ByteArray, offset: Int): RawAudioSpecs {
        if (offset + 60 > data.size || !data.sliceStartsWithAscii(offset + 28, "fmt ")) {
            return RawAudioSpecs(format = "DSD", bitDepth = 1)
        }
        val ch = ByteBuffer.wrap(data, offset + 52, 4).order(ByteOrder.LITTLE_ENDIAN).int.takeIf { it in 1..16 } ?: 0
        val sr = ByteBuffer.wrap(data, offset + 56, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceAtLeast(0)
        val bits = if (offset + 64 <= data.size) {
            ByteBuffer.wrap(data, offset + 60, 4).order(ByteOrder.LITTLE_ENDIAN).int.takeIf { it in 1..8 } ?: 1
        } else 1
        val sampleCount = if (offset + 72 <= data.size) {
            ByteBuffer.wrap(data, offset + 64, 8).order(ByteOrder.LITTLE_ENDIAN).long.coerceAtLeast(0L)
        } else 0L
        val durationMs = if (sr > 0 && sampleCount > 0L) (sampleCount * 1000L) / sr else 0L
        val kbps = if (sr > 0 && ch > 0) ((sr.toLong() * ch * bits) / 1000L).toInt() else 0
        return RawAudioSpecs(
            format = "DSD",
            bitrateKbps = kbps,
            sampleRateHz = sr,
            bitDepth = bits,
            channels = ch,
            durationMs = durationMs,
        )
    }

    private fun parseDffFromChannel(ch: FileChannel, baseOffset: Long, fileSize: Long): RawAudioSpecs {
        var pos = baseOffset + 16L
        var sampleRate = 0
        var channels = 0
        var chunks = 0
        while (pos + 12L <= fileSize && chunks < 64) {
            val hdr = readChannelBytes(ch, pos, 12) ?: break
            val id = String(hdr, 0, 4, Charsets.ISO_8859_1)
            val size = ByteBuffer.wrap(hdr, 4, 8).order(ByteOrder.BIG_ENDIAN).long
            if (id == "PROP" && size >= 4L) {
                val propType = readChannelBytes(ch, pos + 12L, 4)
                if (propType != null && propType.startsWithAscii("SND ")) {
                    var sub = pos + 16L
                    val propEnd = minOf(pos + 12L + size, fileSize)
                    var subCount = 0
                    while (sub + 12L <= propEnd && subCount < 32) {
                        val subHdr = readChannelBytes(ch, sub, 12) ?: break
                        val subId = String(subHdr, 0, 4, Charsets.ISO_8859_1)
                        val subSize = ByteBuffer.wrap(subHdr, 4, 8).order(ByteOrder.BIG_ENDIAN).long
                        if (subId == "FS  " && subSize >= 4L && sub + 16L <= propEnd) {
                            readChannelBytes(ch, sub + 12L, 4)?.let { fs ->
                                val sr = ByteBuffer.wrap(fs).order(ByteOrder.BIG_ENDIAN).int
                                if (sr > 0) sampleRate = sr
                            }
                        } else if (subId == "CHNL" && subSize >= 2L && sub + 14L <= propEnd) {
                            readChannelBytes(ch, sub + 12L, 2)?.let { cn ->
                                val c = ByteBuffer.wrap(cn).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
                                if (c in 1..16) channels = c
                            }
                        }
                        if (sampleRate > 0 && channels > 0) break
                        val nextSub = sub + 12L + subSize + (subSize and 1L)
                        if (nextSub <= sub) break
                        sub = nextSub
                        subCount++
                    }
                }
                break
            }
            val next = pos + 12L + size + (size and 1L)
            if (next <= pos || next > fileSize) break
            pos = next
            chunks++
        }
        val kbps = if (sampleRate > 0 && channels > 0) ((sampleRate.toLong() * channels) / 1000L).toInt() else 0
        return RawAudioSpecs(
            format = "DSD",
            bitrateKbps = kbps,
            sampleRateHz = sampleRate,
            bitDepth = 1,
            channels = channels,
        )
    }

    private fun parseMp4FromChannel(ch: FileChannel, fileSize: Long): RawAudioSpecs {
        var pos = 0L
        var moovOffset = -1L
        var moovSize = 0L
        var mdatSize = 0L
        var boxCount = 0
        while (pos + 8L <= fileSize && boxCount < 128) {
            val hdr = readChannelBytes(ch, pos, 8) ?: break
            var size = ByteBuffer.wrap(hdr, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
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
            when (type) {
                "moov" -> {
                    moovOffset = pos + headerLen
                    moovSize = minOf(size - headerLen, fileSize - moovOffset, MAX_MOOV_READ_BYTES.toLong())
                }
                "mdat" -> mdatSize += (size - headerLen).coerceAtLeast(0L)
            }
            pos += size
            boxCount++
        }
        if (moovOffset < 0L || moovSize <= 0L) {
            return RawAudioSpecs(format = "M4A", payloadBytes = mdatSize)
        }
        val moov = readChannelBytes(ch, moovOffset, moovSize.toInt())
            ?: return RawAudioSpecs(format = "M4A", payloadBytes = mdatSize)

        var durationMs = parseMp4DurationMs(moov)
        parseAlacConfigFromBytes(moov)?.let { alac ->
            val estKbps = if (alac.bitrateKbps > 0) alac.bitrateKbps else if (mdatSize > 0L && durationMs > 0L) {
                ((mdatSize * 8L) / durationMs).toInt()
            } else 0
            return alac.copy(
                bitrateKbps = estKbps.coerceAtLeast(0),
                durationMs = durationMs,
                payloadBytes = mdatSize,
            )
        }

        val isAlac = containsAscii(moov, "alac")
        var sampleRate = 0
        var channels = 0
        var bitrateKbps = 0
        val mp4aIdx = indexOfAscii(moov, "mp4a")
        if (mp4aIdx >= 0 && mp4aIdx + 28 <= moov.size) {
            val chVal = ByteBuffer.wrap(moov, mp4aIdx + 20, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
            val srVal = ByteBuffer.wrap(moov, mp4aIdx + 28, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
            if (chVal in 1..16) channels = chVal
            val srInt = (srVal ushr 16).toInt()
            if (srInt in 8_000..384_000) sampleRate = srInt
        }
        // Parse ESDS avgBitrate (tag 0x04 DecoderConfigDescriptor, offset +11..+14 or +7..+10)
        val esdsIdx = indexOfAscii(moov, "esds")
        if (esdsIdx >= 0 && esdsIdx + 36 <= moov.size) {
            bitrateKbps = parseEsdsBitrateKbps(moov, esdsIdx + 4, minOf(moov.size, esdsIdx + 256))
        }
        if (bitrateKbps <= 0 && mdatSize > 0L && durationMs > 0L) {
            bitrateKbps = ((mdatSize * 8L) / durationMs).toInt().coerceAtLeast(0)
        }
        val detectedFormat = if (isAlac) "ALAC" else if (containsAscii(moov, "mp4a")) "AAC" else "M4A"
        return RawAudioSpecs(
            format = detectedFormat,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRate,
            channels = channels,
            durationMs = durationMs,
            payloadBytes = mdatSize,
        )
    }

    private fun parseMp4DurationMs(moov: ByteArray): Long {
        val mvhdIdx = indexOfAscii(moov, "mvhd")
        if (mvhdIdx >= 0 && mvhdIdx + 24 <= moov.size) {
            val version = moov[mvhdIdx + 4].toInt() and 0xFF
            if (version == 0 && mvhdIdx + 24 <= moov.size) {
                val scale = ByteBuffer.wrap(moov, mvhdIdx + 16, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                val dur = ByteBuffer.wrap(moov, mvhdIdx + 20, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (scale > 0L && dur > 0L) return (dur * 1000L) / scale
            } else if (version == 1 && mvhdIdx + 36 <= moov.size) {
                val scale = ByteBuffer.wrap(moov, mvhdIdx + 24, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                val dur = ByteBuffer.wrap(moov, mvhdIdx + 28, 8).order(ByteOrder.BIG_ENDIAN).long
                if (scale > 0L && dur > 0L) return (dur * 1000L) / scale
            }
        }
        val mdhdIdx = indexOfAscii(moov, "mdhd")
        if (mdhdIdx >= 0 && mdhdIdx + 24 <= moov.size) {
            val version = moov[mdhdIdx + 4].toInt() and 0xFF
            if (version == 0 && mdhdIdx + 24 <= moov.size) {
                val scale = ByteBuffer.wrap(moov, mdhdIdx + 16, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                val dur = ByteBuffer.wrap(moov, mdhdIdx + 20, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (scale > 0L && dur > 0L) return (dur * 1000L) / scale
            }
        }
        return 0L
    }

    private fun parseEsdsBitrateKbps(data: ByteArray, start: Int, end: Int): Int {
        var i = start + 4 // skip version/flags
        while (i < end - 14) {
            if ((data[i].toInt() and 0xFF) == 0x04) {
                var pos = i + 1
                // Skip variable-length descriptor size (up to 4 bytes)
                var lenBytes = 0
                while (pos < end && lenBytes < 4) {
                    val b = data[pos].toInt() and 0xFF
                    pos++
                    lenBytes++
                    if ((b and 0x80) == 0) break
                }
                if (pos + 13 <= end) {
                    val maxBr = ByteBuffer.wrap(data, pos + 5, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    val avgBr = ByteBuffer.wrap(data, pos + 9, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    val chosen = if (avgBr in 8_000L..2_000_000L) avgBr else if (maxBr in 8_000L..2_000_000L) maxBr else 0L
                    if (chosen > 0L) return (chosen / 1000L).toInt()
                }
            }
            i++
        }
        return 0
    }

    private fun parseApeHeader(data: ByteArray, offset: Int): RawAudioSpecs {
        if (offset + 52 > data.size || !data.sliceStartsWithAscii(offset, "MAC ")) {
            return RawAudioSpecs(format = "APE")
        }
        val version = ByteBuffer.wrap(data, offset + 4, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        if (version >= 3980) {
            val descLen = ByteBuffer.wrap(data, offset + 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val hdrStart = offset + descLen
            if (hdrStart + 24 <= data.size && descLen >= 16) {
                val bps = ByteBuffer.wrap(data, hdrStart + 16, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                val ch = ByteBuffer.wrap(data, hdrStart + 18, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                val sr = ByteBuffer.wrap(data, hdrStart + 20, 4).order(ByteOrder.LITTLE_ENDIAN).int
                return RawAudioSpecs(
                    format = "APE",
                    sampleRateHz = sr.takeIf { it in 8_000..768_000 } ?: 0,
                    bitDepth = bps.takeIf { it in 8..32 } ?: 0,
                    channels = ch.takeIf { it in 1..16 } ?: 0,
                )
            }
        }
        return RawAudioSpecs(format = "APE")
    }

    private fun parseWavPackHeader(data: ByteArray, offset: Int): RawAudioSpecs {
        if (offset + 32 > data.size || !data.sliceStartsWithAscii(offset, "wvpk")) {
            return RawAudioSpecs(format = "WV")
        }
        val flags = ByteBuffer.wrap(data, offset + 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val bytesPerSample = (flags and 0x03) + 1
        val isMono = (flags and 0x04) != 0
        val srIdx = (flags ushr 23) and 0x0F
        val srTable = intArrayOf(
            6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000,
            32000, 44100, 48000, 64000, 88200, 96000, 192000, 0,
        )
        val totalSamples = ByteBuffer.wrap(data, offset + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val sr = srTable[srIdx]
        val durationMs = if (sr > 0 && totalSamples > 0L && totalSamples != 0xFFFFFFFFL) {
            (totalSamples * 1000L) / sr
        } else 0L
        return RawAudioSpecs(
            format = "WV",
            sampleRateHz = sr,
            bitDepth = (bytesPerSample * 8).takeIf { it in 8..32 } ?: 0,
            channels = if (isMono) 1 else 2,
            durationMs = durationMs,
        )
    }

    private fun parseMp3FrameHeader(data: ByteArray, startOffset: Int, audioBytes: Long): RawAudioSpecs? {
        val srV1 = intArrayOf(44100, 48000, 32000, 0)
        val srV2 = intArrayOf(22050, 24000, 16000, 0)
        val srV25 = intArrayOf(11025, 12000, 8000, 0)
        val brV1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
        val brV2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
        val limit = minOf(data.size - 4, startOffset + 8192)
        for (i in startOffset..limit) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = data[i + 1].toInt() and 0xFF
            if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) continue
            val versionBits = (b1 ushr 3) and 0x03
            val layerBits = (b1 ushr 1) and 0x03
            if (versionBits == 1 || layerBits != 1) continue // MPEG Layer III only
            val b2 = data[i + 2].toInt() and 0xFF
            val b3 = data[i + 3].toInt() and 0xFF
            val brIdx = (b2 ushr 4) and 0x0F
            val srIdx = (b2 ushr 2) and 0x03
            if (brIdx == 0 || brIdx == 15 || srIdx == 3) continue
            val isV1 = versionBits == 3
            val sr = when (versionBits) {
                3 -> srV1[srIdx]
                2 -> srV2[srIdx]
                0 -> srV25[srIdx]
                else -> 0
            }
            if (sr <= 0) continue
            val cbrKbps = if (isV1) brV1L3[brIdx] else brV2L3[brIdx]
            val channelMode = (b3 ushr 6) and 0x03
            val ch = if (channelMode == 3) 1 else 2

            // Check Xing/Info VBR header inside first frame for true average bitrate & duration
            val sideInfoLen = if (isV1) { if (ch == 1) 17 else 32 } else { if (ch == 1) 9 else 17 }
            val xingPos = i + 4 + sideInfoLen
            var finalKbps = cbrKbps
            var durationMs = 0L
            if (xingPos + 12 <= data.size &&
                (data.sliceStartsWithAscii(xingPos, "Xing") || data.sliceStartsWithAscii(xingPos, "Info"))
            ) {
                val flags = ByteBuffer.wrap(data, xingPos + 4, 4).order(ByteOrder.BIG_ENDIAN).int
                if ((flags and 0x01) != 0) {
                    val frames = ByteBuffer.wrap(data, xingPos + 8, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    val samplesPerFrame = if (isV1) 1152L else 576L
                    if (frames > 0L) {
                        durationMs = (frames * samplesPerFrame * 1000L) / sr
                        val bytes = if ((flags and 0x02) != 0 && xingPos + 16 <= data.size) {
                            ByteBuffer.wrap(data, xingPos + 12, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                        } else {
                            audioBytes
                        }
                        if (bytes > 0L && durationMs > 0L) {
                            finalKbps = ((bytes * 8L) / durationMs).toInt().coerceAtLeast(cbrKbps)
                        }
                    }
                }
            }
            return RawAudioSpecs(
                format = "MP3",
                bitrateKbps = finalKbps,
                sampleRateHz = sr,
                channels = ch,
                durationMs = durationMs,
                payloadBytes = audioBytes,
            )
        }
        return null
    }

    /**
     * Parses raw container header bytes directly (pure Kotlin, safe to unit test).
     */
    internal fun parseContainerHeader(header: ByteArray): RawAudioSpecs {
        if (header.size < 12) return RawAudioSpecs()

        // Skip leading ID3v2 tag if present (common on tagged FLAC / WAV rips; avoids misclassifying as MP3)
        var baseOffset = 0
        var hadLeadingId3 = false
        if (header.startsWithAscii("ID3") && header.size >= 10) {
            hadLeadingId3 = true
            val id3Size = syncSafeInt(header, 6)
            val afterId3 = 10 + id3Size
            if (afterId3 in 10 until header.size) {
                baseOffset = afterId3
            }
        }

        // FLAC STREAMINFO block (offset 4: block header, offset 8..41: 34-byte STREAMINFO)
        if (header.sliceStartsWithAscii(baseOffset, "fLaC")) {
            if (header.size >= baseOffset + 26) {
                val blockType = header[baseOffset + 4].toInt() and 0x7F
                if (blockType == 0) {
                    val sr = ((header[baseOffset + 18].toInt() and 0xFF) shl 12) or
                        ((header[baseOffset + 19].toInt() and 0xFF) shl 4) or
                        ((header[baseOffset + 20].toInt() and 0xF0) ushr 4)
                    val ch = ((header[baseOffset + 20].toInt() and 0x0E) ushr 1) + 1
                    val bps = (((header[baseOffset + 20].toInt() and 0x01) shl 4) or
                        ((header[baseOffset + 21].toInt() and 0xF0) ushr 4)) + 1
                    val totalSamples = ((header[baseOffset + 21].toLong() and 0x0FL) shl 32) or
                        ((header[baseOffset + 22].toLong() and 0xFFL) shl 24) or
                        ((header[baseOffset + 23].toLong() and 0xFFL) shl 16) or
                        ((header[baseOffset + 24].toLong() and 0xFFL) shl 8) or
                        (header[baseOffset + 25].toLong() and 0xFFL)
                    val validSr = sr.takeIf { it in 8_000..768_000 } ?: 0
                    val durMs = if (validSr > 0 && totalSamples > 0L) (totalSamples * 1000L) / validSr else 0L
                    return RawAudioSpecs(
                        format = "FLAC",
                        sampleRateHz = validSr,
                        bitDepth = bps.takeIf { it in 8..32 } ?: 0,
                        channels = ch.takeIf { it in 1..16 } ?: 0,
                        durationMs = durMs,
                    )
                }
            }
            return RawAudioSpecs(format = "FLAC")
        }

        // WAV RIFF / RF64 .... WAVE fmt chunk (supports WAVE_FORMAT_EXTENSIBLE valid bits per sample)
        if ((header.sliceStartsWithAscii(baseOffset, "RIFF") || header.sliceStartsWithAscii(baseOffset, "RF64")) &&
            header.sliceStartsWithAscii(baseOffset + 8, "WAVE")
        ) {
            var pos = baseOffset + 12
            while (pos + 8 <= header.size) {
                val chunkId = String(header, pos, 4, Charsets.ISO_8859_1)
                val chunkSize = ByteBuffer.wrap(header, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (chunkId == "fmt " && chunkSize >= 16L && pos + 24 <= header.size) {
                    val fmtLen = minOf(chunkSize.toInt(), header.size - (pos + 8))
                    return parseWavFmtBytes(header.copyOfRange(pos + 8, pos + 8 + fmtLen))
                }
                val next = pos + 8L + chunkSize + (chunkSize and 1L)
                if (next <= pos || next > Int.MAX_VALUE) break
                pos = next.toInt()
            }
            return RawAudioSpecs(format = "WAV")
        }

        // AIFF / AIFC FORM....AIFF COMM chunk
        if (header.sliceStartsWithAscii(baseOffset, "FORM") &&
            (header.sliceStartsWithAscii(baseOffset + 8, "AIFF") || header.sliceStartsWithAscii(baseOffset + 8, "AIFC"))
        ) {
            var pos = baseOffset + 12
            while (pos + 8 <= header.size) {
                val chunkId = String(header, pos, 4, Charsets.ISO_8859_1)
                val chunkSize = ByteBuffer.wrap(header, pos + 4, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (chunkId == "COMM" && chunkSize >= 18L && pos + 26 <= header.size) {
                    val buf = ByteBuffer.wrap(header, pos + 8, 18).order(ByteOrder.BIG_ENDIAN)
                    val channels = buf.short.toInt() and 0xFFFF
                    val frames = buf.int.toLong() and 0xFFFFFFFFL
                    val sampleSize = buf.short.toInt() and 0xFFFF
                    val sampleRate = parseIeee80BitExtended(header, pos + 16)
                    val validSr = sampleRate.takeIf { it in 8_000..768_000 } ?: 0
                    val validCh = channels.takeIf { it in 1..32 } ?: 0
                    val validBits = sampleSize.takeIf { it in 8..64 } ?: 0
                    val kbps = if (validSr > 0 && validCh > 0 && validBits > 0) {
                        ((validSr.toLong() * validCh * validBits) / 1000L).toInt()
                    } else 0
                    val durMs = if (validSr > 0 && frames > 0L) (frames * 1000L) / validSr else 0L
                    return RawAudioSpecs(
                        format = "AIFF",
                        bitrateKbps = kbps,
                        sampleRateHz = validSr,
                        bitDepth = validBits,
                        channels = validCh,
                        durationMs = durMs,
                    )
                }
                val next = pos + 8L + chunkSize + (chunkSize and 1L)
                if (next <= pos || next > Int.MAX_VALUE) break
                pos = next.toInt()
            }
            return RawAudioSpecs(format = "AIFF")
        }

        // DSF (DSD Stream File)
        if (header.sliceStartsWithAscii(baseOffset, "DSD ")) {
            return parseDsfHeader(header, baseOffset)
        }

        // DFF (DSDIFF)
        if (header.sliceStartsWithAscii(baseOffset, "FRM8") && header.sliceStartsWithAscii(baseOffset + 12, "DSD ")) {
            return RawAudioSpecs(format = "DSD", bitDepth = 1)
        }

        // OGG (Opus vs Vorbis)
        if (header.sliceStartsWithAscii(baseOffset, "OggS")) {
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
            val nominalKbps = if (isVorbis && vorbisIdx + 24 <= header.size) {
                val brNominal = ByteBuffer.wrap(header, vorbisIdx + 20, 4).order(ByteOrder.LITTLE_ENDIAN).int
                if (brNominal in 8_000..2_000_000) brNominal / 1000 else 0
            } else 0
            return RawAudioSpecs(
                format = if (isOpus) "OPUS" else "OGG",
                bitrateKbps = nominalKbps,
                sampleRateHz = sr,
                channels = ch,
            )
        }

        // MP4 / M4A: distinguish ALAC and parse magic cookie for bitDepth / sampleRate / channels
        if (header.sliceStartsWithAscii(4, "ftyp")) {
            parseAlacConfigFromBytes(header)?.let { return it }
            return if (containsAscii(header, "alac")) {
                RawAudioSpecs(format = "ALAC")
            } else {
                RawAudioSpecs(format = "M4A")
            }
        }

        // Monkey's Audio (APE)
        if (header.sliceStartsWithAscii(baseOffset, "MAC ")) {
            return parseApeHeader(header, baseOffset)
        }

        // WavPack (WV)
        if (header.sliceStartsWithAscii(baseOffset, "wvpk")) {
            return parseWavPackHeader(header, baseOffset)
        }

        // MP3 frame header after optional ID3v2 header
        parseMp3FrameHeader(header, baseOffset, 0L)?.let { return it }

        // ID3 / MP3 fallback (only when we didn't find another container after the ID3v2 header)
        if (hadLeadingId3 && baseOffset > 0) {
            return RawAudioSpecs(format = "MP3")
        }

        return RawAudioSpecs()
    }

    private fun parseWavFmtBytes(fmt: ByteArray): RawAudioSpecs {
        val buf = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
        val audioFormat = buf.short.toInt() and 0xFFFF
        val channels = buf.short.toInt() and 0xFFFF
        val sampleRate = buf.int
        val byteRate = buf.int
        buf.short // blockAlign
        val containerBits = buf.short.toInt() and 0xFFFF
        val validBits = if (audioFormat == 0xFFFE && fmt.size >= 22 && buf.remaining() >= 4) {
            buf.short // cbSize
            val wValid = buf.short.toInt() and 0xFFFF
            if (wValid in 8..containerBits) wValid else containerBits
        } else {
            containerBits
        }
        val kbps = if (byteRate > 0) (byteRate * 8) / 1000 else {
            ((sampleRate.toLong() * channels * validBits) / 1000L).toInt()
        }
        return RawAudioSpecs(
            format = "WAV",
            bitrateKbps = kbps.coerceAtLeast(0),
            sampleRateHz = sampleRate.takeIf { it in 8_000..768_000 } ?: 0,
            bitDepth = validBits.takeIf { it in 8..64 } ?: 0,
            channels = channels.takeIf { it in 1..32 } ?: 0,
        )
    }

    /**
     * Parses Apple Lossless (`ALACSpecificConfig`) from either a raw 24-byte `csd-0` buffer,
     * a 28-byte versionFlags+config buffer, or an MP4/moov buffer containing the 36-byte `alac` FullBox.
     */
    internal fun parseAlacConfigFromBytes(bytes: ByteArray): RawAudioSpecs? {
        if (bytes.size == 24) {
            return parseAlacSpecificConfigAt(bytes, 0)
        }
        if (bytes.size == 28) {
            parseAlacSpecificConfigAt(bytes, 4)?.let { return it }
            parseAlacSpecificConfigAt(bytes, 0)?.let { return it }
        }
        val needle = "alac".toByteArray(Charsets.ISO_8859_1)
        var searchFrom = 0
        while (searchFrom <= bytes.size - needle.size) {
            val idx = indexOfBytes(bytes, needle, searchFrom)
            if (idx < 0) break
            // Expect FullBox: size[4] == 36, "alac"[4], versionFlags[4] == 0, config[24]
            if (idx >= 4 && idx + 32 <= bytes.size) {
                val boxSize = ByteBuffer.wrap(bytes, idx - 4, 4).order(ByteOrder.BIG_ENDIAN).int
                val versionFlags = ByteBuffer.wrap(bytes, idx + 4, 4).order(ByteOrder.BIG_ENDIAN).int
                if (boxSize == 36 && versionFlags == 0) {
                    parseAlacSpecificConfigAt(bytes, idx + 8)?.let { return it }
                }
            }
            searchFrom = idx + 1
        }
        return null
    }

    private fun parseAlacSpecificConfigAt(bytes: ByteArray, offset: Int): RawAudioSpecs? {
        if (offset < 0 || offset + 24 > bytes.size) return null
        val bitDepth = bytes[offset + 5].toInt() and 0xFF
        val channels = bytes[offset + 9].toInt() and 0xFF
        val avgBitRateBps = ByteBuffer.wrap(bytes, offset + 16, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val sampleRate = ByteBuffer.wrap(bytes, offset + 20, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        if (bitDepth !in setOf(8, 16, 20, 24, 32)) return null
        if (channels !in 1..16) return null
        if (sampleRate !in 8_000L..768_000L) return null
        return RawAudioSpecs(
            format = "ALAC",
            bitrateKbps = if (avgBitRateBps > 0L) (avgBitRateBps / 1000L).toInt() else 0,
            sampleRateHz = sampleRate.toInt(),
            bitDepth = bitDepth,
            channels = channels,
        )
    }

    private fun parseIeee80BitExtended(data: ByteArray, offset: Int): Int {
        if (offset + 10 > data.size) return 0
        val expon = ((data[offset].toInt() and 0x7F) shl 8) or (data[offset + 1].toInt() and 0xFF)
        if (expon == 0) return 0
        val hiMant = ByteBuffer.wrap(data, offset + 2, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val shift = 31 - (expon - 16383)
        return if (shift in 0..31) (hiMant ushr shift).toInt() else 0
    }

    private fun pcmEncodingToBitDepth(encoding: Int): Int? = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 8
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT -> 32
        AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    private fun syncSafeInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)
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

    private fun indexOfBytes(data: ByteArray, needle: ByteArray, startIndex: Int = 0): Int {
        if (needle.isEmpty() || startIndex < 0 || data.size - startIndex < needle.size) return -1
        outer@ for (i in startIndex..(data.size - needle.size)) {
            for (j in needle.indices) {
                if (data[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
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
