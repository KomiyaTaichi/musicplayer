package com.example

import com.example.parser.FolderAudioScanner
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
}
