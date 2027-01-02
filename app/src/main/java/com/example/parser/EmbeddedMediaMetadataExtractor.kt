package com.example.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil.Coil
import coil.memory.MemoryCache
import com.example.data.CoverCacheLocationType
import com.example.data.CoverCacheStorageManager
import com.example.model.LibraryCatalog
import com.example.model.ReplayGainCalculator
import com.example.model.ReplayGainInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap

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

data class EmbeddedLyricEntry(
    val content: String,
    val tagLabel: String = "",
    val formatLabel: String = LyricFormatParser.detectFormatLabel(content),
)

/**
 * Extracts embedded cover artwork and embedded lyrics (TTML, enhanced word-by-word LRC,
 * word-by-word LRC, line-by-line LRC, plain text) directly from local audio containers
 * without broad storage permissions:
 * - MP3 / ID3v2.3 & ID3v2.4 (`TIT2`, `TPE1`, `TPE2`, `TALB`, `TRCK`, `TPOS`, `USLT`, `SYLT`, `TXXX`, `APIC`)
 * - WAV / RF64 (`id3 ` / `ID3 ` ID3v2.3 & ID3v2.4 chunks, trailing raw ID3v2, and `LIST`/`INFO` chunks)
 * - FLAC (`VORBIS_COMMENT`: `LYRICS`, `TTML`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`; `PICTURE`)
 * - OGG Vorbis / Opus (`OggS` comment packet)
 * - M4A / MP4 (`©lyr` / `covr` atoms inside `moov/udta/meta/ilst`)
 */
object EmbeddedMediaMetadataExtractor {

    private const val MAX_SCAN_BYTES = 16 * 1024 * 1024 // 16 MB safety ceiling for header/tag parsing
    private const val FAST_PROBE_BYTES = 32 * 1024 // 32 KB initial probe (WAV/DSD/OGG/FLAC STREAMINFO)
    private const val MAX_OGG_SCAN_BYTES = 512 * 1024 // 512 KB ceiling for OGG Vorbis/Opus comment headers
    private val coverWriteLocks = ConcurrentHashMap<String, Any>()
    private val verifiedFooterKeys = ConcurrentHashMap.newKeySet<String>()

