package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.TrackItem

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val audioUri: String?,
    val coverUri: String?,
    val coverDrawableKey: String?,
    val ttmlXml: String?,
    val isDemo: Boolean,
    val accentHex: Long,
    val secondaryAccentHex: Long,
    val addedAtMs: Long = System.currentTimeMillis(),
    val createdAtMs: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val isRemoved: Boolean = false,
    val filePath: String = "",
    val audioFormat: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val albumArtist: String = "",
) {
    fun toTrackItem(): TrackItem = TrackItem(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        albumArtist = albumArtist,
        audioUri = audioUri,
        coverUri = coverUri,
        coverDrawableKey = coverDrawableKey,
        ttmlXml = ttmlXml,
        isDemo = isDemo,
        accentHex = accentHex,
        secondaryAccentHex = secondaryAccentHex,
        createdAtMs = createdAtMs,
        modifiedAtMs = modifiedAtMs,
        importedAtMs = addedAtMs,
        fileSizeBytes = fileSizeBytes,
        filePath = filePath,
        audioFormat = audioFormat,
        bitrateKbps = bitrateKbps,
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
    )

    companion object {
        fun fromTrackItem(item: TrackItem): TrackEntity = TrackEntity(
            id = item.id,
            title = item.title,
            artist = item.artist,
            album = item.album,
            durationMs = item.durationMs,
            audioUri = item.audioUri,
            coverUri = item.coverUri,
            coverDrawableKey = item.coverDrawableKey,
            ttmlXml = item.ttmlXml,
            isDemo = item.isDemo,
            accentHex = item.accentHex,
            secondaryAccentHex = item.secondaryAccentHex,
            addedAtMs = if (item.importedAtMs > 0L) item.importedAtMs else System.currentTimeMillis(),
            createdAtMs = item.createdAtMs,
            modifiedAtMs = item.modifiedAtMs,
            fileSizeBytes = item.fileSizeBytes,
            filePath = item.filePath,
            audioFormat = item.audioFormat,
            bitrateKbps = item.bitrateKbps,
            sampleRateHz = item.sampleRateHz,
            bitDepth = item.bitDepth,
            albumArtist = item.albumArtist,
        )
    }
}
