package com.example.model

import kotlin.math.abs

/**
 * Merges duplicate entries of the same physical song scanned from multiple sources
 * (e.g. system MediaStore + SAF folder scan + manual import) into a single complete [TrackItem]
 * without collapsing distinct songs that merely happen to share a title.
 */
object TrackDeduplicator {

    private val audioExtensions = setOf(
        "mp3", "flac", "m4a", "ogg", "opus", "wav",
        "aac", "webm", "wma", "alac", "ape", "dsf", "dff",
    )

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
        val byUri = HashMap<String, Int>()
        val byTitle = HashMap<String, MutableList<Int>>()

        for (candidate in tracks) {
            val uriKey = candidate.audioUri?.takeIf { it.isNotBlank() }
            var matchIdx = if (uriKey != null) byUri[uriKey] else null

            val normTitle = normalizeTitle(candidate.title)
            if (matchIdx == null && normTitle.isNotEmpty()) {
                val bucket = byTitle[normTitle]
                if (bucket != null) {
                    matchIdx = bucket.firstOrNull { idx -> areSameSong(kept[idx], candidate) }
                }
            }

            if (matchIdx == null) {
                val newIdx = kept.size
                kept.add(candidate)
                if (uriKey != null) byUri[uriKey] = newIdx
                if (normTitle.isNotEmpty()) {
                    byTitle.getOrPut(normTitle) { mutableListOf() }.add(newIdx)
                }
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
                merged.audioUri?.takeIf { it.isNotBlank() }?.let { byUri[it] = matchIdx }
                existing.audioUri?.takeIf { it.isNotBlank() }?.let { byUri[it] = matchIdx }
                uriKey?.let { byUri[it] = matchIdx }
                val mergedTitle = normalizeTitle(merged.title)
                if (mergedTitle.isNotEmpty() && mergedTitle != normTitle) {
                    val list = byTitle.getOrPut(mergedTitle) { mutableListOf() }
                    if (matchIdx !in list) list.add(matchIdx)
                }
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
        if (!a.audioUri.isNullOrBlank() && a.audioUri == b.audioUri) return true
        if (a.id == b.id) return true

        val titleA = normalizeTitle(a.title)
        val titleB = normalizeTitle(b.title)
        if (titleA.isEmpty() || titleA != titleB) return false

        val sizeA = a.fileSizeBytes
        val sizeB = b.fileSizeBytes
        val durDiff = abs(a.durationMs - b.durationMs)
        val hasRealDurA = a.durationMs > 0L && a.durationMs != 180_000L
        val hasRealDurB = b.durationMs > 0L && b.durationMs != 180_000L

        // Strongest safe match across MediaStore & SAF: exact same title AND exact non-zero byte size
        if (sizeA > 0L && sizeB > 0L) {
            if (sizeA != sizeB) return false
            return !hasRealDurA || !hasRealDurB || durDiff <= 3_000L
        }

        // Fallback when one side is missing fileSizeBytes: require close duration + compatible artist
        if (!hasRealDurA || !hasRealDurB || durDiff > 1_500L) return false
        val artistA = normalizeMeta(a.artist)
        val artistB = normalizeMeta(b.artist)
        return artistA in placeholderArtists || artistB in placeholderArtists || artistA == artistB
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

        val bestTitle = pickRichText(primary.title, secondary.title, emptySet())
        val bestArtist = pickRichText(primary.artist, secondary.artist, placeholderArtists)
        val bestAlbum = pickRichText(primary.album, secondary.album, placeholderAlbums)
        val bestLyrics = pickBestLyrics(primary.ttmlXml, secondary.ttmlXml)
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

        return primary.copy(
            title = bestTitle,
            artist = bestArtist,
            album = bestAlbum,
            durationMs = bestDuration,
            audioUri = primary.audioUri?.takeIf { it.isNotBlank() } ?: secondary.audioUri,
            coverUri = bestCover,
            ttmlXml = bestLyrics,
            createdAtMs = bestCreated,
            modifiedAtMs = bestModified,
            importedAtMs = bestImported,
            fileSizeBytes = bestSize,
        )
    }

    internal fun isMediaStoreTrack(track: TrackItem): Boolean {
        return track.id.startsWith("ms_") ||
            track.audioUri?.startsWith("content://media/", ignoreCase = true) == true
    }

    internal fun normalizeTitle(raw: String): String {
        var cleaned = raw.trim()
        val ext = cleaned.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        if (ext in audioExtensions && cleaned.contains('.')) {
            cleaned = cleaned.substringBeforeLast('.')
        }
        return cleaned
            .lowercase()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeMeta(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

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

    private fun pickBestLyrics(a: String?, b: String?): String? {
        val scoreA = lyricsQualityScore(a)
        val scoreB = lyricsQualityScore(b)
        return if (scoreB > scoreA) b else a
    }

    private fun lyricsQualityScore(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val head = raw.trimStart().take(320).lowercase()
        return when {
            head.startsWith("<?xml") || head.contains("<tt") -> 3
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
        if (t.durationMs > 0L && t.durationMs != 180_000L) score += 2
        return score
    }
}
