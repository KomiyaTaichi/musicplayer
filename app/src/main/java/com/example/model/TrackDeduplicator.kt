package com.example.model

import java.net.URLDecoder

/**
 * Merges duplicate entries of the same physical audio file scanned from multiple sources
 * (e.g. system MediaStore + SAF folder scan + manual import) strictly based on the actual
 * normalized file path (falling back only to identical URI / ID when a path is unavailable).
 * Distinct files at different paths are never merged even if title, artist, size, or duration match.
 */
object TrackDeduplicator {

    private val MULTI_SLASH_REGEX = Regex("/+")
    private val MULTI_WHITESPACE_REGEX = Regex("\\s+")

    private val placeholderArtists = setOf(
        "",
        "unknown artist",
        "local folder",
        "<unknown>",
    )

    private val placeholderAlbums = setOf(
        "",
        "system library",
        "local folder",
        "<unknown>",
    )

    data class MergeResult(
        val mergedTracks: List<TrackItem>,
        val idsToDelete: List<String>,
        val updatedTracks: List<TrackItem>,
    )

    fun deduplicateAndMerge(tracks: List<TrackItem>): MergeResult {
        if (tracks.size <= 1) {
            return MergeResult(mergedTracks = tracks, idsToDelete = emptyList(), updatedTracks = emptyList())
        }

        val kept = mutableListOf<TrackItem>()
        val changedIds = mutableSetOf<String>()
        val removedIds = mutableListOf<String>()
        val byPath = HashMap<String, Int>()
        val byUri = HashMap<String, Int>()
        val byId = HashMap<String, Int>()

        for (candidate in tracks) {
            val pathKey = canonicalPathOf(candidate)
            val uriKey = candidate.audioUri?.takeIf { it.isNotBlank() }

            var matchIdx = if (pathKey != null) byPath[pathKey] else null
            if (matchIdx == null && uriKey != null) {
                matchIdx = byUri[uriKey]
            }
            if (matchIdx == null) {
                matchIdx = byId[candidate.id]
            }

            if (matchIdx == null) {
                val newIdx = kept.size
                kept.add(candidate)
                if (pathKey != null) byPath[pathKey] = newIdx
                if (uriKey != null) byUri[uriKey] = newIdx
                byId[candidate.id] = newIdx
            } else {
                val existing = kept[matchIdx]
                val merged = mergePair(existing, candidate)
                val removed = if (merged.id == existing.id) candidate else existing
                if (removed.id != merged.id) {
                    removedIds.add(removed.id)
                }
                kept[matchIdx] = merged
                if (merged != existing) {
                    changedIds.add(merged.id)
                }
                canonicalPathOf(merged)?.let { byPath[it] = matchIdx }
                canonicalPathOf(existing)?.let { byPath[it] = matchIdx }
                if (pathKey != null) byPath[pathKey] = matchIdx
                merged.audioUri?.takeIf { it.isNotBlank() }?.let { byUri[it] = matchIdx }
                existing.audioUri?.takeIf { it.isNotBlank() }?.let { byUri[it] = matchIdx }
                uriKey?.let { byUri[it] = matchIdx }
                byId[merged.id] = matchIdx
                byId[existing.id] = matchIdx
                byId[candidate.id] = matchIdx
            }
        }

        val updated = kept.filter { it.id in changedIds }
        return MergeResult(
            mergedTracks = kept,
            idsToDelete = removedIds.distinct(),
            updatedTracks = updated,
        )
    }

    fun areSameSong(a: TrackItem, b: TrackItem): Boolean {
        val pathA = canonicalPathOf(a)
        val pathB = canonicalPathOf(b)
        if (pathA != null && pathB != null) {
            return pathA == pathB
        }
        if (a.id == b.id) return true
        return !a.audioUri.isNullOrBlank() && a.audioUri == b.audioUri
    }

    fun canonicalPathOf(track: TrackItem): String? {
        val direct = track.filePath.takeIf { it.isNotBlank() }?.let { normalizeFilePath(it) }
        if (direct != null) return direct
        return resolveCanonicalPathFromUri(track.audioUri)
    }

