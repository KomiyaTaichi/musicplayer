package com.example.parser

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.ArrayDeque

data class ScannedAudioEntry(
    val audioUri: String,
    val displayName: String,
    val baseName: String,
    val matchedLyricUri: String? = null,
    val matchedLyricName: String? = null,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
)

/**
 * Result of a recursive SAF folder scan. [complete] is true only when every directory query
 * succeeded without errors and traversal was not truncated by traversal limits.
 */
data class FolderScanResult(
    val entries: List<ScannedAudioEntry>,
    val complete: Boolean,
)

/**
 * Zero-permission SAF folder scanner (`OpenDocumentTree`) that discovers audio files recursively
 * and matches sibling `.ttml` / `.elrc` / `.lrc` lyric files in the same folder in O(1) time.
 */
object FolderAudioScanner {

    private const val MAX_DEPTH = 12
    private const val MAX_VISITED_DOCS = 50_000
    private const val MAX_LYRIC_BYTES = 4 * 1024 * 1024

    private val audioExtensions = setOf(
        "mp3", "flac", "m4a", "ogg", "opus", "wav",
        "aac", "webm", "wma", "alac", "ape", "dsf", "dff",
    )

    private val docProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    internal fun isAudioFile(displayName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        val ext = displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext in audioExtensions
    }

    /**
     * Lower rank means higher preference when multiple sibling lyric files share the same base name.
     * Returns null if not a supported lyric file extension.
     */
    internal fun lyricExtensionPriority(displayName: String): Int? {
        return when (displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
            "ttml" -> 0
            "elrc" -> 1
            "lrc" -> 2
            else -> null
        }
    }

    private data class RawDocAudio(
        val docId: String,
        val displayName: String,
        val baseName: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
    )

    fun scanFolderTree(
        context: Context,
        treeUriString: String,
        onProgress: ((foundAudio: Int) -> Unit)? = null,
    ): List<ScannedAudioEntry> = scanFolderTreeWithStatus(context, treeUriString, onProgress).entries

