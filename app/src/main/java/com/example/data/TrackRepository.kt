package com.example.data

import com.example.model.TrackItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackRepository(private val trackDao: TrackDao) {

    val tracks: Flow<List<TrackItem>> = trackDao.observeAll().map { entities ->
        entities.map { it.toTrackItem() }
    }

    suspend fun clearLegacyDemoTracks() {
        trackDao.deleteDemoTracks()
    }

    suspend fun addTrack(item: TrackItem) {
        trackDao.upsert(TrackEntity.fromTrackItem(item.copy(isDemo = false)))
    }

    suspend fun addTracks(items: List<TrackItem>) {
        if (items.isEmpty()) return
        trackDao.upsertAll(items.map { TrackEntity.fromTrackItem(it.copy(isDemo = false)) })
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