    /**
     * Resolves a canonical local filesystem path from `file://` or Android external-storage
     * SAF document URIs (pure Kotlin so it works identically in JVM unit tests and runtime).
     */
    fun resolveCanonicalPathFromUri(uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        val trimmed = uriString.trim()
        if (trimmed.startsWith("/")) {
            return normalizeFilePath(trimmed)
        }
        if (trimmed.startsWith("file://", ignoreCase = true)) {
            val rawPath = trimmed.removePrefix("file://").substringBefore('?').substringBefore('#')
            val decoded = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
            return normalizeFilePath(decoded)
        }
        // SAF external storage document URI:
        // content://com.android.externalstorage.documents/tree/<tree>/document/primary%3AMusic%2Fsong.flac
        if (trimmed.contains("com.android.externalstorage.documents", ignoreCase = true) &&
            trimmed.contains("/document/", ignoreCase = true)
        ) {
            val encodedDocId = trimmed.substringAfter("/document/").substringBefore('?').substringBefore('#')
            val docId = runCatching { URLDecoder.decode(encodedDocId, "UTF-8") }.getOrDefault(encodedDocId)
            val colon = docId.indexOf(':')
            if (colon > 0) {
                val volume = docId.substring(0, colon)
                val rel = docId.substring(colon + 1).trimStart('/')
                val rawPath = if (volume.equals("primary", ignoreCase = true)) {
                    "/storage/emulated/0/$rel"
                } else {
                    "/storage/$volume/$rel"
                }
                return normalizeFilePath(rawPath)
            }
        }
        return null
    }

    fun normalizeFilePath(rawPath: String): String? {
        var path = rawPath.trim().replace('\\', '/')
        if (path.isEmpty()) return null
        path = path.replace(MULTI_SLASH_REGEX, "/")
        if (path.length > 1 && path.endsWith('/')) {
            path = path.trimEnd('/')
        }
        path = when {
            path.equals("/sdcard", ignoreCase = true) -> "/storage/emulated/0"
            path.startsWith("/sdcard/", ignoreCase = true) -> "/storage/emulated/0/" + path.substring(8)
            path.equals("/storage/self/primary", ignoreCase = true) -> "/storage/emulated/0"
            path.startsWith("/storage/self/primary/", ignoreCase = true) -> "/storage/emulated/0/" + path.substring(22)
            else -> path
        }
        return path
    }

