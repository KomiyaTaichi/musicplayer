package com.example.parser

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.model.AudioQualityClassifier
import com.example.model.LibraryCatalog
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import java.io.File
import java.io.FileNotFoundException

/**
 * Result of a MediaStore audio query along with whether the cursor completed without error.
 * Only prune missing MediaStore rows when [querySucceeded] is true.
 */
data class MediaStoreScanResult(
    val tracks: List<TrackItem>,
    val querySucceeded: Boolean,
)

/**
 * High-speed system MediaStore audio library reader that retrieves 4,000+ songs in a single
 * ContentResolver query (typically < 0.5 s), populating file timestamps and sizes for sorting
 * and lazily pairing sibling `.ttml` / `.elrc` / `.lrc` lyric files when readable on disk.
 */
object MediaStoreAudioScanner {

    fun scanAllAudio(
        context: Context,
        includeSiblingLyrics: Boolean = false,
        onProgress: ((found: Int) -> Unit)? = null,
    ): List<TrackItem> = scanAllAudioWithStatus(context, includeSiblingLyrics, onProgress).tracks

    fun scanAllAudioWithStatus(
        context: Context,
        includeSiblingLyrics: Boolean = false,
        onProgress: ((found: Int) -> Unit)? = null,
    ): MediaStoreScanResult {
        val collection: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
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
        val projection = projectionList.toTypedArray()
        // Do not filter by IS_MUSIC or DURATION so short audio files are never omitted.
        val selection: String? = null
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val importedNow = System.currentTimeMillis()
        val results = mutableListOf<TrackItem>()
        var querySucceeded = false

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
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

                val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol) else null
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val title = rawTitle?.takeIf { it.isNotBlank() }
                        ?: displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                        ?: "Audio $id"

                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol) else null
                    val artist = rawArtist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"

                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol) else null
                    val album = rawAlbum?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "System Library"

                    val rawAlbumArtist = if (albumArtistCol >= 0 && !cursor.isNull(albumArtistCol)) {
                        cursor.getString(albumArtistCol)
                    } else null
                    val albumArtist = rawAlbumArtist?.takeIf { it.isNotBlank() && it != "<unknown>" }.orEmpty()

                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else -1L
                    val coverUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else {
                        null
                    }

                    val durationMs = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val fileSize = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val dateAddedSec = if (addedCol >= 0) cursor.getLong(addedCol).coerceAtLeast(0L) else 0L
                    val dateModSec = if (modifiedCol >= 0) cursor.getLong(modifiedCol).coerceAtLeast(0L) else 0L
                    val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null

                    val siblingLyric = if (includeSiblingLyrics && !filePath.isNullOrBlank()) {
                        readSiblingLyricIfExists(filePath)
                    } else {
                        null
                    }

                    val createdMs = if (dateAddedSec > 0L) dateAddedSec * 1000L else dateModSec * 1000L
                    val modifiedMs = if (dateModSec > 0L) dateModSec * 1000L else createdMs
                    val relPath = if (relPathCol >= 0 && !cursor.isNull(relPathCol)) cursor.getString(relPathCol) else null
                    val resolvedFilePath = filePath?.takeIf { it.isNotBlank() }
                        ?: if (!relPath.isNullOrBlank() && !displayName.isNullOrBlank()) {
                            "/storage/emulated/0/${relPath.trim('/')}/$displayName"
                        } else ""
                    val mimeType = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null
                    val bitrateKbps = if (bitrateCol >= 0 && !cursor.isNull(bitrateCol)) {
                        (cursor.getInt(bitrateCol) / 1000).coerceAtLeast(0)
                    } else 0
                    val audioFormat = AudioQualityClassifier.normalizeCodecLabel(mimeType, displayName).orEmpty()
                    val isWav = audioFormat.equals("WAV", ignoreCase = true) ||
                        resolvedFilePath.endsWith(".wav", ignoreCase = true) ||
                        resolvedFilePath.endsWith(".rf64", ignoreCase = true)
                    val safeAlbum = if (isWav && TrackDeduplicator.isLikelyFolderNameAlbum(album, resolvedFilePath)) {
                        "System Library"
                    } else {
                        album
                    }
                    val rawTrackNum = if (trackCol >= 0 && !cursor.isNull(trackCol)) {
                        cursor.getInt(trackCol)
                    } else 0
                    val (discNumber, trackNumber) = LibraryCatalog.parseMediaStoreTrack(rawTrackNum)

                    results.add(
                        TrackItem(
                            id = "ms_$id",
                            title = title,
                            artist = artist,
                            album = safeAlbum,
                            albumArtist = albumArtist,
                            durationMs = durationMs.coerceAtLeast(0L),
                            audioUri = contentUri.toString(),
                            coverUri = coverUri,
                            ttmlXml = siblingLyric,
                            lyricsSource = if (!siblingLyric.isNullOrBlank()) TrackItem.LYRICS_SOURCE_EXTERNAL else "",
                            isDemo = false,
                            accentHex = 0xFF5CE1E6,
                            secondaryAccentHex = 0xFF9F7AEA,
                            createdAtMs = createdMs,
                            modifiedAtMs = modifiedMs,
                            importedAtMs = importedNow,
                            fileSizeBytes = fileSize,
                            filePath = resolvedFilePath,
                            audioFormat = audioFormat,
                            bitrateKbps = bitrateKbps,
                            trackNumber = trackNumber,
                            discNumber = discNumber,
                        )
                    )

                    if (onProgress != null && (results.size % 250 == 0)) {
                        onProgress(results.size)
                    }
                }
                querySucceeded = true
            }
        }.onFailure {
            querySucceeded = false
        }
        onProgress?.invoke(results.size)
        return MediaStoreScanResult(tracks = results, querySucceeded = querySucceeded)
    }

    /**
     * Returns IDs of existing MediaStore tracks that are absent from a completed [scannedTracks] snapshot.
     * Matches by ID, URI, and canonical file path so ID changes for the same file never trigger false deletions.
     */
    internal fun findStaleTrackIds(
        existingTracks: List<TrackItem>,
        scannedTracks: List<TrackItem>,
    ): List<String> {
        if (existingTracks.isEmpty()) return emptyList()
        val scannedIds = HashSet<String>(scannedTracks.size * 2)
        val scannedUris = HashSet<String>(scannedTracks.size * 2)
        val scannedPaths = HashSet<String>(scannedTracks.size * 2)
        for (fresh in scannedTracks) {
            scannedIds.add(fresh.id)
            fresh.audioUri?.takeIf { it.isNotBlank() }?.let(scannedUris::add)
            TrackDeduplicator.canonicalPathOf(fresh)?.let(scannedPaths::add)
        }
        return existingTracks.mapNotNull { existing ->
            if (!TrackDeduplicator.isMediaStoreTrack(existing)) return@mapNotNull null
            if (existing.id in scannedIds) return@mapNotNull null
            val uri = existing.audioUri
            if (!uri.isNullOrBlank() && uri in scannedUris) return@mapNotNull null
            val path = TrackDeduplicator.canonicalPathOf(existing)
            if (path != null && path in scannedPaths) return@mapNotNull null
            existing.id
        }
    }

    /**
     * Checks whether an audio track's underlying file genuinely no longer exists on disk or in
     * its content provider (e.g. deleted from a File Manager while MediaStore still caches a row).
     * Uses a fast `File.exists()` check first and only falls back to `openAssetFileDescriptor`
     * when the direct file path is missing, treating only [FileNotFoundException] as deleted so
     * scoped-storage or permission errors never cause false removals.
     */
    fun isAudioTrackFileMissing(context: Context, track: TrackItem): Boolean {
        val rawUri = track.audioUri?.trim().orEmpty()
        val filePath = track.filePath.trim()
        if (filePath.isNotEmpty() && runCatching { File(filePath).exists() }.getOrDefault(false)) {
            return false
        }
        if (rawUri.startsWith("file://", ignoreCase = true) || rawUri.startsWith("/")) {
            val path = if (rawUri.startsWith("file://", ignoreCase = true)) {
                runCatching { Uri.parse(rawUri).path }.getOrNull().orEmpty()
            } else {
                rawUri
            }
            if (path.isBlank()) return false
            val file = File(path)
            val parent = file.parentFile ?: return false
            return parent.isDirectory && parent.canRead() && !file.exists()
        }
        if (rawUri.startsWith("content://", ignoreCase = true)) {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return false
            return try {
                val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                if (afd == null) {
                    false
                } else {
                    afd.close()
                    false
                }
            } catch (_: FileNotFoundException) {
                true
            } catch (_: SecurityException) {
                false
            } catch (_: Throwable) {
                false
            }
        }
        return false
    }

    /**
     * Fast directory-indexed lookup for sibling `.ttml`, `.elrc`, and `.lrc` lyric files.
     * Lists each unique parent directory once instead of issuing 3+ stat calls per track.
     * Only inspects [tracks] whose `ttmlXml` is blank and whose `filePath` is non-blank.
     */
    fun backfillSiblingLyricsByDirectory(tracks: List<TrackItem>): Map<String, String> {
        if (tracks.isEmpty()) return emptyMap()
        val matched = LinkedHashMap<String, String>()
        val byDir = LinkedHashMap<String, MutableList<Pair<TrackItem, String>>>()

        for (track in tracks) {
            if (!track.ttmlXml.isNullOrBlank()) continue
            val path = track.filePath.takeIf { it.isNotBlank() } ?: continue
            val file = File(path)
            val parentPath = file.parent ?: continue
            val baseName = file.nameWithoutExtension
            if (baseName.isBlank()) continue
            byDir.getOrPut(parentPath) { mutableListOf() }.add(track to baseName.lowercase())
        }

        val extPriority = mapOf("ttml" to 3, "elrc" to 2, "lrc" to 1)
        for ((dirPath, items) in byDir) {
            val dir = File(dirPath)
            val names = runCatching { dir.list() }.getOrNull() ?: continue
            if (names.isEmpty()) continue

            val bestLyricByBase = HashMap<String, Pair<Int, String>>()
            for (name in names) {
                val dot = name.lastIndexOf('.')
                if (dot <= 0 || dot >= name.length - 1) continue
                val ext = name.substring(dot + 1).lowercase()
                val prio = extPriority[ext] ?: continue
                val baseLower = name.substring(0, dot).lowercase()
                val prev = bestLyricByBase[baseLower]
                if (prev == null || prio > prev.first) {
                    bestLyricByBase[baseLower] = prio to name
                }
            }
            if (bestLyricByBase.isEmpty()) continue

            for ((track, baseLower) in items) {
                val lyricName = bestLyricByBase[baseLower]?.second ?: continue
                val content = runCatching {
                    val f = File(dir, lyricName)
                    if (f.isFile && f.canRead() && f.length() in 1..4_194_304L) {
                        f.readText(Charsets.UTF_8).removePrefix("\uFEFF").takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                }.getOrNull()
                if (content != null) {
                    matched[track.id] = content
                }
            }
        }
        return matched
    }

    /**
     * Checks adjacent `.ttml`, `.elrc`, and `.lrc` files on disk for a MediaStore audio path.
     * Fails silently on scoped-storage-restricted paths.
     */
    fun readSiblingLyricIfExists(audioPath: String): String? {
        return runCatching {
            val audioFile = File(audioPath)
            val parent = audioFile.parentFile ?: return@runCatching null
            val baseName = audioFile.nameWithoutExtension
            for (ext in listOf("ttml", "elrc", "lrc")) {
                val candidate = File(parent, "$baseName.$ext")
                if (candidate.isFile && candidate.canRead() && candidate.length() in 1..4_194_304L) {
                    return@runCatching candidate.readText(Charsets.UTF_8).removePrefix("\uFEFF")
                        .takeIf { it.isNotBlank() }
                }
            }
            null
        }.getOrNull()
    }
}
