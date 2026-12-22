package com.example.data

import com.example.model.TrackItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackRepository(private val trackDao: TrackDao) {

    val tracks: Flow<List<TrackItem>> = trackDao.observeAll().map { entities ->
        entities.map { it.toTrackItem() }
    }

    suspend fun seedIfEmpty() {
        if (trackDao.count() == 0) {
            val now = System.currentTimeMillis()
            val entities = SampleCatalog.tracks.mapIndexed { idx, item ->
                TrackEntity.fromTrackItem(item).copy(addedAtMs = now + idx)
            }
            trackDao.upsertAll(entities)
        }
    }

    suspend fun addTrack(item: TrackItem) {
        trackDao.upsert(TrackEntity.fromTrackItem(item))
    }

    suspend fun updateTtml(trackId: String, ttmlXml: String) {
        trackDao.updateTtml(trackId, ttmlXml)
    }

    suspend fun updateCover(trackId: String, coverUri: String) {
        trackDao.updateCover(trackId, coverUri)
    }

    suspend fun deleteTrack(trackId: String) {
        trackDao.deleteById(trackId)
    }
}
