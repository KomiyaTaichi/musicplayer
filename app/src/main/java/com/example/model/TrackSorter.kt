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
}
