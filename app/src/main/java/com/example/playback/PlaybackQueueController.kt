package com.example.playback

import com.example.model.PlaybackMode
import com.example.model.TrackItem
import kotlin.random.Random

/**
 * Pure playback-order controller supporting 5 modes:
 * - [PlaybackMode.SINGLE_LOOP]: Repeat current track on end.
 * - [PlaybackMode.SEQUENTIAL]: Play in list order and stop after the last track.
 * - [PlaybackMode.LIST_LOOP]: Wrap around from last track back to first track.
 * - [PlaybackMode.SMART_SHUFFLE]: Shuffle-bag algorithm that plays every track once per cycle
 *   before repeating, avoiding immediate repeats across cycle boundaries.
 * - [PlaybackMode.TRUE_RANDOM]: Completely memoryless `Random.nextInt` selection.
 */
class PlaybackQueueController(
    private val random: Random = Random.Default,
) {
    private val smartShuffleBag = mutableListOf<String>()
    private val recentHistory = ArrayDeque<String>()
    private val upNextIds = ArrayDeque<String>()
    private var lastTrackSignature: Int = 0

    fun enqueueNext(trackId: String) {
        upNextIds.remove(trackId)
        upNextIds.addFirst(trackId)
    }

    fun removeUpNext(trackId: String) {
        upNextIds.remove(trackId)
    }

    fun clearUpNext() {
        upNextIds.clear()
    }

    fun nextTrack(
        tracks: List<TrackItem>,
        currentTrackId: String?,
        mode: PlaybackMode,
        fromTrackEnded: Boolean,
    ): TrackItem? {
        if (tracks.isEmpty()) return null

        while (upNextIds.isNotEmpty()) {
            val queuedId = upNextIds.removeFirst()
            if (queuedId == currentTrackId) continue
            val match = tracks.firstOrNull { it.id == queuedId }
            if (match != null) {
                if (currentTrackId != null) {
                    recentHistory.addLast(currentTrackId)
                    while (recentHistory.size > MAX_HISTORY) {
                        recentHistory.removeFirstOrNull()
                    }
                }
                smartShuffleBag.remove(queuedId)
                return match
            }
        }

        val currentIdx = tracks.indexOfFirst { it.id == currentTrackId }

        return when (mode) {
            PlaybackMode.SINGLE_LOOP -> {
                if (fromTrackEnded && currentIdx >= 0) {
                    tracks[currentIdx]
                } else {
                    tracks[if (currentIdx < 0) 0 else (currentIdx + 1) % tracks.size]
                }
            }
            PlaybackMode.SEQUENTIAL -> {
                if (currentIdx < 0) tracks.first()
                else if (currentIdx + 1 < tracks.size) tracks[currentIdx + 1]
                else if (fromTrackEnded) null
                else tracks.first()
            }
            PlaybackMode.LIST_LOOP -> {
                tracks[if (currentIdx < 0) 0 else (currentIdx + 1) % tracks.size]
            }
            PlaybackMode.SMART_SHUFFLE -> pickSmartShuffleNext(tracks, currentTrackId)
            PlaybackMode.TRUE_RANDOM -> tracks[random.nextInt(tracks.size)]
        }
    }

    fun previousTrack(
        tracks: List<TrackItem>,
        currentTrackId: String?,
        mode: PlaybackMode,
    ): TrackItem? {
        if (tracks.isEmpty()) return null
        if (mode == PlaybackMode.SMART_SHUFFLE && recentHistory.isNotEmpty()) {
            val prevId = recentHistory.removeLastOrNull()
            val match = tracks.firstOrNull { it.id == prevId }
            if (match != null) return match
        }
        if (mode == PlaybackMode.TRUE_RANDOM) {
            return tracks[random.nextInt(tracks.size)]
        }
        val currentIdx = tracks.indexOfFirst { it.id == currentTrackId }
        return tracks[if (currentIdx <= 0) tracks.lastIndex else currentIdx - 1]
    }

    /**
     * Non-mutating preview of the next track to pre-buffer in ExoPlayer.
     * Returns null when end-of-track behavior should stay on the current item (e.g., SINGLE_LOOP)
     * or cannot be predetermined safely (e.g., TRUE_RANDOM).
     */
    fun peekNextTrack(
        tracks: List<TrackItem>,
        currentTrackId: String?,
        mode: PlaybackMode,
    ): TrackItem? {
        if (tracks.isEmpty()) return null
        val validById = tracks.associateBy { it.id }

        for (queuedId in upNextIds) {
            if (queuedId == currentTrackId) continue
            val match = validById[queuedId]
            if (match != null) return match
        }

        val currentIdx = tracks.indexOfFirst { it.id == currentTrackId }
        return when (mode) {
            PlaybackMode.SINGLE_LOOP -> null
            PlaybackMode.SEQUENTIAL -> {
                if (currentIdx < 0) null
                else tracks.getOrNull(currentIdx + 1)
            }
            PlaybackMode.LIST_LOOP -> {
                if (tracks.size <= 1) null
                else tracks[if (currentIdx < 0) 0 else (currentIdx + 1) % tracks.size]
            }
            PlaybackMode.SMART_SHUFFLE -> {
                if (tracks.size <= 1) return null
                smartShuffleBag.firstOrNull { it != currentTrackId && it in validById }?.let { validById[it] }
            }
            PlaybackMode.TRUE_RANDOM -> null
        }
    }

    /**
     * Updates Up Next, smart-shuffle bag, and recent history after ExoPlayer gaplessly advances
     * into a pre-buffered track.
     */
    fun consumePreloadedNext(previousTrackId: String?, nextTrackId: String) {
        upNextIds.remove(nextTrackId)
        smartShuffleBag.remove(nextTrackId)
        if (previousTrackId != null && previousTrackId != nextTrackId) {
            recentHistory.addLast(previousTrackId)
            while (recentHistory.size > MAX_HISTORY) {
                recentHistory.removeFirstOrNull()
            }
        }
    }

    private fun pickSmartShuffleNext(
        tracks: List<TrackItem>,
        currentTrackId: String?,
    ): TrackItem {
        if (tracks.size == 1) return tracks.first()

        val validIds = tracks.mapTo(HashSet()) { it.id }
        val signature = validIds.hashCode()
        if (signature != lastTrackSignature) {
            smartShuffleBag.retainAll { it in validIds }
            lastTrackSignature = signature
        }

        // Remove current track from pending bag so it isn't picked right away
        if (currentTrackId != null) {
            smartShuffleBag.remove(currentTrackId)
        }

        if (smartShuffleBag.isEmpty()) {
            val pool = tracks.map { it.id }.toMutableList()
            if (currentTrackId != null && pool.size > 1) {
                pool.remove(currentTrackId)
            }
            pool.shuffle(random)
            smartShuffleBag.addAll(pool)
        }

        val nextId = smartShuffleBag.removeFirst()
        if (currentTrackId != null) {
            recentHistory.addLast(currentTrackId)
            while (recentHistory.size > MAX_HISTORY) {
                recentHistory.removeFirstOrNull()
            }
        }
        return tracks.first { it.id == nextId }
    }

    fun resetShuffleState() {
        smartShuffleBag.clear()
        recentHistory.clear()
    }

    companion object {
        private const val MAX_HISTORY = 100
    }
}
