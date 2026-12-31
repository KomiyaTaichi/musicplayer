package com.example

import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.parser.ExtractedAudioMetadata
import com.example.util.MediaStoreTrackSnapshot
import com.example.util.TrackLiveSyncHelper
import com.example.util.TrackSourceSignature
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLiveSyncHelperTest {

    private fun baseTrack(
        title: String = "Old Title",
        artist: String = "Old Artist",
        album: String = "Old Album",
        durationMs: Long = 180_000L,
        ttmlXml: String? = "[00:01.00]Old lyric",
        lyricsSource: String = TrackItem.LYRICS_SOURCE_EXTERNAL,
        coverUri: String? = "file:///covers/t1.jpg",
        modifiedAtMs: Long = 1_000_000L,
        fileSizeBytes: Long = 5_000_000L,
    ): TrackItem = TrackItem(
        id = "ms_1",
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        audioUri = "content://media/external/audio/media/1",
        coverUri = coverUri,
        ttmlXml = ttmlXml,
        lyricsSource = lyricsSource,
        filePath = "/storage/emulated/0/Music/song.flac",
        modifiedAtMs = modifiedAtMs,
        fileSizeBytes = fileSizeBytes,
        preferredDecoder = "SOFTWARE",
        replayGainDb = -6.5f,
    )

    @Test
    fun signatureChangeDetection_tracksAudioLyricAndMediaStoreIndependently() {
        val prev = TrackSourceSignature(
            audioModifiedMs = 1_000L,
            audioSizeBytes = 100L,
            lyricFilePath = "/music/a.lrc",
            lyricModifiedMs = 2_000L,
            lyricSizeBytes = 50L,
            mediaStoreSignature = "sig_v1",
        )
        assertFalse(prev.hasAnyChangeFrom(prev))

        val audioChanged = prev.copy(audioModifiedMs = 1_500L)
        assertTrue(audioChanged.hasAudioChangedFrom(prev))
        assertFalse(audioChanged.hasLyricChangedFrom(prev))
        assertFalse(audioChanged.hasMediaStoreChangedFrom(prev))

        val lyricChanged = prev.copy(lyricSizeBytes = 75L)
        assertFalse(lyricChanged.hasAudioChangedFrom(prev))
        assertTrue(lyricChanged.hasLyricChangedFrom(prev))

        val lyricRemoved = prev.copy(lyricFilePath = null, lyricModifiedMs = 0L, lyricSizeBytes = 0L)
        assertTrue(lyricRemoved.hasLyricChangedFrom(prev))

        val msChanged = prev.copy(mediaStoreSignature = "sig_v2")
        assertTrue(msChanged.hasMediaStoreChangedFrom(prev))
        assertFalse(msChanged.hasAudioChangedFrom(prev))
    }

    @Test
    fun findSiblingLyricFile_prefersTtmlOverElrcAndLrc() {
        val tempDir = Files.createTempDirectory("lyric_sync_test").toFile()
        try {
            val audio = File(tempDir, "track.flac").apply { writeText("audio") }
            val lrc = File(tempDir, "track.lrc").apply { writeText("[00:01.00]LRC") }
            assertEquals(lrc.absolutePath, TrackLiveSyncHelper.findSiblingLyricFile(audio.absolutePath)?.absolutePath)

            val elrc = File(tempDir, "track.elrc").apply { writeText("[00:01.00]<00:01.00>ELRC") }
            assertEquals(elrc.absolutePath, TrackLiveSyncHelper.findSiblingLyricFile(audio.absolutePath)?.absolutePath)

            val ttml = File(tempDir, "track.ttml").apply {
                writeText("""<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="00:01.00" end="00:03.00">TTML</p></div></body></tt>""")
            }
            assertEquals(ttml.absolutePath, TrackLiveSyncHelper.findSiblingLyricFile(audio.absolutePath)?.absolutePath)
            assertTrue(TrackLiveSyncHelper.readSiblingLyricText(audio.absolutePath)!!.first.contains("TTML"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun mergeRefreshedMetadata_overwritesChangedFieldsAndCacheBustsCover() {
        val old = baseTrack()
        val extracted = ExtractedAudioMetadata(
            title = "New Title",
            artist = "New Artist",
            albumArtist = "New Album Artist",
            album = "New Album",
            durationMs = 215_000L,
            coverUri = "file:///covers/ms_1.jpg",
            audioFormat = "FLAC",
            bitrateKbps = 980,
            sampleRateHz = 96_000,
            bitDepth = 24,
            trackNumber = 3,
            discNumber = 1,
            replayGainDb = -4.2f,
            replayGainPeak = 0.91f,
        )
        val merged = TrackLiveSyncHelper.mergeRefreshedMetadata(
            track = old,
            extracted = extracted,
            msSnapshot = null,
            audioModifiedMs = 2_000_000L,
            audioSizeBytes = 6_000_000L,
            coverCacheVersion = 2_000_000L,
        )

        assertEquals("New Title", merged.title)
        assertEquals("New Artist", merged.artist)
        assertEquals("New Album Artist", merged.albumArtist)
        assertEquals("New Album", merged.album)
        assertEquals(215_000L, merged.durationMs)
        assertEquals("file:///covers/ms_1.jpg?v=2000000", merged.coverUri)
        assertEquals("FLAC", merged.audioFormat)
        assertEquals(980, merged.bitrateKbps)
        assertEquals(96_000, merged.sampleRateHz)
        assertEquals(24, merged.bitDepth)
        assertEquals(3, merged.trackNumber)
        assertEquals(1, merged.discNumber)
        assertEquals(-4.2f, merged.replayGainDb)
        assertEquals(2_000_000L, merged.modifiedAtMs)
        assertEquals(6_000_000L, merged.fileSizeBytes)
        // App-specific preference must remain intact
        assertEquals("SOFTWARE", merged.preferredDecoder)
    }

    @Test
    fun mergeRefreshedMetadata_keepsExistingWhenFreshFieldsArePlaceholders() {
        val old = baseTrack(title = "Kept Title", artist = "Real Artist", album = "Real Album")
        val extracted = ExtractedAudioMetadata(
            title = "",
            artist = "Unknown Artist",
            album = "",
            durationMs = 0L,
            coverUri = null,
        )
        val merged = TrackLiveSyncHelper.mergeRefreshedMetadata(
            track = old,
            extracted = extracted,
            msSnapshot = MediaStoreTrackSnapshot(title = "", artist = "<unknown>", album = "System Library"),
            audioModifiedMs = old.modifiedAtMs,
            audioSizeBytes = old.fileSizeBytes,
            coverCacheVersion = 999L,
        )
        assertEquals("Kept Title", merged.title)
        assertEquals("Real Artist", merged.artist)
        assertEquals("Real Album", merged.album)
        assertEquals(old.durationMs, merged.durationMs)
        assertEquals(old.coverUri, merged.coverUri)
    }

    @Test
    fun mergeRefreshedLyrics_updatesEditedExternalTimestamps() {
        val old = baseTrack(
            ttmlXml = "[00:01.00]Line one\n[00:05.00]Line two",
            lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
        )
        val updatedLrc = "[00:02.50]Line one edited\n[00:07.00]Line two edited"
        val merged = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = null,
            externalLyrics = updatedLrc,
            externalLyricModifiedMs = 2_000_000L,
            audioModifiedMs = 1_000_000L,
            refreshMetadata = false,
            refreshLyric = true,
            externalLyricRemoved = false,
        )
        assertEquals(updatedLrc, merged.ttmlXml)
        assertEquals(TrackItem.LYRICS_SOURCE_EXTERNAL, merged.lyricsSource)
    }

    @Test
    fun mergeRefreshedLyrics_newerExternalOverridesEmbeddedTtml() {
        val embeddedTtml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="00:01.00" end="00:04.00">Old Embedded</p></div></body></tt>"""
        val newExternalLrc = "[00:02.00]New External Override"
        val old = baseTrack(
            ttmlXml = embeddedTtml,
            lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED,
        )
        val merged = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = embeddedTtml,
            externalLyrics = newExternalLrc,
            externalLyricModifiedMs = 5_000_000L,
            audioModifiedMs = 1_000_000L,
            refreshMetadata = false,
            refreshLyric = true,
            externalLyricRemoved = false,
        )
        assertEquals(newExternalLrc, merged.ttmlXml)
        assertEquals(TrackItem.LYRICS_SOURCE_EXTERNAL, merged.lyricsSource)
    }

    @Test
    fun mergeRefreshedLyrics_removedExternalFallsBackToEmbeddedOrClears() {
        val old = baseTrack(
            ttmlXml = "[00:01.00]External",
            lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
        )
        val embeddedFallback = "[00:01.00]Embedded Fallback"
        val fallback = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = embeddedFallback,
            externalLyrics = null,
            externalLyricModifiedMs = 0L,
            audioModifiedMs = 1_000_000L,
            refreshMetadata = true,
            refreshLyric = true,
            externalLyricRemoved = true,
        )
        assertEquals(embeddedFallback, fallback.ttmlXml)
        assertEquals(TrackItem.LYRICS_SOURCE_EMBEDDED, fallback.lyricsSource)

        val cleared = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = null,
            externalLyrics = null,
            externalLyricModifiedMs = 0L,
            audioModifiedMs = 1_000_000L,
            refreshMetadata = false,
            refreshLyric = true,
            externalLyricRemoved = true,
        )
        assertNull(cleared.ttmlXml)
        assertEquals("", cleared.lyricsSource)
    }

    @Test
    fun mergeRefreshedLyrics_ignoresBlankOrInvalidPartialWrite() {
        val old = baseTrack(
            ttmlXml = "[00:01.00]Good lyric",
            lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
        )
        val merged = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = null,
            externalLyrics = "<tt><broken",
            externalLyricModifiedMs = 5_000_000L,
            audioModifiedMs = 1_000_000L,
            refreshMetadata = false,
            refreshLyric = true,
            externalLyricRemoved = false,
        )
        assertEquals("[00:01.00]Good lyric", merged.ttmlXml)
        assertEquals(TrackItem.LYRICS_SOURCE_EXTERNAL, merged.lyricsSource)
    }

    @Test
    fun mergeMediaStoreLibraryUpdate_updatesChangedFieldsAndPreservesLocalState() {
        val existing = baseTrack(
            title = "Old",
            artist = "Old Artist",
            coverUri = "file:///covers/ms_1.jpg?v=100",
            modifiedAtMs = 1_000L,
        )
        assertNull(TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existing, existing))

        val fresh = existing.copy(
            title = "Renamed In Tag Editor",
            artist = "Updated Artist",
            durationMs = 240_000L,
            coverUri = "content://media/external/audio/albumart/99",
            modifiedAtMs = 5_000L,
            preferredDecoder = null,
            replayGainDb = null,
        )
        val updated = TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existing, fresh)
        assertNotNull(updated)
        assertEquals("Renamed In Tag Editor", updated!!.title)
        assertEquals("Updated Artist", updated.artist)
        assertEquals(240_000L, updated.durationMs)
        assertEquals(5_000L, updated.modifiedAtMs)
        // Preserves local extracted cover file & decoder/ReplayGain preferences
        assertEquals("file:///covers/ms_1.jpg?v=100", updated.coverUri)
        assertEquals("SOFTWARE", updated.preferredDecoder)
        assertEquals(-6.5f, updated.replayGainDb)
    }

    @Test
    fun mergeRefreshedMetadata_doesNotBustCoverWhenAudioUnchangedOrTimestampMissing() {
        val old = baseTrack(
            coverUri = "file:///covers/ms_1.jpg?v=1000000",
            modifiedAtMs = 1_000_000L,
            fileSizeBytes = 5_000_000L,
        )
        val unchanged = TrackLiveSyncHelper.mergeRefreshedMetadata(
            track = old,
            extracted = ExtractedAudioMetadata(
                title = old.title,
                artist = old.artist,
                album = old.album,
                durationMs = old.durationMs,
                coverUri = "file:///covers/ms_1.jpg",
            ),
            msSnapshot = null,
            audioModifiedMs = 1_000_000L,
            audioSizeBytes = 5_000_000L,
            coverCacheVersion = 9_999_999L,
        )
        assertEquals("file:///covers/ms_1.jpg?v=1000000", unchanged.coverUri)

        val noTimestamp = TrackLiveSyncHelper.mergeRefreshedMetadata(
            track = old.copy(coverUri = null, modifiedAtMs = 0L),
            extracted = ExtractedAudioMetadata(
                title = old.title,
                coverUri = "file:///covers/ms_1.jpg",
            ),
            msSnapshot = null,
            audioModifiedMs = 0L,
            audioSizeBytes = 0L,
            coverCacheVersion = 0L,
        )
        assertEquals("file:///covers/ms_1.jpg", noTimestamp.coverUri)
    }

    @Test
    fun mergeRefreshedLyrics_preservesEmbeddedWhenNotConfirmedAbsent() {
        val old = baseTrack(
            ttmlXml = "[00:01.00]Embedded line",
            lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED,
        )
        // Transient extraction failure / unchanged file must NEVER wipe embedded lyrics
        val kept = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = null,
            externalLyrics = null,
            externalLyricModifiedMs = 0L,
            audioModifiedMs = old.modifiedAtMs,
            refreshMetadata = true,
            refreshLyric = true,
            externalLyricRemoved = false,
            embeddedLyricsConfirmedAbsent = false,
        )
        assertEquals("[00:01.00]Embedded line", kept.ttmlXml)
        assertEquals(TrackItem.LYRICS_SOURCE_EMBEDDED, kept.lyricsSource)

        // When the file actually changed and container tags were cleanly read with zero lyrics, clear
        val cleared = TrackLiveSyncHelper.mergeRefreshedLyrics(
            current = old,
            embeddedLyrics = null,
            externalLyrics = null,
            externalLyricModifiedMs = 0L,
            audioModifiedMs = old.modifiedAtMs + 10_000L,
            refreshMetadata = true,
            refreshLyric = true,
            externalLyricRemoved = false,
            embeddedLyricsConfirmedAbsent = true,
        )
        assertNull(cleared.ttmlXml)
        assertEquals("", cleared.lyricsSource)
    }

    @Test
    fun isWavTrackAndIsLikelyFolderNameAlbum_detectWavAndFolderFallbacks() {
        val wavByFormat = baseTrack(album = "MyAlbum").copy(
            audioFormat = "WAV",
            filePath = "/storage/emulated/0/Music/MyAlbum/track.bin",
            audioUri = "content://media/external/audio/media/10",
        )
        val wavByExt = baseTrack(album = "OST").copy(
            audioFormat = "",
            filePath = "/storage/emulated/0/Music/OST/opening.WAV",
            audioUri = "content://media/external/audio/media/11",
        )
        val wavByEncodedUri = baseTrack(album = "Live").copy(
            audioFormat = "",
            filePath = "",
            audioUri = "content://com.android.externalstorage.documents/document/primary%3AMusic%2FLive%2F01.rf64",
        )
        val flacTrack = baseTrack(album = "SongFolder").copy(
            audioFormat = "FLAC",
            filePath = "/storage/emulated/0/Music/SongFolder/01.flac",
        )

        assertTrue(TrackDeduplicator.isWavTrack(wavByFormat))
        assertTrue(TrackDeduplicator.isWavTrack(wavByExt))
        assertTrue(TrackDeduplicator.isWavTrack(wavByEncodedUri))
        assertFalse(TrackDeduplicator.isWavTrack(flacTrack))

        assertTrue(TrackDeduplicator.isLikelyFolderNameAlbum("myalbum", wavByFormat.filePath))
        assertTrue(TrackDeduplicator.isLikelyFolderNameAlbum("  OST  ", wavByExt.filePath))
        assertFalse(TrackDeduplicator.isLikelyFolderNameAlbum("Real Album", wavByExt.filePath))
        assertTrue(TrackDeduplicator.isLikelyFolderNameAlbum("System Library", "/Music/System Library/a.wav"))
        assertFalse(TrackDeduplicator.isLikelyFolderNameAlbum("", wavByExt.filePath))
        assertFalse(TrackDeduplicator.isLikelyFolderNameAlbum("OST", null))
    }

    @Test
    fun mergeMediaStoreLibraryUpdate_preservesWavTagsAndIgnoresFolderNameAlbum() {
        val existingWav = baseTrack(
            title = "Real WAV Title",
            artist = "Real WAV Artist",
            album = "Real WAV Album",
            durationMs = 200_000L,
            modifiedAtMs = 1_000L,
            fileSizeBytes = 35_000_000L,
        ).copy(
            audioFormat = "WAV",
            albumArtist = "Real Album Artist",
            trackNumber = 2,
            discNumber = 1,
            filePath = "/storage/emulated/0/Music/Downloads/02_song.wav",
        )

        // MediaStore reports filename title & folder name album with identical file stats -> no update
        val mediaStoreFolderRow = existingWav.copy(
            title = "02_song",
            artist = "<unknown>",
            album = "Downloads",
            albumArtist = "",
            trackNumber = 0,
            discNumber = 0,
        )
        assertNull(TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existingWav, mediaStoreFolderRow))

        // When file stats/duration change, keep WAV tags while still refreshing duration/timestamp/size
        val changedFileRow = mediaStoreFolderRow.copy(
            durationMs = 205_000L,
            modifiedAtMs = 9_000L,
            fileSizeBytes = 36_000_000L,
        )
        val updated = TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existingWav, changedFileRow)
        assertNotNull(updated)
        assertEquals("Real WAV Title", updated!!.title)
        assertEquals("Real WAV Artist", updated.artist)
        assertEquals("Real WAV Album", updated.album)
        assertEquals("Real Album Artist", updated.albumArtist)
        assertEquals(2, updated.trackNumber)
        assertEquals(1, updated.discNumber)
        assertEquals(205_000L, updated.durationMs)
        assertEquals(9_000L, updated.modifiedAtMs)
        assertEquals(36_000_000L, updated.fileSizeBytes)
    }

    @Test
    fun mergeRefreshedMetadata_forWavPrefersExtractedAndBlocksFolderNameSnapshot() {
        val existingWav = baseTrack(
            title = "Embedded Title",
            artist = "Embedded Artist",
            album = "Embedded Album",
            modifiedAtMs = 1_000L,
            fileSizeBytes = 40_000_000L,
        ).copy(
            audioFormat = "WAV",
            filePath = "/storage/emulated/0/Music/HiResWav/track01.wav",
        )

        val merged = TrackLiveSyncHelper.mergeRefreshedMetadata(
            track = existingWav,
            extracted = ExtractedAudioMetadata(
                title = "",
                artist = "",
                album = "",
            ),
            msSnapshot = MediaStoreTrackSnapshot(
                title = "track01",
                artist = "Unknown Artist",
                album = "HiResWav",
                filePath = "/storage/emulated/0/Music/HiResWav/track01.wav",
            ),
            audioModifiedMs = 1_000L,
            audioSizeBytes = 40_000_000L,
            coverCacheVersion = 1_000L,
        )
        assertEquals("Embedded Title", merged.title)
        assertEquals("Embedded Artist", merged.artist)
        assertEquals("Embedded Album", merged.album)
    }

    @Test
    fun deduplicatorMergePair_prefersSafExtractedWavTagsOverMediaStoreFolderName() {
        val mediaStoreWav = baseTrack(
            title = "01_opening",
            artist = "<unknown>",
            album = "MyFolder",
            durationMs = 195_000L,
            fileSizeBytes = 32_000_000L,
        ).copy(
            id = "ms_42",
            audioFormat = "WAV",
            audioUri = "content://media/external/audio/media/42",
            filePath = "/storage/emulated/0/Music/MyFolder/01_opening.wav",
            trackNumber = 0,
            discNumber = 0,
        )
        val safWav = baseTrack(
            title = "Real Opening",
            artist = "Real Singer",
            album = "Original Soundtrack",
            durationMs = 195_000L,
            fileSizeBytes = 32_000_000L,
        ).copy(
            id = "saf_42",
            audioFormat = "WAV",
            audioUri = "content://com.android.externalstorage.documents/document/primary%3AMusic%2FMyFolder%2F01_opening.wav",
            filePath = "/storage/emulated/0/Music/MyFolder/01_opening.wav",
            albumArtist = "Composer",
            trackNumber = 1,
            discNumber = 1,
        )

        val merged = TrackDeduplicator.deduplicateAndMerge(listOf(mediaStoreWav, safWav)).mergedTracks
        assertEquals(1, merged.size)
        val result = merged.first()
        assertEquals("ms_42", result.id)
        assertEquals("content://media/external/audio/media/42", result.audioUri)
        assertEquals("Real Opening", result.title)
        assertEquals("Real Singer", result.artist)
        assertEquals("Original Soundtrack", result.album)
        assertEquals("Composer", result.albumArtist)
        assertEquals(1, result.trackNumber)
        assertEquals(1, result.discNumber)
    }
}
