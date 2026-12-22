package com.example.model

import androidx.compose.runtime.Immutable

enum class LibraryCategory {
    SONGS,
    ARTISTS,
    ALBUMS,
}

enum class ArtistDetailTab {
    SONGS,
    ALBUMS,
}

sealed interface LibraryDetailTarget {
    data class Artist(val name: String) : LibraryDetailTarget
    data class Album(val name: String, val artistHint: String? = null) : LibraryDetailTarget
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
)

@Immutable
data class ArtistGroup(
    val name: String,
    val tracks: List<TrackItem>,
    val albums: List<AlbumGroup>,
    val totalDurationMs: Long,
    val coverTrack: TrackItem?,
)

object LibraryCatalog {
    const val UNKNOWN_ARTIST = "未知藝術家"
    const val UNKNOWN_ALBUM = "未知專輯"
    const val VARIOUS_ARTISTS = "多位藝術家"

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

    fun groupByAlbum(tracks: List<TrackItem>): List<AlbumGroup> {
        if (tracks.isEmpty()) return emptyList()
        val grouped = tracks.groupBy { normalizeAlbumName(it.album) }
        return grouped.entries.map { (albumName, albumTracks) ->
            val (albumArtist, isVarious) = resolveAlbumArtist(albumTracks)
            val cover = albumTracks.firstOrNull { !it.coverUri.isNullOrBlank() || !it.coverDrawableKey.isNullOrBlank() }
                ?: albumTracks.firstOrNull()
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
        )
    }

    fun groupByArtist(tracks: List<TrackItem>): List<ArtistGroup> {
        if (tracks.isEmpty()) return emptyList()
        val allAlbumsByName = groupByAlbum(tracks).associateBy { it.name }
        val buckets = linkedMapOf<String, MutableList<TrackItem>>()
        val displayNames = linkedMapOf<String, String>()

        for (track in tracks) {
            val artistNames = splitArtists(track.artist, track.title)
            for (artistName in artistNames) {
                val key = artistName.lowercase()
                displayNames.putIfAbsent(key, artistName)
                buckets.getOrPut(key) { mutableListOf() }.add(track)
            }
        }

        return buckets.entries.map { (key, artistTracks) ->
            val artistName = displayNames[key] ?: UNKNOWN_ARTIST
            val distinctTracks = artistTracks.distinctBy { it.id }
            val albumNames = distinctTracks.map { normalizeAlbumName(it.album) }.distinct()
            val artistAlbums = albumNames.mapNotNull { allAlbumsByName[it] }
                .sortedWith(
                    compareBy<AlbumGroup> { it.name == UNKNOWN_ALBUM }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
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

    fun findAlbum(tracks: List<TrackItem>, rawAlbumName: String, artistHint: String? = null): AlbumGroup? {
        val target = normalizeAlbumName(rawAlbumName)
        val albums = groupByAlbum(tracks)
        val exact = albums.firstOrNull { it.name == target }
            ?: albums.firstOrNull { it.name.equals(target, ignoreCase = true) }
        if (exact != null) return exact
        if (!artistHint.isNullOrBlank()) {
            val normalizedHint = normalizeArtistName(artistHint)
            return albums.firstOrNull { album ->
                album.name.equals(target, ignoreCase = true) &&
                    album.tracks.any { track ->
                        splitArtists(track.artist, track.title)
                            .any { it.equals(normalizedHint, ignoreCase = true) }
                    }
            }
        }
        return null
    }
}
