package com.example.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.model.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Wraps ExoPlayer with a high-frequency position ticker (~30fps while playing)
 * to drive smooth word-by-word karaoke lyric sweeps and Lyricon position updates.
 */
class AudioPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onTrackEnded: () -> Unit,
) {
    private val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .build()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(36_000L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private var tickerJob: Job? = null
    private var activeTrackId: String? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (isPlaying) {
                startTicker()
            } else {
                stopTicker()
                _positionMs.value = player.currentPosition.coerceAtLeast(0L)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                val dur = player.duration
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
        player.addListener(listener)
    }

    suspend fun loadTrack(track: TrackItem, autoPlay: Boolean) {
        val uri: Uri = if (!track.audioUri.isNullOrBlank()) {
            Uri.parse(track.audioUri)
        } else {
            val wavFile = DemoAudioSynthesizer.getOrCreateDemoWav(
                context = context,
                trackId = track.id,
                durationMs = track.durationMs.coerceIn(12_000L, 120_000L),
            )
            Uri.fromFile(wavFile)
        }

        activeTrackId = track.id
        _durationMs.value = track.durationMs.coerceAtLeast(1000L)
        _positionMs.value = 0L

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = autoPlay
        if (autoPlay) startTicker()
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun play() {
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
        }
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun seekTo(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        player.seekTo(clamped)
        _positionMs.value = clamped
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                _positionMs.value = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration
                if (dur > 0 && dur != C.TIME_UNSET && dur != _durationMs.value) {
                    _durationMs.value = dur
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
        player.removeListener(listener)
        player.release()
    }
}
