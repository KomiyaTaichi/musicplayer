package com.example

import com.example.parser.SameFolderTtmlFinder
import com.example.parser.StorageDocPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SameFolderTtmlFinderTest {

    @Test
    fun stripExtension_handlesMultipleDotsAndNoExtension() {
        assertEquals("Lie, Lie, Lie", SameFolderTtmlFinder.stripExtension("Lie, Lie, Lie.flac"))
        assertEquals("track.v2.remaster", SameFolderTtmlFinder.stripExtension("track.v2.remaster.mp3"))
        assertEquals("noext", SameFolderTtmlFinder.stripExtension("noext"))
    }

    @Test
    fun parseExternalStorageDocPath_parsesVolumeAndRelativePath() {
        val parsed = SameFolderTtmlFinder.parseExternalStorageDocPath("primary:Music/Anime/OP")
        assertEquals(StorageDocPath("primary", "Music/Anime/OP"), parsed)

        val rootParsed = SameFolderTtmlFinder.parseExternalStorageDocPath("primary:")
        assertEquals(StorageDocPath("primary", ""), rootParsed)

        assertNull(SameFolderTtmlFinder.parseExternalStorageDocPath("invalid-doc-id"))
    }

    @Test
    fun computeRelativeSubfolders_matchesSameAndNestedFolders() {
        val tree = StorageDocPath("primary", "Music")
        assertEquals(emptyList<String>(), SameFolderTtmlFinder.computeRelativeSubfolders(tree, StorageDocPath("primary", "Music")))
        assertEquals(listOf("Anime", "OP"), SameFolderTtmlFinder.computeRelativeSubfolders(tree, StorageDocPath("primary", "Music/Anime/OP")))
        assertNull(SameFolderTtmlFinder.computeRelativeSubfolders(tree, StorageDocPath("primary", "MusicExtra/OP")))
        assertNull(SameFolderTtmlFinder.computeRelativeSubfolders(tree, StorageDocPath("ABCD-1234", "Music")))

        val volumeRoot = StorageDocPath("primary", "")
        assertEquals(listOf("Music", "JP"), SameFolderTtmlFinder.computeRelativeSubfolders(volumeRoot, StorageDocPath("primary", "Music/JP")))
    }

    @Test
    fun isTtmlContent_distinguishesTtmlFromLrcAndPlainText() {
        assertTrue(SameFolderTtmlFinder.isTtmlContent("<?xml version=\"1.0\"?><tt></tt>"))
        assertTrue(SameFolderTtmlFinder.isTtmlContent("\uFEFF<tt xmlns=\"http://www.w3.org/ns/ttml\"></tt>"))
        assertFalse(SameFolderTtmlFinder.isTtmlContent("[00:10.00]Hello world"))
        assertFalse(SameFolderTtmlFinder.isTtmlContent("Just plain text"))
        assertFalse(SameFolderTtmlFinder.isTtmlContent(null))
    }
}