    fun extract(
        context: Context,
        uri: Uri,
        trackId: String,
        displayNameHint: String? = null,
    ): ExtractedAudioMetadata {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var duration = 180_000L
        var mmrHasDuration = false
        var trackNumber = 0
        var discNumber = 0
        var coverBytes: ByteArray? = null
        var mmrMimeType: String? = null
        var mmrBitrateKbps = 0
        var mmrSampleRateHz = 0
        var mmrBitDepth = 0

        try {
            runCatching {
                retriever.setDataSource(context, uri)
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                    if (it > 0L) {
                        duration = it
                        mmrHasDuration = true
                    } else {
                        duration = 0L
                    }
                }
                trackNumber = LibraryCatalog.parseTagNumber(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                )
                discNumber = LibraryCatalog.parseTagNumber(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                )
                mmrMimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                mmrBitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.div(1000)
                    ?: 0
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    mmrSampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                        ?: 0
                    mmrBitDepth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                        ?: 0
                }
                coverBytes = retriever.embeddedPicture
            }
        } finally {
            runCatching { retriever.release() }
        }

        val tagResult = readContainerTagsFast(
            context = context,
            uri = uri,
            includeCover = true,
        )
        val finalCoverBytes = tagResult.coverBytes ?: coverBytes
        val savedCoverUri = finalCoverBytes?.let { saveCoverToFiles(context, trackId, it) }

        var audioFormat = tagResult.headerSpecs.format
        var bitrateKbps = if (tagResult.headerSpecs.bitrateKbps > 0) tagResult.headerSpecs.bitrateKbps else mmrBitrateKbps
        var sampleRateHz = if (tagResult.headerSpecs.sampleRateHz > 0) tagResult.headerSpecs.sampleRateHz else mmrSampleRateHz
        var bitDepth = if (tagResult.headerSpecs.bitDepth > 0) tagResult.headerSpecs.bitDepth else mmrBitDepth

        if (audioFormat.isBlank()) {
            audioFormat = com.example.model.AudioQualityClassifier.normalizeCodecLabel(
                rawFormat = mmrMimeType,
                displayName = displayNameHint,
            ).orEmpty()
        }

        val isLossless = audioFormat in setOf("FLAC", "ALAC", "WAV", "APE", "AIFF", "DSD", "WV", "TAK")
        val needsInspectorFallback = audioFormat.isBlank() ||
            (isLossless && (sampleRateHz <= 0 || bitDepth <= 0 || bitrateKbps <= 0)) ||
            (!isLossless && (bitrateKbps <= 0 || sampleRateHz <= 0))

        if (needsInspectorFallback) {
            val specs = runCatching {
                AudioQualityInspector.inspectUriSpecs(context, uri, displayNameHint = displayNameHint)
            }.getOrDefault(AudioQualityInspector.RawAudioSpecs())
            if (audioFormat.isBlank() && specs.format.isNotBlank()) audioFormat = specs.format
            if (bitrateKbps <= 0 && specs.bitrateKbps > 0) bitrateKbps = specs.bitrateKbps
            if (sampleRateHz <= 0 && specs.sampleRateHz > 0) sampleRateHz = specs.sampleRateHz
            if (bitDepth <= 0 && specs.bitDepth > 0) bitDepth = specs.bitDepth
        }

        val isWavContainer = audioFormat.equals("WAV", ignoreCase = true) ||
            displayNameHint?.endsWith(".wav", ignoreCase = true) == true
        val finalTitle = if (isWavContainer) {
            tagResult.title?.takeIf { it.isNotBlank() }
                ?: title?.takeIf { it.isNotBlank() && it != "<unknown>" }
        } else {
            title?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: tagResult.title
        }
        val finalArtist = if (isWavContainer) {
            tagResult.artist?.takeIf { it.isNotBlank() }
                ?: artist?.takeIf { it.isNotBlank() && it != "<unknown>" }
        } else {
            artist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: tagResult.artist
        }
        val finalAlbumArtist = if (isWavContainer) {
            tagResult.albumArtist?.takeIf { it.isNotBlank() }
                ?: albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
        } else {
            albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: tagResult.albumArtist
        }
        val finalAlbum = if (isWavContainer) {
            tagResult.album?.takeIf { it.isNotBlank() }
                ?: album?.takeIf { it.isNotBlank() && it != "<unknown>" }
        } else {
            album?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: tagResult.album
        }
        val finalTrackNumber = if (isWavContainer) {
            if (tagResult.trackNumber > 0) tagResult.trackNumber else trackNumber
        } else {
            if (trackNumber > 0) trackNumber else tagResult.trackNumber
        }
        val finalDiscNumber = if (isWavContainer) {
            if (tagResult.discNumber > 0) tagResult.discNumber else discNumber
        } else {
            if (discNumber > 0) discNumber else tagResult.discNumber
        }
        val finalDuration = if (!mmrHasDuration && tagResult.durationMs > 0L) tagResult.durationMs else duration

        return ExtractedAudioMetadata(
            title = finalTitle,
            artist = finalArtist,
            albumArtist = finalAlbumArtist,
            album = finalAlbum,
            durationMs = finalDuration,
            coverUri = savedCoverUri,
            embeddedLyrics = tagResult.lyrics?.takeIf { it.isNotBlank() },
            audioFormat = audioFormat,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            trackNumber = finalTrackNumber,
            discNumber = finalDiscNumber,
            replayGainDb = tagResult.replayGain.gainDb,
            replayGainPeak = tagResult.replayGain.peak,
            embeddedLyricsReadOk = tagResult.readOk,
        )
    }

    /**
     * Reads embedded ReplayGain / Opus R128 tags without decoding artwork or writing cache files.
     */
    fun extractReplayGain(context: Context, uri: Uri): ReplayGainInfo {
        return readContainerTagsFast(context, uri, includeCover = false).replayGain
    }

    /**
     * Reads embedded lyrics (TTML, enhanced/word/line LRC, or plain text) from the audio
     * container tags without decoding artwork or writing cache files.
     */
    fun extractEmbeddedLyrics(context: Context, uri: Uri): String? {
        return readContainerTagsFast(context, uri, includeCover = false)
            .lyrics
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /**
     * Reads all distinct embedded lyric entries (TTML, enhanced/word/line LRC, SYLT, or plain text)
     * from the audio container tags, ordered from richest format to plainest.
     */
    fun extractAllEmbeddedLyrics(context: Context, uri: Uri): List<EmbeddedLyricEntry> {
        return readContainerTagsFast(context, uri, includeCover = false).allLyrics
    }

    /**
     * Extracts and caches raw embedded cover artwork bytes without downsampling or re-encoding,
     * used when the user enables original-resolution cover loading on MediaStore tracks.
     */
    fun extractOriginalCover(
        context: Context,
        uri: Uri,
        trackId: String,
        forceRefresh: Boolean = false,
        sourceModifiedMs: Long = 0L,
    ): String? {
        val dir = CoverCacheStorageManager.resolveActiveCoversDir(context)
        val safeKey = "orig_${trackId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        val resolvedSourceModifiedMs = if (sourceModifiedMs > 0L) {
            sourceModifiedMs
        } else {
            querySourceModifiedMs(context, uri)
        }
        val lock = coverWriteLocks.getOrPut(safeKey) { Any() }
        synchronized(lock) {
            val bytes = readEmbeddedCoverBytes(context, uri) ?: return null
            val contentHash = CoverCacheStorageManager.sha256ShortHex(bytes)
            val ext = detectCoverExtension(bytes)
            val dedupKey = "orig_$contentHash"
            val config = CoverCacheStorageManager.getActiveConfig(context)

            if (config.type == CoverCacheLocationType.CUSTOM_SAF && !config.customTreeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(config.customTreeUri)
                val fileName = "$dedupKey.$ext"
                if (!forceRefresh) {
                    val existing = CoverCacheStorageManager.findSafCoverUri(context, treeUri, fileName)
                    if (!existing.isNullOrBlank()) return existing
                }
                val mime = if (ext == "png") "image/png" else "image/jpeg"
                val written = CoverCacheStorageManager.writeCoverToSaf(context, treeUri, fileName, mime, bytes)
                if (!written.isNullOrBlank()) return written
            }

            // Deduplicated by SHA-256 hash: 12 tracks sharing one album cover share ONE file.
            val targetFile = File(dir, "$dedupKey.$ext")
            if (!forceRefresh && targetFile.exists() && targetFile.length() == bytes.size.toLong() && hasValidImageHeader(targetFile)) {
                val now = System.currentTimeMillis()
                if (now - targetFile.lastModified() > 60_000L) {
                    runCatching { targetFile.setLastModified(now) }
                }
                return Uri.fromFile(targetFile).toString()
            }

            val savedUri = saveRawBytesToFile(context, dir, dedupKey, ext, bytes)
            if (savedUri != null) {
                CoverCacheStorageManager.performLightweightHousekeeping(context)
                return if (forceRefresh) {
                    val savedFile = File(dir, "$dedupKey.$ext")
                    val mtime = savedFile.lastModified().coerceAtLeast(System.currentTimeMillis())
                    "$savedUri?v=$mtime"
                } else {
                    savedUri
                }
            }
            return null
        }
    }

    private fun querySourceModifiedMs(context: Context, uri: Uri): Long {
        return runCatching {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                uri.path?.let { File(it).lastModified() }?.coerceAtLeast(0L) ?: 0L
            } else {
                val col = if (uri.authority == "media") {
                    android.provider.MediaStore.MediaColumns.DATE_MODIFIED
                } else {
                    android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED
                }
                context.contentResolver.query(uri, arrayOf(col), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) {
                        val raw = cursor.getLong(0)
                        if (col == android.provider.MediaStore.MediaColumns.DATE_MODIFIED) {
                            raw * 1000L
                        } else {
                            raw
                        }
                    } else {
                        0L
                    }
                } ?: 0L
            }
        }.getOrDefault(0L)
    }

    private fun hasValidImageHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return false
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
    }

    private fun hasValidImageFooter(file: File, ext: String): Boolean {
        return runCatching {
            val len = file.length()
            if (len < 16L) return@runCatching false
            val tailLen = minOf(len, 128L).toInt()
            val tail = ByteArray(tailLen)
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(len - tailLen)
                raf.readFully(tail)
            }
            if (ext == "png") {
                // PNG must end with IEND chunk marker before its 4-byte CRC
                val iend = byteArrayOf('I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte())
                indexOfSequence(tail, iend) >= 0
            } else {
                // JPEG ends with EOI marker 0xFF 0xD9 (non-JPEG formats default to .jpg; accept them)
                val isJpeg = ByteArray(3).let { hdr ->
                    RandomAccessFile(file, "r").use { raf -> raf.readFully(hdr) }
                    hdr[0] == 0xFF.toByte() && hdr[1] == 0xD8.toByte() && hdr[2] == 0xFF.toByte()
                }
                if (!isJpeg) {
                    true
                } else {
                    val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
                    indexOfSequence(tail, eoi) >= 0
                }
            }
        }.getOrDefault(false)
    }

    private fun indexOfSequence(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        for (i in 0..(haystack.size - needle.size)) {
            var match = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
        }
        return -1
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private fun evictCoverFromCoil(context: Context, file: File) {
        val uriStr = Uri.fromFile(file).toString()
        evictCoverUriFromCoil(context, uriStr)
        evictCoverUriFromCoil(context, file.absolutePath)
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun evictCoverUriFromCoil(context: Context, coverUri: String?) {
        val raw = coverUri?.trim()?.takeIf { it.isNotEmpty() } ?: return
        runCatching {
            val base = raw.substringBefore('?')
            val pathOnly = runCatching {
                if (base.startsWith("file://", ignoreCase = true)) Uri.parse(base).path else null
            }.getOrNull()?.takeIf { it.isNotBlank() }
            val loader = Coil.imageLoader(context)
            loader.memoryCache?.let { mem ->
                mem.remove(MemoryCache.Key(raw))
                if (base != raw) mem.remove(MemoryCache.Key(base))
                val matching = mem.keys.filter { key ->
                    val k = key.key
                    k == raw ||
                        k == base ||
                        k.startsWith("$base?") ||
                        k.startsWith("$base|") ||
                        (pathOnly != null && (k == pathOnly || k.startsWith("$pathOnly:") || k.startsWith("$pathOnly?")))
                }
                matching.forEach { mem.remove(it) }
            }
            loader.diskCache?.let { disk ->
                disk.remove(raw)
                if (base != raw) disk.remove(base)
                if (pathOnly != null) disk.remove(pathOnly)
            }
        }
    }

    /**
     * Clears transient cover verification state and leftover temporary files. When
     * [clearAllCaches] is true, also deletes cached `orig_` cover files and clears Coil caches.
     * Content-addressed `orig_<hash>` files stay valid across normal library refreshes because
     * updated embedded art produces a different hash.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun invalidateCoverCaches(context: Context, clearAllCaches: Boolean = true) {
        runCatching {
            verifiedFooterKeys.clear()
            for (dir in CoverCacheStorageManager.allKnownCoverDirs(context)) {
                if (dir.isDirectory) {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile && (file.name.startsWith("tmp_") || (clearAllCaches && file.name.startsWith("orig_")))) {
                            runCatching { file.delete() }
                        }
                    }
                }
            }
            if (clearAllCaches) {
                val loader = Coil.imageLoader(context)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
        }
    }

    data class CoverRefreshResult(
        val coverUri: String?,
        val changed: Boolean,
    )

    private fun detectCoverExtension(bytes: ByteArray): String {
        return if (bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() &&
            bytes[3] == 'G'.code.toByte()
        ) "png" else "jpg"
    }

    /**
     * Reads raw embedded artwork bytes directly from the audio container, preferring
     * seekable header/tag parsing and falling back to [MediaMetadataRetriever].
     */
    fun readEmbeddedCoverBytes(context: Context, uri: Uri): ByteArray? {
        val fromTags = runCatching {
            readContainerTagsFast(context, uri, includeCover = true).coverBytes
        }.getOrNull()
        if (fromTags != null && fromTags.isNotEmpty()) return fromTags

        val retriever = MediaMetadataRetriever()
        return try {
            runCatching {
                retriever.setDataSource(context, uri)
                retriever.embeddedPicture
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Reusable in-memory state for a bulk cover cache rebuild.
     * Pre-indexes existing local/SAF entries once so rebuilds run in O(N) with O(1) hash dedup,
     * zero redundant SharedPreferences reads, and zero per-track Coil eviction locks.
     */
    class CoverRebuildSession internal constructor(
        internal val config: com.example.data.CoverCacheLocationConfig,
        internal val localDir: File,
        internal val safTreeUri: Uri?,
        internal val safFolderUri: Uri?,
        internal val existingByFileName: ConcurrentHashMap<String, String>,
        internal val savedByHash: ConcurrentHashMap<String, String> = ConcurrentHashMap(),
        internal val activeFileNames: MutableSet<String> = ConcurrentHashMap.newKeySet(),
        internal val activeHashes: MutableSet<String> = ConcurrentHashMap.newKeySet(),
        internal val skipCoilEviction: Boolean = true,
    ) {
        internal fun recordActive(fileName: String, contentHash: String? = null) {
            if (fileName.isNotBlank()) {
                activeFileNames.add(fileName)
            }
            if (!contentHash.isNullOrBlank()) {
                activeHashes.add(contentHash)
            }
        }

        internal fun recordUriIfManaged(coverUri: String?, contentHash: String? = null) {
            if (coverUri.isNullOrBlank()) return
            val base = coverUri.substringBefore('?')
            val candidateName = when {
                base.startsWith("file://", ignoreCase = true) -> {
                    val path = runCatching { Uri.parse(base).path }.getOrNull().orEmpty()
                    if (path.startsWith(localDir.absolutePath)) path.substringAfterLast('/') else null
                }
                base.startsWith("content://", ignoreCase = true) && safTreeUri != null -> {
                    existingByFileName.entries.firstOrNull { it.value == base }?.key
                }
                else -> null
            }
            if (!candidateName.isNullOrBlank()) {
                recordActive(candidateName, contentHash)
            } else if (!contentHash.isNullOrBlank()) {
                activeHashes.add(contentHash)
            }
        }
    }

    fun createRebuildSession(context: Context): CoverRebuildSession {
        val config = CoverCacheStorageManager.getActiveConfig(context)
        val localDir = CoverCacheStorageManager.resolveCoversDirForConfig(context, config).apply {
            if (config.type != CoverCacheLocationType.CUSTOM_SAF && !exists()) {
                runCatching { mkdirs() }
            }
        }
        val existing = ConcurrentHashMap<String, String>()
        var safTreeUri: Uri? = null
        var safFolderUri: Uri? = null
        if (config.type == CoverCacheLocationType.CUSTOM_SAF && !config.customTreeUri.isNullOrBlank()) {
            val tree = Uri.parse(config.customTreeUri)
            safTreeUri = tree
            val (folder, entries) = CoverCacheStorageManager.listSafCacheFileUris(context, tree)
            safFolderUri = folder
            existing.putAll(entries)
        } else if (localDir.isDirectory) {
            localDir.listFiles()?.forEach { file ->
                if (file.isFile && file.length() > 0L && !file.name.startsWith("tmp_")) {
                    existing[file.name] = Uri.fromFile(file).toString()
                }
            }
        }
        return CoverRebuildSession(
            config = config,
            localDir = localDir,
            safTreeUri = safTreeUri,
            safFolderUri = safFolderUri,
            existingByFileName = existing,
        )
    }

    /**
     * Directly reads embedded artwork bytes from [uri] (bypassing MediaStore's albumart
     * thumbnail cache and file timestamp checks) and compares them against any locally cached
     * cover file. Rewrites the cache file and returns a cache-busted URI whenever:
     * - [currentCoverUri] is blank or points to MediaStore's `albumart` cache, OR
     * - the extracted cover bytes or image extension differ from the cached file on disk.
     */
    fun refreshEmbeddedCoverIfChanged(
        context: Context,
        uri: Uri,
        trackId: String,
        currentCoverUri: String?,
        version: Long,
        forceRebuild: Boolean = false,
        session: CoverRebuildSession? = null,
    ): CoverRefreshResult {
        val bytes = readEmbeddedCoverBytes(context, uri)
            ?: run {
                if (forceRebuild && session?.skipCoilEviction != true) {
                    evictCoverUriFromCoil(context, currentCoverUri)
                }
                if (!forceRebuild) {
                    session?.recordUriIfManaged(currentCoverUri)
                }
                return CoverRefreshResult(currentCoverUri, changed = false)
            }

        val contentHash = CoverCacheStorageManager.sha256ShortHex(bytes)
        val baseCurrent = currentCoverUri?.substringBefore('?')
        val config = session?.config ?: CoverCacheStorageManager.getActiveConfig(context)
        val expectedHashPrefix = "cover_$contentHash."

        // Instant O(1) dedup check: if current cover URI already points to this exact content hash
        // inside the active cache location, no rewrite is needed.
        if (!forceRebuild && !baseCurrent.isNullOrBlank() && baseCurrent.contains(expectedHashPrefix)) {
            if (config.type == CoverCacheLocationType.CUSTOM_SAF && !config.customTreeUri.isNullOrBlank()) {
                if (session == null) {
                    return CoverRefreshResult(currentCoverUri, changed = false)
                }
                val matchedEntry = session.existingByFileName.entries.firstOrNull {
                    it.key.startsWith(expectedHashPrefix) && it.value == baseCurrent
                }
                if (matchedEntry != null) {
                    session.recordActive(matchedEntry.key, contentHash)
                    return CoverRefreshResult(currentCoverUri, changed = false)
                }
            } else if (baseCurrent.startsWith("file://", ignoreCase = true)) {
                val path = runCatching { Uri.parse(baseCurrent).path }.getOrNull().orEmpty()
                val activeDir = session?.localDir
                    ?: CoverCacheStorageManager.resolveActiveCoversDir(context, ensureExists = false)
                if (path.startsWith(activeDir.absolutePath)) {
                    val fileName = path.substringAfterLast('/')
                    val existsInActive = if (session != null) {
                        session.existingByFileName.containsKey(fileName)
                    } else {
                        File(path).let { it.isFile && it.length() > 0L }
                    }
                    if (existsInActive) {
                        session?.recordActive(fileName, contentHash)
                        return CoverRefreshResult(currentCoverUri, changed = false)
                    }
                }
            }
        }

        val savedBase = saveCoverToFiles(
            context = context,
            trackId = trackId,
            bytes = bytes,
            precomputedHash = contentHash,
            session = session,
        ) ?: return CoverRefreshResult(currentCoverUri, changed = false)

        if (baseCurrent == savedBase && !forceRebuild) {
            return CoverRefreshResult(currentCoverUri, changed = false)
        }

        if (session?.skipCoilEviction != true) {
            evictCoverUriFromCoil(context, currentCoverUri)
        }
        val bustedUri = if (version > 0L && savedBase.startsWith("file://")) "$savedBase?v=$version" else savedBase
        return CoverRefreshResult(bustedUri, changed = true)
    }

    internal data class FastTagReadResult(
        val title: String? = null,
        val artist: String? = null,
        val albumArtist: String? = null,
        val album: String? = null,
        val trackNumber: Int = 0,
        val discNumber: Int = 0,
        val durationMs: Long = 0L,
        val lyrics: String? = null,
        val allLyrics: List<EmbeddedLyricEntry> = emptyList(),
        val coverBytes: ByteArray? = null,
        val replayGain: ReplayGainInfo = ReplayGainInfo(),
        val headerSpecs: AudioQualityInspector.RawAudioSpecs = AudioQualityInspector.RawAudioSpecs(),
        val readOk: Boolean = false,
    )

    /**
     * Container-aware metadata reader that reads ONLY header/tag bytes via [FileChannel] seeking
     * (never blindly buffering 16 MB of audio frames into heap).
     */
    private fun readContainerTagsFast(
        context: Context,
        uri: Uri,
        includeCover: Boolean,
    ): FastTagReadResult {
        // Primary path: seekable FileChannel avoids reading audio frames and skips PICTURE blocks when not needed
        val fdResult = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                    val fileSize = ch.size()
                    if (fileSize < 4L) return@use null
                    val sigBuf = ByteBuffer.allocate(minOf(12L, fileSize).toInt())
                    if (ch.read(sigBuf, 0L) < 4) return@use null
                    val sig = sigBuf.array()
                    val sigLen = sigBuf.position()
                    when {
                        sig.startsWithAscii("ID3") && sigLen >= 10 -> {
                            val tagSize = syncSafeInt(sig, 6)
                            val hasFooter = (sig[5].toInt() and 0x10) != 0
                            val afterId3 = 10L + tagSize.toLong() + if (hasFooter) 10L else 0L
                            val detectedFormat = if (afterId3 in 10L until fileSize) {
                                val postSig = readChannelBytes(ch, afterId3, minOf(12L, fileSize - afterId3).toInt())
                                when {
                                    postSig == null -> "MP3"
                                    postSig.startsWithAscii("fLaC") -> "FLAC"
                                    (postSig.startsWithAscii("RIFF") || postSig.startsWithAscii("RF64")) &&
                                        postSig.size >= 12 &&
                                        String(postSig, 8, 4, Charsets.ISO_8859_1) == "WAVE" -> "WAV"
                                    postSig.startsWithAscii("FORM") &&
                                        postSig.size >= 12 &&
                                        (String(postSig, 8, 4, Charsets.ISO_8859_1) == "AIFF" ||
                                            String(postSig, 8, 4, Charsets.ISO_8859_1) == "AIFC") -> "AIFF"
                                    postSig.startsWithAscii("DSD ") -> "DSD"
                                    postSig.startsWithAscii("MAC ") -> "APE"
                                    postSig.startsWithAscii("wvpk") -> "WV"
                                    else -> "MP3"
                                }
                            } else {
                                "MP3"
                            }
                            val toRead = minOf(10L + tagSize.toLong(), fileSize, MAX_SCAN_BYTES.toLong()).toInt()
                            val id3Bytes = if (!includeCover && toRead > 256 * 1024) {
                                // Fast path: read frames selectively and seek past large APIC artwork frames
                                parseId3v2FromChannel(ch, fileSize)?.let { parsed ->
                                    return@use FastTagReadResult(
                                        title = parsed.title,
                                        artist = parsed.artist,
                                        albumArtist = parsed.albumArtist,
                                        album = parsed.album,
                                        trackNumber = parsed.trackNumber,
                                        discNumber = parsed.discNumber,
                                        lyrics = parsed.lyrics,
                                        allLyrics = parsed.allLyrics,
                                        coverBytes = null,
                                        replayGain = parsed.replayGain,
                                        headerSpecs = AudioQualityInspector.RawAudioSpecs(format = detectedFormat),
                                        readOk = true,
                                    )
                                }
                                readChannelBytes(ch, 0L, toRead)
                            } else {
                                readChannelBytes(ch, 0L, toRead)
                            }
                            if (id3Bytes != null) {
                                val parsed = parseId3v2(id3Bytes)
                                FastTagReadResult(
                                    title = parsed.title,
                                    artist = parsed.artist,
                                    albumArtist = parsed.albumArtist,
                                    album = parsed.album,
                                    trackNumber = parsed.trackNumber,
                                    discNumber = parsed.discNumber,
                                    lyrics = parsed.lyrics,
                                    allLyrics = parsed.allLyrics,
                                    coverBytes = if (includeCover) parsed.coverBytes else null,
                                    replayGain = parsed.replayGain,
                                    headerSpecs = AudioQualityInspector.RawAudioSpecs(format = detectedFormat),
                                    readOk = parsed.lyrics != null || toRead < MAX_SCAN_BYTES,
                                )
                            } else null
                        }
                        sig.startsWithAscii("fLaC") -> {
                            val parsed = parseFlacFromChannel(ch, fileSize, includeCover = includeCover)
                            val specs = parsed.second
                            val tag = parsed.first
                            FastTagReadResult(
                                lyrics = tag.lyrics,
                                allLyrics = tag.allLyrics,
                                coverBytes = if (includeCover) tag.coverBytes else null,
                                replayGain = tag.replayGain,
                                headerSpecs = specs,
                                readOk = true,
                            )
                        }
                        sig.startsWithAscii("OggS") -> {
                            val toRead = minOf(fileSize, MAX_OGG_SCAN_BYTES.toLong()).toInt()
                            val initialSize = minOf(toRead, 64 * 1024)
                            val firstChunk = readChannelBytes(ch, 0L, initialSize) ?: return@use null
                            var parsed = parseOggComments(firstChunk)
                            if (parsed.lyrics == null && parsed.replayGain.gainDb == null && toRead > initialSize) {
                                readChannelBytes(ch, 0L, toRead)?.let { bigger ->
                                    parsed = parseOggComments(bigger)
                                }
                            }
                            val specs = AudioQualityInspector.parseContainerHeader(firstChunk)
                            FastTagReadResult(
                                lyrics = parsed.lyrics,
                                allLyrics = parsed.allLyrics,
                                coverBytes = null,
                                replayGain = parsed.replayGain,
                                headerSpecs = specs,
                                readOk = true,
                            )
                        }
                        sigLen >= 12 &&
                            sig[4] == 'f'.code.toByte() &&
                            sig[5] == 't'.code.toByte() &&
                            sig[6] == 'y'.code.toByte() &&
                            sig[7] == 'p'.code.toByte() -> {
                            val (parsed, mp4Specs) = parseMp4FromChannel(ch, fileSize, includeCover = includeCover)
                            FastTagReadResult(
                                lyrics = parsed.lyrics,
                                allLyrics = parsed.allLyrics,
                                coverBytes = if (includeCover) parsed.coverBytes else null,
                                replayGain = parsed.replayGain,
                                headerSpecs = mp4Specs,
                                readOk = true,
                            )
                        }
                        sigLen >= 12 &&
                            (sig.startsWithAscii("RIFF") || sig.startsWithAscii("RF64")) &&
                            sig[8] == 'W'.code.toByte() &&
                            sig[9] == 'A'.code.toByte() &&
                            sig[10] == 'V'.code.toByte() &&
                            sig[11] == 'E'.code.toByte() -> {
                            parseWavFromChannel(ch, fileSize, includeCover = includeCover)
                        }
                        else -> {
                            val probeLen = minOf(fileSize, FAST_PROBE_BYTES.toLong()).toInt()
                            val probe = readChannelBytes(ch, 0L, probeLen) ?: return@use null
                            FastTagReadResult(
                                headerSpecs = AudioQualityInspector.parseContainerHeader(probe),
                                readOk = true,
                            )
                        }
                    }
                }
            }
        }.getOrNull()
        if (fdResult != null) return fdResult

        // Fallback for non-seekable streams: read small initial probe only
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val probe = readUpTo(stream, FAST_PROBE_BYTES)
                val specs = AudioQualityInspector.parseContainerHeader(probe)
                when {
                    probe.startsWithAscii("ID3") && probe.size >= 10 -> {
                        val tagSize = syncSafeInt(probe, 6)
                        val target = minOf(10L + tagSize.toLong(), MAX_SCAN_BYTES.toLong()).toInt()
                        val full = if (target > probe.size) {
                            probe + readUpTo(stream, target - probe.size)
                        } else {
                            probe
                        }
                        val parsed = parseId3v2(full)
                        FastTagReadResult(
                            title = parsed.title,
                            artist = parsed.artist,
                            albumArtist = parsed.albumArtist,
                            album = parsed.album,
                            trackNumber = parsed.trackNumber,
                            discNumber = parsed.discNumber,
                            lyrics = parsed.lyrics,
                            allLyrics = parsed.allLyrics,
                            coverBytes = if (includeCover) parsed.coverBytes else null,
                            replayGain = parsed.replayGain,
                            headerSpecs = specs.copy(format = specs.format.ifBlank { "MP3" }),
                            readOk = parsed.lyrics != null || full.size < MAX_SCAN_BYTES,
                        )
                    }
                    probe.size >= 12 &&
                        (probe.startsWithAscii("RIFF") || probe.startsWithAscii("RF64")) &&
                        probe[8] == 'W'.code.toByte() &&
                        probe[9] == 'A'.code.toByte() &&
                        probe[10] == 'V'.code.toByte() &&
                        probe[11] == 'E'.code.toByte() -> {
                        val parsed = parseWav(probe, includeCover = includeCover)
                        FastTagReadResult(
                            title = parsed.title,
                            artist = parsed.artist,
                            albumArtist = parsed.albumArtist,
                            album = parsed.album,
                            trackNumber = parsed.trackNumber,
                            discNumber = parsed.discNumber,
                            lyrics = parsed.lyrics,
                            allLyrics = parsed.allLyrics,
                            coverBytes = if (includeCover) parsed.coverBytes else null,
                            replayGain = parsed.replayGain,
                            headerSpecs = specs.copy(format = specs.format.ifBlank { "WAV" }),
                            readOk = true,
                        )
                    }
                    probe.startsWithAscii("fLaC") -> {
                        val parsed = parseFlac(probe)
                        FastTagReadResult(
                            lyrics = parsed.lyrics,
                            allLyrics = parsed.allLyrics,
                            coverBytes = if (includeCover) parsed.coverBytes else null,
                            replayGain = parsed.replayGain,
                            headerSpecs = specs.copy(format = specs.format.ifBlank { "FLAC" }),
                            readOk = parsed.lyrics != null,
                        )
                    }
                    probe.startsWithAscii("OggS") -> {
                        val parsed = parseOggComments(probe)
                        FastTagReadResult(
                            lyrics = parsed.lyrics,
                            allLyrics = parsed.allLyrics,
                            replayGain = parsed.replayGain,
                            headerSpecs = specs,
                            readOk = true,
                        )
                    }
                    else -> FastTagReadResult(headerSpecs = specs, readOk = true)
                }
            } ?: FastTagReadResult()
        }.getOrDefault(FastTagReadResult())
    }

    private fun readChannelBytes(ch: FileChannel, offset: Long, length: Int): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val buf = ByteBuffer.allocate(length)
        var total = 0
        while (total < length) {
            val r = ch.read(buf, offset + total)
            if (r <= 0) break
            total += r
        }
        if (total <= 0) return null
        return if (total == length) buf.array() else buf.array().copyOf(total)
    }

    private fun parseId3v2FromChannel(
        ch: FileChannel,
        fileSize: Long,
        startOffset: Long = 0L,
        endLimit: Long = fileSize,
    ): TagParseResult? {
        val safeEnd = endLimit.coerceAtMost(fileSize)
        if (startOffset + 10L > safeEnd) return null
        val header = readChannelBytes(ch, startOffset, 10) ?: return null
        if (!header.startsWithAscii("ID3")) return null
        val majorVersion = header[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return null
        val flags = header[5].toInt() and 0xFF
        // Fall back to full buffer parser for global unsync ID3v2.3
        if ((flags and 0x80) != 0 && majorVersion == 3) return null

        val tagSize = syncSafeInt(header, 6)
        val tagEnd = minOf(startOffset + 10L + tagSize.toLong(), safeEnd, (startOffset + 10L + MAX_SCAN_BYTES).coerceAtMost(safeEnd))
        var pos = startOffset + 10L
        if ((flags and 0x40) != 0 && pos + 4L <= tagEnd) {
            val extBuf = readChannelBytes(ch, pos, 4) ?: return null
            val extSize = if (majorVersion == 4) syncSafeInt(extBuf, 0) else bigEndianInt(extBuf, 0) + 4
            if (extSize > 0 && pos + extSize <= tagEnd) pos += extSize
        }

        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
        val rgCollector = ReplayGainCollector()
        val syltCandidates = mutableListOf<EmbeddedLyricEntry>()
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var trackNumber = 0
        var discNumber = 0
        while (pos + 10L <= tagEnd) {
            val fh = readChannelBytes(ch, pos, 10) ?: break
            if (fh.size < 10) break
            val frameId = String(fh, 0, 4, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break
            val frameSize = if (majorVersion == 4) {
                val syncSize = syncSafeInt(fh, 4)
                val rawSize = bigEndianInt(fh, 4)
                val syncNext = pos + 10L + syncSize
                val isValidSync = syncSize > 0 && syncNext <= tagEnd && (
                    syncNext == tagEnd || (
                        syncNext + 4L <= tagEnd &&
                            readChannelBytes(ch, syncNext, 4)?.let { looksLikeFrameId(it, 0) } == true
                        )
                    )
                if (isValidSync) syncSize
                else if (rawSize > 0 && pos + 10L + rawSize <= safeEnd) rawSize
                else syncSize
            } else {
                bigEndianInt(fh, 4)
            }
            if (frameSize <= 0 || pos + 10L + frameSize > safeEnd) break
            val frameFlags2 = fh[9].toInt() and 0xFF
            val payloadStart = pos + 10L
            val nextPos = payloadStart + frameSize
            val isCompressed = if (majorVersion == 4) (frameFlags2 and 0x08) != 0 else (frameFlags2 and 0x80) != 0
            val isEncrypted = if (majorVersion == 4) (frameFlags2 and 0x04) != 0 else (frameFlags2 and 0x40) != 0
            val isTextFrame = frameId == "TIT2" || frameId == "TPE1" || frameId == "TPE2" ||
                frameId == "TALB" || frameId == "TRCK" || frameId == "TPOS"
            val isLyricFrame = frameId == "USLT" || frameId == "TXXX" || frameId == "SYLT"
            val maxAllowed = if (isTextFrame) 1024 * 1024 else 4 * 1024 * 1024
            if (!isCompressed && !isEncrypted && frameSize <= maxAllowed && (isLyricFrame || isTextFrame)) {
                val rawPayload = readChannelBytes(ch, payloadStart, frameSize)
                if (rawPayload != null) {
                    val frameUnsync = majorVersion == 4 && (frameFlags2 and 0x02) != 0
                    val bytes = if (frameUnsync) removeUnsynchronisation(rawPayload, 0, rawPayload.size) else rawPayload
                    var pStart = 0
                    if (majorVersion == 4 && (frameFlags2 and 0x01) != 0) {
                        if (pStart + 4 <= bytes.size) pStart += 4 else pStart = bytes.size
                    }
                    when (frameId) {
                        "TIT2" -> if (title == null) title = parseTextFrame(bytes, pStart, bytes.size)
                        "TPE1" -> if (artist == null) artist = parseTextFrame(bytes, pStart, bytes.size)
                        "TPE2" -> if (albumArtist == null) albumArtist = parseTextFrame(bytes, pStart, bytes.size)
                        "TALB" -> if (album == null) album = parseTextFrame(bytes, pStart, bytes.size)
                        "TRCK" -> if (trackNumber <= 0) {
                            parseTextFrame(bytes, pStart, bytes.size)?.let {
                                trackNumber = LibraryCatalog.parseTagNumber(it)
                            }
                        }
                        "TPOS" -> if (discNumber <= 0) {
                            parseTextFrame(bytes, pStart, bytes.size)?.let {
                                discNumber = LibraryCatalog.parseTagNumber(it)
                            }
                        }
                        "USLT" -> parseUsltFrame(bytes, pStart, bytes.size)?.let {
                            lyricsCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "USLT"))
                        }
                        "TXXX" -> parseTxxxFrame(bytes, pStart, bytes.size)?.let { pair ->
                            val desc = pair.first.trim()
                            val descUpper = desc.uppercase()
                            if (descUpper.contains("TTML") || descUpper.contains("LYRIC") ||
                                descUpper.contains("ELRC") || descUpper.contains("LRC")
                            ) {
                                val label = if (desc.isNotEmpty()) "TXXX:$desc" else "TXXX"
                                lyricsCandidates.add(EmbeddedLyricEntry(content = pair.second, tagLabel = label))
                            } else if (descUpper.startsWith("REPLAYGAIN_") || descUpper == "R128_TRACK_GAIN") {
                                rgCollector.record(descUpper, pair.second)
                            }
                        }
                        "SYLT" -> parseSyltFrame(bytes, pStart, bytes.size)?.let {
                            syltCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "SYLT"))
                        }
                    }
                }
            }
            pos = nextPos
        }

        val allLyrics = buildSortedLyricEntries(lyricsCandidates, syltCandidates)
        return TagParseResult(
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            album = album,
            trackNumber = trackNumber,
            discNumber = discNumber,
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            replayGain = rgCollector.build(),
        )
    }

    private fun parseFlacFromChannel(
        ch: FileChannel,
        fileSize: Long,
        includeCover: Boolean,
    ): Pair<TagParseResult, AudioQualityInspector.RawAudioSpecs> {
        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
        val rgCollector = ReplayGainCollector()
        var coverBytes: ByteArray? = null
        var specs = AudioQualityInspector.RawAudioSpecs(format = "FLAC")
        val hdr = ByteArray(4)
        val hdrBuf = ByteBuffer.wrap(hdr)
        var pos = 4L

        while (pos + 4L <= fileSize) {
            hdrBuf.clear()
            if (ch.read(hdrBuf, pos) < 4) break
            val headerByte = hdr[0].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val blockType = headerByte and 0x7F
            val length = ((hdr[1].toInt() and 0xFF) shl 16) or
                ((hdr[2].toInt() and 0xFF) shl 8) or
                (hdr[3].toInt() and 0xFF)
            val blockStart = pos + 4L
            val blockEnd = blockStart + length.toLong()
            if (length < 0 || blockEnd > fileSize) break

            when (blockType) {
                0 -> if (length >= 18) {
                    val info = readChannelBytes(ch, blockStart, minOf(length, 34))
                    if (info != null && info.size >= 14) {
                        val sr = ((info[10].toInt() and 0xFF) shl 12) or
                            ((info[11].toInt() and 0xFF) shl 4) or
                            ((info[12].toInt() and 0xF0) ushr 4)
                        val channels = ((info[12].toInt() and 0x0E) ushr 1) + 1
                        val bps = (((info[12].toInt() and 0x01) shl 4) or
                            ((info[13].toInt() and 0xF0) ushr 4)) + 1
                        specs = AudioQualityInspector.RawAudioSpecs(
                            format = "FLAC",
                            sampleRateHz = sr.takeIf { it in 8_000..768_000 } ?: 0,
                            bitDepth = bps.takeIf { it in 8..32 } ?: 0,
                            channels = channels.takeIf { it in 1..16 } ?: 0,
                        )
                    }
                }
                4 -> if (length <= 8 * 1024 * 1024) {
                    readChannelBytes(ch, blockStart, length)?.let { bytes ->
                        parseVorbisComments(bytes, 0, bytes.size, lyricsCandidates, rgCollector)
                    }
                }
                6 -> if (includeCover && coverBytes == null && length <= MAX_SCAN_BYTES) {
                    readChannelBytes(ch, blockStart, length)?.let { bytes ->
                        coverBytes = parseFlacPicture(bytes, 0, bytes.size)
                    }
                }
            }
            if (isLast) break
            pos = blockEnd
        }

        val allLyrics = buildSortedLyricEntries(lyricsCandidates)
        return TagParseResult(
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        ) to specs
    }

    private fun parseMp4FromChannel(
        ch: FileChannel,
        fileSize: Long,
        includeCover: Boolean,
    ): Pair<TagParseResult, AudioQualityInspector.RawAudioSpecs> {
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
                val moovBytes = readChannelBytes(ch, pos, size.toInt())
                    ?: return TagParseResult() to AudioQualityInspector.RawAudioSpecs(format = "M4A")
                val alacSpecs = AudioQualityInspector.parseAlacConfigFromBytes(moovBytes)
                val isAlac = alacSpecs != null || indexOfBytes(moovBytes, "alac".toByteArray(Charsets.ISO_8859_1)) >= 0
                val parsed = parseMp4Atoms(moovBytes, includeCover = includeCover)
                val specs = alacSpecs ?: AudioQualityInspector.RawAudioSpecs(format = if (isAlac) "ALAC" else "M4A")
                return parsed to specs
            }
            pos += size
        }
        return TagParseResult() to AudioQualityInspector.RawAudioSpecs(format = "M4A")
    }

    internal data class TagParseResult(
        val title: String? = null,
        val artist: String? = null,
        val albumArtist: String? = null,
        val album: String? = null,
        val trackNumber: Int = 0,
        val discNumber: Int = 0,
        val lyrics: String? = null,
        val allLyrics: List<EmbeddedLyricEntry> = emptyList(),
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
        if (majorVersion == 2) return parseId3v22(data)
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
        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
        val rgCollector = ReplayGainCollector()
        val syltCandidates = mutableListOf<EmbeddedLyricEntry>()
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var trackNumber = 0
        var discNumber = 0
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
                "TIT2" -> if (title == null) title = parseTextFrame(frameBytes, payloadStart, payloadEnd)
                "TPE1" -> if (artist == null) artist = parseTextFrame(frameBytes, payloadStart, payloadEnd)
                "TPE2" -> if (albumArtist == null) albumArtist = parseTextFrame(frameBytes, payloadStart, payloadEnd)
                "TALB" -> if (album == null) album = parseTextFrame(frameBytes, payloadStart, payloadEnd)
                "TRCK" -> if (trackNumber <= 0) {
                    parseTextFrame(frameBytes, payloadStart, payloadEnd)?.let {
                        trackNumber = LibraryCatalog.parseTagNumber(it)
                    }
                }
                "TPOS" -> if (discNumber <= 0) {
                    parseTextFrame(frameBytes, payloadStart, payloadEnd)?.let {
                        discNumber = LibraryCatalog.parseTagNumber(it)
                    }
                }
                "USLT" -> {
                    parseUsltFrame(frameBytes, payloadStart, payloadEnd)?.let {
                        lyricsCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "USLT"))
                    }
                }
                "TXXX" -> {
                    val pair = parseTxxxFrame(frameBytes, payloadStart, payloadEnd)
                    if (pair != null) {
                        val desc = pair.first.trim()
                        val descUpper = desc.uppercase()
                        if (descUpper.contains("TTML") || descUpper.contains("LYRIC") ||
                            descUpper.contains("ELRC") || descUpper.contains("LRC")
                        ) {
                            val label = if (desc.isNotEmpty()) "TXXX:$desc" else "TXXX"
                            lyricsCandidates.add(EmbeddedLyricEntry(content = pair.second, tagLabel = label))
                        } else if (descUpper.startsWith("REPLAYGAIN_") || descUpper == "R128_TRACK_GAIN") {
                            rgCollector.record(descUpper, pair.second)
                        }
                    }
                }
                "SYLT" -> {
                    parseSyltFrame(frameBytes, payloadStart, payloadEnd)?.let {
                        syltCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "SYLT"))
                    }
                }
                "APIC" -> {
                    if (coverBytes == null) {
                        coverBytes = parseApicFrame(frameBytes, payloadStart, payloadEnd)
                    }
                }
            }
        }

        val allLyrics = buildSortedLyricEntries(lyricsCandidates, syltCandidates)
        return TagParseResult(
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            album = album,
            trackNumber = trackNumber,
            discNumber = discNumber,
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
    }

    private fun parseId3v22(data: ByteArray): TagParseResult {
        if (data.size < 10) return TagParseResult()
        val flags = data[5].toInt() and 0xFF
        val tagSize = syncSafeInt(data, 6)
        val rawTagEnd = (10 + tagSize).coerceAtMost(data.size)
        val globalUnsync = (flags and 0x80) != 0
        val effectiveData = if (globalUnsync) {
            data.copyOfRange(0, 10) + removeUnsynchronisation(data, 10, rawTagEnd)
        } else {
            data
        }
        val tagEnd = if (globalUnsync) effectiveData.size else rawTagEnd

        var pos = 10
        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
        val rgCollector = ReplayGainCollector()
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var trackNumber = 0
        var discNumber = 0
        var coverBytes: ByteArray? = null

        while (pos + 6 <= tagEnd) {
            val frameId = String(effectiveData, pos, 3, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break
            val frameSize = ((effectiveData[pos + 3].toInt() and 0xFF) shl 16) or
                ((effectiveData[pos + 4].toInt() and 0xFF) shl 8) or
                (effectiveData[pos + 5].toInt() and 0xFF)
            if (frameSize <= 0 || pos + 6 + frameSize > effectiveData.size) break
            val payloadStart = pos + 6
            val payloadEnd = payloadStart + frameSize
            pos = payloadEnd

            when (frameId) {
                "TT2" -> if (title == null) title = parseTextFrame(effectiveData, payloadStart, payloadEnd)
                "TP1" -> if (artist == null) artist = parseTextFrame(effectiveData, payloadStart, payloadEnd)
                "TP2" -> if (albumArtist == null) albumArtist = parseTextFrame(effectiveData, payloadStart, payloadEnd)
                "TAL" -> if (album == null) album = parseTextFrame(effectiveData, payloadStart, payloadEnd)
                "TRK" -> if (trackNumber <= 0) {
                    parseTextFrame(effectiveData, payloadStart, payloadEnd)?.let {
                        trackNumber = LibraryCatalog.parseTagNumber(it)
                    }
                }
                "TPA" -> if (discNumber <= 0) {
                    parseTextFrame(effectiveData, payloadStart, payloadEnd)?.let {
                        discNumber = LibraryCatalog.parseTagNumber(it)
                    }
                }
                "ULT" -> {
                    parseUsltFrame(effectiveData, payloadStart, payloadEnd)?.let {
                        lyricsCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "ULT"))
                    }
                }
                "TXX" -> {
                    val pair = parseTxxxFrame(effectiveData, payloadStart, payloadEnd)
                    if (pair != null) {
                        val desc = pair.first.trim()
                        val descUpper = desc.uppercase()
                        if (descUpper.contains("TTML") || descUpper.contains("LYRIC") ||
                            descUpper.contains("ELRC") || descUpper.contains("LRC")
                        ) {
                            val label = if (desc.isNotEmpty()) "TXX:$desc" else "TXX"
                            lyricsCandidates.add(EmbeddedLyricEntry(content = pair.second, tagLabel = label))
                        } else if (descUpper.startsWith("REPLAYGAIN_") || descUpper == "R128_TRACK_GAIN") {
                            rgCollector.record(descUpper, pair.second)
                        }
                    }
                }
                "PIC" -> {
                    if (coverBytes == null && payloadEnd - payloadStart > 6) {
                        val encoding = effectiveData[payloadStart].toInt() and 0xFF
                        val descStart = payloadStart + 5 // encoding(1) + imageFormat(3) + pictureType(1)
                        val imgStart = skipNullTerminated(effectiveData, descStart, payloadEnd, encoding)
                        if (imgStart != null && imgStart < payloadEnd) {
                            coverBytes = effectiveData.copyOfRange(imgStart, payloadEnd)
                        }
                    }
                }
            }
        }

        val allLyrics = buildSortedLyricEntries(lyricsCandidates)
        return TagParseResult(
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            album = album,
            trackNumber = trackNumber,
            discNumber = discNumber,
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
    }

    private fun parseTextFrame(data: ByteArray, start: Int, end: Int): String? {
        if (end - start < 2) return null
        val encoding = data[start].toInt() and 0xFF
        val decoded = decodeId3Text(data, start + 1, end - start - 1, encoding)
            .removePrefix("\uFEFF")
            .trim('\u0000', ' ', '\r', '\n', '\t')
        if (decoded.isEmpty()) return null
        return decoded.split('\u0000')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("/")
            .takeIf { it.isNotEmpty() }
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

    // --- WAV / RF64 (`id3 ` / `ID3 ` ID3v2 chunks, trailing raw ID3v2, LIST/INFO) ---
    private data class RiffInfoTags(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val trackNumber: Int = 0,
    )

    internal fun parseWav(data: ByteArray, includeCover: Boolean = true): TagParseResult {
        if (data.size < 12) return TagParseResult()
        val isRiff = data.startsWithAscii("RIFF")
        val isRf64 = data.startsWithAscii("RF64")
        if ((!isRiff && !isRf64) ||
            data[8] != 'W'.code.toByte() ||
            data[9] != 'A'.code.toByte() ||
            data[10] != 'V'.code.toByte() ||
            data[11] != 'E'.code.toByte()
        ) {
            return TagParseResult()
        }

        var pos = 12L
        val fileSize = data.size.toLong()
        var rf64DataSize = -1L
        var id3Result: TagParseResult? = null
        var infoTags: RiffInfoTags? = null

        while (pos + 8L <= fileSize) {
            val p = pos.toInt()
            if (isRawTrailingId3Header(data, p)) {
                val rawLen = 10L + syncSafeInt(data, p + 6).toLong()
                val readLen = minOf(rawLen, fileSize - pos, MAX_SCAN_BYTES.toLong()).toInt()
                if (readLen >= 10) {
                    val parsed = parseId3v2(data.copyOfRange(p, p + readLen))
                    id3Result = mergeId3Results(id3Result, parsed, includeCover)
                }
                break
            }
            val isId3Chunk = isWavId3ChunkId(data, p)
            if (!isId3Chunk && !isPrintableFourCc(data, p)) {
                if (data[p] == 0.toByte()) {
                    var skipped = 0
                    val maxSkip = minOf(16L, fileSize - pos).toInt()
                    while (skipped < maxSkip && data[p + skipped] == 0.toByte()) {
                        skipped++
                    }
                    if (skipped > 0 && skipped < maxSkip) {
                        pos += skipped.toLong()
                        continue
                    }
                }
                break
            }
            val chunkId = String(data, p, 4, Charsets.ISO_8859_1)
            val rawChunkSize = littleEndianInt(data, p + 4).toLong() and 0xFFFFFFFFL
            val chunkSize = if (isRf64 && chunkId == "data" && rawChunkSize == 0xFFFFFFFFL && rf64DataSize > 0L) {
                rf64DataSize
            } else {
                rawChunkSize
            }
            val payloadStart = pos + 8L
            if (payloadStart > fileSize) break

            when {
                chunkId == "ds64" && isRf64 && chunkSize >= 16L && payloadStart + 16L <= fileSize -> {
                    rf64DataSize = littleEndianLong(data, payloadStart.toInt() + 8)
                }
                isId3Chunk && chunkSize >= 10L -> {
                    val avail = minOf(chunkSize, fileSize - payloadStart, MAX_SCAN_BYTES.toLong()).toInt()
                    if (avail >= 10) {
                        val parsed = parseId3v2(data.copyOfRange(payloadStart.toInt(), payloadStart.toInt() + avail))
                        id3Result = mergeId3Results(id3Result, parsed, includeCover)
                    }
                }
                chunkId == "LIST" && chunkSize in 12L..(1024L * 1024L) && payloadStart + chunkSize <= fileSize -> {
                    val ps = payloadStart.toInt()
                    if (String(data, ps, 4, Charsets.ISO_8859_1) == "INFO") {
                        val parsedInfo = parseRiffListInfo(data, ps + 4, ps + chunkSize.toInt())
                        infoTags = mergeRiffInfo(infoTags, parsedInfo)
                    }
                }
            }

            if (payloadStart + chunkSize > fileSize) break
            var nextPos = payloadStart + chunkSize + (chunkSize and 1L)
            if ((chunkSize and 1L) == 1L && nextPos + 4L <= fileSize &&
                !isPrintableFourCc(data, nextPos.toInt()) &&
                !isWavId3ChunkId(data, nextPos.toInt()) &&
                !isRawTrailingId3Header(data, nextPos.toInt()) &&
                (isPrintableFourCc(data, (nextPos - 1L).toInt()) ||
                    isWavId3ChunkId(data, (nextPos - 1L).toInt()) ||
                    isRawTrailingId3Header(data, (nextPos - 1L).toInt()))
            ) {
                nextPos -= 1L
            }
            if (nextPos <= pos) break
            pos = nextPos
        }

        return mergeWavTagResults(id3Result, infoTags, includeCover)
    }

    internal fun parseWavFromChannel(
        ch: FileChannel,
        fileSize: Long,
        includeCover: Boolean,
    ): FastTagReadResult {
        val sig = readChannelBytes(ch, 0L, 12) ?: return FastTagReadResult(
            headerSpecs = AudioQualityInspector.RawAudioSpecs(format = "WAV"),
            readOk = true,
        )
        val isRf64 = sig.startsWithAscii("RF64")
        var pos = 12L
        var rf64DataSize = -1L
        var dataSizeBytes = 0L
        var byteRate = 0
        var specs = AudioQualityInspector.RawAudioSpecs(format = "WAV")
        var id3Result: TagParseResult? = null
        var infoTags: RiffInfoTags? = null
        val hdr = ByteArray(10)

        while (pos + 8L <= fileSize) {
            val hdrRead = readChannelBytes(ch, pos, 8) ?: break
            if (hdrRead.size < 8) break
            System.arraycopy(hdrRead, 0, hdr, 0, 8)

            if (pos + 10L <= fileSize && hdr[0] == 'I'.code.toByte() && hdr[1] == 'D'.code.toByte() && hdr[2] == '3'.code.toByte()) {
                val tail = readChannelBytes(ch, pos, 10)
                if (tail != null && isRawTrailingId3Header(tail, 0)) {
                    val rawLen = 10L + syncSafeInt(tail, 6).toLong()
                    val avail = minOf(rawLen, fileSize - pos)
                    readId3FromChannel(ch, fileSize, pos, avail, includeCover)?.let {
                        id3Result = mergeId3Results(id3Result, it, includeCover)
                    }
                    break
                }
            }

            val isId3Chunk = isWavId3ChunkId(hdr, 0)
            if (!isId3Chunk && !isPrintableFourCc(hdr, 0)) {
                if (hdr[0] == 0.toByte()) {
                    var skipped = 0
                    val probeLen = minOf(16L, fileSize - pos).toInt()
                    val padBuf = readChannelBytes(ch, pos, probeLen) ?: break
                    while (skipped < padBuf.size && padBuf[skipped] == 0.toByte()) {
                        skipped++
                    }
                    if (skipped > 0 && skipped < padBuf.size) {
                        pos += skipped.toLong()
                        continue
                    }
                }
                break
            }
            val chunkId = String(hdr, 0, 4, Charsets.ISO_8859_1)
            val rawChunkSize = littleEndianInt(hdr, 4).toLong() and 0xFFFFFFFFL
            val chunkSize = if (isRf64 && chunkId == "data" && rawChunkSize == 0xFFFFFFFFL && rf64DataSize > 0L) {
                rf64DataSize
            } else {
                rawChunkSize
            }
            val payloadStart = pos + 8L
            if (payloadStart > fileSize) break

            when {
                chunkId == "fmt " && chunkSize >= 16L && payloadStart + 16L <= fileSize -> {
                    val fmtBytes = readChannelBytes(ch, payloadStart, minOf(chunkSize, 40L).toInt())
                    if (fmtBytes != null && fmtBytes.size >= 16) {
                        val buf = ByteBuffer.wrap(fmtBytes, 0, fmtBytes.size).order(ByteOrder.LITTLE_ENDIAN)
                        val audioFormat = buf.short.toInt() and 0xFFFF
                        val channels = buf.short.toInt() and 0xFFFF
                        val sampleRate = buf.int
                        byteRate = buf.int
                        buf.short // blockAlign
                        val containerBits = buf.short.toInt() and 0xFFFF
                        val bitsPerSample = if (audioFormat == 0xFFFE && fmtBytes.size >= 20) {
                            buf.short // cbSize
                            val wValid = buf.short.toInt() and 0xFFFF
                            if (wValid in 8..containerBits) wValid else containerBits
                        } else {
                            containerBits
                        }
                        val kbps = if (byteRate > 0) (byteRate * 8) / 1000 else {
                            (sampleRate * channels * bitsPerSample) / 1000
                        }
                        specs = AudioQualityInspector.RawAudioSpecs(
                            format = "WAV",
                            bitrateKbps = kbps.coerceAtLeast(0),
                            sampleRateHz = sampleRate.takeIf { it in 8_000..768_000 } ?: 0,
                            bitDepth = bitsPerSample.takeIf { it in 8..64 } ?: 0,
                            channels = channels.takeIf { it in 1..32 } ?: 0,
                        )
                    }
                }
                chunkId == "ds64" && isRf64 && chunkSize >= 16L && payloadStart + 16L <= fileSize -> {
                    val ds64Bytes = readChannelBytes(ch, payloadStart, 16)
                    if (ds64Bytes != null && ds64Bytes.size >= 16) {
                        rf64DataSize = littleEndianLong(ds64Bytes, 8)
                    }
                }
                chunkId == "data" -> {
                    dataSizeBytes = chunkSize
                }
                isId3Chunk && chunkSize >= 10L -> {
                    val avail = minOf(chunkSize, fileSize - payloadStart)
                    readId3FromChannel(ch, fileSize, payloadStart, avail, includeCover)?.let {
                        id3Result = mergeId3Results(id3Result, it, includeCover)
                    }
                }
                chunkId == "LIST" && chunkSize in 12L..(1024L * 1024L) && payloadStart + chunkSize <= fileSize -> {
                    val listType = readChannelBytes(ch, payloadStart, 4)
                    if (listType != null && listType.startsWithAscii("INFO")) {
                        val infoLen = (chunkSize - 4L).toInt()
                        readChannelBytes(ch, payloadStart + 4L, infoLen)?.let { infoBytes ->
                            infoTags = mergeRiffInfo(infoTags, parseRiffListInfo(infoBytes, 0, infoBytes.size))
                        }
                    }
                }
            }

            if (payloadStart + chunkSize > fileSize) break
            var nextPos = payloadStart + chunkSize + (chunkSize and 1L)
            if ((chunkSize and 1L) == 1L && nextPos + 4L <= fileSize) {
                val alignedPeek = readChannelBytes(ch, nextPos, 4)
                val alignedValid = alignedPeek != null && (
                    isPrintableFourCc(alignedPeek, 0) ||
                        isWavId3ChunkId(alignedPeek, 0) ||
                        (alignedPeek[0] == 'I'.code.toByte() && alignedPeek[1] == 'D'.code.toByte() && alignedPeek[2] == '3'.code.toByte())
                    )
                if (!alignedValid) {
                    val unpaddedPeek = readChannelBytes(ch, nextPos - 1L, 4)
                    val unpaddedValid = unpaddedPeek != null && (
                        isPrintableFourCc(unpaddedPeek, 0) ||
                            isWavId3ChunkId(unpaddedPeek, 0) ||
                            (unpaddedPeek[0] == 'I'.code.toByte() && unpaddedPeek[1] == 'D'.code.toByte() && unpaddedPeek[2] == '3'.code.toByte())
                        )
                    if (unpaddedValid) {
                        nextPos -= 1L
                    }
                }
            }
            if (nextPos <= pos) break
            pos = nextPos
        }

        val merged = mergeWavTagResults(id3Result, infoTags, includeCover)
        val durationMs = if (dataSizeBytes > 0L && byteRate > 0) {
            ((dataSizeBytes * 1000L) / byteRate.toLong()).coerceAtLeast(0L)
        } else 0L

        return FastTagReadResult(
            title = merged.title,
            artist = merged.artist,
            albumArtist = merged.albumArtist,
            album = merged.album,
            trackNumber = merged.trackNumber,
            discNumber = merged.discNumber,
            durationMs = durationMs,
            lyrics = merged.lyrics,
            allLyrics = merged.allLyrics,
            coverBytes = if (includeCover) merged.coverBytes else null,
            replayGain = merged.replayGain,
            headerSpecs = specs,
            readOk = true,
        )
    }

    private fun readId3FromChannel(
        ch: FileChannel,
        fileSize: Long,
        offset: Long,
        avail: Long,
        includeCover: Boolean,
    ): TagParseResult? {
        if (avail < 10L) return null
        val rawParsed: TagParseResult? = if (!includeCover && avail > 256 * 1024L) {
            parseId3v2FromChannel(ch, fileSize, startOffset = offset, endLimit = offset + avail)
                ?: if (avail <= MAX_SCAN_BYTES.toLong()) {
                    readChannelBytes(ch, offset, avail.toInt())?.let { parseId3v2(it) }
                } else {
                    null
                }
        } else if (avail <= MAX_SCAN_BYTES.toLong()) {
            readChannelBytes(ch, offset, avail.toInt())?.let { parseId3v2(it) }
        } else {
            parseId3v2FromChannel(ch, fileSize, startOffset = offset, endLimit = offset + avail)
        }
        val parsed = rawParsed ?: return null
        return if (includeCover) parsed else parsed.copy(coverBytes = null)
    }

    private fun parseRiffListInfo(data: ByteArray, start: Int, end: Int): RiffInfoTags {
        var pos = start
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var trackNumber = 0

        while (pos + 8 <= end) {
            if (!isPrintableFourCc(data, pos)) break
            val subId = String(data, pos, 4, Charsets.ISO_8859_1)
            val subSize = littleEndianInt(data, pos + 4).toLong() and 0xFFFFFFFFL
            val valStart = pos + 8
            if (valStart.toLong() + subSize > end.toLong()) break
            val valueLen = subSize.toInt()
            when (subId) {
                "INAM" -> if (title == null) title = decodeRiffText(data, valStart, valueLen)
                "IART" -> if (artist == null) artist = decodeRiffText(data, valStart, valueLen)
                "IPRD" -> if (album == null) album = decodeRiffText(data, valStart, valueLen)
                "ITRK", "IPRT" -> if (trackNumber <= 0) {
                    decodeRiffText(data, valStart, valueLen)?.let {
                        trackNumber = LibraryCatalog.parseTagNumber(it)
                    }
                }
            }
            var next = valStart + valueLen + (valueLen and 1)
            if ((valueLen and 1) == 1 && next + 4 <= end &&
                !isPrintableFourCc(data, next) &&
                isPrintableFourCc(data, next - 1)
            ) {
                next -= 1
            }
            if (next <= pos) break
            pos = next
        }
        return RiffInfoTags(
            title = title,
            artist = artist,
            album = album,
            trackNumber = trackNumber,
        )
    }

    private fun decodeRiffText(data: ByteArray, offset: Int, length: Int): String? {
        if (length <= 0) return null
        var trimmedEnd = offset + length
        while (trimmedEnd > offset && data[trimmedEnd - 1] == 0.toByte()) {
            trimmedEnd--
        }
        if (trimmedEnd <= offset) return null
        val len = trimmedEnd - offset
        val hasHighBytes = (offset until trimmedEnd).any { (data[it].toInt() and 0x80) != 0 }
        val raw = if (hasHighBytes) {
            val utf8 = String(data, offset, len, Charsets.UTF_8)
            if (!utf8.contains('\uFFFD')) utf8 else String(data, offset, len, Charsets.ISO_8859_1)
        } else {
            String(data, offset, len, Charsets.ISO_8859_1)
        }
        return raw.removePrefix("\uFEFF")
            .trim('\u0000', ' ', '\r', '\n', '\t')
            .takeIf { it.isNotEmpty() }
    }

    private fun mergeRiffInfo(existing: RiffInfoTags?, incoming: RiffInfoTags): RiffInfoTags {
        if (existing == null) return incoming
        return RiffInfoTags(
            title = existing.title ?: incoming.title,
            artist = existing.artist ?: incoming.artist,
            album = existing.album ?: incoming.album,
            trackNumber = if (existing.trackNumber > 0) existing.trackNumber else incoming.trackNumber,
        )
    }

    private fun mergeId3Results(
        existing: TagParseResult?,
        incoming: TagParseResult,
        includeCover: Boolean,
    ): TagParseResult {
        if (existing == null) {
            return if (includeCover) incoming else incoming.copy(coverBytes = null)
        }
        val mergedLyrics = buildSortedLyricEntries(existing.allLyrics + incoming.allLyrics)
        val mergedRg = ReplayGainInfo(
            gainDb = existing.replayGain.gainDb ?: incoming.replayGain.gainDb,
            peak = existing.replayGain.peak ?: incoming.replayGain.peak,
        )
        return TagParseResult(
            title = existing.title ?: incoming.title,
            artist = existing.artist ?: incoming.artist,
            albumArtist = existing.albumArtist ?: incoming.albumArtist,
            album = existing.album ?: incoming.album,
            trackNumber = if (existing.trackNumber > 0) existing.trackNumber else incoming.trackNumber,
            discNumber = if (existing.discNumber > 0) existing.discNumber else incoming.discNumber,
            lyrics = mergedLyrics.firstOrNull()?.content,
            allLyrics = mergedLyrics,
            coverBytes = if (includeCover) (existing.coverBytes ?: incoming.coverBytes) else null,
            replayGain = mergedRg,
        )
    }

    private fun mergeWavTagResults(
        id3: TagParseResult?,
        info: RiffInfoTags?,
        includeCover: Boolean,
    ): TagParseResult {
        return TagParseResult(
            title = id3?.title ?: info?.title,
            artist = id3?.artist ?: info?.artist,
            albumArtist = id3?.albumArtist,
            album = id3?.album ?: info?.album,
            trackNumber = when {
                (id3?.trackNumber ?: 0) > 0 -> id3?.trackNumber ?: 0
                else -> info?.trackNumber ?: 0
            },
            discNumber = id3?.discNumber ?: 0,
            lyrics = id3?.lyrics,
            allLyrics = id3?.allLyrics.orEmpty(),
            coverBytes = if (includeCover) id3?.coverBytes else null,
            replayGain = id3?.replayGain ?: ReplayGainInfo(),
        )
    }

    private fun isPrintableFourCc(data: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + 4 > data.size) return false
        for (i in 0 until 4) {
            val c = data[offset + i].toInt() and 0xFF
            if (c !in 0x20..0x7E) return false
        }
        return true
    }

    private fun isWavId3ChunkId(data: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + 4 > data.size) return false
        val c0 = data[offset].toInt() and 0xFF
        val c1 = data[offset + 1].toInt() and 0xFF
        val c2 = data[offset + 2].toInt() and 0xFF
        val c3 = data[offset + 3].toInt() and 0xFF
        return (c0 == 'i'.code || c0 == 'I'.code) &&
            (c1 == 'd'.code || c1 == 'D'.code) &&
            c2 == '3'.code &&
            (c3 == ' '.code || c3 == 0)
    }

    private fun isRawTrailingId3Header(data: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + 10 > data.size) return false
        if (data[offset] != 'I'.code.toByte() ||
            data[offset + 1] != 'D'.code.toByte() ||
            data[offset + 2] != '3'.code.toByte()
        ) {
            return false
        }
        val major = data[offset + 3].toInt() and 0xFF
        val rev = data[offset + 4].toInt() and 0xFF
        if (major !in 2..4 || rev != 0) return false
        for (i in 6..9) {
            if ((data[offset + i].toInt() and 0x80) != 0) return false
        }
        return syncSafeInt(data, offset + 6) > 0
    }

    // --- FLAC Metadata Blocks ---
    internal fun parseFlac(data: ByteArray): TagParseResult {
        var pos = 4
        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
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

        val allLyrics = buildSortedLyricEntries(lyricsCandidates)
        return TagParseResult(
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
    }

    private fun parseVorbisComments(
        data: ByteArray,
        start: Int,
        end: Int,
        outLyrics: MutableList<EmbeddedLyricEntry>,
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
                        outLyrics.add(EmbeddedLyricEntry(content = value, tagLabel = key))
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
        val candidates = mutableListOf<EmbeddedLyricEntry>()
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
        val allLyrics = buildSortedLyricEntries(candidates)
        return TagParseResult(
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            replayGain = rgCollector.build(),
        )
    }

    // --- MP4 / M4A (`moov` -> `udta` -> `meta` -> `ilst`) ---
    private fun parseMp4Atoms(data: ByteArray, includeCover: Boolean = true): TagParseResult {
        val lyricsCandidates = mutableListOf<EmbeddedLyricEntry>()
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
                        extractMp4DataText(data, contentStart, boxEnd)?.let {
                            lyricsCandidates.add(EmbeddedLyricEntry(content = it, tagLabel = "©lyr"))
                        }
                    }
                    "covr" -> {
                        if (includeCover && coverBytes == null) {
                            coverBytes = extractMp4DataBytes(data, contentStart, boxEnd)
                        }
                    }
                    "----" -> {
                        if (parentName == "ilst") {
                            extractMp4FreeformTag(data, contentStart, boxEnd)?.let { (nameUpper, text) ->
                                if (nameUpper.contains("LYRIC") || nameUpper.contains("TTML")) {
                                    lyricsCandidates.add(
                                        EmbeddedLyricEntry(content = text, tagLabel = "----:$nameUpper")
                                    )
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
        val allLyrics = buildSortedLyricEntries(lyricsCandidates)
        return TagParseResult(
            lyrics = allLyrics.firstOrNull()?.content,
            allLyrics = allLyrics,
            coverBytes = coverBytes,
            replayGain = rgCollector.build(),
        )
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

    private fun lyricFormatScore(text: String): Int = when {
        LyricFormatParser.isTtmlContent(text) -> 500
        LyricFormatParser.ENHANCED_LRC_WORD_REGEX.containsMatchIn(text) -> 400
        LyricFormatParser.DUAL_TIMESTAMP_LRC_REGEX.containsMatchIn(text) -> 350
        LrcParser.looksLikeLrc(text) -> 250
        else -> 100
    }

    private fun buildSortedLyricEntries(
        candidates: List<EmbeddedLyricEntry>,
        syltCandidates: List<EmbeddedLyricEntry> = emptyList(),
    ): List<EmbeddedLyricEntry> {
        val deduped = LinkedHashMap<String, EmbeddedLyricEntry>()
        fun record(entry: EmbeddedLyricEntry) {
            val cleaned = entry.content.removePrefix("\uFEFF").trim('\u0000', ' ', '\r', '\n', '\t')
            if (cleaned.isEmpty()) return
            val existing = deduped[cleaned]
            if (existing == null) {
                deduped[cleaned] = EmbeddedLyricEntry(
                    content = cleaned,
                    tagLabel = entry.tagLabel.trim(),
                    formatLabel = LyricFormatParser.detectFormatLabel(cleaned),
                )
            } else {
                val nextTag = entry.tagLabel.trim()
                if (nextTag.isNotEmpty() &&
                    existing.tagLabel.split(" / ").none { it.equals(nextTag, ignoreCase = true) }
                ) {
                    val mergedTag = if (existing.tagLabel.isEmpty()) nextTag else "${existing.tagLabel} / $nextTag"
                    deduped[cleaned] = existing.copy(tagLabel = mergedTag)
                }
            }
        }
        candidates.forEach(::record)
        syltCandidates.forEach(::record)
        return deduped.values.sortedByDescending { lyricFormatScore(it.content) }
    }

    /**
     * Prefer richest lyric format when multiple tags exist:
     * TTML XML > Enhanced Word LRC > Word-by-Word LRC > Line-by-Line LRC / SYLT > Plain Text.
     */
    internal fun pickBestLyrics(candidates: List<String>, syltFallback: String?): String? {
        val all = buildList {
            candidates.forEach { add(EmbeddedLyricEntry(content = it)) }
            if (!syltFallback.isNullOrBlank()) add(EmbeddedLyricEntry(content = syltFallback, tagLabel = "SYLT"))
        }
        return buildSortedLyricEntries(all).firstOrNull()?.content
    }

    private fun compressStandardCoverIfLarge(rawBytes: ByteArray): Pair<ByteArray, String> {
        val rawExt = detectCoverExtension(rawBytes)
        if (rawBytes.size <= CoverCacheStorageManager.STANDARD_COVER_SKIP_REENCODE_BYTES) {
            return rawBytes to rawExt
        }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return@runCatching rawBytes to rawExt

            val maxDim = CoverCacheStorageManager.STANDARD_COVER_MAX_DIM_PX
            if (CoverCacheStorageManager.shouldSkipReencode(rawExt, rawBytes.size, w, h, maxDim)) {
                return@runCatching rawBytes to rawExt
            }
            val sample = CoverCacheStorageManager.computeSampleSize(w, h, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
                inMutable = false
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching rawBytes to rawExt
            val scaled = if (maxOf(decoded.width, decoded.height) > maxDim) {
                val ratio = maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val baos = ByteArrayOutputStream(96 * 1024)
            val compressedOk = scaled.compress(
                Bitmap.CompressFormat.JPEG,
                CoverCacheStorageManager.STANDARD_COVER_JPEG_QUALITY,
                baos,
            )
            scaled.recycle()
            val outBytes = baos.toByteArray()
            if (compressedOk && outBytes.isNotEmpty() && outBytes.size < rawBytes.size) {
                outBytes to "jpg"
            } else {
                rawBytes to rawExt
            }
        }.getOrDefault(rawBytes to rawExt)
    }

    private fun saveCoverToFiles(
        context: Context,
        @Suppress("UNUSED_PARAMETER") trackId: String,
        bytes: ByteArray,
        precomputedHash: String? = null,
        session: CoverRebuildSession? = null,
    ): String? {
        if (bytes.isEmpty()) return null
        val contentHash = precomputedHash ?: CoverCacheStorageManager.sha256ShortHex(bytes)
        session?.savedByHash?.get(contentHash)?.let {
            session.recordUriIfManaged(it, contentHash)
            return it
        }

        val dedupKey = "cover_$contentHash"
        val config = session?.config ?: CoverCacheStorageManager.getActiveConfig(context)
        val lock = coverWriteLocks.getOrPut(dedupKey) { Any() }

        synchronized(lock) {
            session?.savedByHash?.get(contentHash)?.let {
                session.recordUriIfManaged(it, contentHash)
                return it
            }

            if (config.type == CoverCacheLocationType.CUSTOM_SAF && !config.customTreeUri.isNullOrBlank()) {
                val treeUri = session?.safTreeUri ?: Uri.parse(config.customTreeUri)
                if (session != null && session.safFolderUri != null) {
                    for (candidateExt in listOf("jpg", "png")) {
                        val name = "$dedupKey.$candidateExt"
                        val cachedUri = session.existingByFileName[name]
                        if (!cachedUri.isNullOrBlank()) {
                            session.savedByHash[contentHash] = cachedUri
                            session.recordActive(name, contentHash)
                            return cachedUri
                        }
                    }
                    val (finalBytes, ext) = compressStandardCoverIfLarge(bytes)
                    val fileName = "$dedupKey.$ext"
                    val mime = if (ext == "png") "image/png" else "image/jpeg"
                    val written = CoverCacheStorageManager.writeCoverToSafFolder(
                        context = context,
                        folderUri = session.safFolderUri,
                        fileName = fileName,
                        mimeType = mime,
                        bytes = finalBytes,
                    )
                    if (!written.isNullOrBlank()) {
                        session.existingByFileName[fileName] = written
                        session.savedByHash[contentHash] = written
                        session.recordActive(fileName, contentHash)
                        return written
                    }
                } else {
                    for (candidateExt in listOf("jpg", "png")) {
                        val name = "$dedupKey.$candidateExt"
                        val existing = CoverCacheStorageManager.findSafCoverUri(context, treeUri, name)
                        if (!existing.isNullOrBlank()) {
                            session?.savedByHash?.put(contentHash, existing)
                            session?.recordActive(name, contentHash)
                            return existing
                        }
                    }
                    val (finalBytes, ext) = compressStandardCoverIfLarge(bytes)
                    val fileName = "$dedupKey.$ext"
                    val mime = if (ext == "png") "image/png" else "image/jpeg"
                    val written = CoverCacheStorageManager.writeCoverToSaf(context, treeUri, fileName, mime, finalBytes)
                    if (!written.isNullOrBlank()) {
                        session?.savedByHash?.put(contentHash, written)
                        session?.recordActive(fileName, contentHash)
                        return written
                    }
                }
            }

            val dir = session?.localDir ?: CoverCacheStorageManager.resolveActiveCoversDir(context)
            if (session != null) {
                for (candidateExt in listOf("jpg", "png")) {
                    val name = "$dedupKey.$candidateExt"
                    val cachedUri = session.existingByFileName[name]
                    if (!cachedUri.isNullOrBlank()) {
                        session.savedByHash[contentHash] = cachedUri
                        session.recordActive(name, contentHash)
                        return cachedUri
                    }
                }
            } else {
                for (candidateExt in listOf("jpg", "png")) {
                    val existing = File(dir, "$dedupKey.$candidateExt")
                    if (existing.isFile && existing.length() > 0L) {
                        return Uri.fromFile(existing).toString()
                    }
                }
            }
            val (finalBytes, ext) = compressStandardCoverIfLarge(bytes)
            val saved = saveRawBytesToFile(
                context = context,
                dir = dir,
                key = dedupKey,
                ext = ext,
                bytes = finalBytes,
                fastRebuildMode = session != null,
                skipCoilEviction = session?.skipCoilEviction == true,
            )
            if (!saved.isNullOrBlank() && session != null) {
                val fileName = "$dedupKey.$ext"
                session.existingByFileName[fileName] = saved
                session.savedByHash[contentHash] = saved
                session.recordActive(fileName, contentHash)
            }
            return saved
        }
    }

    private fun saveRawBytesToFile(
        context: Context,
        dir: File,
        key: String,
        ext: String,
        bytes: ByteArray,
        fastRebuildMode: Boolean = false,
        skipCoilEviction: Boolean = false,
    ): String? {
        if (bytes.isEmpty()) return null
        val outFile = File(dir, "$key.$ext")
        val existedBefore = !fastRebuildMode && outFile.exists()
        val prevModifiedMs = if (existedBefore) outFile.lastModified() else 0L
        var tempFile: File? = null
        return try {
            tempFile = if (fastRebuildMode) {
                File(dir, "tmp_$key.$ext")
            } else {
                File.createTempFile("tmp_${key}_", ".$ext", dir)
            }
            FileOutputStream(tempFile).use { out ->
                out.write(bytes)
                out.flush()
            }
            if (!tempFile.renameTo(outFile)) {
                if (outFile.exists()) outFile.delete()
                if (!tempFile.renameTo(outFile)) {
                    tempFile.copyTo(outFile, overwrite = true)
                    tempFile.delete()
                }
            }
            if (existedBefore) {
                val nowMs = System.currentTimeMillis()
                if (outFile.lastModified() <= prevModifiedMs) {
                    runCatching { outFile.setLastModified(maxOf(nowMs, prevModifiedMs + 1_000L)) }
                }
            }
            if (!skipCoilEviction) {
                evictCoverFromCoil(context, outFile)
            }
            Uri.fromFile(outFile).toString()
        } catch (_: Throwable) {
            null
        } finally {
            if (tempFile != null && tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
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

    private fun littleEndianLong(data: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = result or ((data[offset + i].toLong() and 0xFFL) shl (i * 8))
        }
        return result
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
