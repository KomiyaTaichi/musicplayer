package com.example.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.data.StylePreferencesRepository
import com.example.model.PlaybackMode
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Media3 MediaSessionService owning the single playback ExoPlayer instance.
 * Automatically publishes the system media notification, lock screen controls, and Bluetooth metadata
 * with fixed control ordering:
 * Previous -> Play/Pause -> Next -> Playback Mode -> Close Player.
 */
class YunmuMediaSessionService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var rawPlayer: ExoPlayer? = null
    private lateinit var styleRepository: StylePreferencesRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var currentPlaybackMode: PlaybackMode = PlaybackMode.LIST_LOOP

    private val cycleModeCommand = SessionCommand(
        PlaybackNotificationBridge.ACTION_CYCLE_PLAYBACK_MODE,
        Bundle.EMPTY,
    )
    private val closePlayerCommand = SessionCommand(
        PlaybackNotificationBridge.ACTION_CLOSE_PLAYER,
        Bundle.EMPTY,
    )

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        styleRepository = StylePreferencesRepository(applicationContext)

        val notificationProvider = object : DefaultMediaNotificationProvider(this) {
            override fun getMediaButtons(
                session: MediaSession,
                playerCommands: Player.Commands,
                customLayout: ImmutableList<CommandButton>,
                showPauseButton: Boolean,
            ): ImmutableList<CommandButton> {
                val defaults = super.getMediaButtons(
                    session,
                    playerCommands,
                    customLayout,
                    showPauseButton,
                )
                return orderNotificationButtons(defaults)
            }
        }.apply {
            setSmallIcon(R.drawable.ic_notification_music)
        }
        setMediaNotificationProvider(notificationProvider)

        val renderersFactory = DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        rawPlayer = exoPlayer

        val sessionPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                return if (mediaItemCount > 0) {
                    base.buildUpon()
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .build()
                } else {
                    base
                }
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    -> mediaItemCount > 0
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasPreviousMediaItem(): Boolean {
                return mediaItemCount > 0 || super.hasPreviousMediaItem()
            }

            override fun hasNextMediaItem(): Boolean {
                return mediaItemCount > 0 || super.hasNextMediaItem()
            }

            override fun seekToPrevious() {
                if (!PlaybackNotificationBridge.dispatchSkipPrevious()) {
                    seekTo(0L)
                }
            }

            override fun seekToPreviousMediaItem() {
                if (!PlaybackNotificationBridge.dispatchSkipPrevious()) {
                    seekTo(0L)
                }
            }

            override fun seekToNext() {
                if (!PlaybackNotificationBridge.dispatchSkipNext()) {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                if (!PlaybackNotificationBridge.dispatchSkipNext()) {
                    super.seekToNextMediaItem()
                }
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(cycleModeCommand)
                    .add(closePlayerCommand)
                    .build()
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    .buildUpon()
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .setCustomLayout(buildCustomLayout(currentPlaybackMode))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                return when (customCommand.customAction) {
                    PlaybackNotificationBridge.ACTION_CYCLE_PLAYBACK_MODE -> {
                        val nextMode = PlaybackNotificationBridge.nextPlaybackMode(currentPlaybackMode)
                        currentPlaybackMode = nextMode
                        session.setCustomLayout(buildCustomLayout(nextMode))
                        serviceScope.launch {
                            styleRepository.savePlaybackMode(nextMode)
                        }
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    PlaybackNotificationBridge.ACTION_CLOSE_PLAYER -> {
                        handleClosePlayer()
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    else -> super.onCustomCommand(session, controller, customCommand, args)
                }
            }
        }

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .setCustomLayout(buildCustomLayout(currentPlaybackMode))
            .build()

        serviceScope.launch {
            styleRepository.playbackModeFlow.collectLatest { mode ->
                currentPlaybackMode = mode
                mediaSession?.setCustomLayout(buildCustomLayout(mode))
            }
        }
    }

    private fun buildCustomLayout(mode: PlaybackMode): ImmutableList<CommandButton> {
        val modeButton = CommandButton.Builder()
            .setSessionCommand(cycleModeCommand)
            .setDisplayName(getString(PlaybackNotificationBridge.modeLabelRes(mode)))
            .setIconResId(PlaybackNotificationBridge.modeIconRes(mode))
            .setEnabled(true)
            .build()

        val closeButton = CommandButton.Builder()
            .setSessionCommand(closePlayerCommand)
            .setDisplayName(getString(R.string.action_close_player))
            .setIconResId(R.drawable.ic_notif_close)
            .setEnabled(true)
            .build()

        return ImmutableList.of(modeButton, closeButton)
    }

    private fun orderNotificationButtons(buttons: ImmutableList<CommandButton>): ImmutableList<CommandButton> {
        val ordered = buttons.sortedBy { button ->
            val customAction = button.sessionCommand?.customAction
            when {
                button.playerCommand == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    button.playerCommand == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> 0
                button.playerCommand == Player.COMMAND_PLAY_PAUSE -> 1
                button.playerCommand == Player.COMMAND_SEEK_TO_NEXT ||
                    button.playerCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> 2
                customAction == PlaybackNotificationBridge.ACTION_CYCLE_PLAYBACK_MODE -> 3
                customAction == PlaybackNotificationBridge.ACTION_CLOSE_PLAYER -> 4
                else -> 5
            }
        }
        return ImmutableList.copyOf(ordered)
    }

    private fun handleClosePlayer() {
        rawPlayer?.apply {
            pause()
            stop()
            clearMediaItems()
        }
        PlaybackNotificationBridge.notifyPlayerClosed()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        rawPlayer?.release()
        rawPlayer = null
        super.onDestroy()
    }
}
