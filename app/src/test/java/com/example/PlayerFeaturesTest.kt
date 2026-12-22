package com.example

import com.example.lyricon.LyriconBridge
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.PlaybackMode
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.model.TtmlParseResult
import com.example.parser.LrcParser
import com.example.parser.TtmlParser
import com.example.playback.PlaybackQueueController
import com.example.ui.components.calculateHeldWordScale
import io.github.proify.lyricon.lyric.model.Song
import io.github.proify.lyricon.provider.RemotePlayer
import java.lang.reflect.Proxy
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFeaturesTest {

    private fun track(
        id: String,
        title: String,
        createdAtMs: Long,
        modifiedAtMs: Long,
        importedAtMs: Long,
        fileSizeBytes: Long,
    ) = TrackItem(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        audioUri = "content://media/$id",
        durationMs = 180_000L,
        createdAtMs = createdAtMs,
        modifiedAtMs = modifiedAtMs,
        importedAtMs = importedAtMs,
        fileSizeBytes = fileSizeBytes,
    )

    @Test
    fun trackSorter_sortsAllFiveFieldsAscAndDesc() {
        val list = listOf(
            track("1", "Bravo", createdAtMs = 300, modifiedAtMs = 100, importedAtMs = 200, fileSizeBytes = 500),
            track("2", "Alpha", createdAtMs = 100, modifiedAtMs = 300, importedAtMs = 100, fileSizeBytes = 900),
            track("3", "Charlie", createdAtMs = 200, modifiedAtMs = 200, importedAtMs = 300, fileSizeBytes = 100),
        )

        assertEquals(listOf("2", "1", "3"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.NAME, SortDirection.ASC)).map { it.id })
        assertEquals(listOf("3", "1", "2"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.NAME, SortDirection.DESC)).map { it.id })

        assertEquals(listOf("2", "3", "1"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.CREATED_TIME, SortDirection.ASC)).map { it.id })
        assertEquals(listOf("1", "3", "2"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.CREATED_TIME, SortDirection.DESC)).map { it.id })

        assertEquals(listOf("1", "3", "2"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.MODIFIED_TIME, SortDirection.ASC)).map { it.id })
        assertEquals(listOf("2", "3", "1"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.MODIFIED_TIME, SortDirection.DESC)).map { it.id })

        assertEquals(listOf("2", "1", "3"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.IMPORTED_TIME, SortDirection.ASC)).map { it.id })
        assertEquals(listOf("3", "1", "2"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.IMPORTED_TIME, SortDirection.DESC)).map { it.id })

        assertEquals(listOf("3", "1", "2"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.FILE_SIZE, SortDirection.ASC)).map { it.id })
        assertEquals(listOf("2", "1", "3"), TrackSorter.sortTracks(list, LibrarySortOption(LibrarySortField.FILE_SIZE, SortDirection.DESC)).map { it.id })
    }

    @Test
    fun playbackQueueController_handlesAllFiveModes() {
        val tracks = (1..5).map { i ->
            track("$i", "Song $i", i.toLong(), i.toLong(), i.toLong(), i.toLong())
        }
        val controller = PlaybackQueueController(Random(42))

        // SINGLE_LOOP: repeats on end, advances on manual next
        assertEquals("2", controller.nextTrack(tracks, "2", PlaybackMode.SINGLE_LOOP, fromTrackEnded = true)?.id)
        assertEquals("3", controller.nextTrack(tracks, "2", PlaybackMode.SINGLE_LOOP, fromTrackEnded = false)?.id)

        // SEQUENTIAL: stops on last track end, advances manually
        assertEquals("5", controller.nextTrack(tracks, "4", PlaybackMode.SEQUENTIAL, fromTrackEnded = true)?.id)
        assertNull(controller.nextTrack(tracks, "5", PlaybackMode.SEQUENTIAL, fromTrackEnded = true))
        assertEquals("1", controller.nextTrack(tracks, "5", PlaybackMode.SEQUENTIAL, fromTrackEnded = false)?.id)

        // LIST_LOOP: wraps cleanly
        assertEquals("1", controller.nextTrack(tracks, "5", PlaybackMode.LIST_LOOP, fromTrackEnded = true)?.id)

        // SMART_SHUFFLE: plays every remaining track without repeating inside a cycle
        controller.resetShuffleState()
        val seen = mutableSetOf<String>()
        var current = "1"
        repeat(4) {
            val next = controller.nextTrack(tracks, current, PlaybackMode.SMART_SHUFFLE, fromTrackEnded = true)!!
            assertTrue("Smart shuffle repeated ${next.id} within one cycle", seen.add(next.id))
            assertTrue(next.id != current)
            current = next.id
        }
        assertEquals(4, seen.size)

        // TRUE_RANDOM: always returns a valid track from list
        val validIds = tracks.map { it.id }.toSet()
        repeat(20) {
            val picked = controller.nextTrack(tracks, "1", PlaybackMode.TRUE_RANDOM, fromTrackEnded = true)
            assertNotNull(picked)
            assertTrue(picked!!.id in validIds)
        }
    }

    @Test
    fun ttmlDocument_findActiveLineIndices_supportsOverlappingMultiLineHighlight() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="0:02.000" end="0:06.000">Lead vocal</p>
                  <p begin="0:04.000" end="0:07.000">Harmony vocal</p>
                  <p begin="0:14.000" end="0:16.000">Next section</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (TtmlParser.parse(xml) as TtmlParseResult.Success).document

        assertEquals(listOf(0), doc.findActiveLineIndices(3_000L))
        assertEquals(listOf(0, 1), doc.findActiveLineIndices(4_500L))
        assertEquals(listOf(1), doc.findActiveLineIndices(6_500L))
        assertTrue(doc.findActiveLineIndices(10_000L).isEmpty())
    }

    @Test
    fun ttmlParser_splitsSinglePhraseInWordTimingModeAndHonorsBlankEndMarker() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <body>
                <div>
                  <p begin="0:02.000" end="0:06.000">
                    <span begin="0:02.000" end="0:06.000">夜空中Hello星光</span>
                  </p>
                  <p begin="0:05.000"></p>
                  <p begin="0:12.000" end="0:15.000">後段</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val doc = (TtmlParser.parse(xml) as TtmlParseResult.Success).document
        assertEquals(2, doc.lines.size)

        val firstLine = doc.lines[0]
        assertTrue(firstLine.hasWordTiming)
        assertEquals(listOf("夜", "空", "中", "Hello", "星", "光"), firstLine.segments.map { it.text })
        assertEquals(5_000L, firstLine.endMs)

        // Blank marker created 5s..12s (7s >= 5s) gap for countdown
        val gap = doc.findActiveGap(7_000L)
        assertNotNull(gap)
        assertEquals(5_000L, gap!!.startMs)
        assertEquals(12_000L, gap.endMs)
    }

    @Test
    fun lrcParser_blankTimestampedLineCapsPreviousLineAndOpensCountdownGap() {
        val lrc = """
            [00:05.00]First line
            [00:08.00]
            [00:15.00]After 7s gap
        """.trimIndent()

        val doc = (LrcParser.parse(lrc) as TtmlParseResult.Success).document
        assertEquals(2, doc.lines.size)
        assertEquals(8_000L, doc.lines[0].endMs)

        val gap = doc.findActiveGap(10_000L)
        assertNotNull(gap)
        assertEquals(8_000L, gap!!.startMs)
        assertEquals(15_000L, gap.endMs)
        assertEquals(1, gap.nextLineIndex)
    }

    @Test
    fun heldWordScale_activatesAtOneSecondAndCapsAtOnePointFive() {
        assertEquals(1f, calculateHeldWordScale(true, true, 0.5f, 999L), 0.0001f)
        assertEquals(1f, calculateHeldWordScale(false, true, 0.5f, 3000L), 0.0001f)

        val oneSecScale = calculateHeldWordScale(true, true, 0.5f, 1000L)
        assertTrue("Expected > 1.0f for 1s held word, got $oneSecScale", oneSecScale > 1.05f)
        assertTrue("Expected <= 1.5f for 1s held word, got $oneSecScale", oneSecScale <= 1.5f)

        val veryLongScale = calculateHeldWordScale(true, true, 0.5f, 10_000L)
        assertEquals(1.5f, veryLongScale, 0.0001f)
    }

    @Test
    fun lyriconRestoreSongAfterGap_clearsStickyTextAndRestoresPlaybackState() {
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val fakePlayer = Proxy.newProxyInstance(
            RemotePlayer::class.java.classLoader,
            arrayOf(RemotePlayer::class.java),
        ) { _, method, args ->
            calls.add(method.name to args.orEmpty().toList())
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> true
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as RemotePlayer

        val song = Song(
            id = "track-1",
            name = "Test Song",
            artist = "Test Artist",
            duration = 120_000L,
            lyrics = emptyList(),
        )

        val restored = LyriconBridge.restoreSongAfterGapOnPlayer(
            player = fakePlayer,
            song = song,
            positionMs = 12_345L,
            displayTranslation = true,
            displayRoma = false,
        )

        assertTrue(restored)
        val methodNames = calls.map { it.first }
        val sendTextIdx = methodNames.indexOf("sendText")
        val setSongIdx = methodNames.indexOf("setSong")
        val setPlayingIdx = methodNames.indexOf("setPlaybackState")
        val seekIdx = methodNames.indexOf("seekTo")
        val setPosIdx = methodNames.indexOf("setPosition")

        assertTrue("sendText(null) must be called first", sendTextIdx >= 0 && calls[sendTextIdx].second == listOf(null))
        assertTrue("setSong must be called after sendText(null)", setSongIdx > sendTextIdx)
        assertTrue("setPlaybackState(true) must be called", setPlayingIdx > setSongIdx && calls[setPlayingIdx].second == listOf(true))
        assertTrue("seekTo must be called", seekIdx >= 0 && calls[seekIdx].second == listOf(12_345L))
        assertTrue("setPosition must be called", setPosIdx >= 0 && calls[setPosIdx].second == listOf(12_345L))
    }
}
