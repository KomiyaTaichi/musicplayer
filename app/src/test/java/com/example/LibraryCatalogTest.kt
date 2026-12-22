package com.example

import com.example.model.LibraryCatalog
import com.example.model.TrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCatalogTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long = 180_000L,
    ) = TrackItem(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
    )

    @Test
    fun shouldShowTrackArtistInAlbum_omitsWhenIdentical() {
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum("YOASOBI", "YOASOBI"))
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum("  YOASOBI  ", "YOASOBI"))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum("YOASOBI feat. Someone", "YOASOBI"))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum("Aimer", LibraryCatalog.VARIOUS_ARTISTS))
    }

    @Test
    fun groupByAlbum_resolvesSingleMajorityAndVariousArtists() {
        val tracks = listOf(
            track("1", "Song 1", "Artist A", "Solo Album"),
            track("2", "Song 2", "Artist A", "Solo Album"),
            track("3", "Song 3", "Artist B", "Mixed Majority"),
            track("4", "Song 4", "Artist B", "Mixed Majority"),
            track("5", "Song 5", "Artist B feat. C", "Mixed Majority"),
            track("6", "Song 6", "Artist X", "Compilation"),
            track("7", "Song 7", "Artist Y", "Compilation"),
        )

        val albums = LibraryCatalog.groupByAlbum(tracks).associateBy { it.name }
        assertEquals(3, albums.size)

        val solo = albums.getValue("Solo Album")
        assertEquals("Artist A", solo.albumArtist)
        assertFalse(solo.isVariousArtists)
        assertTrue(solo.tracks.none { LibraryCatalog.shouldShowTrackArtistInAlbum(it.artist, solo.albumArtist) })

        val mixed = albums.getValue("Mixed Majority")
        assertEquals("Artist B", mixed.albumArtist)
        assertFalse(mixed.isVariousArtists)
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum(mixed.tracks[0].artist, mixed.albumArtist))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum(mixed.tracks[2].artist, mixed.albumArtist))

        val compilation = albums.getValue("Compilation")
        assertEquals(LibraryCatalog.VARIOUS_ARTISTS, compilation.albumArtist)
        assertTrue(compilation.isVariousArtists)
        assertTrue(compilation.tracks.all { LibraryCatalog.shouldShowTrackArtistInAlbum(it.artist, compilation.albumArtist) })
    }

    @Test
    fun groupByArtist_collectsTracksAndAlbums() {
        val tracks = listOf(
            track("1", "A", "Aimer", "Album 1", 200_000L),
            track("2", "B", "Aimer", "Album 2", 210_000L),
            track("3", "C", "Aimer", "Album 1", 190_000L),
            track("4", "D", "", ""),
        )

        val artists = LibraryCatalog.groupByArtist(tracks)
        assertEquals(2, artists.size)
        // Unknown artist sorted last
        assertEquals("Aimer", artists[0].name)
        assertEquals(3, artists[0].tracks.size)
        assertEquals(2, artists[0].albums.size)
        assertEquals(600_000L, artists[0].totalDurationMs)

        assertEquals(LibraryCatalog.UNKNOWN_ARTIST, artists[1].name)
        assertEquals(listOf(LibraryCatalog.UNKNOWN_ALBUM), artists[1].albums.map { it.name })

        assertNotNull(LibraryCatalog.findArtist(tracks, "aimer"))
        assertNotNull(LibraryCatalog.findAlbum(tracks, "album 1", "Aimer"))
    }
}
