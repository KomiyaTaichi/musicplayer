package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE isDemo = 0 ORDER BY addedAtMs ASC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET ttmlXml = :ttmlXml WHERE id = :id")
    suspend fun updateTtml(id: String, ttmlXml: String)

    @Query("UPDATE tracks SET coverUri = :coverUri WHERE id = :id")
    suspend fun updateCover(id: String, coverUri: String)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tracks WHERE isDemo = 1")
    suspend fun deleteDemoTracks()
}
