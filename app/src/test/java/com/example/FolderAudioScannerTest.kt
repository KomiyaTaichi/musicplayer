package com.example

import com.example.model.TrackItem
import com.example.parser.FolderAudioScanner
import com.example.parser.MediaStoreAudioScanner
import com.example.parser.ScannedAudioEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderAudioScannerTest {

    @Test
    fun isAudioFile_detectsCommonMimeTypesAndExtensions() {
        assertTrue(FolderAudioScanner.isAudioFile("track.unknown", "audio/mpeg"))
        assertTrue(FolderAudioScanner.isAudioFile("song.FLAC", "application/octet-stream"))
        assertTrue(FolderAudioScanner.isAudioFile("voice.m4a", ""))
        assertTrue(FolderAudioScanner.isAudioFile("live.opus", ""))
        assertFalse(FolderAudioScanner.isAudioFile("cover.jpg", "image/jpeg"))
        assertFalse(FolderAudioScanner.isAudioFile("lyrics.ttml", "application/xml"))
    }

    @Test
    fun lyricExtensionPriority_prefersTtmlOverElrcAndLrc() {
        assertEquals(0, FolderAudioScanner.lyricExtensionPriority("Song.TTML"))
        assertEquals(1, FolderAudioScanner.lyricExtensionPriority("Song.elrc"))
        assertEquals(2, FolderAudioScanner.lyricExtensionPriority("Song.lrc"))
        assertNull(FolderAudioScanner.lyricExtensionPriority("Song.mp3"))
    }

    @Test
    fun mediaStoreFindStaleTrackIds_removesDeletedAndPreservesOtherSourcesOrMatchedPaths() {
        val kept = TrackItem(
            id = "ms_1",
            title = "Kept",
            artist = "A",
            album = "Al",
            durationMs = 1000L,
            audioUri = "content://media/external/audio/media/1",
            filePath = "/storage/emulated/0/Music/kept.flac",
        )
        val deleted = TrackItem(
            id = "ms_2",
            title = "Deleted",
            artist = "A",
            album = "Al",
            durationMs = 1000L,
            audioUri = "content://media/external/audio/media/2",
            filePath = "/storage/emulated/0/Music/deleted.flac",
        )
        val reindexed = TrackItem(
            id = "ms_3",
            title = "Reindexed",
            artist = "A",
            album = "Al",
            durationMs = 1000L,
            audioUri = "content://media/external/audio/media/3",
            filePath = "/storage/emulated/0/Music/reindexed.flac",
        )
        val safTrack = TrackItem(
            id = "local_saf",
            title = "SAF",
            artist = "A",
            album = "Al",
            durationMs = 1000L,
            audioUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fsaf.flac",
            filePath = "/storage/emulated/0/Music/saf.flac",
        )
        val scanned = listOf(
            kept,
            reindexed.copy(
                id = "ms_99",
                audioUri = "content://media/external/audio/media/99",
            ),
        )

        val stale = MediaStoreAudioScanner.findStaleTrackIds(
            existingTracks = listOf(kept, deleted, reindexed, safTrack),
            scannedTracks = scanned,
        )

        assertEquals(listOf("ms_2"), stale)
    }

    @Test
    fun folderFindStaleTrackIds_removesDeletedInsideTreeAndPreservesOtherTreesOrMediaStore() {
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val otherTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
        val kept = TrackItem(
            id = "local_1",
            title = "Kept",
            artist = "A",
            album = "Music",
            durationMs = 1000L,
            audioUri = "$treeUri/document/primary%3AMusic%2Fkept.flac",
        )
        val deleted = TrackItem(
            id = "local_2",
            title = "Deleted",
            artist = "A",
            album = "Music",
            durationMs = 1000L,
            audioUri = "$treeUri/document/primary%3AMusic%2Fdeleted.flac",
        )
        val otherFolder = TrackItem(
            id = "local_3",
            title = "Other",
            artist = "A",
            album = "Download",
            durationMs = 1000L,
            audioUri = "$otherTreeUri/document/primary%3ADownload%2Fother.flac",
        )
        val mediaStore = TrackItem(
            id = "ms_10",
            title = "MS",
            artist = "A",
            album = "Music",
            durationMs = 1000L,
            audioUri = "content://media/external/audio/media/10",
        )
        val scanned = listOf(
            ScannedAudioEntry(
                audioUri = kept.audioUri!!,
                displayName = "kept.flac",
                baseName = "kept",
            ),
        )

        val stale = FolderAudioScanner.findStaleTrackIds(
            existingTracks = listOf(kept, deleted, otherFolder, mediaStore),
            folderUri = treeUri,
            scannedEntries = scanned,
        )

        assertEquals(listOf("local_2"), stale)
    }
}