    fun scanFolderTreeWithStatus(
        context: Context,
        treeUriString: String,
        onProgress: ((foundAudio: Int) -> Unit)? = null,
    ): FolderScanResult {
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
            ?: return FolderScanResult(emptyList(), complete = false)
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return FolderScanResult(emptyList(), complete = false)

        val results = mutableListOf<ScannedAudioEntry>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(rootDocId to 0)
        var visited = 0
        var complete = true
        var truncated = false
        var lastProgressNs = System.nanoTime()
        val progressIntervalNs = 150_000_000L

        while (queue.isNotEmpty() && visited < MAX_VISITED_DOCS) {
            val (folderId, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)

            val folderAudios = mutableListOf<RawDocAudio>()
            // baseLower -> (priority, docId, displayName)
            val folderLyrics = mutableMapOf<String, Triple<Int, String, String>>()
            var dirQueryOk = false

            runCatching {
                context.contentResolver.query(childrenUri, docProjection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        visited++
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2) ?: ""
                        val size = if (!cursor.isNull(3)) cursor.getLong(3).coerceAtLeast(0L) else 0L
                        val modMs = if (!cursor.isNull(4)) cursor.getLong(4).coerceAtLeast(0L) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_DEPTH && !name.startsWith(".")) {
                                queue.add(id to (depth + 1))
                            }
                        } else {
                            val lyricPrio = lyricExtensionPriority(name)
                            if (lyricPrio != null) {
                                val baseLower = SameFolderTtmlFinder.stripExtension(name).lowercase()
                                val existing = folderLyrics[baseLower]
                                if (existing == null || lyricPrio < existing.first) {
                                    folderLyrics[baseLower] = Triple(lyricPrio, id, name)
                                }
                            } else if (isAudioFile(name, mime)) {
                                val base = SameFolderTtmlFinder.stripExtension(name)
                                folderAudios.add(RawDocAudio(id, name, base, size, modMs))
                            }
                        }

                        if (visited >= MAX_VISITED_DOCS) {
                            truncated = true
                            break
                        }
                    }
                    dirQueryOk = true
                }
            }
            if (!dirQueryOk) {
                complete = false
            }

            for (raw in folderAudios) {
                val audioUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, raw.docId).toString()
                val matched = folderLyrics[raw.baseName.lowercase()]
                val lyricUri = matched?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it.second).toString() }
                results.add(
                    ScannedAudioEntry(
                        audioUri = audioUri,
                        displayName = raw.displayName,
                        baseName = raw.baseName,
                        matchedLyricUri = lyricUri,
                        matchedLyricName = matched?.third,
                        sizeBytes = raw.sizeBytes,
                        lastModifiedMs = raw.lastModifiedMs,
                    )
                )
            }
            if (folderAudios.isNotEmpty() && onProgress != null) {
                val nowNs = System.nanoTime()
                if (nowNs - lastProgressNs >= progressIntervalNs) {
                    lastProgressNs = nowNs
                    onProgress(results.size)
                }
            }
        }

        if (queue.isNotEmpty() || truncated) {
            complete = false
        }
        onProgress?.invoke(results.size)

        return FolderScanResult(entries = results, complete = complete)
    }

    /**
     * Returns IDs of non-MediaStore tracks belonging to [folderUri] that are absent from [scannedEntries].
     */
    internal fun findStaleTrackIds(
        existingTracks: List<TrackItem>,
        folderUri: String,
        scannedEntries: List<ScannedAudioEntry>,
    ): List<String> {
        if (existingTracks.isEmpty()) return emptyList()
        val singleTreeSet = setOf(folderUri)
        val scannedUris = HashSet<String>(scannedEntries.size * 2)
        val scannedPaths = HashSet<String>(scannedEntries.size * 2)
        for (entry in scannedEntries) {
            if (entry.audioUri.isNotBlank()) {
                scannedUris.add(entry.audioUri)
                TrackDeduplicator.resolveCanonicalPathFromUri(entry.audioUri)?.let(scannedPaths::add)
            }
        }
        return existingTracks.mapNotNull { existing ->
            if (TrackDeduplicator.isMediaStoreTrack(existing)) return@mapNotNull null
            if (!belongsToAnyTreeUri(existing.audioUri, singleTreeSet)) return@mapNotNull null
            val uri = existing.audioUri
            if (!uri.isNullOrBlank() && uri in scannedUris) return@mapNotNull null
            val path = TrackDeduplicator.canonicalPathOf(existing)
            if (path != null && path in scannedPaths) return@mapNotNull null
            existing.id
        }
    }

    fun readLyricText(context: Context, uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readTextSafely(stream)
            }?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun readTextSafely(inputStream: InputStream): String {
        val bytes = inputStream.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (total < MAX_LYRIC_BYTES) {
                val read = stream.read(buf, 0, minOf(buf.size, MAX_LYRIC_BYTES - total))
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
            out.toByteArray()
        }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /**
     * Checks whether a track's SAF document URI belongs to any of the provided `OpenDocumentTree` URIs.
     * Pure string parsing so it works cleanly in unit tests and never touches disk files.
     */
    fun belongsToAnyTreeUri(audioUri: String?, treeUris: Set<String>): Boolean {
        if (audioUri.isNullOrBlank() || treeUris.isEmpty()) return false
        if (!audioUri.contains("/tree/")) return false
        val audioAuth = audioUri.substringAfter("://", "").substringBefore('/')
        val audioTreeId = audioUri.substringAfter("/tree/", "").substringBefore('/').substringBefore('?')
        if (audioAuth.isEmpty() || audioTreeId.isEmpty()) return false

        for (treeUri in treeUris) {
            if (!treeUri.contains("/tree/")) continue
            val treeAuth = treeUri.substringAfter("://", "").substringBefore('/')
            val treeId = treeUri.substringAfter("/tree/", "").substringBefore('/').substringBefore('?')
            if (audioAuth.equals(treeAuth, ignoreCase = true) && audioTreeId == treeId) {
                return true
            }
        }
        return false
    }
}
