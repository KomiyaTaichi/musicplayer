package com.example.model

import androidx.compose.runtime.Immutable

enum class LibraryCategory {
    SONGS,
    ARTISTS,
    ALBUMS,
    FOLDERS,
}

enum class ArtistDetailTab {
    SONGS,
    ALBUMS,
}

sealed interface LibraryDetailTarget {
    data class Artist(val name: String) : LibraryDetailTarget
    data class Album(val name: String, val artistHint: String? = null) : LibraryDetailTarget
    data class Folder(val path: String) : LibraryDetailTarget
}

@Immutable
data class LibraryNavRequest(
    val target: LibraryDetailTarget,
    val token: Int,
)

@Immutable
data class AlbumGroup(
    val name: String,
    val albumArtist: String,
    val isVariousArtists: Boolean,
    val tracks: List<TrackItem>,
    val totalDurationMs: Long,
    val coverTrack: TrackItem?,
) {
    val key: String get() = LibraryCatalog.albumKey(name, albumArtist)
}

@Immutable
data class ArtistGroup(
    val name: String,
    val tracks: List<TrackItem>,
    val albums: List<AlbumGroup>,
    val totalDurationMs: Long,
    val coverTrack: TrackItem?,
)

@Immutable
data class FolderGroup(
    val path: String,
    val name: String,
    val displayPath: String,
    val tracks: List<TrackItem>,
    val totalDurationMs: Long,
    val coverTrack: TrackItem?,
)

@Immutable
data class LibraryGroups(
    val artists: List<ArtistGroup> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
)

object LibraryCatalog {
    const val UNKNOWN_ARTIST = "未知藝術家"
    const val UNKNOWN_ALBUM = "未知專輯"
    const val VARIOUS_ARTISTS = "多位藝術家"
    const val UNKNOWN_FOLDER = "未知資料夾"

    // Half-width delimiters: '/', '+', '&'; full-width delimiter: '、'
    private val artistDelimiterRegex = Regex("""\s*[/+&、]\s*""")

    // Featured artist markers in track titles: staring/starring, ft./feat., feating/featuring
    private val titleFeatureRegex = Regex(
        pattern = """(?:\(\s*|（\s*|\[\s*|【\s*|\s+|^)(?:starr?ing|feat(?:uring|\.)?|feating|ft\.)\s+([^)\]）】]+)""",
        option = RegexOption.IGNORE_CASE,
    )

