package com.example.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.data.StylePreferencesRepository
import com.example.model.AudioDecoderMode
import com.example.model.AudioOutputMode
import com.example.model.AudioOutputRuntimeStatus
import com.example.model.AudioOutputTelemetry
import com.example.model.PlaybackMode
import com.example.model.ReplayGainCalculator
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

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

    @Volatile
    private var currentDecoderMode: AudioDecoderMode = AudioDecoderMode.HARDWARE

    @Volatile
    private var activeRendererMode: AudioDecoderMode = AudioDecoderMode.HARDWARE

    @Volatile
    private var tempFallbackMediaId: String? = null

    @Volatile
    private var lastFailedFallbackMediaId: String? = null

    @Volatile
    private var pendingFallbackVerifyMediaId: String? = null

    @Volatile
    private var pendingFallbackTargetMode: AudioDecoderMode? = null

    @Volatile
    private var currentOutputMode: AudioOutputMode = AudioOutputMode.HIGH_PRECISION_FLOAT

    @Volatile
    private var activeFloatOutput: Boolean = true

    @Volatile
    private var replayGainEnabled: Boolean = false

    @Volatile
    private var currentEffectiveGainDb: Float = 0f

    @Volatile
    private var inputSampleRateHz: Int = 0

    @Volatile
    private var inputChannelCount: Int = 0

    @Volatile
    private var inputPcmEncoding: Int = C.ENCODING_INVALID

    @Volatile
    private var outputSampleRateHz: Int = 0

    @Volatile
    private var outputChannelCount: Int = 0

    @Volatile
    private var outputEncoding: Int = C.ENCODING_INVALID

    @OptIn(UnstableApi::class)
    private val replayGainProcessor = FloatReplayGainAudioProcessor()

    private lateinit var usbDacAudioHelper: UsbDacAudioHelper
    private var audioManager: AudioManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastUsbApplyResult: UsbDacApplyResult = UsbDacApplyResult(
        runtimeStatus = AudioOutputRuntimeStatus.FLOAT_PRECISION,
        preferredUsbDevice = null,
        usbConnected = false,
        usbDeviceName = null,
        bitPerfectActive = false,
    )

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioOutputRouteAndTelemetry()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioOutputRouteAndTelemetry()
        }
    }

    @OptIn(UnstableApi::class)
    private val audioAnalyticsListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            inputSampleRateHz = if (format.sampleRate != Format.NO_VALUE) format.sampleRate else 0
            inputChannelCount = if (format.channelCount != Format.NO_VALUE) format.channelCount else 0
            inputPcmEncoding = format.pcmEncoding
            refreshAudioOutputRouteAndTelemetry()
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            outputSampleRateHz = audioTrackConfig.sampleRate
            outputChannelCount = Integer.bitCount(audioTrackConfig.channelConfig)
            outputEncoding = audioTrackConfig.encoding
            publishOutputTelemetry()
        }
    }

    private val fallbackPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val player = rawPlayer ?: return
            val mediaItem = player.currentMediaItem ?: return
            val mediaKey = mediaKeyOf(mediaItem)
            if (mediaKey.isEmpty() || mediaKey == lastFailedFallbackMediaId) return
            if (!isRecoverableBySoftwareDecoder(error)) return

            val targetMode = if (activeRendererMode == AudioDecoderMode.HARDWARE) {
                AudioDecoderMode.SOFTWARE
            } else {
                AudioDecoderMode.HARDWARE
            }

            lastFailedFallbackMediaId = mediaKey
            tempFallbackMediaId = mediaKey
            pendingFallbackVerifyMediaId = mediaKey
            pendingFallbackTargetMode = targetMode
            val savedPos = player.currentPosition.coerceAtLeast(0L)
            val resumePlaying = player.playWhenReady

            Log.w(
                "YunmuMediaSession",
                "Decoder $activeRendererMode failed (${error.errorCodeName}) for $mediaKey; switching to $targetMode",
                error,
            )
            if (targetMode == AudioDecoderMode.SOFTWARE) {
                PlaybackNotificationBridge.notifyDecoderFallbackToSoftware()
            }
            serviceScope.launch {
                rebuildPlayer(
                    targetMode = targetMode,
                    overrideMediaItem = mediaItem,
                    overridePosMs = savedPos,
                    overridePlayWhenReady = resumePlaying,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                val player = rawPlayer ?: return
                val mediaItem = player.currentMediaItem ?: return
                val mediaKey = mediaKeyOf(mediaItem)
                val verifyId = pendingFallbackVerifyMediaId
                val verifyMode = pendingFallbackTargetMode
                if (verifyId != null && verifyMode != null &&
                    mediaKey == verifyId && activeRendererMode == verifyMode
                ) {
                    pendingFallbackVerifyMediaId = null
                    pendingFallbackTargetMode = null
                    PlaybackNotificationBridge.notifyDecoderFallbackSucceeded(
                        mediaId = mediaItem.mediaId.ifBlank { mediaKey },
                        decoderMode = verifyMode.name,
                    )
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            rawPlayer?.let { applyReplayGain(it) }
            if (mediaItem == null) return
            val newKey = mediaKeyOf(mediaItem)
            val preferredMode = readPreferredDecoder(mediaItem)
            val desiredMode = preferredMode ?: currentDecoderMode
            val fallbackId = tempFallbackMediaId

            // If we are currently rebuilding/playing the exact same item after a fallback error, don't loop
            if (fallbackId != null && newKey == fallbackId && preferredMode == null) {
                return
            }

            if (newKey.isNotEmpty() && newKey != fallbackId) {
                tempFallbackMediaId = null
                lastFailedFallbackMediaId = null
                pendingFallbackVerifyMediaId = null
                pendingFallbackTargetMode = null
            }

            if (desiredMode != activeRendererMode) {
                val player = rawPlayer ?: return
                val savedPos = player.currentPosition.coerceAtLeast(0L)
                val resumePlaying = player.playWhenReady
                if (preferredMode != null) {
                    tempFallbackMediaId = newKey
                }
                serviceScope.launch {
                    val currentActive = rawPlayer?.currentMediaItem?.let { mediaKeyOf(it) }
                    if (currentActive == newKey && desiredMode != activeRendererMode) {
                        rebuildPlayer(
                            targetMode = desiredMode,
                            overrideMediaItem = mediaItem,
                            overridePosMs = savedPos,
                            overridePlayWhenReady = resumePlaying,
                        )
                    }
                }
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            rawPlayer?.let { applyReplayGain(it) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            rawPlayer?.let { applyReplayGain(it) }
        }
    }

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
        usbDacAudioHelper = UsbDacAudioHelper(applicationContext)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        runCatching {
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }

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

        val exoPlayer = buildExoPlayer(currentDecoderMode)
        rawPlayer = exoPlayer
        val sessionPlayer = createSessionPlayer(exoPlayer)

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

        serviceScope.launch {
            styleRepository.audioDecoderModeFlow.collectLatest { mode ->
                currentDecoderMode = mode
                tempFallbackMediaId = null
                lastFailedFallbackMediaId = null
                pendingFallbackVerifyMediaId = null
                pendingFallbackTargetMode = null
                val preferredForCurrent = rawPlayer?.currentMediaItem?.let { readPreferredDecoder(it) }
                val targetMode = preferredForCurrent ?: mode
                if (targetMode != activeRendererMode) {
                    rebuildPlayer(targetMode = targetMode)
                }
            }
        }

        serviceScope.launch {
            styleRepository.audioOutputModeFlow.collectLatest { mode ->
                val changedMode = currentOutputMode != mode
                currentOutputMode = mode
                val wantsFloat = mode.wantsFloatOutput
                if (wantsFloat != activeFloatOutput) {
                    rebuildPlayer(targetMode = activeRendererMode)
                } else {
                    refreshAudioOutputRouteAndTelemetry()
                    if (changedMode) {
                        rawPlayer?.let { applyReplayGain(it) }
                    }
                }
            }
        }

        serviceScope.launch {
            styleRepository.replayGainEnabledFlow.collectLatest { enabled ->
                replayGainEnabled = enabled
                rawPlayer?.let { applyReplayGain(it) }
            }
        }

        refreshAudioOutputRouteAndTelemetry()
    }

    @OptIn(UnstableApi::class)
    private fun buildExoPlayer(mode: AudioDecoderMode): ExoPlayer {
        val enableFloat = currentOutputMode.wantsFloatOutput
        activeFloatOutput = enableFloat
        val extensionMode = when (mode) {
            AudioDecoderMode.HARDWARE -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            AudioDecoderMode.SOFTWARE -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        }
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloat)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(replayGainProcessor))
                    .build()
            }
        }
            .setExtensionRendererMode(extensionMode)
            .setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 750,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        return ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also {
                it.volume = 1f
                it.addListener(fallbackPlayerListener)
                it.addAnalyticsListener(audioAnalyticsListener)
                lastUsbApplyResult.preferredUsbDevice?.let { usbDevice ->
                    it.setPreferredAudioDevice(usbDevice)
                }
            }
    }

    private fun createSessionPlayer(exoPlayer: ExoPlayer): Player {
        return object : ForwardingPlayer(exoPlayer) {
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
    }

    @OptIn(UnstableApi::class)
    private fun rebuildPlayer(
        targetMode: AudioDecoderMode,
        overrideMediaItem: MediaItem? = null,
        overridePosMs: Long? = null,
        overridePlayWhenReady: Boolean? = null,
    ) {
        val oldPlayer = rawPlayer ?: return
        val session = mediaSession ?: return
        activeRendererMode = targetMode

        val currentItem = overrideMediaItem ?: oldPlayer.currentMediaItem
        val currentPos = overridePosMs ?: oldPlayer.currentPosition.coerceAtLeast(0L)
        val wasPlaying = overridePlayWhenReady
            ?: (oldPlayer.playWhenReady && oldPlayer.playbackState != Player.STATE_ENDED)

        oldPlayer.removeListener(fallbackPlayerListener)
        oldPlayer.removeAnalyticsListener(audioAnalyticsListener)
        val newExoPlayer = buildExoPlayer(targetMode)
        if (currentItem != null) {
            newExoPlayer.setMediaItem(currentItem, currentPos)
            newExoPlayer.prepare()
            newExoPlayer.playWhenReady = wasPlaying
        }

        rawPlayer = newExoPlayer
        session.player = createSessionPlayer(newExoPlayer)
        refreshAudioOutputRouteAndTelemetry()
        applyReplayGain(newExoPlayer)
        oldPlayer.release()
    }

    @OptIn(UnstableApi::class)
    private fun applyReplayGain(player: ExoPlayer) {
        // Keep ExoPlayer digital volume strictly at unity so precision stays in FloatReplayGainAudioProcessor.
        player.volume = 1f

        val bypassed = lastUsbApplyResult.bitPerfectActive
        if (!replayGainEnabled) {
            currentEffectiveGainDb = 0f
            replayGainProcessor.setBypass(true)
            replayGainProcessor.setGainDb(0f)
            publishOutputTelemetry()
            return
        }

        val extras = player.currentMediaItem?.mediaMetadata?.extras
        val rawGainDb = if (extras != null && extras.containsKey(AudioPlaybackController.EXTRA_REPLAY_GAIN_DB)) {
            extras.getFloat(AudioPlaybackController.EXTRA_REPLAY_GAIN_DB)
        } else null
        val rawPeak = if (extras != null && extras.containsKey(AudioPlaybackController.EXTRA_REPLAY_GAIN_PEAK)) {
            extras.getFloat(AudioPlaybackController.EXTRA_REPLAY_GAIN_PEAK)
        } else null

        val effectiveGainDb = ReplayGainCalculator.computeEffectiveGainDb(rawGainDb, rawPeak)
        currentEffectiveGainDb = effectiveGainDb
        replayGainProcessor.setBypass(bypassed)
        replayGainProcessor.setGainDb(if (bypassed) 0f else effectiveGainDb)
        publishOutputTelemetry()
    }

    @OptIn(UnstableApi::class)
    private fun refreshAudioOutputRouteAndTelemetry() {
        val result = usbDacAudioHelper.applyMode(
            mode = currentOutputMode,
            inputSampleRateHz = inputSampleRateHz,
            inputChannelCount = inputChannelCount,
            inputPcmEncoding = inputPcmEncoding,
        )
        val bitPerfectChanged = result.bitPerfectActive != lastUsbApplyResult.bitPerfectActive
        val preferredChanged = result.preferredUsbDevice?.id != lastUsbApplyResult.preferredUsbDevice?.id
        lastUsbApplyResult = result

        val player = rawPlayer
        if (player != null && preferredChanged) {
            player.setPreferredAudioDevice(result.preferredUsbDevice)
        }
        if (bitPerfectChanged && player != null) {
            applyReplayGain(player)
        } else {
            publishOutputTelemetry()
        }
    }

    private fun publishOutputTelemetry() {
        val bypassed = lastUsbApplyResult.bitPerfectActive && replayGainEnabled && abs(currentEffectiveGainDb) >= 0.005f
        val rgActive = replayGainEnabled && !lastUsbApplyResult.bitPerfectActive && abs(currentEffectiveGainDb) >= 0.005f
        val telemetry = AudioOutputTelemetry(
            requestedMode = currentOutputMode,
            runtimeStatus = lastUsbApplyResult.runtimeStatus,
            floatPipelineActive = activeFloatOutput,
            bitPerfectActive = lastUsbApplyResult.bitPerfectActive,
            usbConnected = lastUsbApplyResult.usbConnected,
            usbDeviceName = lastUsbApplyResult.usbDeviceName,
            inputSampleRateHz = inputSampleRateHz,
            inputChannelCount = inputChannelCount,
            inputPcmEncoding = inputPcmEncoding,
            outputSampleRateHz = outputSampleRateHz,
            outputChannelCount = outputChannelCount,
            outputEncoding = outputEncoding,
            effectiveReplayGainDb = currentEffectiveGainDb,
            replayGainActive = rgActive,
            replayGainBypassedForBitPerfect = bypassed,
        )
        PlaybackSessionHost.getInstance(applicationContext).audioOutputTelemetry.value = telemetry
    }

    private fun mediaKeyOf(item: MediaItem): String =
        item.mediaId.ifBlank { item.localConfiguration?.uri?.toString().orEmpty() }

    private fun readPreferredDecoder(item: MediaItem): AudioDecoderMode? {
        val raw = item.mediaMetadata.extras?.getString(AudioPlaybackController.EXTRA_PREFERRED_DECODER)
            ?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { AudioDecoderMode.valueOf(raw) }.getOrNull()
    }

    @OptIn(UnstableApi::class)
    private fun isRecoverableBySoftwareDecoder(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
            PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
            PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
            PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
            PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
            -> false
            else -> true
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
        runCatching {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        }
        usbDacAudioHelper.clearBitPerfectIfNeeded()
        rawPlayer?.removeListener(fallbackPlayerListener)
        rawPlayer?.removeAnalyticsListener(audioAnalyticsListener)
        rawPlayer?.release()
        rawPlayer = null
        PlaybackSessionHost.releaseIfIdle()
        super.onDestroy()
    }
}
