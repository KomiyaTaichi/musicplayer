package com.example.parser

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.util.ArrayDeque

data class StorageDocPath(
    val volume: String,
    val relativePath: String,
)

data class MatchedTtmlFile(
    val fileName: String,
    val content: String,
    val sourceUri: String,
)

/**
 * Zero-permission same-folder `.ttml` discovery helper.
 * Supports:
 * 1. Direct `file://` sibling lookup (`Song.mp3` -> `Song.ttml`)
 * 2. Tree-backed SAF document URIs (`DocumentsContract.isTreeUri`)
 * 3. User-authorized SAF folders (`OpenDocumentTree`), using exact relative subfolder matching
 *    for `ExternalStorageProvider` / `MediaStore` URIs first, then bounded subfolder search.
 */
object SameFolderTtmlFinder {

    private const val MAX_SEARCH_DEPTH = 3
    private const val MAX_VISITED_DOCS = 400
    private const val MAX_TTML_BYTES = 4 * 1024 * 1024 // 4 MB safety ceiling

    private val docProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )

    fun isTtmlContent(raw: String?): Boolean {
        val trimmed = raw?.removePrefix("\uFEFF")?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("<?xml", ignoreCase = true) ||
            trimmed.startsWith("<tt", ignoreCase = true) ||
            trimmed.contains("<tt ", ignoreCase = true) ||
            trimmed.contains("<tt>", ignoreCase = true)
    }

    fun stripExtension(fileName: String): String {
        val trimmed = fileName.trim()
        val dot = trimmed.lastIndexOf('.')
        return if (dot > 0) trimmed.substring(0, dot) else trimmed
    }

    fun parseExternalStorageDocPath(docId: String): StorageDocPath? {
        val colon = docId.indexOf(':')
        if (colon <= 0) return null
        val volume = docId.substring(0, colon)
        val path = docId.substring(colon + 1).trim('/')
        return StorageDocPath(volume = volume, relativePath = path)
    }

    /**
     * Computes remaining subfolder segments from [treePath] to [targetFolderPath].
     * Returns `emptyList()` if they refer to the exact same folder, or `null` if unrelated.
     */
    fun computeRelativeSubfolders(treePath: StorageDocPath, targetFolderPath: StorageDocPath): List<String>? {
        if (!treePath.volume.equals(targetFolderPath.volume, ignoreCase = true)) return null
        val treeNorm = treePath.relativePath.trim('/')
        val targetNorm = targetFolderPath.relativePath.trim('/')
        if (treeNorm.equals(targetNorm, ignoreCase = true)) return emptyList()
        if (treeNorm.isEmpty()) {
            return targetNorm.split('/').filter { it.isNotEmpty() }
        }
        val prefix = "$treeNorm/"
        if (!targetNorm.startsWith(prefix, ignoreCase = true)) return null
        return targetNorm.substring(prefix.length).split('/').filter { it.isNotEmpty() }
    }

    fun extractFolderDisplayLabel(uriString: String): String {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return uriString
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val parsed = parseExternalStorageDocPath(docId)
            if (parsed != null) {
                return parsed.relativePath.ifBlank { parsed.volume }
            }
            return docId.substringAfterLast('/')
        }
        return uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { uriString } ?: uriString
    }

    fun findMatchingTtml(
        context: Context,
        audioUriString: String?,
        fallbackTitle: String?,
        authorizedFolderUris: Set<String>,
    ): MatchedTtmlFile? {
        if (audioUriString.isNullOrBlank()) return null
        val audioUri = runCatching { Uri.parse(audioUriString) }.getOrNull() ?: return null

        val displayName = queryDisplayName(context, audioUri)
        val baseName = stripExtension(displayName ?: fallbackTitle.orEmpty()).trim()
        if (baseName.isEmpty()) return null

        val targetFileName = "$baseName.ttml"

        // 1. Direct file:// sibling lookup
        if (audioUri.scheme.equals("file", ignoreCase = true)) {
            val audioFile = audioUri.path?.let { File(it) }
            val parent = audioFile?.parentFile
            if (parent != null && parent.isDirectory) {
                val sibling = parent.listFiles()?.firstOrNull {
                    it.isFile && it.name.equals(targetFileName, ignoreCase = true)
                }
                if (sibling != null && sibling.canRead()) {
                    val content = runCatching { readTextSafely(sibling.inputStream()) }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        return MatchedTtmlFile(
                            fileName = sibling.name,
                            content = content,
                            sourceUri = Uri.fromFile(sibling).toString(),
                        )
                    }
                }
            }
        }

        // 2. If audioUri itself is a tree document URI, inspect its direct parent folder
        if (DocumentsContract.isTreeUri(audioUri)) {
            val docId = runCatching { DocumentsContract.getDocumentId(audioUri) }.getOrNull()
            val parentDocId = docId?.let { parentDocumentIdOf(it) }
            if (!parentDocId.isNullOrBlank()) {
                findFileInFolder(context, audioUri, parentDocId, targetFileName)?.let { return it }
            }
        }

        if (authorizedFolderUris.isEmpty()) return null

        val audioFolderPath = resolveAudioFolderPath(context, audioUri)

        // 3. Exact same-folder lookup inside authorized SAF folder trees
        if (audioFolderPath != null) {
            for (treeUriString in authorizedFolderUris) {
                val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: continue
                val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
                val treePath = parseExternalStorageDocPath(treeDocId) ?: continue
                val subSegments = computeRelativeSubfolders(treePath, audioFolderPath) ?: continue
                val resolvedFolderId = navigateSubfolders(context, treeUri, treeDocId, subSegments) ?: continue
                findFileInFolder(context, treeUri, resolvedFolderId, targetFileName)?.let { return it }
            }
        }

        // 4. Fallback: bounded search for same-named .ttml inside authorized SAF folder trees
        for (treeUriString in authorizedFolderUris) {
            val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: continue
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            searchTreeForFile(context, treeUri, treeDocId, targetFileName)?.let { return it }
        }

        return null
    }

    private fun parentDocumentIdOf(docId: String): String? {
        val slash = docId.lastIndexOf('/')
        if (slash > 0) return docId.substring(0, slash)
        val colon = docId.indexOf(':')
        if (colon > 0 && colon < docId.lastIndex) return docId.substring(0, colon + 1)
        return null
    }

    private fun resolveAudioFolderPath(context: Context, audioUri: Uri): StorageDocPath? {
        val authority = audioUri.authority.orEmpty()
        if (authority == "com.android.externalstorage.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(audioUri) }.getOrNull()
            val fullPath = docId?.let { parseExternalStorageDocPath(it) }
            if (fullPath != null) {
                val parentRel = fullPath.relativePath.substringBeforeLast('/', missingDelimiterValue = "")
                return StorageDocPath(volume = fullPath.volume, relativePath = parentRel)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && authority.startsWith("media")) {
            val relPath = runCatching {
                context.contentResolver.query(
                    audioUri,
                    arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (!relPath.isNullOrBlank()) {
                return StorageDocPath(volume = "primary", relativePath = relPath.trim('/'))
            }
        }
        return null
    }

    private fun navigateSubfolders(
        context: Context,
        treeUri: Uri,
        rootDocId: String,
        segments: List<String>,
    ): String? {
        var currentDocId = rootDocId
        for (segment in segments) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            val nextDocId = runCatching {
                context.contentResolver.query(childrenUri, docProjection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2) ?: ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name.equals(segment, ignoreCase = true)) {
                            return@use id
                        }
                    }
                    null
                }
            }.getOrNull() ?: return null
            currentDocId = nextDocId
        }
        return currentDocId
    }

    private fun findFileInFolder(
        context: Context,
        treeUri: Uri,
        folderDocId: String,
        targetFileName: String,
    ): MatchedTtmlFile? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val found = runCatching {
            context.contentResolver.query(childrenUri, docProjection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    if (mime != DocumentsContract.Document.MIME_TYPE_DIR &&
                        name.equals(targetFileName, ignoreCase = true)
                    ) {
                        return@use id to name
                    }
                }
                null
            }
        }.getOrNull() ?: return null

        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, found.first)
        val content = runCatching {
            context.contentResolver.openInputStream(fileUri)?.use { readTextSafely(it) }
        }.getOrNull() ?: return null

        return if (content.isNotBlank()) {
            MatchedTtmlFile(
                fileName = found.second,
                content = content,
                sourceUri = fileUri.toString(),
            )
        } else {
            null
        }
    }

    private fun searchTreeForFile(
        context: Context,
        treeUri: Uri,
        rootDocId: String,
        targetFileName: String,
    ): MatchedTtmlFile? {
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(rootDocId to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_DOCS) {
            val (folderId, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
            val subDirs = mutableListOf<String>()

            val match = runCatching {
                context.contentResolver.query(childrenUri, docProjection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        visited++
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2) ?: ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_SEARCH_DEPTH && !name.startsWith(".")) {
                                subDirs.add(id)
                            }
                        } else if (name.equals(targetFileName, ignoreCase = true)) {
                            return@use id to name
                        }
                        if (visited >= MAX_VISITED_DOCS) break
                    }
                    null
                }
            }.getOrNull()

            if (match != null) {
                val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, match.first)
                val content = runCatching {
                    context.contentResolver.openInputStream(fileUri)?.use { readTextSafely(it) }
                }.getOrNull()
                if (!content.isNullOrBlank()) {
                    return MatchedTtmlFile(
                        fileName = match.second,
                        content = content,
                        sourceUri = fileUri.toString(),
                    )
                }
            }

            for (dirId in subDirs) {
                queue.add(dirId to (depth + 1))
            }
        }
        return null
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readTextSafely(inputStream: java.io.InputStream): String {
        val bytes = inputStream.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (total < MAX_TTML_BYTES) {
                val read = stream.read(buf, 0, minOf(buf.size, MAX_TTML_BYTES - total))
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
            out.toByteArray()
        }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }
}