    fun normalizeArtistName(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: UNKNOWN_ARTIST

    fun normalizeAlbumName(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: UNKNOWN_ALBUM

    fun albumKey(rawAlbumName: String, rawAlbumArtist: String): String =
        "${normalizeAlbumName(rawAlbumName).lowercase()}\u0000${normalizeArtistName(rawAlbumArtist).lowercase()}"

    fun resolveTrackAlbumArtist(track: TrackItem): String {
        val explicit = track.albumArtist.trim()
        if (explicit.isNotEmpty() && !explicit.equals("<unknown>", ignoreCase = true)) {
            return explicit
        }
        return normalizeArtistName(track.artist)
    }

    fun isVariousArtistsLabel(rawArtist: String): Boolean {
        return when (rawArtist.trim().lowercase()) {
            VARIOUS_ARTISTS.lowercase(), "various artists", "various", "v.a.", "va", "群星" -> true
            else -> false
        }
    }

    /**
     * Splits an artist/album-artist string into distinct artists using `/`, `+`, `&`, and `、`.
     * Optionally extracts featured artists from the track title after `staring|starring|ft.|feat.|feating|featuring`.
     */
    fun splitArtists(rawArtist: String?, title: String? = null): List<String> {
        val result = mutableListOf<String>()
        val seenLower = mutableSetOf<String>()

        fun addSplitParts(rawSegment: String?) {
            if (rawSegment.isNullOrBlank()) return
            for (part in rawSegment.split(artistDelimiterRegex)) {
                val cleaned = part.trim()
                if (cleaned.isNotEmpty()) {
                    val key = cleaned.lowercase()
                    if (seenLower.add(key)) {
                        result.add(cleaned)
                    }
                }
            }
        }

        addSplitParts(rawArtist)

        if (!title.isNullOrBlank()) {
            for (match in titleFeatureRegex.findAll(title)) {
                val captured = match.groupValues.getOrNull(1)?.trim() ?: continue
                addSplitParts(captured)
            }
        }

        return if (result.isEmpty()) listOf(UNKNOWN_ARTIST) else result
    }

    /**
     * Splits only an artist/album-artist label string for inline clickable rendering.
     */
    fun splitArtistLabelParts(rawArtist: String?): List<String> {
        val normalized = normalizeArtistName(rawArtist)
        if (normalized == UNKNOWN_ARTIST || normalized == VARIOUS_ARTISTS) {
            return listOf(normalized)
        }
        val parts = normalized.split(artistDelimiterRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        return if (parts.isEmpty()) listOf(normalized) else parts
    }

    /**
     * When the album artist is identical to a track's performing artist,
     * the redundant artist subtitle below that track inside the album view is omitted.
     */
    fun shouldShowTrackArtistInAlbum(
        trackArtist: String,
        albumArtist: String,
    ): Boolean {
        val normalizedTrackArtist = normalizeArtistName(trackArtist)
        val normalizedAlbumArtist = normalizeArtistName(albumArtist)
        return normalizedTrackArtist != normalizedAlbumArtist
    }

    /**
     * Resolves an album's effective album artist from its tracks:
     * - Single distinct artist -> that artist.
     * - Multiple artists with a clear single majority (strictly highest count > 1) -> that majority artist.
     * - Multiple artists tied or all unique -> [VARIOUS_ARTISTS].
     */
    fun resolveAlbumArtist(tracks: List<TrackItem>): Pair<String, Boolean> {
        if (tracks.isEmpty()) return UNKNOWN_ARTIST to false
        val counts = linkedMapOf<String, Int>()
        for (track in tracks) {
            val artist = normalizeArtistName(track.artist)
            counts[artist] = (counts[artist] ?: 0) + 1
        }
        if (counts.size == 1) {
            return counts.keys.first() to false
        }
        val maxCount = counts.values.maxOrNull() ?: 0
        val winners = counts.filterValues { it == maxCount }.keys
        return if (maxCount > 1 && winners.size == 1) {
            winners.first() to false
        } else {
            VARIOUS_ARTISTS to true
        }
    }

    fun parseMediaStoreTrack(rawTrack: Int): Pair<Int, Int> {
        if (rawTrack <= 0) return 0 to 0
        return if (rawTrack >= 1000) {
            (rawTrack / 1000) to (rawTrack % 1000)
        } else {
            0 to rawTrack
        }
    }

    fun parseTagNumber(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val head = raw.trim().substringBefore('/').trim()
        val match = Regex("""^\d+""").find(head) ?: return 0
        return match.value.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    fun sortAlbumTracks(tracks: List<TrackItem>): List<TrackItem> {
        if (tracks.size <= 1) return tracks
        return tracks.sortedWith { a, b ->
            val aHasTrack = a.trackNumber > 0
            val bHasTrack = b.trackNumber > 0
            if (aHasTrack != bHasTrack) {
                return@sortedWith if (aHasTrack) -1 else 1
            }
            if (aHasTrack) {
                val aDisc = if (a.discNumber > 0) a.discNumber else 1
                val bDisc = if (b.discNumber > 0) b.discNumber else 1
                val discCmp = aDisc.compareTo(bDisc)
                if (discCmp != 0) return@sortedWith discCmp
                val trackCmp = a.trackNumber.compareTo(b.trackNumber)
                if (trackCmp != 0) return@sortedWith trackCmp
            }
            val titleCmp = compareNaturalIgnoreCase(a.title, b.title)
            if (titleCmp != 0) return@sortedWith titleCmp
            compareNaturalIgnoreCase(a.filePath, b.filePath)
        }
    }

    private fun compareNaturalIgnoreCase(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val startA = i
                while (i < a.length && a[i].isDigit()) i++
                val startB = j
                while (j < b.length && b[j].isDigit()) j++
                val numA = a.substring(startA, i).trimStart('0').ifEmpty { "0" }
                val numB = b.substring(startB, j).trimStart('0').ifEmpty { "0" }
                if (numA.length != numB.length) return numA.length.compareTo(numB.length)
                val digitCmp = numA.compareTo(numB)
                if (digitCmp != 0) return digitCmp
                val lenCmp = (i - startA).compareTo(j - startB)
                if (lenCmp != 0) return lenCmp
            } else {
                val lowerCmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (lowerCmp != 0) return lowerCmp
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    fun groupByAlbum(tracks: List<TrackItem>): List<AlbumGroup> {
        if (tracks.isEmpty()) return emptyList()
        val grouped = tracks.groupBy { track ->
            albumKey(normalizeAlbumName(track.album), resolveTrackAlbumArtist(track))
        }
        return grouped.values.map { rawAlbumTracks ->
            val albumTracks = sortAlbumTracks(rawAlbumTracks)
            val first = albumTracks.first()
            val albumName = normalizeAlbumName(first.album)
            val albumArtist = resolveTrackAlbumArtist(first)
            val isVarious = isVariousArtistsLabel(albumArtist)
            val cover = albumTracks.firstOrNull { !it.coverUri.isNullOrBlank() || !it.coverDrawableKey.isNullOrBlank() }
                ?: first
            AlbumGroup(
                name = albumName,
                albumArtist = albumArtist,
                isVariousArtists = isVarious,
                tracks = albumTracks,
                totalDurationMs = albumTracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                coverTrack = cover,
            )
        }.sortedWith(
            compareBy<AlbumGroup> { it.name == UNKNOWN_ALBUM }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.albumArtist }
        )
    }

    fun buildGroups(tracks: List<TrackItem>): LibraryGroups {
        if (tracks.isEmpty()) return LibraryGroups()
        val albums = groupByAlbum(tracks)
        val artists = groupByArtistInternal(tracks, albums)
        val folders = groupByFolder(tracks)
        return LibraryGroups(
            artists = artists,
            albums = albums,
            folders = folders,
        )
    }

    fun groupByArtist(tracks: List<TrackItem>): List<ArtistGroup> {
        if (tracks.isEmpty()) return emptyList()
        return groupByArtistInternal(tracks, groupByAlbum(tracks))
    }

    private fun groupByArtistInternal(
        tracks: List<TrackItem>,
        precomputedAlbums: List<AlbumGroup>,
    ): List<ArtistGroup> {
        if (tracks.isEmpty()) return emptyList()
        val allAlbumsByKey = precomputedAlbums.associateBy { it.key }
        val buckets = linkedMapOf<String, MutableList<TrackItem>>()
        val displayNames = linkedMapOf<String, String>()

        for (track in tracks) {
            val artistNames = splitArtists(track.artist, track.title).toMutableList()
            val explicitAlbumArtist = track.albumArtist.trim()
            if (explicitAlbumArtist.isNotEmpty() &&
                !explicitAlbumArtist.equals("<unknown>", ignoreCase = true) &&
                !isVariousArtistsLabel(explicitAlbumArtist)
            ) {
                val seen = artistNames.mapTo(HashSet()) { it.lowercase() }
                for (part in splitArtistLabelParts(explicitAlbumArtist)) {
                    if (seen.add(part.lowercase())) {
                        artistNames.add(part)
                    }
                }
            }
            for (artistName in artistNames) {
                val key = artistName.lowercase()
                displayNames.putIfAbsent(key, artistName)
                buckets.getOrPut(key) { mutableListOf() }.add(track)
            }
        }

        return buckets.entries.map { (key, artistTracks) ->
            val artistName = displayNames[key] ?: UNKNOWN_ARTIST
            val distinctTracks = artistTracks.distinctBy { it.id }
            val albumKeys = distinctTracks.map {
                albumKey(normalizeAlbumName(it.album), resolveTrackAlbumArtist(it))
            }.distinct()
            val artistAlbums = albumKeys.mapNotNull { allAlbumsByKey[it] }
                .sortedWith(
                    compareBy<AlbumGroup> { it.name == UNKNOWN_ALBUM }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.albumArtist }
                )
            val cover = distinctTracks.firstOrNull { !it.coverUri.isNullOrBlank() || !it.coverDrawableKey.isNullOrBlank() }
                ?: distinctTracks.firstOrNull()
            ArtistGroup(
                name = artistName,
                tracks = distinctTracks,
                albums = artistAlbums,
                totalDurationMs = distinctTracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                coverTrack = cover,
            )
        }.sortedWith(
            compareBy<ArtistGroup> { it.name == UNKNOWN_ARTIST }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    fun findArtist(tracks: List<TrackItem>, rawName: String): ArtistGroup? {
        val target = normalizeArtistName(rawName)
        val artists = groupByArtist(tracks)
        return artists.firstOrNull { it.name == target }
            ?: artists.firstOrNull { it.name.equals(target, ignoreCase = true) }
    }

    fun findAlbumInGroups(
        albums: List<AlbumGroup>,
        rawAlbumName: String,
        artistHint: String? = null,
    ): AlbumGroup? {
        val target = normalizeAlbumName(rawAlbumName)
        val sameName = albums.filter { it.name.equals(target, ignoreCase = true) }
        if (sameName.isEmpty()) return null
        if (!artistHint.isNullOrBlank()) {
            val normalizedHint = normalizeArtistName(artistHint)
            sameName.firstOrNull { it.albumArtist.equals(normalizedHint, ignoreCase = true) }?.let { return it }
            sameName.firstOrNull { album ->
                album.tracks.any { track ->
                    resolveTrackAlbumArtist(track).equals(normalizedHint, ignoreCase = true) ||
                        splitArtists(track.artist, track.title)
                            .any { it.equals(normalizedHint, ignoreCase = true) }
                }
            }?.let { return it }
        }
        return sameName.firstOrNull { it.name == target } ?: sameName.firstOrNull()
    }

    fun findAlbum(tracks: List<TrackItem>, rawAlbumName: String, artistHint: String? = null): AlbumGroup? {
        return findAlbumInGroups(groupByAlbum(tracks), rawAlbumName, artistHint)
    }

    fun resolveTrackFolderPath(track: TrackItem): String {
        val canonical = TrackDeduplicator.canonicalPathOf(track) ?: return UNKNOWN_FOLDER
        val slash = canonical.lastIndexOf('/')
        return when {
            slash < 0 -> UNKNOWN_FOLDER
            slash == 0 -> "/"
            else -> canonical.substring(0, slash)
        }
    }

    fun folderDisplayName(folderPath: String): String {
        val trimmed = folderPath.trim().trimEnd('/')
        return when {
            trimmed.isEmpty() -> if (folderPath.trim() == "/") "/" else UNKNOWN_FOLDER
            trimmed == UNKNOWN_FOLDER -> UNKNOWN_FOLDER
            else -> trimmed.substringAfterLast('/').ifBlank { UNKNOWN_FOLDER }
        }
    }

    fun formatDisplayFolderPath(folderPath: String): String {
        if (folderPath == UNKNOWN_FOLDER) return UNKNOWN_FOLDER
        val trimmed = folderPath.trim()
        return when {
            trimmed.equals("/storage/emulated/0", ignoreCase = true) -> "/"
            trimmed.startsWith("/storage/emulated/0/", ignoreCase = true) ->
                trimmed.substring("/storage/emulated/0/".length)
            else -> trimmed
        }
    }

    fun sortFolderTracks(tracks: List<TrackItem>): List<TrackItem> {
        if (tracks.size <= 1) return tracks
        return tracks.sortedWith { a, b ->
            val pathA = TrackDeduplicator.canonicalPathOf(a) ?: a.filePath
            val pathB = TrackDeduplicator.canonicalPathOf(b) ?: b.filePath
            val fileCmp = compareNaturalIgnoreCase(
                pathA.substringAfterLast('/').ifEmpty { a.title },
                pathB.substringAfterLast('/').ifEmpty { b.title },
            )
            if (fileCmp != 0) return@sortedWith fileCmp
            compareNaturalIgnoreCase(a.title, b.title)
        }
    }

    fun groupByFolder(tracks: List<TrackItem>): List<FolderGroup> {
        if (tracks.isEmpty()) return emptyList()
        val grouped = tracks.groupBy { resolveTrackFolderPath(it) }
        return grouped.entries.map { (path, rawTracks) ->
            val sortedTracks = sortFolderTracks(rawTracks)
            val cover = sortedTracks.firstOrNull {
                !it.coverUri.isNullOrBlank() || !it.coverDrawableKey.isNullOrBlank()
            } ?: sortedTracks.firstOrNull()
            FolderGroup(
                path = path,
                name = folderDisplayName(path),
                displayPath = formatDisplayFolderPath(path),
                tracks = sortedTracks,
                totalDurationMs = sortedTracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                coverTrack = cover,
            )
        }.sortedWith(
            compareBy<FolderGroup> { it.path == UNKNOWN_FOLDER }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayPath },
        )
    }

    fun findFolderInGroups(folders: List<FolderGroup>, path: String): FolderGroup? {
        return folders.firstOrNull { it.path == path }
            ?: folders.firstOrNull { it.path.equals(path, ignoreCase = true) }
    }
}
