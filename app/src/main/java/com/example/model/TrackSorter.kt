package com.example.model

import java.text.Collator
import java.util.Locale

object TrackSorter {

    fun sortTracks(tracks: List<TrackItem>, option: LibrarySortOption): List<TrackItem> {
        if (tracks.size <= 1) return tracks
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

        val comparator = when (option.field) {
            LibrarySortField.NAME -> Comparator<TrackItem> { a, b ->
                val primary = collator.compare(a.title, b.title)
                if (primary != 0) primary else collator.compare(a.artist, b.artist)
            }
            LibrarySortField.CREATED_TIME -> compareBy<TrackItem> { it.createdAtMs }.thenBy { it.title.lowercase() }
            LibrarySortField.MODIFIED_TIME -> compareBy<TrackItem> { it.modifiedAtMs }.thenBy { it.title.lowercase() }
            LibrarySortField.IMPORTED_TIME -> compareBy<TrackItem> { it.importedAtMs }.thenBy { it.title.lowercase() }
            LibrarySortField.FILE_SIZE -> compareBy<TrackItem> { it.fileSizeBytes }.thenBy { it.title.lowercase() }
        }

        val effectiveComparator = if (option.direction == SortDirection.DESC) {
            comparator.reversed()
        } else {
            comparator
        }

        return tracks.sortedWith(effectiveComparator)
    }

    fun sortArtists(artists: List<ArtistGroup>, option: ArtistSortOption): List<ArtistGroup> {
        if (artists.size <= 1) return artists
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

        val comparator = when (option.field) {
            ArtistSortField.NAME -> Comparator<ArtistGroup> { a, b ->
                val aUnknown = a.name == LibraryCatalog.UNKNOWN_ARTIST
                val bUnknown = b.name == LibraryCatalog.UNKNOWN_ARTIST
                if (aUnknown != bUnknown) {
                    if (option.direction == SortDirection.ASC) {
                        if (aUnknown) 1 else -1
                    } else {
                        if (aUnknown) -1 else 1
                    }
                } else {
                    val cmp = collator.compare(a.name, b.name)
                    if (option.direction == SortDirection.DESC) -cmp else cmp
                }
            }
            ArtistSortField.TRACK_COUNT -> compareBy<ArtistGroup> { it.tracks.size }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            ArtistSortField.ALBUM_COUNT -> compareBy<ArtistGroup> { it.albums.size }
                .thenBy { it.tracks.size }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            ArtistSortField.TOTAL_DURATION -> compareBy<ArtistGroup> { it.totalDurationMs }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            ArtistSortField.LATEST_IMPORTED -> compareBy<ArtistGroup> { group ->
                group.tracks.maxOfOrNull { it.importedAtMs } ?: 0L
            }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
        }

        return artists.sortedWith(comparator)
    }

    fun sortAlbums(albums: List<AlbumGroup>, option: AlbumSortOption): List<AlbumGroup> {
        if (albums.size <= 1) return albums
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

        val comparator = when (option.field) {
            AlbumSortField.NAME -> Comparator<AlbumGroup> { a, b ->
                val aUnknown = a.name == LibraryCatalog.UNKNOWN_ALBUM
                val bUnknown = b.name == LibraryCatalog.UNKNOWN_ALBUM
                if (aUnknown != bUnknown) {
                    if (option.direction == SortDirection.ASC) {
                        if (aUnknown) 1 else -1
                    } else {
                        if (aUnknown) -1 else 1
                    }
                } else {
                    val primary = collator.compare(a.name, b.name)
                    val cmp = if (primary != 0) primary else collator.compare(a.albumArtist, b.albumArtist)
                    if (option.direction == SortDirection.DESC) -cmp else cmp
                }
            }
            AlbumSortField.ARTIST -> compareBy<AlbumGroup> { it.isVariousArtists }
                .thenComparator { a, b ->
                    val artistCmp = collator.compare(a.albumArtist, b.albumArtist)
                    if (artistCmp != 0) artistCmp else collator.compare(a.name, b.name)
                }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            AlbumSortField.TRACK_COUNT -> compareBy<AlbumGroup> { it.tracks.size }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            AlbumSortField.TOTAL_DURATION -> compareBy<AlbumGroup> { it.totalDurationMs }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
            AlbumSortField.LATEST_IMPORTED -> compareBy<AlbumGroup> { group ->
                group.tracks.maxOfOrNull { it.importedAtMs } ?: 0L
            }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
                .let { if (option.direction == SortDirection.DESC) it.reversed() else it }
        }

        return albums.sortedWith(comparator)
    }
}
