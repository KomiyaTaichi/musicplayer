package com.example.data

import com.example.model.TrackItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackRepository(private val trackDao: TrackDao) {

    val tracks: Flow<List<TrackItem>> = trackDao.observeAll().map { entities ->
        entities.map { it.toTrackItem() }
    }

    val removedTracks: Flow<List<TrackItem>> = trackDao.observeRemoved().map { entities ->
        entities.map { it.toTrackItem() }
    }

    suspend fun getRemovedTrackItems(): List<TrackItem> {
        return trackDao.getRemoved().map { it.toTrackItem() }
    }

    suspend fun clearLegacyDemoTracks() {
        trackDao.deleteDemoTracks()
    }

    suspend fun addTrack(item: TrackItem) {
        trackDao.upsert(TrackEntity.fromTrackItem(item.copy(isDemo = false)).copy(isRemoved = false))
    }

    suspend fun addTracks(items: List<TrackItem>) {
        if (items.isEmpty()) return
        val entities = items.map { TrackEntity.fromTrackItem(it.copy(isDemo = false)).copy(isRemoved = false) }
        trackDao.applyMerge(entities, emptyList())
    }

    suspend fun updateTtml(trackId: String, ttmlXml: String, lyricsSource: String = "") {
        trackDao.updateTtml(trackId, ttmlXml, lyricsSource)
    }

    suspend fun updatePreferredDecoder(trackId: String, decoderMode: String?, fingerprint: String?) {
        trackDao.updatePreferredDecoder(trackId, decoderMode, fingerprint)
    }

    suspend fun updateInstrumentalLink(
        trackId: String,
        instrumentalUri: String?,
        instrumentalTitle: String?,
        offsetMs: Long,
    ) {
        trackDao.updateInstrumentalLink(trackId, instrumentalUri, instrumentalTitle, offsetMs)
    }

    suspend fun getAllEntitiesIncludingRemoved(): List<TrackEntity> {
        return trackDao.getAllIncludingRemoved()
    }

    suspend fun replaceAllFromBackup(entities: List<TrackEntity>) {
        trackDao.replaceAll(entities)
    }

    suspend fun updateCover(trackId: String, coverUri: String) {
        trackDao.updateCover(trackId, coverUri)
    }

    suspend fun markTrackRemoved(trackId: String) {
        trackDao.markRemoved(trackId)
    }

    suspend fun restoreTrack(trackId: String) {
        trackDao.restoreTrack(trackId)
    }

    suspend fun restoreAllRemovedTracks() {
        trackDao.restoreAllRemoved()
    }

    suspend fun deleteTrack(trackId: String) {
        trackDao.deleteById(trackId)
    }

    suspend fun deleteTracks(trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        for (chunk in trackIds.chunked(500)) {
            trackDao.deleteByIds(chunk)
        }
    }

    suspend fun applyMerge(upserts: List<TrackItem>, idsToDelete: List<String>) {
        if (upserts.isEmpty() && idsToDelete.isEmpty()) return
        val entities = upserts.map { TrackEntity.fromTrackItem(it.copy(isDemo = false)).copy(isRemoved = false) }
        trackDao.applyMerge(entities, idsToDelete)
    }
}
