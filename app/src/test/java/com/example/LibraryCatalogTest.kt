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
        albumArtist: String = "",
        trackNumber: Int = 0,
        discNumber: Int = 0,
    ) = TrackItem(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        albumArtist = albumArtist,
        trackNumber = trackNumber,
        discNumber = discNumber,
    )

    @Test
    fun shouldShowTrackArtistInAlbum_omitsWhenIdentical() {
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum("YOASOBI", "YOASOBI"))
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum("  YOASOBI  ", "YOASOBI"))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum("YOASOBI feat. Someone", "YOASOBI"))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum("Aimer", LibraryCatalog.VARIOUS_ARTISTS))
    }

    @Test
    fun groupByAlbum_requiresMatchingAlbumNameAndAlbumArtist() {
        val tracks = listOf(
            track("1", "Song 1", "Artist A", "Greatest Hits"),
            track("2", "Song 2", "Artist B", "Greatest Hits"),
            track("3", "Song 3", "Artist C", "Shared Album", albumArtist = "Artist C"),
            track("4", "Song 4", "Artist C feat. D", "Shared Album", albumArtist = "Artist C"),
            track("5", "Song 5", "Artist X", "Compilation", albumArtist = "Various Artists"),
            track("6", "Song 6", "Artist Y", "Compilation", albumArtist = "Various Artists"),
        )

        val albums = LibraryCatalog.groupByAlbum(tracks)
        assertEquals(4, albums.size)

        val hitsA = LibraryCatalog.findAlbum(tracks, "Greatest Hits", "Artist A")
        val hitsB = LibraryCatalog.findAlbum(tracks, "Greatest Hits", "Artist B")
        assertNotNull(hitsA)
        assertNotNull(hitsB)
        assertEquals("Artist A", hitsA!!.albumArtist)
        assertEquals("Artist B", hitsB!!.albumArtist)
        assertEquals(1, hitsA.tracks.size)
        assertEquals(1, hitsB.tracks.size)

        val shared = LibraryCatalog.findAlbum(tracks, "Shared Album", "Artist C")
        assertNotNull(shared)
        assertEquals("Artist C", shared!!.albumArtist)
        assertEquals(2, shared.tracks.size)
        assertFalse(LibraryCatalog.shouldShowTrackArtistInAlbum(shared.tracks[0].artist, shared.albumArtist))
        assertTrue(LibraryCatalog.shouldShowTrackArtistInAlbum(shared.tracks[1].artist, shared.albumArtist))

        val compilation = LibraryCatalog.findAlbum(tracks, "Compilation", "Various Artists")
        assertNotNull(compilation)
        assertEquals("Various Artists", compilation!!.albumArtist)
        assertTrue(compilation.isVariousArtists)
        assertEquals(2, compilation.tracks.size)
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

    @Test
    fun splitArtists_handlesDelimitersAndTitleFeatures() {
        assertEquals(
            listOf("Artist A", "Artist B", "Artist C", "Artist D", "Artist E"),
            LibraryCatalog.splitArtists("Artist A/Artist B + Artist C & Artist D、Artist E"),
        )
        assertEquals(
            listOf("Main", "Guest1", "Guest2"),
            LibraryCatalog.splitArtists("Main", "Song Title (ft. Guest1 & Guest2)"),
        )
        assertEquals(
            listOf("Main", "StarA", "StarB"),
            LibraryCatalog.splitArtists("Main", "Theme staring StarA、StarB"),
        )
        assertEquals(
            listOf("Main", "Star"),
            LibraryCatalog.splitArtists("Main", "Theme [starring Star]"),
        )
        assertEquals(
            listOf("Main", "Feat1"),
            LibraryCatalog.splitArtists("Main", "Track feating Feat1"),
        )
        assertEquals(
            listOf("Main", "Feat2"),
            LibraryCatalog.splitArtists("Main", "Track （featuring Feat2）"),
        )
        // Deduplicate case-insensitively while preserving order
        assertEquals(
            listOf("YOASOBI", "Aimer"),
            LibraryCatalog.splitArtists("YOASOBI / Aimer", "Song (ft. yoasobi & AIMER)"),
        )
        // Guard against false matches
        assertEquals(
            listOf("Artist"),
            LibraryCatalog.splitArtists("Artist", "Starting Over"),
        )
        assertEquals(
            listOf("Artist"),
            LibraryCatalog.splitArtists("Artist", "After Hours"),
        )
        assertEquals(
            listOf(LibraryCatalog.VARIOUS_ARTISTS),
            LibraryCatalog.splitArtistLabelParts(LibraryCatalog.VARIOUS_ARTISTS),
        )
        assertEquals(
            listOf(LibraryCatalog.UNKNOWN_ARTIST),
            LibraryCatalog.splitArtistLabelParts(""),
        )
    }

    @Test
    fun groupByArtist_indexesMultiArtistAndFeaturedCredits() {
        val tracks = listOf(
            track("1", "Collab (ft. Milet)", "Aimer & Vaundy", "Single A"),
            track("2", "Solo", "Aimer", "Album B"),
        )

        val artists = LibraryCatalog.groupByArtist(tracks).associateBy { it.name }
        assertEquals(setOf("Aimer", "Vaundy", "Milet"), artists.keys)
        assertEquals(2, artists.getValue("Aimer").tracks.size)
        assertEquals(1, artists.getValue("Vaundy").tracks.size)
        assertEquals(1, artists.getValue("Milet").tracks.size)
        assertEquals(listOf("Single A"), artists.getValue("Milet").albums.map { it.name })
    }

    @Test
    fun parseTrackAndDiscNumbers_handlesMediaStoreAndTags() {
        assertEquals(0 to 0, LibraryCatalog.parseMediaStoreTrack(0))
        assertEquals(0 to 5, LibraryCatalog.parseMediaStoreTrack(5))
        assertEquals(1 to 3, LibraryCatalog.parseMediaStoreTrack(1003))
        assertEquals(2 to 12, LibraryCatalog.parseMediaStoreTrack(2012))

        assertEquals(0, LibraryCatalog.parseTagNumber(null))
        assertEquals(0, LibraryCatalog.parseTagNumber(""))
        assertEquals(3, LibraryCatalog.parseTagNumber("03/12"))
        assertEquals(2, LibraryCatalog.parseTagNumber("2"))
        assertEquals(0, LibraryCatalog.parseTagNumber("abc"))
    }

    @Test
    fun groupByAlbum_sortsTracksByDiscAndTrackNumberThenNaturalTitle() {
        val tracks = listOf(
            track("d2t1", "Alpha", "Artist", "Double Album", trackNumber = 1, discNumber = 2),
            track("u2", "Track 10", "Artist", "Double Album"),
            track("d1t10", "Finale", "Artist", "Double Album", trackNumber = 10, discNumber = 1),
            track("d1t2", "Second", "Artist", "Double Album", trackNumber = 2, discNumber = 1),
            track("u1", "Track 2", "Artist", "Double Album"),
            track("d1t1", "Zebra Intro", "Artist", "Double Album", trackNumber = 1, discNumber = 1),
        )

        val album = LibraryCatalog.findAlbum(tracks, "Double Album", "Artist")
        assertNotNull(album)
        assertEquals(
            listOf("d1t1", "d1t2", "d1t10", "d2t1", "u1", "u2"),
            album!!.tracks.map { it.id },
        )
    }
}
