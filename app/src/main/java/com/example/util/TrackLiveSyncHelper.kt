package com.example.util

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.model.AudioQualityClassifier
import com.example.model.LibraryCatalog
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.model.TtmlParseResult
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.ExtractedAudioMetadata
import com.example.parser.LyricFormatParser
import com.example.parser.SameFolderTtmlFinder
import java.io.File
import kotlin.math.abs

/**
 * Lightweight snapshot of file timestamps/sizes and MediaStore metadata fields
 * used to detect live edits without repeatedly decoding audio containers.
 */
data class TrackSourceSignature(
    val audioModifiedMs: Long = 0L,
    val audioSizeBytes: Long = 0L,
    val lyricFilePath: String? = null,
    val lyricModifiedMs: Long = 0L,
    val lyricSizeBytes: Long = 0L,
    val mediaStoreSignature: String? = null,
) {
    fun hasAudioChangedFrom(previous: TrackSourceSignature): Boolean {
        val modifiedChanged = audioModifiedMs > 0L && previous.audioModifiedMs != audioModifiedMs
        val sizeChanged = audioSizeBytes > 0L && previous.audioSizeBytes != audioSizeBytes
        return modifiedChanged || sizeChanged
    }

    fun hasLyricChangedFrom(previous: TrackSourceSignature): Boolean {
        return lyricFilePath != previous.lyricFilePath ||
            (lyricModifiedMs > 0L && previous.lyricModifiedMs != lyricModifiedMs) ||
            (lyricSizeBytes > 0L && previous.lyricSizeBytes != lyricSizeBytes)
    }

    fun hasMediaStoreChangedFrom(previous: TrackSourceSignature): Boolean {
        return mediaStoreSignature != null &&
            previous.mediaStoreSignature != null &&
            mediaStoreSignature != previous.mediaStoreSignature
    }

    fun hasAnyChangeFrom(previous: TrackSourceSignature): Boolean {
        return hasAudioChangedFrom(previous) ||
            hasLyricChangedFrom(previous) ||
            hasMediaStoreChangedFrom(previous)
    }
}

data class MediaStoreTrackSnapshot(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val bitrateKbps: Int = 0,
    val audioFormat: String = "",
    val coverUri: String? = null,
    val filePath: String = "",
    val signature: String = "",
)

data class LiveRefreshResult(
    val updatedTrack: TrackItem,
    val lyricsChanged: Boolean,
    val metadataChanged: Boolean,
    val coverChanged: Boolean,
    val durationChanged: Boolean,
)

/**
 * Detects and applies live updates when a track's audio file tags/artwork,
 * MediaStore entry, or sibling external lyric file (.ttml / .elrc / .lrc) changes.
 */
object TrackLiveSyncHelper {

    private val siblingExtensions = listOf("ttml", "elrc", "lrc")
    private const val MAX_LYRIC_BYTES = 4L * 1024L * 1024L
    private const val TIMESTAMP_TOLERANCE_MS = 1_000L

    private val placeholderArtists = setOf(
        "",
        "unknown artist",
        "local folder",
        "<unknown>",
    )

    private val placeholderAlbums = setOf(
        "",
        "system library",
        "local import",
        "local folder",
        "<unknown>",
    )

    fun findSiblingLyricFile(audioPath: String): File? {
        if (audioPath.isBlank()) return null
        return runCatching {
            val audioFile = File(audioPath)
            val parent = audioFile.parentFile ?: return@runCatching null
            val baseName = audioFile.nameWithoutExtension
            if (baseName.isBlank()) return@runCatching null
            for (ext in siblingExtensions) {
                val candidate = File(parent, "$baseName.$ext")
                if (candidate.isFile && candidate.canRead() && candidate.length() in 1..MAX_LYRIC_BYTES) {
                    return@runCatching candidate
                }
            }
            null
        }.getOrNull()
    }

    fun readSiblingLyricText(audioPath: String): Pair<String, Long>? {
        val file = findSiblingLyricFile(audioPath) ?: return null
        return runCatching {
            val content = file.readText(Charsets.UTF_8).removePrefix("\uFEFF")
            if (content.isNotBlank()) content to file.lastModified() else null
        }.getOrNull()
    }

