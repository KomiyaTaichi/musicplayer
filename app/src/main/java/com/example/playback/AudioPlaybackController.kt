package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.model.TrackItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Connects to [YunmuMediaSessionService] via Media3 [MediaController] so playback always runs
 * inside the foreground MediaSessionService and displays the rich system playback notification.
 */
class AudioPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onTrackEnded: () -> Unit,
    private val onSkipPrevious: () -> Unit = {},
    private val onSkipNext: () -> Unit = {},
    private val onPlayerClosed: () -> Unit = {},
    private val onDecoderFallbackToSoftware: () -> Unit = {},
    private val onDecoderFallbackSucceeded: (mediaId: String, decoderMode: String) -> Unit = { _, _ -> },
    private val onAutoAdvancedToTrack: (mediaId: String) -> Unit = {},
) {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBufferingToPlay = MutableStateFlow(false)
    val isBufferingToPlay: StateFlow<Boolean> = _isBufferingToPlay.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private var tickerJob: Job? = null
    private var pendingTrackLoad: Triple<TrackItem, Boolean, Long>? = null
    private var loadedMediaId: String? = null
    private var lastMetadataKey: String? = null
    private var preloadedMediaId: String? = null
    private var preloadedMetadataKey: String? = null
    private var awaitingTransitionToPreloadedId: String? = null
    private var pendingPreloadAfterTransition: TrackItem? = null
    private var pendingInstrumentalState: PendingInstrumentalState? = null

    private data class PendingInstrumentalState(
        val uri: String?,
        val offsetMs: Long,
        val auditionMode: InstrumentalAuditionMode,
        val replayGainDb: Float?,
        val replayGainPeak: Float?,
        val forMediaId: String?,
    )

    private val notificationListener = object : PlaybackNotificationBridge.Listener {
        override fun onNotificationSkipPrevious() {
            onSkipPrevious()
        }

        override fun onNotificationSkipNext() {
            onSkipNext()
        }

        override fun onNotificationPlayerClosed() {
            stopTicker()
            loadedMediaId = null
            lastMetadataKey = null
            preloadedMediaId = null
            preloadedMetadataKey = null
            awaitingTransitionToPreloadedId = null
            pendingPreloadAfterTransition = null
            _isPlaying.value = false
            _isBufferingToPlay.value = false
            _positionMs.value = 0L
            onPlayerClosed()
        }

        override fun onDecoderFallbackToSoftware() {
            this@AudioPlaybackController.onDecoderFallbackToSoftware()
        }

        override fun onDecoderFallbackSucceeded(mediaId: String, decoderMode: String) {
            this@AudioPlaybackController.onDecoderFallbackSucceeded(mediaId, decoderMode)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            updateBufferingToPlay(controller)
            if (isPlaying) {
                _positionMs.value = controller?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value
                startTicker()
            } else {
                stopTicker()
                _positionMs.value = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            updateBufferingToPlay(controller)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller ?: return
            updateBufferingToPlay(ctrl)
            if (playbackState == Player.STATE_READY) {
                val dur = ctrl.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _durationMs.value = dur
                }
            } else if (playbackState == Player.STATE_ENDED) {
                stopTicker()
                _isPlaying.value = false
                _isBufferingToPlay.value = false
                onTrackEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            stopTicker()
            _isPlaying.value = false
            _isBufferingToPlay.value = false
            Log.w("AudioPlaybackController", "Playback error (${error.errorCodeName}): ${error.message}", error)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val ctrl = controller ?: return
            if (mediaItem == null) return
            if (awaitingTransitionToPreloadedId == mediaItem.mediaId) {
                awaitingTransitionToPreloadedId = null
            }
            val currentIndex = ctrl.currentMediaItemIndex
            if (currentIndex > 0 && currentIndex <= ctrl.mediaItemCount && (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                    )
            ) {
                ctrl.removeMediaItems(0, currentIndex)
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                mediaItem.mediaId.isNotBlank() &&
                mediaItem.mediaId != loadedMediaId
            ) {
                loadedMediaId = mediaItem.mediaId
                lastMetadataKey = null
                preloadedMediaId = null
                preloadedMetadataKey = null
                awaitingTransitionToPreloadedId = null
                _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                val dur = ctrl.duration
                if (dur > 0L && dur != C.TIME_UNSET) {
                    _durationMs.value = dur
                }
                if (ctrl.isPlaying || ctrl.playWhenReady) {
                    startTicker()
                }
                onAutoAdvancedToTrack(mediaItem.mediaId)
            }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            val ctrl = controller ?: return
            if (awaitingTransitionToPreloadedId == null &&
                pendingPreloadAfterTransition != null &&
                ctrl.currentMediaItemIndex == 0 &&
                ctrl.mediaItemCount == 1
            ) {
                val pending = pendingPreloadAfterTransition
                pendingPreloadAfterTransition = null
                updatePreloadedNextTrack(pending)
            }
        }
    }

    private fun updateBufferingToPlay(ctrl: MediaController?) {
        _isBufferingToPlay.value = ctrl != null &&
            ctrl.playWhenReady &&
            ctrl.playbackState == Player.STATE_BUFFERING
    }

    init {
        PlaybackNotificationBridge.setListener(notificationListener)
        val token = SessionToken(context, ComponentName(context, YunmuMediaSessionService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { ctrl ->
                    controller = ctrl
                    ctrl.addListener(listener)
                    _isPlaying.value = ctrl.isPlaying
                    updateBufferingToPlay(ctrl)
                    _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration
                    if (dur > 0 && dur != C.TIME_UNSET) {
                        _durationMs.value = dur
                    }
                    if (ctrl.isPlaying) startTicker()

                    // Flush any track load requested while connecting to the service
                    pendingTrackLoad?.let { (track, autoPlay, initialPos) ->
                        pendingTrackLoad = null
                        loadTrackInternal(ctrl, track, autoPlay, initialPos)
                    }
                    pendingInstrumentalState?.let { pending ->
                        pendingInstrumentalState = null
                        sendInstrumentalState(
                            uri = pending.uri,
                            offsetMs = pending.offsetMs,
                            auditionMode = pending.auditionMode,
                            replayGainDb = pending.replayGainDb,
                            replayGainPeak = pending.replayGainPeak,
                            forMediaId = pending.forMediaId,
                        )
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun hasLoadedMediaItem(): Boolean = (controller?.mediaItemCount ?: 0) > 0

    fun loadTrack(track: TrackItem, autoPlay: Boolean, initialPositionMs: Long = 0L) {
        if (track.audioUri.isNullOrBlank()) return
        val clampedPos = initialPositionMs.coerceAtLeast(0L)
        val ctrl = controller
        if (ctrl == null) {
            pendingTrackLoad = Triple(track, autoPlay, clampedPos)
            return
        }
        loadTrackInternal(ctrl, track, autoPlay, clampedPos)
    }

    fun remapCurrentMediaId(newId: String) {
        loadedMediaId = newId
    }

    /**
     * Keeps the upcoming track pre-buffered at index 1 in ExoPlayer so end-of-track transitions
     * are gapless and Next skips jump straight into already-buffered media without re-preparing.
     */
    fun updatePreloadedNextTrack(nextTrack: TrackItem?) {
        val ctrl = controller ?: return
        if (awaitingTransitionToPreloadedId != null ||
            ctrl.mediaItemCount == 0 ||
            ctrl.currentMediaItemIndex != 0
        ) {
            pendingPreloadAfterTransition = nextTrack
            return
        }
        pendingPreloadAfterTransition = null

        val nextAudioUri = nextTrack?.audioUri?.takeIf { it.isNotBlank() }
        if (nextTrack == null || nextAudioUri == null || nextTrack.id == loadedMediaId) {
            if (ctrl.mediaItemCount > 1) {
                ctrl.removeMediaItems(1, ctrl.mediaItemCount)
            }
            preloadedMediaId = null
            preloadedMetadataKey = null
            return
        }

        val nextMetaKey = metadataKey(nextTrack)
        if (ctrl.mediaItemCount == 2 &&
            ctrl.getMediaItemAt(1).mediaId == nextTrack.id &&
            preloadedMetadataKey == nextMetaKey
        ) {
            return
        }

        val nextItem = MediaItem.Builder()
            .setMediaId(nextTrack.id)
            .setUri(Uri.parse(nextAudioUri))
            .setMediaMetadata(buildMetadata(nextTrack))
            .build()

        if (ctrl.mediaItemCount > 2) {
            ctrl.removeMediaItems(2, ctrl.mediaItemCount)
        }
        if (ctrl.mediaItemCount == 2) {
            ctrl.replaceMediaItem(1, nextItem)
        } else {
            ctrl.addMediaItem(1, nextItem)
        }
        preloadedMediaId = nextTrack.id
        preloadedMetadataKey = nextMetaKey
    }

    fun updateCurrentCover(track: TrackItem, force: Boolean = false) {
        reloadCurrentTrack(
            track = track,
            reloadMediaSource = false,
            forceMetadataRefresh = force,
        )
    }

    /**
     * Reloads the active track inside ExoPlayer/MediaSession when its tags, artwork,
     * duration, or underlying file change, preserving the current playback position
     * and play/pause state.
     */
    fun reloadCurrentTrack(
        track: TrackItem,
        reloadMediaSource: Boolean,
        forceMetadataRefresh: Boolean = false,
    ) {
        val ctrl = controller ?: return
        if (loadedMediaId != track.id) return
        val audioUri = track.audioUri?.takeIf { it.isNotBlank() } ?: return
        val newMetaKey = metadataKey(track)
        if (!reloadMediaSource && !forceMetadataRefresh && newMetaKey == lastMetadataKey) return

        lastMetadataKey = newMetaKey
        val metadata = buildMetadata(track)
        if (reloadMediaSource) {
            preloadedMediaId = null
            preloadedMetadataKey = null
            awaitingTransitionToPreloadedId = null
            pendingPreloadAfterTransition = null
            val wasPlaying = ctrl.isPlaying
            val currentPos = ctrl.currentPosition.coerceAtLeast(0L)
            val safeDuration = track.durationMs.coerceAtLeast(1000L)
            val safePos = if (track.durationMs > 0L) {
                currentPos.coerceIn(0L, track.durationMs)
            } else {
                currentPos
            }
            _durationMs.value = safeDuration
            _positionMs.value = safePos
            val mediaItem = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.parse(audioUri))
                .setMediaMetadata(metadata)
                .build()
            ctrl.setMediaItem(mediaItem, safePos)
            ctrl.playWhenReady = wasPlaying
            ctrl.prepare()
            if (wasPlaying) {
                startTicker()
            }
        } else {
            val currentItem = ctrl.currentMediaItem ?: return
            val updated = currentItem.buildUpon()
                .setMediaMetadata(metadata)
                .build()
            ctrl.replaceMediaItem(ctrl.currentMediaItemIndex, updated)
        }
    }

    private fun loadTrackInternal(
        ctrl: MediaController,
        track: TrackItem,
        autoPlay: Boolean,
        initialPositionMs: Long = 0L,
    ) {
        val audioUri = track.audioUri ?: return
        val currentUri = ctrl.currentMediaItem?.localConfiguration?.uri?.toString()
        val matchesLoadedItem = ctrl.currentMediaItem?.mediaId == track.id ||
            (currentUri != null && currentUri == audioUri)
        val hasActiveSession = matchesLoadedItem && (
            ctrl.isPlaying ||
                ctrl.playbackState == Player.STATE_READY ||
                ctrl.playbackState == Player.STATE_BUFFERING
            )
        if (!autoPlay && hasActiveSession) {
            loadedMediaId = track.id
            lastMetadataKey = metadataKey(track)
            _isPlaying.value = ctrl.isPlaying
            _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
            val dur = ctrl.duration
            if (dur > 0L && dur != C.TIME_UNSET) {
                _durationMs.value = dur
            } else if (track.durationMs > 0L) {
                _durationMs.value = track.durationMs
            }
            if (ctrl.isPlaying) startTicker()
            return
        }

        loadedMediaId = track.id
        lastMetadataKey = metadataKey(track)
        val safeDuration = track.durationMs.coerceAtLeast(1000L)
        val safeStartPos = if (track.durationMs > 0L) {
            initialPositionMs.coerceIn(0L, track.durationMs)
        } else {
            initialPositionMs.coerceAtLeast(0L)
        }
        _durationMs.value = safeDuration
        _positionMs.value = safeStartPos

        // Fast path: if this track is already pre-buffered at queue index 1, seek directly to it
        // instead of tearing down and re-preparing the whole media source.
        if (autoPlay &&
            safeStartPos == 0L &&
            awaitingTransitionToPreloadedId == null &&
            ctrl.currentMediaItemIndex == 0 &&
            ctrl.mediaItemCount > 1 &&
            ctrl.getMediaItemAt(1).mediaId == track.id
        ) {
            preloadedMediaId = null
            preloadedMetadataKey = null
            awaitingTransitionToPreloadedId = track.id
            pendingPreloadAfterTransition = null
            ctrl.seekTo(1, C.TIME_UNSET)
            ctrl.playWhenReady = true
            _isBufferingToPlay.value = ctrl.playbackState == Player.STATE_BUFFERING
            startTicker()
            return
        }

        preloadedMediaId = null
        preloadedMetadataKey = null
        awaitingTransitionToPreloadedId = null
        pendingPreloadAfterTransition = null
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(audioUri))
            .setMediaMetadata(buildMetadata(track))
            .build()

        if (safeStartPos == 0L) {
            ctrl.setMediaItem(mediaItem)
        } else {
            ctrl.setMediaItem(mediaItem, safeStartPos)
        }
        ctrl.playWhenReady = autoPlay
        ctrl.prepare()
        _isBufferingToPlay.value = autoPlay
        if (autoPlay) {
            startTicker()
        }
    }

    private fun buildMetadata(track: TrackItem): MediaMetadata {
        val extras = Bundle().apply {
            track.replayGainDb?.let { putFloat(EXTRA_REPLAY_GAIN_DB, it) }
            track.replayGainPeak?.let { putFloat(EXTRA_REPLAY_GAIN_PEAK, it) }
            track.preferredDecoder?.takeIf { it.isNotBlank() }?.let {
                putString(EXTRA_PREFERRED_DECODER, it)
            }
        }
        return MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setExtras(extras)
            .apply {
                if (track.durationMs > 0L) {
                    setDurationMs(track.durationMs)
                }
                if (!track.coverUri.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(track.coverUri))
                }
            }
            .build()
    }

    private fun metadataKey(track: TrackItem): String {
        return "${track.id}|${track.title}|${track.artist}|${track.album}|${track.durationMs}|${track.coverUri.orEmpty()}|${track.replayGainDb}|${track.replayGainPeak}|${track.preferredDecoder.orEmpty()}"
    }

    companion object {
        const val EXTRA_REPLAY_GAIN_DB = "com.komiya.music.extra.REPLAY_GAIN_DB"
        const val EXTRA_REPLAY_GAIN_PEAK = "com.komiya.music.extra.REPLAY_GAIN_PEAK"
        const val EXTRA_PREFERRED_DECODER = "com.komiya.music.extra.PREFERRED_DECODER"
    }

    fun play() {
        val ctrl = controller ?: return
        if (ctrl.playbackState == Player.STATE_ENDED) {
            ctrl.seekTo(0L)
        }
        ctrl.playWhenReady = true
        ctrl.play()
        startTicker()
    }

    fun pause() {
        stopTicker()
        val ctrl = controller ?: return
        ctrl.playWhenReady = false
        ctrl.pause()
        _isPlaying.value = false
        _isBufferingToPlay.value = false
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else {
            if (ctrl.playbackState == Player.STATE_ENDED) {
                ctrl.seekTo(0L)
            }
            ctrl.play()
        }
    }

    fun seekTo(targetMs: Long) {
        val ctrl = controller ?: return
        val clamped = targetMs.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        ctrl.seekTo(clamped)
        _positionMs.value = clamped
    }

    fun clear() {
        stopTicker()
        loadedMediaId = null
        lastMetadataKey = null
        preloadedMediaId = null
        preloadedMetadataKey = null
        awaitingTransitionToPreloadedId = null
        pendingPreloadAfterTransition = null
        controller?.stop()
        controller?.clearMediaItems()
        _isPlaying.value = false
        _isBufferingToPlay.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val ctrl = controller
                if (ctrl != null) {
                    if (awaitingTransitionToPreloadedId == null &&
                        (ctrl.isPlaying || ctrl.playbackState == Player.STATE_READY)
                    ) {
                        _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                    }
                    val dur = ctrl.duration
                    if (dur > 0 && dur != C.TIME_UNSET && dur != _durationMs.value) {
                        _durationMs.value = dur
                    }
                }
                delay(32L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun sendInstrumentalState(
        uri: String?,
        offsetMs: Long,
        auditionMode: InstrumentalAuditionMode,
        replayGainDb: Float? = null,
        replayGainPeak: Float? = null,
        forMediaId: String? = null,
    ) {
        val ctrl = controller
        if (ctrl == null) {
            pendingInstrumentalState = PendingInstrumentalState(
                uri = uri,
                offsetMs = offsetMs,
                auditionMode = auditionMode,
                replayGainDb = replayGainDb,
                replayGainPeak = replayGainPeak,
                forMediaId = forMediaId,
            )
            return
        }
        val args = Bundle().apply {
            if (!uri.isNullOrBlank()) {
                putString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_URI, uri)
            }
            if (!forMediaId.isNullOrBlank()) {
                putString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_FOR_MEDIA_ID, forMediaId)
            }
            putLong(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_OFFSET_MS, offsetMs)
            putBoolean(
                PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_ENABLED,
                auditionMode == InstrumentalAuditionMode.INSTRUMENTAL,
            )
            putString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_AUDITION_MODE, auditionMode.name)
            if (replayGainDb != null && replayGainDb.isFinite()) {
                putFloat(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_DB, replayGainDb)
            }
            if (replayGainPeak != null && replayGainPeak.isFinite()) {
                putFloat(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_PEAK, replayGainPeak)
            }
        }
        ctrl.sendCustomCommand(
            SessionCommand(PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_STATE, Bundle.EMPTY),
            args,
        )
    }

    fun sendInstrumentalAuditionMode(mode: InstrumentalAuditionMode) {
        val ctrl = controller ?: return
        val args = Bundle().apply {
            putBoolean(
                PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_ENABLED,
                mode == InstrumentalAuditionMode.INSTRUMENTAL,
            )
            putString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_AUDITION_MODE, mode.name)
        }
        ctrl.sendCustomCommand(
            SessionCommand(PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_ENABLED, Bundle.EMPTY),
            args,
        )
    }

    fun sendInstrumentalOffset(offsetMs: Long) {
        val ctrl = controller ?: return
        val args = Bundle().apply {
            putLong(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_OFFSET_MS, offsetMs)
        }
        ctrl.sendCustomCommand(
            SessionCommand(PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_OFFSET, Bundle.EMPTY),
            args,
        )
    }

    fun release() {
        PlaybackNotificationBridge.setListener(null)
        stopTicker()
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }
}