    fun mergePair(a: TrackItem, b: TrackItem): TrackItem {
        // Prefer MediaStore primary ID/URI when both exist so clearing SAF folders keeps the MediaStore entry
        val primary = when {
            isMediaStoreTrack(a) && !isMediaStoreTrack(b) -> a
            isMediaStoreTrack(b) && !isMediaStoreTrack(a) -> b
            scoreCompleteness(b) > scoreCompleteness(a) -> b
            else -> a
        }
        val secondary = if (primary === a) b else a

        val isWav = isWavTrack(primary) || isWavTrack(secondary)
        val primaryIsMediaStoreOnly = isWav && isMediaStoreTrack(primary) && !isMediaStoreTrack(secondary)
        val tagPrimary = if (primaryIsMediaStoreOnly) secondary else primary
        val tagSecondary = if (primaryIsMediaStoreOnly) primary else secondary

        val bestTitle = pickRichText(tagPrimary.title, tagSecondary.title, emptySet())
        val bestArtist = pickRichText(tagPrimary.artist, tagSecondary.artist, placeholderArtists)
        val bestAlbumArtist = pickRichText(tagPrimary.albumArtist, tagSecondary.albumArtist, placeholderArtists)
        val secondaryPath = tagSecondary.filePath.ifBlank { tagPrimary.filePath }
        val albumSecondaryCandidate = if (primaryIsMediaStoreOnly && isLikelyFolderNameAlbum(tagSecondary.album, secondaryPath)) {
            ""
        } else {
            tagSecondary.album
        }
        val bestAlbum = pickRichText(tagPrimary.album, albumSecondaryCandidate, placeholderAlbums)
        val (bestLyrics, bestLyricsSource) = pickBestLyricsWithSource(primary, secondary)
        val bestPreferredDecoder = primary.preferredDecoder ?: secondary.preferredDecoder
        val bestDecoderFingerprint = if (primary.preferredDecoder != null) primary.decoderFingerprint else secondary.decoderFingerprint
        val bestInstrumentalUri = primary.instrumentalUri?.takeIf { it.isNotBlank() }
            ?: secondary.instrumentalUri?.takeIf { it.isNotBlank() }
        val bestInstrumentalTitle = if (!primary.instrumentalUri.isNullOrBlank()) {
            primary.instrumentalTitle
        } else {
            secondary.instrumentalTitle
        }
        val bestInstrumentalOffsetMs = if (!primary.instrumentalUri.isNullOrBlank()) {
            primary.instrumentalOffsetMs
        } else {
            secondary.instrumentalOffsetMs
        }
        val bestCover = primary.coverUri?.takeIf { it.isNotBlank() }
            ?: secondary.coverUri?.takeIf { it.isNotBlank() }
        val bestDuration = when {
            primary.durationMs > 0L && primary.durationMs != 180_000L -> primary.durationMs
            secondary.durationMs > 0L && secondary.durationMs != 180_000L -> secondary.durationMs
            else -> maxOf(primary.durationMs, secondary.durationMs)
        }
        val bestSize = maxOf(primary.fileSizeBytes, secondary.fileSizeBytes)
        val bestCreated = pickEarliestPositive(primary.createdAtMs, secondary.createdAtMs)
        val bestModified = maxOf(primary.modifiedAtMs, secondary.modifiedAtMs)
        val bestImported = pickEarliestPositive(primary.importedAtMs, secondary.importedAtMs)
        val bestPath = primary.filePath.takeIf { it.isNotBlank() }
            ?: secondary.filePath.takeIf { it.isNotBlank() }
            ?: resolveCanonicalPathFromUri(primary.audioUri)
            ?: resolveCanonicalPathFromUri(secondary.audioUri)
            ?: ""
        val bestFormat = primary.audioFormat.takeIf { it.isNotBlank() } ?: secondary.audioFormat
        val bestBitrate = maxOf(primary.bitrateKbps, secondary.bitrateKbps)
        val bestSampleRate = maxOf(primary.sampleRateHz, secondary.sampleRateHz)
        val bestBitDepth = maxOf(primary.bitDepth, secondary.bitDepth)
        val bestTrackNumber = if (tagPrimary.trackNumber > 0) tagPrimary.trackNumber else tagSecondary.trackNumber
        val bestDiscNumber = if (tagPrimary.discNumber > 0) tagPrimary.discNumber else tagSecondary.discNumber
        val bestReplayGainDb = primary.replayGainDb ?: secondary.replayGainDb
        val bestReplayGainPeak = primary.replayGainPeak ?: secondary.replayGainPeak

        return primary.copy(
            title = bestTitle,
            artist = bestArtist,
            album = bestAlbum,
            albumArtist = bestAlbumArtist,
            durationMs = bestDuration,
            audioUri = primary.audioUri?.takeIf { it.isNotBlank() } ?: secondary.audioUri,
            coverUri = bestCover,
            ttmlXml = bestLyrics,
            createdAtMs = bestCreated,
            modifiedAtMs = bestModified,
            importedAtMs = bestImported,
            fileSizeBytes = bestSize,
            filePath = bestPath,
            audioFormat = bestFormat,
            bitrateKbps = bestBitrate,
            sampleRateHz = bestSampleRate,
            bitDepth = bestBitDepth,
            trackNumber = bestTrackNumber,
            discNumber = bestDiscNumber,
            replayGainDb = bestReplayGainDb,
            replayGainPeak = bestReplayGainPeak,
            lyricsSource = bestLyricsSource,
            preferredDecoder = bestPreferredDecoder,
            decoderFingerprint = bestDecoderFingerprint,
            instrumentalUri = bestInstrumentalUri,
            instrumentalTitle = bestInstrumentalTitle,
            instrumentalOffsetMs = bestInstrumentalOffsetMs,
        )
    }

    internal fun isMediaStoreTrack(track: TrackItem): Boolean {
        return track.id.startsWith("ms_") ||
            track.audioUri?.startsWith("content://media/", ignoreCase = true) == true
    }