    fun readSourceSignature(context: Context, track: TrackItem): TrackSourceSignature {
        val resolvedPath = resolveFilePath(track)
        var audioModifiedMs = 0L
        var audioSizeBytes = 0L
        var lyricFilePath: String? = null
        var lyricModifiedMs = 0L
        var lyricSizeBytes = 0L

        if (!resolvedPath.isNullOrBlank()) {
            runCatching {
                val audioFile = File(resolvedPath)
                if (audioFile.exists()) {
                    audioModifiedMs = audioFile.lastModified().coerceAtLeast(0L)
                    audioSizeBytes = audioFile.length().coerceAtLeast(0L)
                }
            }
            val lyricFile = findSiblingLyricFile(resolvedPath)
            if (lyricFile != null) {
                lyricFilePath = lyricFile.absolutePath
                lyricModifiedMs = lyricFile.lastModified().coerceAtLeast(0L)
                lyricSizeBytes = lyricFile.length().coerceAtLeast(0L)
            }
        }

        val audioUriStr = track.audioUri
        var msSignature: String? = null
        if (!audioUriStr.isNullOrBlank()) {
            if (audioUriStr.startsWith("content://media/", ignoreCase = true)) {
                val snapshot = queryMediaStoreSnapshot(context, audioUriStr)
                if (snapshot != null) {
                    msSignature = snapshot.signature
                    if (audioModifiedMs == 0L && snapshot.modifiedAtMs > 0L) {
                        audioModifiedMs = snapshot.modifiedAtMs
                    }
                    if (audioSizeBytes == 0L && snapshot.sizeBytes > 0L) {
                        audioSizeBytes = snapshot.sizeBytes
                    }
                    if (lyricFilePath == null && snapshot.filePath.isNotBlank()) {
                        val msLyricFile = findSiblingLyricFile(snapshot.filePath)
                        if (msLyricFile != null) {
                            lyricFilePath = msLyricFile.absolutePath
                            lyricModifiedMs = msLyricFile.lastModified().coerceAtLeast(0L)
                            lyricSizeBytes = msLyricFile.length().coerceAtLeast(0L)
                        }
                    }
                }
            } else if (audioModifiedMs == 0L && audioUriStr.startsWith("content://", ignoreCase = true)) {
                val docStats = queryDocumentStats(context, Uri.parse(audioUriStr))
                audioModifiedMs = docStats.first
                audioSizeBytes = docStats.second
            }
        }

        return TrackSourceSignature(
            audioModifiedMs = audioModifiedMs,
            audioSizeBytes = audioSizeBytes,
            lyricFilePath = lyricFilePath,
            lyricModifiedMs = lyricModifiedMs,
            lyricSizeBytes = lyricSizeBytes,
            mediaStoreSignature = msSignature,
        )
    }

    fun queryMediaStoreSnapshot(context: Context, audioUriString: String): MediaStoreTrackSnapshot? {
        val uri = runCatching { Uri.parse(audioUriString) }.getOrNull() ?: return null
        val projectionList = mutableListOf(
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.TRACK,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Audio.Media.BITRATE)
            projectionList.add(MediaStore.Audio.Media.ALBUM_ARTIST)
        }

