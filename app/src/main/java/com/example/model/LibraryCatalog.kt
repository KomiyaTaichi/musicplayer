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

    fun normalizeArtistName(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: UNKNOWN_ARTIST

    fun normalizeAlbumName(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: UNKNOWN_ALBUM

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
        val grouped = tracks.groupBy { normalizeArtistName(it.artist) }
        return grouped.entries.map { (artistName, artistTracks) ->
            val albumNames = artistTracks.map { normalizeAlbumName(it.album) }.distinct()
            val artistAlbums = albumNames.mapNotNull { allAlbumsByName[it] }
                .sortedWith(
                    compareBy<AlbumGroup> { it.name == UNKNOWN_ALBUM }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                )
            val cover = artistTracks.firstOrNull { !it.coverUri.isNullOrBlank() || !it.coverDrawableKey.isNullOrBlank() }
                ?: artistTracks.firstOrNull()
            ArtistGroup(
                name = artistName,
                tracks = artistTracks,
                albums = artistAlbums,
                totalDurationMs = artistTracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                coverTrack = cover,
            )
        }.sortedWith(
            compareBy<ArtistGroup> { it.name == UNKNOWN_ARTIST }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    fun findArtist(tracks: List<TrackItem>, rawName: String): ArtistGroup? {
        val target = normalizeArtistName(rawName)
        return groupByArtist(tracks).firstOrNull { it.name == target }
            ?: groupByArtist(tracks).firstOrNull { it.name.equals(target, ignoreCase = true) }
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
                    album.tracks.any { normalizeArtistName(it.artist).equals(normalizedHint, ignoreCase = true) }
            }
        }
        return null
    }
}