    internal fun isWavTrack(track: TrackItem): Boolean {
        if (track.audioFormat.equals("WAV", ignoreCase = true)) return true
        val path = track.filePath
        if (path.endsWith(".wav", ignoreCase = true) || path.endsWith(".rf64", ignoreCase = true)) return true
        val rawUri = track.audioUri?.substringBefore('?')?.substringBefore('#').orEmpty()
        if (rawUri.endsWith(".wav", ignoreCase = true) || rawUri.endsWith(".rf64", ignoreCase = true)) return true
        val decodedUri = runCatching { URLDecoder.decode(rawUri, "UTF-8") }.getOrDefault(rawUri)
        return decodedUri.endsWith(".wav", ignoreCase = true) || decodedUri.endsWith(".rf64", ignoreCase = true)
    }

    /**
     * Returns true when [album] matches the immediate parent directory name of [filePath].
     * Android's MediaStore populates WAV `ALBUM` with the containing folder name when it cannot
     * parse embedded RIFF/ID3v2 chunks.
     */
    internal fun isLikelyFolderNameAlbum(album: String?, filePath: String?): Boolean {
        val normAlbum = album?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val normPath = filePath?.trim()?.replace('\\', '/')?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return false
        val parentPath = normPath.substringBeforeLast('/', missingDelimiterValue = "")
        if (parentPath.isEmpty()) return false
        val parentName = parentPath.substringAfterLast('/').trim()
        return parentName.isNotEmpty() && normAlbum.equals(parentName, ignoreCase = true)
    }

    private fun normalizeMeta(raw: String): String =
        raw.trim().lowercase().replace(MULTI_WHITESPACE_REGEX, " ")

    private fun pickRichText(primary: String, secondary: String, placeholders: Set<String>): String {
        val pNorm = normalizeMeta(primary)
        val sNorm = normalizeMeta(secondary)
        return when {
            pNorm.isNotEmpty() && pNorm !in placeholders -> primary
            sNorm.isNotEmpty() && sNorm !in placeholders -> secondary
            primary.isNotBlank() -> primary
            else -> secondary
        }
    }

    private fun pickBestLyricsWithSource(primary: TrackItem, secondary: TrackItem): Pair<String?, String> {
        val scorePrimary = lyricsQualityScore(primary.ttmlXml)
        val scoreSecondary = lyricsQualityScore(secondary.ttmlXml)
        if (scorePrimary == 0 && scoreSecondary == 0) return null to ""

        val chosen = when {
            scoreSecondary > scorePrimary -> secondary
            scorePrimary > scoreSecondary -> primary
            scorePrimary >= 3 -> {
                val primaryIsExternal = primary.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)
                val secondaryIsExternal = secondary.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)
                if (primaryIsExternal && !secondaryIsExternal) secondary else primary
            }
            else -> primary
        }
        val source = chosen.lyricsSource.ifBlank {
            val other = if (chosen === primary) secondary else primary
            if (chosen.ttmlXml == other.ttmlXml) other.lyricsSource else ""
        }
        return chosen.ttmlXml to source
    }

    private fun lyricsQualityScore(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val head = raw.trimStart().take(320).lowercase()
        return when {
            head.startsWith("<?xml", ignoreCase = true) || head.contains("<tt") -> 3
            raw.contains("<") && raw.contains(">") && raw.contains("begin=") -> 3
            raw.contains("[") && raw.contains("]") -> 2
            else -> 1
        }
    }

    private fun pickEarliestPositive(a: Long, b: Long): Long = when {
        a > 0L && b > 0L -> minOf(a, b)
        a > 0L -> a
        b > 0L -> b
        else -> 0L
    }

    private fun scoreCompleteness(t: TrackItem): Int {
        var score = 0
        score += lyricsQualityScore(t.ttmlXml) * 10
        if (!t.coverUri.isNullOrBlank()) score += 5
        if (normalizeMeta(t.artist) !in placeholderArtists) score += 3
        if (normalizeMeta(t.album) !in placeholderAlbums) score += 2
        if (t.fileSizeBytes > 0L) score += 2
        if (t.filePath.isNotBlank()) score += 2
        if (t.durationMs > 0L && t.durationMs != 180_000L) score += 2
        return score
    }
}
