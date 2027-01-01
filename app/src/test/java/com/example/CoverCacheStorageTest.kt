package com.example

import com.example.data.CoverCacheLocationType
import com.example.data.CoverCacheStorageManager
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverCacheStorageTest {

    @Test
    fun sha256ShortHex_isDeterministicAndDistinct() {
        val a1 = CoverCacheStorageManager.sha256ShortHex("cover-bytes-album-a".toByteArray())
        val a2 = CoverCacheStorageManager.sha256ShortHex("cover-bytes-album-a".toByteArray())
        val b = CoverCacheStorageManager.sha256ShortHex("cover-bytes-album-b".toByteArray())

        assertEquals(16, a1.length)
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertTrue(a1.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun computeSampleSize_scalesDownLargeImages() {
        assertEquals(1, CoverCacheStorageManager.computeSampleSize(800, 800, 1024))
        assertEquals(1, CoverCacheStorageManager.computeSampleSize(2048, 2048, 1024))
        assertEquals(2, CoverCacheStorageManager.computeSampleSize(3000, 3000, 1024))
        assertEquals(4, CoverCacheStorageManager.computeSampleSize(5000, 5000, 1024))
        assertEquals(1, CoverCacheStorageManager.computeSampleSize(0, 0, 1024))
    }

    @Test
    fun optionId_roundTripsAllLocationTypes() {
        assertEquals(
            CoverCacheLocationType.INTERNAL_CACHE to 0,
            CoverCacheStorageManager.parseOptionId(
                CoverCacheStorageManager.buildOptionId(CoverCacheLocationType.INTERNAL_CACHE)
            ),
        )
        assertEquals(
            CoverCacheLocationType.EXTERNAL_CACHE to 1,
            CoverCacheStorageManager.parseOptionId(
                CoverCacheStorageManager.buildOptionId(CoverCacheLocationType.EXTERNAL_CACHE, 1)
            ),
        )
        assertEquals(
            CoverCacheLocationType.EXTERNAL_FILES to 2,
            CoverCacheStorageManager.parseOptionId(
                CoverCacheStorageManager.buildOptionId(CoverCacheLocationType.EXTERNAL_FILES, 2)
            ),
        )
        assertEquals(
            CoverCacheLocationType.CUSTOM_SAF to 0,
            CoverCacheStorageManager.parseOptionId(
                CoverCacheStorageManager.buildOptionId(CoverCacheLocationType.CUSTOM_SAF)
            ),
        )
        assertEquals(
            CoverCacheLocationType.EXTERNAL_FILES to 0,
            CoverCacheStorageManager.parseOptionId(null),
        )
        assertEquals(
            CoverCacheLocationType.EXTERNAL_FILES to 0,
            CoverCacheStorageManager.parseOptionId("UNKNOWN"),
        )
    }

    @Test
    fun enforceLruCapOnFiles_deletesOldestUntilWithinLimit() {
        val tempDir = Files.createTempDirectory("cover_lru_test").toFile()
        try {
            val f1 = File(tempDir, "orig_1.png").apply {
                writeBytes(ByteArray(100))
                setLastModified(1_000L)
            }
            val f2 = File(tempDir, "orig_2.png").apply {
                writeBytes(ByteArray(100))
                setLastModified(2_000L)
            }
            val f3 = File(tempDir, "orig_3.png").apply {
                writeBytes(ByteArray(100))
                setLastModified(3_000L)
            }

            val freed = CoverCacheStorageManager.enforceLruCapOnFiles(listOf(f3, f1, f2), maxBytes = 200L)

            assertEquals(100L, freed)
            assertFalse(f1.exists())
            assertTrue(f2.exists())
            assertTrue(f3.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun formatBytes_formatsUnitsCleanly() {
        assertEquals("0 B", CoverCacheStorageManager.formatBytes(0L))
        assertEquals("512 B", CoverCacheStorageManager.formatBytes(512L))
        assertEquals("1.0 KB", CoverCacheStorageManager.formatBytes(1024L))
        assertEquals("1.00 MB", CoverCacheStorageManager.formatBytes(1024L * 1024L))
        assertEquals("2.00 GB", CoverCacheStorageManager.formatBytes(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun resolveMovedCoverUri_remapsFileAndPreservesQuery() {
        val map = mapOf(
            "abc123.jpg" to "file:///storage/emulated/0/Android/data/com.komiya.music/files/Pictures/cover_cache/abc123.jpg",
        )
        assertEquals(
            "file:///storage/emulated/0/Android/data/com.komiya.music/files/Pictures/cover_cache/abc123.jpg?v=999",
            CoverCacheStorageManager.resolveMovedCoverUri(
                currentCoverUri = "file:///storage/emulated/0/Android/data/com.komiya.music/cache/covers/abc123.jpg?v=999",
                movedUriByFileName = map,
            ),
        )
        assertEquals(
            null,
            CoverCacheStorageManager.resolveMovedCoverUri(
                currentCoverUri = "content://media/external/audio/albumart/42",
                movedUriByFileName = map,
            ),
        )
        assertEquals(
            null,
            CoverCacheStorageManager.resolveMovedCoverUri(
                currentCoverUri = "file:///storage/emulated/0/Android/data/com.komiya.music/cache/covers/other.jpg",
                movedUriByFileName = map,
            ),
        )
    }
}
