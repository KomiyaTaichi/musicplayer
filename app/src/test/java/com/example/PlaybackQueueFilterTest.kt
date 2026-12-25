package com.example

import com.example.model.TrackItem
import com.example.ui.components.QueueLocatePlan
import com.example.ui.components.computeQueueLocatePlan
import com.example.ui.components.filterQueueTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueFilterTest {
    private val sampleQueue = listOf(
        TrackItem(
            id = "1",
            title = "アイのシナリオ",
            artist = "CHiCO",
            album = "世界はiに満ちている",
            durationMs = 260_000L,
            albumArtist = "CHiCO with HoneyWorks",
            filePath = "/Music/Anime/ai_no_scenario.flac",
        ),
        TrackItem(
            id = "2",
            title = "Crossing Field",
            artist = "LiSA",
            album = "LANDSPACE",
            durationMs = 249_000L,
            albumArtist = "LiSA",
            filePath = "/Music/SAO/crossing_field.mp3",
        ),
        TrackItem(
            id = "3",
            title = "雕琢",
            artist = "杜婧荧",
            album = "雕琢 Single",
            durationMs = 118_000L,
            filePath = "/Music/Mandopop/diaozhuo.flac",
        ),
    )

    @Test
    fun blankQuery_returnsAllTracksInOrder() {
        assertEquals(sampleQueue, filterQueueTracks(sampleQueue, ""))
        assertEquals(sampleQueue, filterQueueTracks(sampleQueue, "   "))
    }

    @Test
    fun matchesTitleArtistAlbumAlbumArtistAndFilePath_caseInsensitive() {
        assertEquals(listOf("1"), filterQueueTracks(sampleQueue, "シナリオ").map { it.id })
        assertEquals(listOf("2"), filterQueueTracks(sampleQueue, "  lisa ").map { it.id })
        assertEquals(listOf("2"), filterQueueTracks(sampleQueue, "landspace").map { it.id })
        assertEquals(listOf("1"), filterQueueTracks(sampleQueue, "honeyworks").map { it.id })
        assertEquals(listOf("3"), filterQueueTracks(sampleQueue, "mandopop").map { it.id })
        assertEquals(listOf("1", "3"), filterQueueTracks(sampleQueue, ".FLAC").map { it.id })
    }

    @Test
    fun nonMatchingQuery_returnsEmptyList() {
        assertTrue(filterQueueTracks(sampleQueue, "nonexistent_song_xyz").isEmpty())
    }

    @Test
    fun computeQueueLocatePlan_handlesVisibleFilteredAndMissingTracks() {
        // Track visible directly in displayed list
        assertEquals(
            QueueLocatePlan(targetIndex = 1, shouldClearSearch = false),
            computeQueueLocatePlan(sampleQueue, sampleQueue, "2"),
        )

        // Track hidden by active search filter triggers clearing search
        val filtered = filterQueueTracks(sampleQueue, "lisa")
        assertEquals(
            QueueLocatePlan(targetIndex = 2, shouldClearSearch = true),
            computeQueueLocatePlan(sampleQueue, filtered, "3"),
        )

        // Track still visible within filtered results does not clear search
        assertEquals(
            QueueLocatePlan(targetIndex = 0, shouldClearSearch = false),
            computeQueueLocatePlan(sampleQueue, filtered, "2"),
        )

        // Null or absent track returns null
        assertNull(computeQueueLocatePlan(sampleQueue, sampleQueue, null))
        assertNull(computeQueueLocatePlan(sampleQueue, sampleQueue, "999"))
    }
}
