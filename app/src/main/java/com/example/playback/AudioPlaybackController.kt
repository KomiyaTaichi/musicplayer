package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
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
) {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private var tickerJob: Job? = null
    private var pendingTrackLoad: Pair<TrackItem, Boolean>? = null
    private var loadedMediaId: String? = null
    private var lastMetadataKey: String? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (isPlaying) {
                startTicker()
            } else {
                stopTicker()
                _positionMs.value = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller ?: return
            if (playbackState == Player.STATE_READY) {
                val dur = ctrl.duration
                if (dur > 0 && dur != C.TIME_UNSET) {
                    _durationMs.value = dur
                }
            } else if (playbackState == Player.STATE_ENDED) {
                stopTicker()
                _isPlaying.value = false
                onTrackEnded()
            }
        }
    }

    init {
        val token = SessionToken(context, ComponentName(context, YunmuMediaSessionService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { ctrl ->
                    controller = ctrl
                    ctrl.addListener(listener)
                    _isPlaying.value = ctrl.isPlaying
                    _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration
                    if (dur > 0 && dur != C.TIME_UNSET) {
                        _durationMs.value = dur
                    }
                    if (ctrl.isPlaying) startTicker()

                    // Flush any track load requested while connecting to the service
                    pendingTrackLoad?.let { (track, autoPlay) ->
                        pendingTrackLoad = null
                        loadTrackInternal(ctrl, track, autoPlay)
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun loadTrack(track: TrackItem, autoPlay: Boolean) {
        if (track.audioUri.isNullOrBlank()) return
        val ctrl = controller
        if (ctrl == null) {
            pendingTrackLoad = track to autoPlay
            return
        }
        loadTrackInternal(ctrl, track, autoPlay)
    }

    fun updateCurrentCover(track: TrackItem) {
        val ctrl = controller ?: return
        if (loadedMediaId != track.id) return
        val newMetaKey = metadataKey(track)
        if (newMetaKey == lastMetadataKey) return
        val currentItem = ctrl.currentMediaItem ?: return
        lastMetadataKey = newMetaKey
        val updated = currentItem.buildUpon()
            .setMediaMetadata(buildMetadata(track))
            .build()
        ctrl.replaceMediaItem(ctrl.currentMediaItemIndex, updated)
    }

    private fun loadTrackInternal(ctrl: MediaController, track: TrackItem, autoPlay: Boolean) {
        val audioUri = track.audioUri ?: return
        loadedMediaId = track.id
        lastMetadataKey = metadataKey(track)
        _durationMs.value = track.durationMs.coerceAtLeast(1000L)
        _positionMs.value = 0L

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(audioUri))
            .setMediaMetadata(buildMetadata(track))
            .build()

        ctrl.setMediaItem(mediaItem)
        ctrl.prepare()
        ctrl.playWhenReady = autoPlay
        if (autoPlay) startTicker()
    }

    private fun buildMetadata(track: TrackItem): MediaMetadata {
        return MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                if (!track.coverUri.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(track.coverUri))
                }
            }
            .build()
    }

    private fun metadataKey(track: TrackItem): String {
        return "${track.id}|${track.title}|${track.artist}|${track.album}|${track.coverUri.orEmpty()}"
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
        controller?.stop()
        controller?.clearMediaItems()
        _isPlaying.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val ctrl = controller
                if (ctrl != null) {
                    _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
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

    fun release() {
        stopTicker()
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }
}
