package com.example.playback

import android.os.Handler
import android.os.Looper
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R
import com.example.model.PlaybackMode

/**
 * Coordinates transport and custom actions between [YunmuMediaSessionService]
 * (notification / lock screen / Bluetooth) and [AudioPlaybackController] / ViewModel.
 */
object PlaybackNotificationBridge {

    const val ACTION_CYCLE_PLAYBACK_MODE = "com.komiya.music.action.CYCLE_PLAYBACK_MODE"
    const val ACTION_CLOSE_PLAYER = "com.komiya.music.action.CLOSE_PLAYER"
    const val ACTION_SET_INSTRUMENTAL_STATE = "com.komiya.music.action.SET_INSTRUMENTAL_STATE"
    const val ACTION_SET_INSTRUMENTAL_ENABLED = "com.komiya.music.action.SET_INSTRUMENTAL_ENABLED"
    const val ACTION_SET_INSTRUMENTAL_OFFSET = "com.komiya.music.action.SET_INSTRUMENTAL_OFFSET"
    const val EXTRA_INSTRUMENTAL_URI = "extra_instrumental_uri"
    const val EXTRA_INSTRUMENTAL_OFFSET_MS = "extra_instrumental_offset_ms"
    const val EXTRA_INSTRUMENTAL_ENABLED = "extra_instrumental_enabled"
    const val EXTRA_INSTRUMENTAL_AUDITION_MODE = "extra_instrumental_audition_mode"
    const val EXTRA_INSTRUMENTAL_REPLAY_GAIN_DB = "extra_instrumental_replay_gain_db"
    const val EXTRA_INSTRUMENTAL_REPLAY_GAIN_PEAK = "extra_instrumental_replay_gain_peak"
    const val EXTRA_INSTRUMENTAL_FOR_MEDIA_ID = "extra_instrumental_for_media_id"

    interface Listener {
        fun onNotificationSkipPrevious()
        fun onNotificationSkipNext()
        fun onNotificationPlayerClosed()
        fun onDecoderFallbackToSoftware() {}
        fun onDecoderFallbackSucceeded(mediaId: String, decoderMode: String) {}
    }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile
    private var listener: Listener? = null

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun dispatchSkipPrevious(): Boolean {
        val target = listener ?: return false
        runOnMain { target.onNotificationSkipPrevious() }
        return true
    }

    fun dispatchSkipNext(): Boolean {
        val target = listener ?: return false
        runOnMain { target.onNotificationSkipNext() }
        return true
    }

    fun notifyPlayerClosed() {
        val target = listener ?: return
        runOnMain { target.onNotificationPlayerClosed() }
    }

    fun notifyDecoderFallbackToSoftware() {
        val target = listener ?: return
        runOnMain { target.onDecoderFallbackToSoftware() }
    }

    fun notifyDecoderFallbackSucceeded(mediaId: String, decoderMode: String) {
        val target = listener ?: return
        runOnMain { target.onDecoderFallbackSucceeded(mediaId, decoderMode) }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    @DrawableRes
    fun modeIconRes(mode: PlaybackMode): Int = when (mode) {
        PlaybackMode.SINGLE_LOOP -> R.drawable.ic_notif_mode_single_loop
        PlaybackMode.SEQUENTIAL -> R.drawable.ic_notif_mode_sequential
        PlaybackMode.LIST_LOOP -> R.drawable.ic_notif_mode_list_loop
        PlaybackMode.SMART_SHUFFLE -> R.drawable.ic_notif_mode_smart_shuffle
        PlaybackMode.TRUE_RANDOM -> R.drawable.ic_notif_mode_true_random
    }

    @StringRes
    fun modeLabelRes(mode: PlaybackMode): Int = when (mode) {
        PlaybackMode.SINGLE_LOOP -> R.string.mode_single_loop
        PlaybackMode.SEQUENTIAL -> R.string.mode_sequential
        PlaybackMode.LIST_LOOP -> R.string.mode_list_loop
        PlaybackMode.SMART_SHUFFLE -> R.string.mode_smart_shuffle
        PlaybackMode.TRUE_RANDOM -> R.string.mode_true_random
    }

    fun nextPlaybackMode(current: PlaybackMode): PlaybackMode {
        val values = PlaybackMode.entries
        return values[(values.indexOf(current) + 1) % values.size]
    }
}
