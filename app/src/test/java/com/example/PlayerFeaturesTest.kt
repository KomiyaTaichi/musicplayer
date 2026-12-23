package com.example

import com.example.lyricon.LyriconBridge
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.PlaybackMode
import com.example.model.SortDirection
import com.example.model.LyricStyleConfig
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.model.TtmlParseResult
import com.example.parser.FolderAudioScanner
import com.example.parser.LrcParser
import com.example.parser.TtmlParser
import com.example.playback.PlaybackQueueController
import com.example.ui.components.calculateHeldWordScale
import com.example.ui.components.calculateUnitLiftPx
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
    fun heldWordScale_activatesAtOneSecondAndCapsAtOnePointOneFour() {
        assertEquals(1f, calculateHeldWordScale(true, true, 0.5f, 999L), 0.0001f)
        assertEquals(1f, calculateHeldWordScale(false, true, 0.5f, 3000L), 0.0001f)

        val oneSecScale = calculateHeldWordScale(true, true, 0.5f, 1000L)
        assertTrue("Expected > 1.05f for 1s held word, got $oneSecScale", oneSecScale > 1.05f)
        assertTrue("Expected <= 1.14f for 1s held word, got $oneSecScale", oneSecScale <= 1.14f)

        val veryLongScale = calculateHeldWordScale(true, true, 0.5f, 10_000L)
        assertEquals(1.14f, veryLongScale, 0.0001f)
    }

    @Test
    fun wordFloatLift_settlesNoticeablyHigherThanOriginalBaseline() {
        val maxLift = 10f
        assertEquals(0f, calculateUnitLiftPx(true, true, 0f, maxLift), 0.001f)
        val peak = calculateUnitLiftPx(true, true, 0.5f, maxLift)
        val settled = calculateUnitLiftPx(true, true, 1f, maxLift)

        assertEquals(-10f, peak, 0.05f)
        assertTrue("Final resting height must be noticeably higher (more negative Y) than 0f, got $settled", settled <= -6f)
        assertTrue("Final resting height must settle below peak height, got $settled vs $peak", settled > peak)
    }

    @Test
    fun lyricLine_distinctTranslation_omitsWhenIdenticalToPlainText() {
        val sameLine = com.example.model.LyricLine(
            index = 0,
            startMs = 0L,
            endMs = 2000L,
            segments = listOf(com.example.model.LyricSegment(text = "Hello world", startMs = 0L, endMs = 2000L)),
            translation = "Hello world",
        )
        assertNull(sameLine.distinctTranslation)

        val sameWithWhitespace = sameLine.copy(translation = "  Hello world  ")
        assertNull(sameWithWhitespace.distinctTranslation)

        val differentLine = sameLine.copy(translation = "你好世界")
        assertEquals("你好世界", differentLine.distinctTranslation)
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

    @Test
    fun trackDeduplicator_mergesMediaStoreAndFolderDuplicatesButKeepsDistinctSongs() {
        val msTrack = TrackItem(
            id = "ms_101",
            title = "Night Sky",
            artist = "Komiya",
            album = "Star Album",
            durationMs = 200_000L,
            audioUri = "content://media/external/audio/media/101",
            coverUri = "content://media/external/audio/albumart/9",
            ttmlXml = null,
            filePath = "/storage/emulated/0/Music/Night Sky.flac",
            fileSizeBytes = 8_123_456L,
            createdAtMs = 1000L,
            modifiedAtMs = 2000L,
            importedAtMs = 5000L,
        )
        val safTrack = TrackItem(
            id = "local_abc",
            title = "Night Sky.flac",
            artist = "Local Folder",
            album = "Music",
            durationMs = 180_000L,
            audioUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FNight%20Sky.flac",
            coverUri = null,
            ttmlXml = "<tt><body><div><p begin=\"0:01.000\" end=\"0:05.000\">Hi</p></div></body></tt>",
            fileSizeBytes = 8_123_456L,
            createdAtMs = 1500L,
            modifiedAtMs = 3000L,
            importedAtMs = 6000L,
        )
        val differentPathSameEverything = TrackItem(
            id = "ms_202",
            title = "Night Sky",
            artist = "Komiya",
            album = "Star Album",
            durationMs = 200_000L,
            audioUri = "content://media/external/audio/media/202",
            filePath = "/storage/emulated/0/Backup/Night Sky.flac",
            fileSizeBytes = 8_123_456L,
        )

        val result = TrackDeduplicator.deduplicateAndMerge(listOf(msTrack, safTrack, differentPathSameEverything))
        assertEquals(2, result.mergedTracks.size)
        assertEquals(listOf("local_abc"), result.idsToDelete)

        val merged = result.mergedTracks.first { it.id == "ms_101" }
        assertEquals("Komiya", merged.artist)
        assertEquals("Star Album", merged.album)
        assertEquals("/storage/emulated/0/Music/Night Sky.flac", merged.filePath)
        assertEquals("content://media/external/audio/albumart/9", merged.coverUri)
        assertTrue(merged.ttmlXml?.contains("<tt>") == true)
        assertEquals(200_000L, merged.durationMs)
    }

    @Test
    fun folderAudioScanner_belongsToAnyTreeUri_matchesOnlySelectedTree() {
        val trees = setOf("content://com.android.externalstorage.documents/tree/primary%3AMusic")
        val insideDoc = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.flac"
        val otherTreeDoc = "content://com.android.externalstorage.documents/tree/primary%3APodcasts/document/primary%3APodcasts%2Fb.mp3"
        val mediaStoreDoc = "content://media/external/audio/media/42"

        assertTrue(FolderAudioScanner.belongsToAnyTreeUri(insideDoc, trees))
        assertTrue(!FolderAudioScanner.belongsToAnyTreeUri(otherTreeDoc, trees))
        assertTrue(!FolderAudioScanner.belongsToAnyTreeUri(mediaStoreDoc, trees))
    }

    @Test
    fun lyriconBridge_embedsCountdownStepsInsideSongTimelineWithNextLineAlignment() {
        val xml = """
            <?xml version='1.0' encoding='utf-8'?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"><ttm:name type="full">A</ttm:name></ttm:agent>
                  <ttm:agent type="person" xml:id="v2"><ttm:name type="full">B</ttm:name></ttm:agent>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="0:06.000" end="0:08.000" ttm:agent="v2">Intro line</p>
                  <p begin="0:14.000" end="0:17.000" ttm:agent="v1">After 6s gap</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val doc = (TtmlParser.parse(xml) as TtmlParseResult.Success).document
        val rich = LyriconBridge.buildRichLyricLinesWithCountdowns(doc, LyricStyleConfig())

        // 6s intro (6 steps) + Intro line + 6s interlude (6 steps) + After line = 14 entries
        assertEquals(14, rich.size)
        assertEquals("••• 6s", rich[0].text)
        assertEquals("••• 1s", rich[5].text)
        assertTrue("Intro countdown must match next right-aligned line", rich[0].isAlignedRight)
        assertEquals("Intro line", rich[6].text)
        assertEquals("••• 6s", rich[7].text)
        assertEquals("••• 1s", rich[12].text)
        assertEquals("After 6s gap", rich[13].text)
        assertEquals(14_000L, rich[13].begin)
        assertTrue("Interlude countdown must match next left-aligned line", !rich[7].isAlignedRight)
    }

    @Test
    fun checkpointStore_resolveRecoveryMode_onlyRollsBackOnStartupFailureWhenEnabled() {
        assertEquals(
            com.example.data.RecoveryMode.NORMAL_RESUME,
            com.example.data.PlayerStateCheckpointStore.resolveRecoveryMode(
                startupFailed = false,
                recoveryEnabled = true,
                consecutiveRollbacks = 0,
                hasLastGood = true,
            ),
        )
        assertEquals(
            com.example.data.RecoveryMode.NORMAL_RESUME,
            com.example.data.PlayerStateCheckpointStore.resolveRecoveryMode(
                startupFailed = true,
                recoveryEnabled = false,
                consecutiveRollbacks = 0,
                hasLastGood = true,
            ),
        )
        assertEquals(
            com.example.data.RecoveryMode.ROLLBACK_TO_LAST_GOOD,
            com.example.data.PlayerStateCheckpointStore.resolveRecoveryMode(
                startupFailed = true,
                recoveryEnabled = true,
                consecutiveRollbacks = 0,
                hasLastGood = true,
            ),
        )
        assertEquals(
            com.example.data.RecoveryMode.SAFE_RESET,
            com.example.data.PlayerStateCheckpointStore.resolveRecoveryMode(
                startupFailed = true,
                recoveryEnabled = true,
                consecutiveRollbacks = 1,
                hasLastGood = true,
            ),
        )
        assertEquals(
            com.example.data.RecoveryMode.SAFE_RESET,
            com.example.data.PlayerStateCheckpointStore.resolveRecoveryMode(
                startupFailed = true,
                recoveryEnabled = true,
                consecutiveRollbacks = 0,
                hasLastGood = false,
            ),
        )
    }

    @Test
    fun trackItem_decoderFingerprint_changesWhenFileOrMetadataChanges() {
        val base = track(
            id = "fp1",
            title = "Song",
            createdAtMs = 500L,
            modifiedAtMs = 1_000L,
            importedAtMs = 1_500L,
            fileSizeBytes = 10_000L,
        ).copy(
            audioFormat = "FLAC",
            bitrateKbps = 900,
        )
        assertEquals(base.computeDecoderFingerprint(), base.copy().computeDecoderFingerprint())
        assertTrue(base.computeDecoderFingerprint() != base.copy(fileSizeBytes = 12_000L).computeDecoderFingerprint())
        assertTrue(base.computeDecoderFingerprint() != base.copy(modifiedAtMs = 2_000L).computeDecoderFingerprint())
        assertTrue(base.computeDecoderFingerprint() != base.copy(title = "Renamed").computeDecoderFingerprint())
    }

    @Test
    fun lyricStylePresets_translationColor_keepsDarkModeAndDarkensLightMode() {
        val darkBase = androidx.compose.ui.graphics.Color(0xFFC8D0E2)
        assertEquals(
            darkBase,
            com.example.model.LyricStylePresets.resolveTranslationColor(darkBase, isDark = true),
        )
        val lightResolved = com.example.model.LyricStylePresets.resolveTranslationColor(darkBase, isDark = false)
        assertTrue(lightResolved.red < 0.25f && lightResolved.green < 0.25f && lightResolved.blue < 0.30f)
    }

    @Test
    fun lyricStylePresets_lightModeUnplayedMatchesInactiveAndDarkUnchanged() {
        val palette = com.example.model.LyricStylePresets.byId(com.example.model.LyricPresetId.AURORA_CYAN)
        assertEquals(
            androidx.compose.ui.graphics.Color.White,
            com.example.model.LyricStylePresets.resolveUnplayedBaseTextColor(isDark = true),
        )
        assertEquals(
            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f),
            com.example.model.LyricStylePresets.resolveUnplayedRubyColor(isDark = true),
        )
        val lightInactive = com.example.model.LyricStylePresets.resolveInactiveBaseTextColor(palette, isDark = false)
        assertEquals(
            lightInactive,
            com.example.model.LyricStylePresets.resolveUnplayedBaseTextColor(isDark = false),
        )
        assertEquals(
            lightInactive.copy(alpha = 0.48f),
            com.example.model.LyricStylePresets.resolveUnplayedRubyColor(isDark = false),
        )
    }

    @Test
    fun notificationBridge_nextPlaybackMode_cyclesAllModes() {
        var mode = PlaybackMode.SINGLE_LOOP
        val visited = mutableListOf(mode)
        repeat(PlaybackMode.entries.size) {
            mode = com.example.playback.PlaybackNotificationBridge.nextPlaybackMode(mode)
            visited.add(mode)
        }
        assertEquals(PlaybackMode.entries.first(), visited.last())
        assertEquals(PlaybackMode.entries.size, visited.dropLast(1).toSet().size)
    }

    @Test
    fun miniLyricStyle_followsFullOrUsesIndependentConfig() {
        val customMini = com.example.model.LyricVisualStyle(
            fontSizeSp = 15f,
            fontWeight = 500,
            rubySizeRatio = 0.35f,
            rubySpacingDp = -4f,
            lineSpacingDp = 8f,
            showSongPart = false,
            showRuby = false,
            blurInactiveLines = true,
            activeLinePositionFraction = 0.50f,
            preset = com.example.model.LyricPresetId.WARM_VINYL,
            lyricOffsetMs = -200L,
        )
        val followConfig = LyricStyleConfig(
            fontSizeSp = 32f,
            activeLinePositionFraction = 0.42f,
            miniFollowFullStyle = true,
            miniStyle = customMini,
        )
        val effectiveFollow = followConfig.effectiveMiniStyleConfig()
        assertEquals(32f, effectiveFollow.fontSizeSp, 0.001f)
        assertEquals(0.42f, effectiveFollow.activeLinePositionFraction, 0.001f)
        assertEquals(com.example.model.LyricPresetId.COVER_DYNAMIC, effectiveFollow.preset)

        val independentConfig = followConfig.copy(miniFollowFullStyle = false)
        val effectiveMini = independentConfig.effectiveMiniStyleConfig()
        assertEquals(15f, effectiveMini.fontSizeSp, 0.001f)
        assertEquals(500, effectiveMini.fontWeight)
        assertEquals(-4f, effectiveMini.rubySpacingDp, 0.001f)
        assertEquals(0.50f, effectiveMini.activeLinePositionFraction, 0.001f)
        assertEquals(com.example.model.LyricPresetId.WARM_VINYL, effectiveMini.preset)
        assertEquals(-200L, effectiveMini.lyricOffsetMs)
        assertEquals(false, effectiveMini.showRuby)
        assertEquals(true, effectiveMini.blurInactiveLines)
    }

    @Test
    fun lyriconBridge_pushRuby_appliesDirectlyToMainTextAndWords() {
        val doc = com.example.model.TtmlDocument(
            metadata = com.example.model.TtmlMetadata(),
            lines = listOf(
                com.example.model.LyricLine(
                    index = 0,
                    startMs = 0L,
                    endMs = 3000L,
                    segments = listOf(
                        com.example.model.LyricSegment(text = "夜", startMs = 0L, endMs = 1500L, ruby = "よる"),
                        com.example.model.LyricSegment(text = "空", startMs = 1500L, endMs = 3000L, ruby = "ぞら"),
                    ),
                    romanization = "yoruzora",
                )
            ),
        )
        val withRuby = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = LyricStyleConfig(lyriconPushRuby = true, lyriconWordByWord = true, showRomanization = false),
        )
        assertEquals(1, withRuby.size)
        assertEquals("夜(よる)空(ぞら)", withRuby[0].text)
        assertEquals(listOf("夜(よる)", "空(ぞら)"), withRuby[0].words?.map { it.text })
        assertNull(withRuby[0].roma)

        val withRubyAndRoma = LyriconBridge.buildRichLyricLinesWithCountdowns(
            document = doc,
            config = LyricStyleConfig(lyriconPushRuby = true, lyriconWordByWord = true, showRomanization = true),
        )
        assertEquals("夜(よる)空(ぞら)", withRubyAndRoma[0].text)
        assertEquals("yoruzora", withRubyAndRoma[0].roma)
    }
}
