package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE isDemo = 0 AND isRemoved = 0 ORDER BY addedAtMs ASC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isDemo = 0 AND isRemoved = 1 ORDER BY addedAtMs DESC")
    fun observeRemoved(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isDemo = 0 AND isRemoved = 1 ORDER BY addedAtMs DESC")
    suspend fun getRemoved(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE isDemo = 0")
    suspend fun getAllIncludingRemoved(): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET ttmlXml = :ttmlXml, lyricsSource = :lyricsSource WHERE id = :id")
    suspend fun updateTtml(id: String, ttmlXml: String, lyricsSource: String)

    @Query("UPDATE tracks SET preferredDecoder = :preferredDecoder, decoderFingerprint = :fingerprint WHERE id = :id")
    suspend fun updatePreferredDecoder(id: String, preferredDecoder: String?, fingerprint: String?)

    @Query("UPDATE tracks SET instrumentalUri = :instrumentalUri, instrumentalTitle = :instrumentalTitle, instrumentalOffsetMs = :offsetMs WHERE id = :id")
    suspend fun updateInstrumentalLink(id: String, instrumentalUri: String?, instrumentalTitle: String?, offsetMs: Long)

    @Query("UPDATE tracks SET coverUri = :coverUri WHERE id = :id")
    suspend fun updateCover(id: String, coverUri: String)

    @Query("UPDATE tracks SET isRemoved = 1 WHERE id = :id")
    suspend fun markRemoved(id: String)

    @Query("UPDATE tracks SET isRemoved = 0 WHERE id = :id")
    suspend fun restoreTrack(id: String)

    @Query("UPDATE tracks SET isRemoved = 0 WHERE isRemoved = 1 AND isDemo = 0")
    suspend fun restoreAllRemoved()

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM tracks WHERE isDemo = 1")
    suspend fun deleteDemoTracks()

    @Query("DELETE FROM tracks")
    suspend fun deleteAll()

    @androidx.room.Transaction
    suspend fun replaceAll(tracks: List<TrackEntity>) {
        deleteAll()
        if (tracks.isNotEmpty()) {
            for (chunk in tracks.chunked(200)) {
                upsertAll(chunk)
            }
        }
    }

    @androidx.room.Transaction
    suspend fun applyMerge(upserts: List<TrackEntity>, idsToDelete: List<String>) {
        if (upserts.isNotEmpty()) {
            for (chunk in upserts.chunked(200)) {
                upsertAll(chunk)
            }
        }
        if (idsToDelete.isNotEmpty()) {
            for (chunk in idsToDelete.chunked(500)) {
                deleteByIds(chunk)
            }
        }
    }
}
