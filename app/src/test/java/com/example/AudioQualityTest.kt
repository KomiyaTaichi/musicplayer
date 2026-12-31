package com.example

import com.example.model.AudioQualityClassifier
import com.example.model.AudioQualityTier
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun parseContainerHeader_skipsLeadingId3ForFlacAndReadsRf64ExtensibleWavAndAlac() {
        // 1. ID3v2-prefixed FLAC: 10-byte ID3 header + 4-byte payload, then fLaC 24-bit/48kHz stereo
        val id3Len = 4
        val flacBody = ByteArray(42)
        "fLaC".toByteArray().copyInto(flacBody, 0)
        flacBody[4] = 0x80.toByte()
        flacBody[7] = 34
        // 48000 = 0x0BB80; ch-1 = 1 (001b); bps-1 = 23 (10111b)
        flacBody[18] = 0x0B
        flacBody[19] = 0xB8.toByte()
        flacBody[20] = 0x03
        flacBody[21] = 0x70
        val id3Flac = ByteArray(10 + id3Len + flacBody.size)
        "ID3".toByteArray().copyInto(id3Flac, 0)
        id3Flac[3] = 3 // v2.3
        id3Flac[9] = id3Len.toByte()
        flacBody.copyInto(id3Flac, 10 + id3Len)
        val parsedId3Flac = AudioQualityInspector.parseContainerHeader(id3Flac)
        assertEquals("FLAC", parsedId3Flac.format)
        assertEquals(48_000, parsedId3Flac.sampleRateHz)
        assertEquals(24, parsedId3Flac.bitDepth)
        assertEquals(2, parsedId3Flac.channels)

        // 2. RF64 WAVE_FORMAT_EXTENSIBLE (container 32-bit, valid 24-bit, 96kHz stereo)
        val rf64 = ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN)
        rf64.put("RF64".toByteArray())
        rf64.putInt(-1)
        rf64.put("WAVE".toByteArray())
        rf64.put("fmt ".toByteArray())
        rf64.putInt(40)
        rf64.putShort(0xFFFE.toShort()) // WAVE_FORMAT_EXTENSIBLE
        rf64.putShort(2) // channels
        rf64.putInt(96_000) // sampleRate
        rf64.putInt(96_000 * 2 * 4) // byteRate
        rf64.putShort(8) // blockAlign
        rf64.putShort(32) // container bitsPerSample
        rf64.putShort(22) // cbSize
        rf64.putShort(24) // wValidBitsPerSample
        val parsedRf64 = AudioQualityInspector.parseContainerHeader(rf64.array())
        assertEquals("WAV", parsedRf64.format)
        assertEquals(96_000, parsedRf64.sampleRateHz)
        assertEquals(24, parsedRf64.bitDepth)
        assertEquals(2, parsedRf64.channels)

        // 3. ALAC 36-byte FullBox inside moov/ftyp container: 24-bit, 96kHz, stereo
        val alacBox = ByteBuffer.allocate(36).order(ByteOrder.BIG_ENDIAN)
        alacBox.putInt(36)
        alacBox.put("alac".toByteArray())
        alacBox.putInt(0) // version + flags
        alacBox.putInt(4096) // frameLength
        alacBox.put(0) // compatibleVersion
        alacBox.put(24) // bitDepth
        alacBox.put(40) // pb
        alacBox.put(10) // mb
        alacBox.put(14) // kb
        alacBox.put(2) // channels
        alacBox.putShort(255) // maxRun
        alacBox.putInt(0) // maxFrameBytes
        alacBox.putInt(2_400_000) // avgBitRate bps
        alacBox.putInt(96_000) // sampleRate
        val parsedAlac = AudioQualityInspector.parseAlacConfigFromBytes(alacBox.array())
        assertNotNull(parsedAlac)
        assertEquals("ALAC", parsedAlac!!.format)
        assertEquals(24, parsedAlac.bitDepth)
        assertEquals(96_000, parsedAlac.sampleRateHz)
        assertEquals(2, parsedAlac.channels)
        assertEquals(2400, parsedAlac.bitrateKbps)
    }

    @Test
    fun hasDetailedSpecs_requiresBitDepthForLosslessTracksAndLabelsBitDepthAlone() {
        val flacMissingBitDepth = TrackItem(
            id = "t1",
            title = "Song",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            audioFormat = "FLAC",
            sampleRateHz = 48_000,
            bitDepth = 0,
        )
        assertFalse(AudioQualityClassifier.hasDetailedSpecs(flacMissingBitDepth))

        val flacComplete = flacMissingBitDepth.copy(bitDepth = 24, bitrateKbps = 1520)
        assertTrue(AudioQualityClassifier.hasDetailedSpecs(flacComplete))
        assertEquals("FLAC 24/48 1520k", AudioQualityClassifier.fromTrack(flacComplete)!!.compactLabel)
        assertEquals("FLAC · 24bit/48kHz · 1520kbps", AudioQualityClassifier.fromTrack(flacComplete)!!.detailLabel)

        val dsdNoBitDepth = flacMissingBitDepth.copy(
            audioFormat = "DSD",
            sampleRateHz = 2_822_400,
            bitDepth = 0,
            bitrateKbps = 5644,
        )
        assertTrue(AudioQualityClassifier.hasDetailedSpecs(dsdNoBitDepth))

        val flacMissingBitrate = flacComplete.copy(bitrateKbps = 0)
        assertFalse(AudioQualityClassifier.hasDetailedSpecs(flacMissingBitrate))

        val wavBitDepthOnly = AudioQualityClassifier.classify(
            rawFormat = "WAV",
            bitDepth = 24,
            sampleRateHz = null,
            bitrateKbps = 2304,
        )
        assertNotNull(wavBitDepthOnly)
        assertEquals("WAV 24bit 2304k", wavBitDepthOnly!!.compactLabel)
        assertEquals("WAV · 24bit · 2304kbps", wavBitDepthOnly.detailLabel)
    }

    @Test
    fun parseContainerHeader_readsMp3OggFlacDurationAndAlac28ByteConfig() {
        // 1. MP3 MPEG1 Layer III 320kbps 44.1kHz stereo frame sync (0xFF 0xFB 0xE0 0x00)
        val mp3Frame = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0xE0.toByte(), 0x00) + ByteArray(64)
        val parsedMp3 = AudioQualityInspector.parseContainerHeader(mp3Frame)
        assertEquals("MP3", parsedMp3.format)
        assertEquals(320, parsedMp3.bitrateKbps)
        assertEquals(44_100, parsedMp3.sampleRateHz)
        assertEquals(2, parsedMp3.channels)

        // 2. OGG Vorbis identification header with nominal bitrate = 192 kbps
        val ogg = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        ogg.put("OggS".toByteArray(Charsets.ISO_8859_1))
        ogg.position(28)
        val vorbisStart = ogg.position()
        ogg.put("\u0001vorbis".toByteArray(Charsets.ISO_8859_1))
        ogg.putInt(0) // version
        ogg.put(2) // channels
        ogg.putInt(48_000) // sampleRate
        ogg.putInt(0) // bitrate_max
        ogg.putInt(192_000) // bitrate_nominal
        ogg.putInt(0) // bitrate_min
        assertEquals(vorbisStart + 28, ogg.position())
        val parsedOgg = AudioQualityInspector.parseContainerHeader(ogg.array())
        assertEquals("OGG", parsedOgg.format)
        assertEquals(48_000, parsedOgg.sampleRateHz)
        assertEquals(2, parsedOgg.channels)
        assertEquals(192, parsedOgg.bitrateKbps)

        // 3. ALAC 28-byte versionFlags + 24-byte ALACSpecificConfig
        val alac28 = ByteBuffer.allocate(28).order(ByteOrder.BIG_ENDIAN)
        alac28.putInt(0) // versionFlags
        alac28.putInt(4096) // frameLength
        alac28.put(0) // compatibleVersion
        alac28.put(16) // bitDepth
        alac28.put(40)
        alac28.put(10)
        alac28.put(14)
        alac28.put(2) // channels
        alac28.putShort(255)
        alac28.putInt(0)
        alac28.putInt(900_000) // avgBitRate bps
        alac28.putInt(44_100) // sampleRate
        val parsedAlac28 = AudioQualityInspector.parseAlacConfigFromBytes(alac28.array())
        assertNotNull(parsedAlac28)
        assertEquals("ALAC", parsedAlac28!!.format)
        assertEquals(16, parsedAlac28.bitDepth)
        assertEquals(44_100, parsedAlac28.sampleRateHz)
        assertEquals(900, parsedAlac28.bitrateKbps)

        // 4. FLAC STREAMINFO with totalSamples = 48000 * 10 = 480000 (10 seconds)
        val flac = ByteArray(42)
        "fLaC".toByteArray().copyInto(flac, 0)
        flac[4] = 0x80.toByte()
        flac[7] = 34
        // 48000 = 0x0BB80; ch-1 = 1; bps-1 = 15 (01111b)
        flac[18] = 0x0B
        flac[19] = 0xB8.toByte()
        flac[20] = 0x02 // 0000 | 001 | 0
        val totalSamples = 480_000L
        flac[21] = (0xF0 or ((totalSamples ushr 32) and 0x0F).toInt()).toByte()
        flac[22] = ((totalSamples ushr 24) and 0xFF).toByte()
        flac[23] = ((totalSamples ushr 16) and 0xFF).toByte()
        flac[24] = ((totalSamples ushr 8) and 0xFF).toByte()
        flac[25] = (totalSamples and 0xFF).toByte()
        val parsedFlac = AudioQualityInspector.parseContainerHeader(flac)
        assertEquals("FLAC", parsedFlac.format)
        assertEquals(48_000, parsedFlac.sampleRateHz)
        assertEquals(16, parsedFlac.bitDepth)
        assertEquals(10_000L, parsedFlac.durationMs)
    }
}