        return runCatching {
            context.contentResolver.query(
                uri,
                projectionList.toTypedArray(),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val modifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1
                val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                } else -1

                val displayName = if (displayNameCol >= 0 && !cursor.isNull(displayNameCol)) cursor.getString(displayNameCol) else null
                val rawTitle = if (titleCol >= 0 && !cursor.isNull(titleCol)) cursor.getString(titleCol) else null
                val rawArtist = if (artistCol >= 0 && !cursor.isNull(artistCol)) cursor.getString(artistCol) else null
                val rawAlbum = if (albumCol >= 0 && !cursor.isNull(albumCol)) cursor.getString(albumCol) else null
                val rawAlbumArtist = if (albumArtistCol >= 0 && !cursor.isNull(albumArtistCol)) cursor.getString(albumArtistCol) else null
                val albumId = if (albumIdCol >= 0 && !cursor.isNull(albumIdCol)) cursor.getLong(albumIdCol) else -1L
                val durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                val dateModSec = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol).coerceAtLeast(0L) else 0L
                val modifiedMs = dateModSec * 1000L
                val dataPath = if (dataCol >= 0 && !cursor.isNull(dataCol)) cursor.getString(dataCol) else null
                val relPath = if (relPathCol >= 0 && !cursor.isNull(relPathCol)) cursor.getString(relPathCol) else null
                val filePath = dataPath?.takeIf { it.isNotBlank() }
                    ?: if (!relPath.isNullOrBlank() && !displayName.isNullOrBlank()) {
                        "/storage/emulated/0/${relPath.trim('/')}/$displayName"
                    } else ""
                val mimeType = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null
                val bitrateKbps = if (bitrateCol >= 0 && !cursor.isNull(bitrateCol)) {
                    (cursor.getInt(bitrateCol) / 1000).coerceAtLeast(0)
                } else 0
                val audioFormat = AudioQualityClassifier.normalizeCodecLabel(mimeType, displayName).orEmpty()
                val rawTrackNum = if (trackCol >= 0 && !cursor.isNull(trackCol)) cursor.getInt(trackCol) else 0
                val (discNumber, trackNumber) = LibraryCatalog.parseMediaStoreTrack(rawTrackNum)
                val coverUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
                } else null

                val sig = listOf(
                    dateModSec,
                    sizeBytes,
                    rawTitle.orEmpty(),
                    rawArtist.orEmpty(),
                    rawAlbum.orEmpty(),
                    rawAlbumArtist.orEmpty(),
                    albumId,
                    durationMs,
                    rawTrackNum,
                    bitrateKbps,
                ).joinToString("|")

                MediaStoreTrackSnapshot(
                    title = rawTitle?.takeIf { it.isNotBlank() },
                    artist = rawArtist?.takeIf { it.isNotBlank() && it != "<unknown>" },
                    album = rawAlbum?.takeIf { it.isNotBlank() && it != "<unknown>" },
                    albumArtist = rawAlbumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" },
                    durationMs = durationMs,
                    sizeBytes = sizeBytes,
                    modifiedAtMs = modifiedMs,
                    trackNumber = trackNumber,
                    discNumber = discNumber,
                    bitrateKbps = bitrateKbps,
                    audioFormat = audioFormat,
                    coverUri = coverUri,
                    filePath = filePath,
                    signature = sig,
                )
            }
        }.getOrNull()
    }

    private fun queryDocumentStats(context: Context, uri: Uri): Pair<Long, Long> {
        return runCatching {
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                OpenableColumns.SIZE,
            )
            context.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use 0L to 0L
                val mod = if (!cursor.isNull(0)) cursor.getLong(0).coerceAtLeast(0L) else 0L
                val size = if (!cursor.isNull(1)) cursor.getLong(1).coerceAtLeast(0L) else 0L
                mod to size
            } ?: (0L to 0L)
        }.getOrDefault(0L to 0L)
    }

    fun refreshTrackFromSource(
        context: Context,
        track: TrackItem,
        authorizedFolderUris: Set<String>,
        refreshMetadata: Boolean,
        refreshLyric: Boolean,
        checkSafLyrics: Boolean,
        externalLyricRemoved: Boolean = false,
        audioModifiedMsHint: Long = 0L,
        audioSizeBytesHint: Long = 0L,
    ): LiveRefreshResult? {
        if (track.isDemo) return null
        val audioUriStr = track.audioUri?.takeIf { it.isNotBlank() }

        var msSnapshot: MediaStoreTrackSnapshot? = null
        var extracted: ExtractedAudioMetadata? = null

        if (refreshMetadata && audioUriStr != null) {
            if (audioUriStr.startsWith("content://media/", ignoreCase = true)) {
                msSnapshot = queryMediaStoreSnapshot(context, audioUriStr)
            }
            val displayNameHint = (msSnapshot?.filePath?.takeIf { it.isNotBlank() } ?: track.filePath)
                .substringAfterLast('/')
                .takeIf { it.isNotBlank() }
            extracted = runCatching {
                EmbeddedMediaMetadataExtractor.extract(
                    context = context,
                    uri = Uri.parse(audioUriStr),
                    trackId = track.id,
                    displayNameHint = displayNameHint,
                )
            }.getOrNull()
        }

        val resolvedAudioModifiedMs = maxOf(
            audioModifiedMsHint,
            msSnapshot?.modifiedAtMs ?: 0L,
        )
        val resolvedAudioSizeBytes = maxOf(
            audioSizeBytesHint,
            msSnapshot?.sizeBytes ?: 0L,
        )

        val effectivePath = msSnapshot?.filePath?.takeIf { it.isNotBlank() }
            ?: resolveFilePath(track)
            ?: ""

        var externalLyricText: String? = null
        var externalLyricModifiedMs = 0L
        if (refreshLyric) {
            if (effectivePath.isNotBlank()) {
                val diskLyric = readSiblingLyricText(effectivePath)
                if (diskLyric != null) {
                    externalLyricText = diskLyric.first
                    externalLyricModifiedMs = diskLyric.second
                }
            }
            if (externalLyricText == null && checkSafLyrics && audioUriStr != null) {
                val matched = SameFolderTtmlFinder.findMatchingTtml(
                    context = context,
                    audioUriString = audioUriStr,
                    fallbackTitle = extracted?.title ?: msSnapshot?.title ?: track.title,
                    authorizedFolderUris = authorizedFolderUris,
                )
                if (matched != null && matched.content.isNotBlank()) {
                    externalLyricText = matched.content
                    externalLyricModifiedMs = runCatching {
                        val uri = Uri.parse(matched.sourceUri)
                        if (uri.scheme.equals("file", ignoreCase = true)) {
                            uri.path?.let { File(it).lastModified() } ?: 0L
                        } else {
                            queryDocumentStats(context, uri).first
                        }
                    }.getOrDefault(0L)
                }
            }
        }

        val cacheVersion = if (resolvedAudioModifiedMs > 0L) resolvedAudioModifiedMs else 0L
        val withMeta = if (refreshMetadata) {
            mergeRefreshedMetadata(
                track = track,
                extracted = extracted,
                msSnapshot = msSnapshot,
                audioModifiedMs = resolvedAudioModifiedMs,
                audioSizeBytes = resolvedAudioSizeBytes,
                coverCacheVersion = cacheVersion,
            )
        } else {
            track
        }

        val audioFileActuallyChanged =
            (resolvedAudioModifiedMs > 0L && track.modifiedAtMs > 0L && abs(resolvedAudioModifiedMs - track.modifiedAtMs) > TIMESTAMP_TOLERANCE_MS) ||
                (resolvedAudioSizeBytes > 0L && track.fileSizeBytes > 0L && resolvedAudioSizeBytes != track.fileSizeBytes)
        val embeddedLyricsConfirmedAbsent = refreshMetadata &&
            audioFileActuallyChanged &&
            extracted?.embeddedLyricsReadOk == true &&
            extracted.embeddedLyrics.isNullOrBlank()

        val withLyrics = mergeRefreshedLyrics(
            current = withMeta,
            embeddedLyrics = extracted?.embeddedLyrics,
            externalLyrics = externalLyricText,
            externalLyricModifiedMs = externalLyricModifiedMs,
            audioModifiedMs = resolvedAudioModifiedMs,
            refreshMetadata = refreshMetadata,
            refreshLyric = refreshLyric,
            externalLyricRemoved = externalLyricRemoved,
            embeddedLyricsConfirmedAbsent = embeddedLyricsConfirmedAbsent,
        )

        if (withLyrics == track) return null
        return LiveRefreshResult(
            updatedTrack = withLyrics,
            lyricsChanged = withLyrics.ttmlXml != track.ttmlXml || withLyrics.lyricsSource != track.lyricsSource,
            metadataChanged = withLyrics.title != track.title ||
                withLyrics.artist != track.artist ||
                withLyrics.album != track.album ||
                withLyrics.albumArtist != track.albumArtist ||
                withLyrics.durationMs != track.durationMs ||
                withLyrics.coverUri != track.coverUri ||
                withLyrics.audioFormat != track.audioFormat ||
                withLyrics.bitrateKbps != track.bitrateKbps ||
                withLyrics.sampleRateHz != track.sampleRateHz ||
                withLyrics.bitDepth != track.bitDepth ||
                withLyrics.trackNumber != track.trackNumber ||
                withLyrics.discNumber != track.discNumber,
            coverChanged = withLyrics.coverUri != track.coverUri,
            durationChanged = withLyrics.durationMs != track.durationMs,
        )
    }

    /**
     * Overwrites metadata fields with fresh values extracted from the modified audio file
     * or updated MediaStore row while keeping existing values when fresh data is blank/placeholder.
     */
    internal fun mergeRefreshedMetadata(
        track: TrackItem,
        extracted: ExtractedAudioMetadata?,
        msSnapshot: MediaStoreTrackSnapshot?,
        audioModifiedMs: Long,
        audioSizeBytes: Long,
        coverCacheVersion: Long,
    ): TrackItem {
        val freshPath = msSnapshot?.filePath?.takeIf { it.isNotBlank() } ?: track.filePath
        val isWav = TrackDeduplicator.isWavTrack(track) ||
            extracted?.audioFormat.equals("WAV", ignoreCase = true) ||
            msSnapshot?.audioFormat.equals("WAV", ignoreCase = true)
        val safeMsAlbum = if (isWav && TrackDeduplicator.isLikelyFolderNameAlbum(msSnapshot?.album, freshPath)) {
            null
        } else {
            msSnapshot?.album
        }

        val freshTitle = if (isWav) {
            extracted?.title?.takeIf { it.isNotBlank() }
                ?: track.title.takeIf { it.isNotBlank() }
                ?: msSnapshot?.title?.takeIf { it.isNotBlank() }
                ?: track.title
        } else {
            extracted?.title?.takeIf { it.isNotBlank() }
                ?: msSnapshot?.title?.takeIf { it.isNotBlank() }
                ?: track.title
        }

        val freshArtist = if (isWav) {
            pickPreferredTag(extracted?.artist, track.artist, msSnapshot?.artist.orEmpty(), placeholderArtists)
        } else {
            pickPreferredTag(extracted?.artist, msSnapshot?.artist, track.artist, placeholderArtists)
        }
        val freshAlbum = if (isWav) {
            pickPreferredTag(extracted?.album, track.album, safeMsAlbum.orEmpty(), placeholderAlbums)
        } else {
            pickPreferredTag(extracted?.album, safeMsAlbum, track.album, placeholderAlbums)
        }
        val freshAlbumArtist = if (isWav) {
            extracted?.albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
                ?: track.albumArtist.takeIf { it.isNotBlank() && it != "<unknown>" }
                ?: msSnapshot?.albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
                ?: track.albumArtist
        } else {
            extracted?.albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
                ?: msSnapshot?.albumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }
                ?: track.albumArtist
        }

        val freshDuration = when {
            extracted != null && extracted.durationMs > 0L && extracted.durationMs != 180_000L -> extracted.durationMs
            msSnapshot != null && msSnapshot.durationMs > 0L -> msSnapshot.durationMs
            extracted != null && extracted.durationMs > 0L -> extracted.durationMs
            else -> track.durationMs
        }

        val rawFreshCover = extracted?.coverUri?.takeIf { it.isNotBlank() }
            ?: msSnapshot?.coverUri?.takeIf { it.isNotBlank() }
        val existingCoverBase = track.coverUri?.substringBefore('?')
        val freshCoverBase = rawFreshCover?.substringBefore('?')
        val audioFileActuallyChanged =
            (audioModifiedMs > 0L && track.modifiedAtMs > 0L && abs(audioModifiedMs - track.modifiedAtMs) > TIMESTAMP_TOLERANCE_MS) ||
                (audioSizeBytes > 0L && track.fileSizeBytes > 0L && audioSizeBytes != track.fileSizeBytes)
        val freshCover = when {
            rawFreshCover != null && rawFreshCover.startsWith("file://", ignoreCase = true) -> {
                if (freshCoverBase == existingCoverBase && !audioFileActuallyChanged) {
                    track.coverUri
                } else if (coverCacheVersion > 0L) {
                    appendCacheBustVersion(rawFreshCover, coverCacheVersion)
                } else {
                    rawFreshCover
                }
            }
            rawFreshCover != null -> rawFreshCover
            else -> track.coverUri
        }

        val freshFormat = extracted?.audioFormat?.takeIf { it.isNotBlank() }
            ?: msSnapshot?.audioFormat?.takeIf { it.isNotBlank() }
            ?: track.audioFormat
        val freshBitrate = when {
            extracted != null && extracted.bitrateKbps > 0 -> extracted.bitrateKbps
            msSnapshot != null && msSnapshot.bitrateKbps > 0 -> msSnapshot.bitrateKbps
            else -> track.bitrateKbps
        }
        val freshSampleRate = if (extracted != null && extracted.sampleRateHz > 0) extracted.sampleRateHz else track.sampleRateHz
        val freshBitDepth = if (extracted != null && extracted.bitDepth > 0) extracted.bitDepth else track.bitDepth
        val freshTrackNumber = if (isWav) {
            when {
                extracted != null && extracted.trackNumber > 0 -> extracted.trackNumber
                track.trackNumber > 0 -> track.trackNumber
                msSnapshot != null && msSnapshot.trackNumber > 0 -> msSnapshot.trackNumber
                else -> 0
            }
        } else {
            when {
                extracted != null && extracted.trackNumber > 0 -> extracted.trackNumber
                msSnapshot != null && msSnapshot.trackNumber > 0 -> msSnapshot.trackNumber
                else -> track.trackNumber
            }
        }
        val freshDiscNumber = if (isWav) {
            when {
                extracted != null && extracted.discNumber > 0 -> extracted.discNumber
                track.discNumber > 0 -> track.discNumber
                msSnapshot != null && msSnapshot.discNumber > 0 -> msSnapshot.discNumber
                else -> 0
            }
        } else {
            when {
                extracted != null && extracted.discNumber > 0 -> extracted.discNumber
                msSnapshot != null && msSnapshot.discNumber > 0 -> msSnapshot.discNumber
                else -> track.discNumber
            }
        }
        val freshReplayGainDb = extracted?.replayGainDb ?: track.replayGainDb
        val freshReplayGainPeak = extracted?.replayGainPeak ?: track.replayGainPeak
        val freshSize = if (audioSizeBytes > 0L) audioSizeBytes else track.fileSizeBytes
        val freshModified = if (audioModifiedMs > 0L) audioModifiedMs else track.modifiedAtMs

        return track.copy(
            title = freshTitle,
            artist = freshArtist,
            album = freshAlbum,
            albumArtist = freshAlbumArtist,
            durationMs = freshDuration,
            coverUri = freshCover,
            filePath = freshPath,
            audioFormat = freshFormat,
            bitrateKbps = freshBitrate,
            sampleRateHz = freshSampleRate,
            bitDepth = freshBitDepth,
            trackNumber = freshTrackNumber,
            discNumber = freshDiscNumber,
            replayGainDb = freshReplayGainDb,
            replayGainPeak = freshReplayGainPeak,
            fileSizeBytes = freshSize,
            modifiedAtMs = freshModified,
        )
    }

    /**
     * Resolves lyric updates from modified embedded tags and/or external sibling lyric files:
     * - When an external lyric file is actively edited/provided and valid:
     *   replaces current lyrics if the track uses EXTERNAL, has no embedded TTML,
     *   has no lyrics yet, or the external lyric file is newer than the audio file.
     * - When a previously tracked external sibling file is removed from disk:
     *   falls back to valid embedded lyrics, or clears lyrics if none exist.
     * - When the audio file's embedded lyrics changed:
     *   updates lyrics if embedded is valid TTML (or track is not using external lyrics).
     */
    internal fun mergeRefreshedLyrics(
        current: TrackItem,
        embeddedLyrics: String?,
        externalLyrics: String?,
        externalLyricModifiedMs: Long,
        audioModifiedMs: Long,
        refreshMetadata: Boolean,
        refreshLyric: Boolean,
        externalLyricRemoved: Boolean,
        embeddedLyricsConfirmedAbsent: Boolean = false,
    ): TrackItem {
        val currentLyrics = current.ttmlXml
        val currentSource = current.lyricsSource
        val isCurrentlyExternal = currentSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)
        val hasCurrentEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(currentLyrics, currentSource)

        val validEmbedded = embeddedLyrics?.takeIf { raw ->
            raw.isNotBlank() && LyricFormatParser.parse(raw, current.durationMs) is TtmlParseResult.Success
        }
        val validExternal = externalLyrics?.takeIf { raw ->
            raw.isNotBlank() && LyricFormatParser.parse(raw, current.durationMs) is TtmlParseResult.Success
        }

        // 1. Handle edited/present external lyric file
        if (refreshLyric && validExternal != null) {
            val externalIsTtml = LyricFormatParser.isTtmlContent(validExternal)
            val externalIsNewerThanAudio = externalLyricModifiedMs > 0L &&
                audioModifiedMs > 0L &&
                externalLyricModifiedMs > audioModifiedMs + TIMESTAMP_TOLERANCE_MS
            val shouldAdoptExternal = isCurrentlyExternal ||
                currentLyrics.isNullOrBlank() ||
                (!hasCurrentEmbeddedTtml && externalIsTtml) ||
                externalIsNewerThanAudio
            if (shouldAdoptExternal) {
                return if (validExternal != currentLyrics || !isCurrentlyExternal) {
                    current.copy(
                        ttmlXml = validExternal,
                        lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
                    )
                } else {
                    current
                }
            }
        }

        // 2. Handle removal of a previously tracked external sibling lyric file
        if (externalLyricRemoved && validExternal == null && isCurrentlyExternal) {
            return if (validEmbedded != null) {
                current.copy(
                    ttmlXml = validEmbedded,
                    lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED,
                )
            } else {
                current.copy(
                    ttmlXml = null,
                    lyricsSource = "",
                )
            }
        }

        // 3. Handle updated embedded lyrics inside the modified audio file
        if (refreshMetadata && validEmbedded != null) {
            val embeddedIsTtml = LyricFormatParser.isTtmlContent(validEmbedded)
            val embeddedDiffers = validEmbedded != currentLyrics
            val shouldAdoptEmbedded = (!isCurrentlyExternal && embeddedDiffers) ||
                currentLyrics.isNullOrBlank() ||
                (isCurrentlyExternal && embeddedIsTtml && !externalLyricIsNewer(externalLyricModifiedMs, audioModifiedMs))
            if (shouldAdoptEmbedded) {
                return current.copy(
                    ttmlXml = validEmbedded,
                    lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED,
                )
            }
        }

        // 4. If audio file actually changed, container tags were cleanly read, and embedded lyrics were removed
        if (refreshMetadata && embeddedLyrics == null && embeddedLyricsConfirmedAbsent &&
            currentSource.equals(TrackItem.LYRICS_SOURCE_EMBEDDED, ignoreCase = true)
        ) {
            return if (validExternal != null) {
                current.copy(
                    ttmlXml = validExternal,
                    lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
                )
            } else {
                current.copy(
                    ttmlXml = null,
                    lyricsSource = "",
                )
            }
        }

        return current
    }

    /**
     * Merges a fresh MediaStore row into an existing library track when MediaStore reports
     * updated metadata/timestamps, preserving app-specific fields (decoder choice, ReplayGain, etc.).
     */
    internal fun mergeMediaStoreLibraryUpdate(existing: TrackItem, fresh: TrackItem): TrackItem? {
        val isWav = TrackDeduplicator.isWavTrack(existing) || TrackDeduplicator.isWavTrack(fresh)
        val metaDiffers = fresh.modifiedAtMs > existing.modifiedAtMs ||
            (fresh.fileSizeBytes > 0L && fresh.fileSizeBytes != existing.fileSizeBytes) ||
            (fresh.durationMs > 0L && fresh.durationMs != existing.durationMs) ||
            (fresh.filePath.isNotBlank() && fresh.filePath != existing.filePath) ||
            (fresh.coverUri != null && existing.coverUri?.startsWith("content://media/", ignoreCase = true) == true && fresh.coverUri != existing.coverUri) ||
            (
                !isWav && (
                    (fresh.title.isNotBlank() && fresh.title != existing.title) ||
                        (normalizeTag(fresh.artist) !in placeholderArtists && fresh.artist != existing.artist) ||
                        (normalizeTag(fresh.album) !in placeholderAlbums && fresh.album != existing.album) ||
                        (fresh.albumArtist.isNotBlank() && fresh.albumArtist != existing.albumArtist) ||
                        (fresh.trackNumber > 0 && fresh.trackNumber != existing.trackNumber) ||
                        (fresh.discNumber > 0 && fresh.discNumber != existing.discNumber)
                    )
                )

        val freshHasExternalLyric = !fresh.ttmlXml.isNullOrBlank() &&
            fresh.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)
        val existingHasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(existing.ttmlXml, existing.lyricsSource)
        val shouldUpdateLyric = freshHasExternalLyric &&
            fresh.ttmlXml != existing.ttmlXml &&
            (existing.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true) ||
                existing.ttmlXml.isNullOrBlank() ||
                (!existingHasEmbeddedTtml && LyricFormatParser.isTtmlContent(fresh.ttmlXml)))

        if (!metaDiffers && !shouldUpdateLyric) return null

        val updatedCover = when {
            existing.coverUri?.startsWith("file://", ignoreCase = true) == true -> existing.coverUri
            !fresh.coverUri.isNullOrBlank() -> fresh.coverUri
            else -> existing.coverUri
        }
        val mergedTitle = if (isWav) {
            existing.title.ifBlank { fresh.title }
        } else {
            fresh.title.ifBlank { existing.title }
        }
        val mergedArtist = if (isWav) {
            if (normalizeTag(existing.artist) !in placeholderArtists) existing.artist
            else if (normalizeTag(fresh.artist) !in placeholderArtists) fresh.artist
            else existing.artist
        } else {
            if (normalizeTag(fresh.artist) !in placeholderArtists) fresh.artist else existing.artist
        }
        val resolvedPath = fresh.filePath.ifBlank { existing.filePath }
        val freshAlbumSafe = if (isWav && TrackDeduplicator.isLikelyFolderNameAlbum(fresh.album, resolvedPath)) {
            ""
        } else {
            fresh.album
        }
        val mergedAlbum = if (isWav) {
            if (normalizeTag(existing.album) !in placeholderAlbums) existing.album
            else if (normalizeTag(freshAlbumSafe) !in placeholderAlbums) freshAlbumSafe
            else existing.album
        } else {
            if (normalizeTag(fresh.album) !in placeholderAlbums) fresh.album else existing.album
        }
        val mergedAlbumArtist = if (isWav) {
            existing.albumArtist.ifBlank { fresh.albumArtist }
        } else {
            fresh.albumArtist.ifBlank { existing.albumArtist }
        }
        val mergedTrackNumber = if (isWav) {
            if (existing.trackNumber > 0) existing.trackNumber else fresh.trackNumber
        } else {
            if (fresh.trackNumber > 0) fresh.trackNumber else existing.trackNumber
        }
        val mergedDiscNumber = if (isWav) {
            if (existing.discNumber > 0) existing.discNumber else fresh.discNumber
        } else {
            if (fresh.discNumber > 0) fresh.discNumber else existing.discNumber
        }
        return existing.copy(
            title = mergedTitle,
            artist = mergedArtist,
            album = mergedAlbum,
            albumArtist = mergedAlbumArtist,
            durationMs = if (fresh.durationMs > 0L) fresh.durationMs else existing.durationMs,
            fileSizeBytes = if (fresh.fileSizeBytes > 0L) fresh.fileSizeBytes else existing.fileSizeBytes,
            modifiedAtMs = maxOf(existing.modifiedAtMs, fresh.modifiedAtMs),
            filePath = resolvedPath,
            audioFormat = fresh.audioFormat.ifBlank { existing.audioFormat },
            bitrateKbps = if (fresh.bitrateKbps > 0) fresh.bitrateKbps else existing.bitrateKbps,
            trackNumber = mergedTrackNumber,
            discNumber = mergedDiscNumber,
            coverUri = updatedCover,
            ttmlXml = if (shouldUpdateLyric) fresh.ttmlXml else existing.ttmlXml,
            lyricsSource = if (shouldUpdateLyric) TrackItem.LYRICS_SOURCE_EXTERNAL else existing.lyricsSource,
        )
    }

    internal fun appendCacheBustVersion(uriString: String, version: Long): String {
        val base = uriString.substringBefore('?')
        return "$base?v=$version"
    }

    fun isAudioFileStaleComparedToTrack(signature: TrackSourceSignature, track: TrackItem): Boolean {
        if (signature.audioModifiedMs > 0L && track.modifiedAtMs > 0L &&
            signature.audioModifiedMs > track.modifiedAtMs + TIMESTAMP_TOLERANCE_MS
        ) {
            return true
        }
        if (signature.audioSizeBytes > 0L && track.fileSizeBytes > 0L &&
            signature.audioSizeBytes != track.fileSizeBytes
        ) {
            return true
        }
        return false
    }

    private fun externalLyricIsNewer(externalLyricModifiedMs: Long, audioModifiedMs: Long): Boolean {
        return externalLyricModifiedMs > 0L &&
            audioModifiedMs > 0L &&
            externalLyricModifiedMs > audioModifiedMs + TIMESTAMP_TOLERANCE_MS
    }

    private fun resolveFilePath(track: TrackItem): String? {
        return track.filePath.takeIf { it.isNotBlank() }
            ?: TrackDeduplicator.canonicalPathOf(track)
    }

    private val multiWhitespaceRegex = Regex("\\s+")

    private fun normalizeTag(raw: String?): String {
        return raw?.trim()?.lowercase()?.replace(multiWhitespaceRegex, " ").orEmpty()
    }

    private fun pickPreferredTag(
        extractedTag: String?,
        msTag: String?,
        currentTag: String,
        placeholders: Set<String>,
    ): String {
        val extNorm = normalizeTag(extractedTag)
        if (extractedTag != null && extNorm.isNotEmpty() && extNorm !in placeholders) return extractedTag
        val msNorm = normalizeTag(msTag)
        if (msTag != null && msNorm.isNotEmpty() && msNorm !in placeholders) return msTag
        return currentTag
    }
}
