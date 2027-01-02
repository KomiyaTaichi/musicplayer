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

    @Test
    fun computeRebuildParallelism_staysBounded() {
        assertEquals(2, CoverCacheStorageManager.computeRebuildParallelism(1))
        assertEquals(2, CoverCacheStorageManager.computeRebuildParallelism(2))
        assertEquals(2, CoverCacheStorageManager.computeRebuildParallelism(4))
        assertEquals(4, CoverCacheStorageManager.computeRebuildParallelism(8))
        assertEquals(6, CoverCacheStorageManager.computeRebuildParallelism(12))
        assertEquals(6, CoverCacheStorageManager.computeRebuildParallelism(24))
    }

    @Test
    fun shouldSkipReencode_skipsCompactJpegsButReencodesLargeOrPng() {
        // Already tiny cover (<= 160 KB) skips regardless of format
        assertTrue(CoverCacheStorageManager.shouldSkipReencode("png", 120 * 1024, 1500, 1500))
        // Compact JPEG within 1024x1024 and <= 350 KB skips decode/re-encode
        assertTrue(CoverCacheStorageManager.shouldSkipReencode("jpg", 280 * 1024, 1000, 1000))
        // JPEG larger than 1024px must still be downscaled
        assertFalse(CoverCacheStorageManager.shouldSkipReencode("jpg", 280 * 1024, 1400, 1400))
        // JPEG over 350 KB must still be compressed
        assertFalse(CoverCacheStorageManager.shouldSkipReencode("jpg", 600 * 1024, 1000, 1000))
        // PNG over 160 KB must still be compressed to JPEG
        assertFalse(CoverCacheStorageManager.shouldSkipReencode("png", 280 * 1024, 1000, 1000))
    }

    @Test
    fun shouldKeepCoverFileName_keepsActiveAndMatchingOrigPrunesStale() {
        val activeFiles = setOf("cover_aaa111.jpg", "cover_bbb222.png")
        val activeHashes = setOf("aaa111", "bbb222")

        assertTrue(CoverCacheStorageManager.shouldKeepCoverFileName("cover_aaa111.jpg", activeFiles, activeHashes))
        assertTrue(CoverCacheStorageManager.shouldKeepCoverFileName("orig_bbb222.png", activeFiles, activeHashes))
        assertFalse(CoverCacheStorageManager.shouldKeepCoverFileName("cover_old999.jpg", activeFiles, activeHashes))
        assertFalse(CoverCacheStorageManager.shouldKeepCoverFileName("orig_old999.png", activeFiles, activeHashes))
        assertFalse(CoverCacheStorageManager.shouldKeepCoverFileName("orig_track_12.png", activeFiles, activeHashes))
        assertFalse(CoverCacheStorageManager.shouldKeepCoverFileName("tmp_cover_aaa111.jpg", activeFiles, activeHashes))
    }

    @Test
    fun isOriginalCoverUri_detectsOrigCacheFilesOnly() {
        assertTrue(
            CoverCacheStorageManager.isOriginalCoverUri(
                "file:///storage/emulated/0/Android/data/com.komiya.music/files/Pictures/cover_cache/orig_abcdef0123456789.png"
            )
        )
        assertTrue(
            CoverCacheStorageManager.isOriginalCoverUri(
                "file:///storage/emulated/0/Android/data/com.komiya.music/files/Pictures/cover_cache/orig_abcdef0123456789.jpg?v=123"
            )
        )
        assertTrue(
            CoverCacheStorageManager.isOriginalCoverUri(
                "content://com.android.externalstorage.documents/document/primary%3AFoxMusicPlayer_CoverCache%2Forig_abcdef0123456789.png"
            )
        )
        assertFalse(
            CoverCacheStorageManager.isOriginalCoverUri(
                "file:///storage/emulated/0/Android/data/com.komiya.music/files/Pictures/cover_cache/cover_abcdef0123456789.jpg"
            )
        )
        assertFalse(
            CoverCacheStorageManager.isOriginalCoverUri(
                "content://media/external/audio/albumart/42"
            )
        )
        assertFalse(CoverCacheStorageManager.isOriginalCoverUri(null))
    }
}
