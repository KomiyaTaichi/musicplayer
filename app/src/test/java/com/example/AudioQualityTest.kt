package com.example

import com.example.model.AudioQualityClassifier
import com.example.model.AudioQualityTier
import com.example.model.TrackDeduplicator
import com.example.parser.AudioQualityInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioQualityTest {

    @Test
    fun classify_detectsHiresLosslessHqAndStandard() {
        val hiresFlac = AudioQualityClassifier.classify(
            rawFormat = "audio/flac",
            sampleRateHz = 96_000,
            bitDepth = 24,
        )
        assertNotNull(hiresFlac)
        assertEquals(AudioQualityTier.HIRES, hiresFlac!!.tier)
        assertEquals("HR", hiresFlac.tierBadge)
        assertEquals("FLAC 24/96", hiresFlac.compactLabel)
        assertEquals("FLAC · 24bit/96kHz", hiresFlac.detailLabel)

        val cdFlac = AudioQualityClassifier.classify(
            rawFormat = "FLAC",
            sampleRateHz = 44_100,
            bitDepth = 16,
        )
        assertEquals(AudioQualityTier.LOSSLESS, cdFlac!!.tier)
        assertEquals("SQ", cdFlac.tierBadge)
        assertEquals("FLAC 16/44.1", cdFlac.compactLabel)
        assertEquals("FLAC · 16bit/44.1kHz", cdFlac.detailLabel)

        val mp3Hq = AudioQualityClassifier.classify(
            rawFormat = "audio/mpeg",
            bitrateKbps = 320,
        )
        assertEquals(AudioQualityTier.HQ, mp3Hq!!.tier)
        assertEquals("HQ", mp3Hq.tierBadge)
        assertEquals("MP3 320k", mp3Hq.compactLabel)
        assertEquals("MP3 · 320kbps", mp3Hq.detailLabel)

        val aacStd = AudioQualityClassifier.classify(
            rawFormat = "aac",
            bitrateKbps = 128,
        )
        assertEquals(AudioQualityTier.STANDARD, aacStd!!.tier)
        assertNull(aacStd.tierBadge)
        assertEquals("AAC 128k", aacStd.compactLabel)

        val dsd = AudioQualityClassifier.classify(
            rawFormat = "dsf",
            sampleRateHz = 2_822_400,
        )
        assertEquals(AudioQualityTier.HIRES, dsd!!.tier)
        assertEquals("DSD 2.8MHz", dsd.compactLabel)
    }

    @Test
    fun parseContainerHeader_readsFlacStreamInfoAndWavFmt() {
        // Synthetic FLAC header: 24-bit, 96kHz, stereo
        val flac = ByteArray(42)
        "fLaC".toByteArray().copyInto(flac, 0)
        flac[4] = 0x80.toByte() // last block, type 0 (STREAMINFO)
        flac[7] = 34
        // 96000 = 0x17700; channels-1 = 1 (001b); bps-1 = 23 (10111b)
        flac[18] = 0x17
        flac[19] = 0x70
        flac[20] = 0x03 // 0000 (sr low) | 001 (ch) | 1 (bps MSB)
        flac[21] = 0x70 // 0111 (bps low) | 0000
        val parsedFlac = AudioQualityInspector.parseContainerHeader(flac)
        assertEquals("FLAC", parsedFlac.format)
        assertEquals(96_000, parsedFlac.sampleRateHz)
        assertEquals(24, parsedFlac.bitDepth)
        assertEquals(2, parsedFlac.channels)

        // Synthetic WAV header: 16-bit, 44.1kHz, stereo
        val wav = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray())
        wav.putInt(36)
        wav.put("WAVE".toByteArray())
        wav.put("fmt ".toByteArray())
        wav.putInt(16)
        wav.putShort(1) // PCM
        wav.putShort(2) // stereo
        wav.putInt(44_100)
        wav.putInt(44_100 * 2 * 2) // byteRate
        wav.putShort(4) // blockAlign
        wav.putShort(16) // bitsPerSample
        val parsedWav = AudioQualityInspector.parseContainerHeader(wav.array())
        assertEquals("WAV", parsedWav.format)
        assertEquals(44_100, parsedWav.sampleRateHz)
        assertEquals(16, parsedWav.bitDepth)
        assertEquals(2, parsedWav.channels)
        assertEquals(1411, parsedWav.bitrateKbps)
    }

    @Test
    fun trackDeduplicator_normalizesSafAndSdcardPaths() {
        val safPath = TrackDeduplicator.resolveCanonicalPathFromUri(
            "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FSub%2FSong.flac"
        )
        val sdcardPath = TrackDeduplicator.normalizeFilePath("/sdcard//Music/Sub/Song.flac")
        val selfPrimaryPath = TrackDeduplicator.normalizeFilePath("/storage/self/primary/Music/Sub/Song.flac")
        assertEquals("/storage/emulated/0/Music/Sub/Song.flac", safPath)
        assertEquals(safPath, sdcardPath)
        assertEquals(safPath, selfPrimaryPath)
    }
}
