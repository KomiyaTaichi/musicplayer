package com.example.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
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
    private var instrumentalPlayer: ExoPlayer? = null
    private var instrumentalUriString: String? = null
    private var instrumentalForMediaId: String? = null
    private var instrumentalOffsetMs: Long = 0L
    private var instrumentalAuditionMode: InstrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
    private var instrumentalBlend: Float = 0f
    private var mainTargetVolume: Float = 1f
    private var instrumentalTargetVolume: Float = 0f
    private var instrumentalReplayGainDb: Float? = null
    private var instrumentalReplayGainPeak: Float? = null
    private var lastInstrumentalSeekWallMs: Long = 0L
    private var measuredInstSeekLatencyMs: Long = InstrumentalSyncMath.DEFAULT_INST_SEEK_LATENCY_MS
    private var instSeekStartedWallMs: Long = 0L
    private var waitingForGateRelease: Boolean = false
    private var instGateRetriesRemaining: Int = 0
    private var instGateJob: Job? = null
    private var smoothedInstDriftMs: Double = 0.0
    private var hasSmoothedInstDrift: Boolean = false
    private var isInstServoCorrecting: Boolean = false
    private var lastInstSpeedUpdateWallMs: Long = 0L
    private var instUnderrunWindowStartMs: Long = 0L
    private var instUnderrunCount: Int = 0
    private var instrumentalOffsetSeekJob: Job? = null
    private var instrumentalFallbackAttemptedUri: String? = null
    private var instrumentalForceSoftware: Boolean = false
    private var instrumentalForceStandardPcm: Boolean = false
    private var instrumentalSyncJob: Job? = null
    private var instrumentalCrossfadeJob: Job? = null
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

    @Volatile
    private var instrumentalInputSampleRateHz: Int = 0

    @Volatile
    private var instrumentalInputChannelCount: Int = 0

    @Volatile
    private var instrumentalInputPcmEncoding: Int = C.ENCODING_INVALID

    @Volatile
    private var instrumentalEffectiveGainDb: Float = 0f

    @OptIn(UnstableApi::class)
    private var replayGainProcessor = FloatReplayGainAudioProcessor()

    @OptIn(UnstableApi::class)
    private var instrumentalReplayGainProcessor = FloatReplayGainAudioProcessor()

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

    @OptIn(UnstableApi::class)
    private val instrumentalAnalyticsListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            instrumentalInputSampleRateHz = if (format.sampleRate != Format.NO_VALUE) format.sampleRate else 0
            instrumentalInputChannelCount = if (format.channelCount != Format.NO_VALUE) format.channelCount else 0
            instrumentalInputPcmEncoding = format.pcmEncoding
            refreshAudioOutputRouteAndTelemetry()
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long,
        ) {
            val activeUri = instrumentalUriString ?: return
            val nowMs = SystemClock.elapsedRealtime()
            if (instUnderrunWindowStartMs == 0L || nowMs - instUnderrunWindowStartMs > 6_000L) {
                instUnderrunWindowStartMs = nowMs
                instUnderrunCount = 1
            } else {
                instUnderrunCount++
            }
            // Log underruns without destroying & reloading the player mid-song (rebuilding resets
            // loading progress back to 0% and creates an even larger stutter).
            if (instUnderrunCount == 3) {
                Log.w(
                    "YunmuMediaSession",
                    "Detected repeated instrumental AudioTrack underruns ($instUnderrunCount in 6s) for $activeUri; bufferMs=$bufferSizeMs, elapsedMs=$elapsedSinceLastFeedMs",
                )
            }
        }
    }

    private val instrumentalPlayerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                if (waitingForGateRelease) {
                    handleInstGateReady()
                } else {
                    // Normal buffering recovery: avoid force-seeking so we never create a seek loop.
                    syncInstrumentalPlayback(forceSeek = false)
                }
                applyInstrumentalReplayGain()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val activeUri = instrumentalUriString ?: return
            Log.w(
                "YunmuMediaSession",
                "Instrumental player error (${error.errorCodeName}) for $activeUri; fallbackAttempted=${instrumentalFallbackAttemptedUri == activeUri}",
                error,
            )
            if (instrumentalFallbackAttemptedUri != activeUri) {
                // Retry once with software decoding + 16-bit standard PCM in case of dual-decoder
                // hardware limits or float AudioTrack incompatibilities.
                instrumentalFallbackAttemptedUri = activeUri
                instrumentalForceSoftware = true
                instrumentalForceStandardPcm = true
                serviceScope.launch {
                    if (instrumentalUriString == activeUri) {
                        rebuildInstrumentalPlayerIfActive()
                    }
                }
            } else {
                // Unrecoverable instrumental failure: restore Original cleanly so playback never goes silent.
                val host = PlaybackSessionHost.getInstance(applicationContext)
                host.forceResetInstrumentalToOriginal()
                host.toastMessage.tryEmit(getString(R.string.inst_toast_playback_failed))
                instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
                instrumentalBlend = 0f
                mainTargetVolume = 1f
                instrumentalTargetVolume = 0f
                instrumentalCrossfadeJob?.cancel()
                cancelInstGate()
                rawPlayer?.volume = 1f
                instrumentalPlayer?.volume = 0f
            }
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
            syncInstrumentalPlayback(forceSeek = false)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncInstrumentalPlayback(forceSeek = false)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            syncInstrumentalPlayback(forceSeek = false)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            syncInstrumentalPlayback(forceSeek = false)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                syncInstrumentalPlayback(forceSeek = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Immediately quiet any lingering instrumental from the previous track until
            // PlaybackSessionHost sends the new track's instrumental link state.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                val newKey = mediaItem?.let { mediaKeyOf(it) }.orEmpty()
                val matchesConfiguredTrack = newKey.isNotEmpty() && newKey == instrumentalForMediaId
                if (!matchesConfiguredTrack) {
                    instrumentalCrossfadeJob?.cancel()
                    instrumentalOffsetSeekJob?.cancel()
                    cancelInstGate()
                    instrumentalPlayer?.let { inst ->
                        inst.playWhenReady = false
                        inst.volume = 0f
                    }
                    instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
                    instrumentalForMediaId = null
                    mainTargetVolume = 1f
                    instrumentalTargetVolume = 0f
                    instrumentalBlend = 0f
                    rawPlayer?.volume = 1f
                    val host = PlaybackSessionHost.getInstance(applicationContext)
                    val hostTrack = host.currentTrack.value
                    if (newKey.isEmpty() || (hostTrack?.id == newKey && hostTrack.instrumentalUri.isNullOrBlank())) {
                        host.forceResetInstrumentalToOriginal()
                    } else if (host.instrumentalAuditionMode.value == InstrumentalAuditionMode.BOTH) {
                        host.exitInstrumentalBothMode()
                    }
                }
            }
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
    private val setInstrumentalStateCommand = SessionCommand(
        PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_STATE,
        Bundle.EMPTY,
    )
    private val setInstrumentalEnabledCommand = SessionCommand(
        PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_ENABLED,
        Bundle.EMPTY,
    )
    private val setInstrumentalOffsetCommand = SessionCommand(
        PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_OFFSET,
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

        val initialProcessor = FloatReplayGainAudioProcessor()
        replayGainProcessor = initialProcessor
        val exoPlayer = buildExoPlayer(currentDecoderMode, initialProcessor)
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
                    .add(setInstrumentalStateCommand)
                    .add(setInstrumentalEnabledCommand)
                    .add(setInstrumentalOffsetCommand)
                    .build()
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    .buildUpon()
                    .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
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
                    PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_STATE -> {
                        val uri = args.getString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_URI)
                            ?.takeIf { it.isNotBlank() }
                        val offsetMs = args.getLong(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_OFFSET_MS, 0L)
                        val enabled = args.getBoolean(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_ENABLED, false)
                        val auditionMode = InstrumentalSyncMath.fromWireName(
                            args.getString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_AUDITION_MODE),
                            fallbackEnabled = enabled,
                        )
                        val gainDb = if (args.containsKey(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_DB)) {
                            args.getFloat(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_DB)
                        } else null
                        val peak = if (args.containsKey(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_PEAK)) {
                            args.getFloat(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_REPLAY_GAIN_PEAK)
                        } else null
                        val forMediaId = args.getString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_FOR_MEDIA_ID)
                            ?.takeIf { it.isNotBlank() }
                        configureInstrumental(
                            uri = uri,
                            offsetMs = offsetMs,
                            auditionMode = auditionMode,
                            replayGainDb = gainDb,
                            replayGainPeak = peak,
                            forMediaId = forMediaId,
                        )
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_ENABLED -> {
                        val enabled = args.getBoolean(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_ENABLED, false)
                        val auditionMode = InstrumentalSyncMath.fromWireName(
                            args.getString(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_AUDITION_MODE),
                            fallbackEnabled = enabled,
                        )
                        setInstrumentalAuditionMode(auditionMode)
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    PlaybackNotificationBridge.ACTION_SET_INSTRUMENTAL_OFFSET -> {
                        val offsetMs = args.getLong(PlaybackNotificationBridge.EXTRA_INSTRUMENTAL_OFFSET_MS, 0L)
                        setInstrumentalOffset(offsetMs)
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
                    rebuildInstrumentalPlayerIfActive()
                } else {
                    refreshAudioOutputRouteAndTelemetry()
                    if (changedMode) {
                        rawPlayer?.let { applyReplayGain(it) }
                        applyInstrumentalReplayGain()
                    }
                }
            }
        }

        serviceScope.launch {
            styleRepository.replayGainEnabledFlow.collectLatest { enabled ->
                replayGainEnabled = enabled
                rawPlayer?.let { applyReplayGain(it) }
                applyInstrumentalReplayGain()
            }
        }

        refreshAudioOutputRouteAndTelemetry()
    }

    @OptIn(UnstableApi::class)
    private fun buildExoPlayer(
        mode: AudioDecoderMode,
        processor: FloatReplayGainAudioProcessor,
    ): ExoPlayer {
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
                    .setAudioProcessors(arrayOf(processor))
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
            private fun resolvedDurationMs(): Long {
                val playerDur = super.getDuration()
                if (playerDur > 0L && playerDur != C.TIME_UNSET) return playerDur
                return currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0L } ?: playerDur
            }

            private fun canSeekCurrentItem(): Boolean {
                if (mediaItemCount <= 0 || super.isCurrentMediaItemLive()) return false
                if (super.isCurrentMediaItemSeekable()) return true
                val dur = resolvedDurationMs()
                if (dur <= 0L || dur == C.TIME_UNSET) return false
                val scheme = currentMediaItem?.localConfiguration?.uri?.scheme?.lowercase()
                return scheme == null || scheme == "file" || scheme == "content"
            }

            override fun getDuration(): Long = resolvedDurationMs()

            override fun isCurrentMediaItemSeekable(): Boolean = canSeekCurrentItem()

            override fun seekTo(positionMs: Long) {
                val dur = resolvedDurationMs()
                val clamped = if (dur > 0L && dur != C.TIME_UNSET) {
                    positionMs.coerceIn(0L, dur)
                } else {
                    positionMs.coerceAtLeast(0L)
                }
                super.seekTo(clamped)
            }

            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                return if (mediaItemCount > 0) {
                    base.buildUpon()
                        .apply {
                            if (canSeekCurrentItem()) {
                                add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                            }
                        }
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
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM ->
                        canSeekCurrentItem() || super.isCommandAvailable(command)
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
        // Always allocate a dedicated processor so releasing oldPlayer on its playback thread
        // can never race reset()/configure()/queueInput() on newExoPlayer.
        val newProcessor = FloatReplayGainAudioProcessor()
        val newExoPlayer = buildExoPlayer(targetMode, newProcessor)
        if (currentItem != null) {
            newExoPlayer.setMediaItem(currentItem, currentPos)
            newExoPlayer.prepare()
            newExoPlayer.playWhenReady = wasPlaying
        }

        replayGainProcessor = newProcessor
        rawPlayer = newExoPlayer
        session.player = createSessionPlayer(newExoPlayer)
        refreshAudioOutputRouteAndTelemetry()
        applyReplayGain(newExoPlayer)
        oldPlayer.release()
    }

    @OptIn(UnstableApi::class)
    private fun applyReplayGain(player: ExoPlayer) {
        // Keep ExoPlayer digital volume at mainTargetVolume so precision stays in FloatReplayGainAudioProcessor
        // while honoring the Original / Instrumental crossfade state.
        player.volume = mainTargetVolume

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
    private fun applyInstrumentalReplayGain() {
        val inst = instrumentalPlayer ?: return
        inst.volume = instrumentalTargetVolume

        val bypassed = lastUsbApplyResult.bitPerfectActive
        if (!replayGainEnabled) {
            instrumentalEffectiveGainDb = 0f
            instrumentalReplayGainProcessor.setBypass(true)
            instrumentalReplayGainProcessor.setGainDb(0f)
            return
        }
        val effectiveGainDb = ReplayGainCalculator.computeEffectiveGainDb(
            instrumentalReplayGainDb,
            instrumentalReplayGainPeak,
        )
        instrumentalEffectiveGainDb = effectiveGainDb
        instrumentalReplayGainProcessor.setBypass(bypassed)
        instrumentalReplayGainProcessor.setGainDb(if (bypassed) 0f else effectiveGainDb)
    }

    @OptIn(UnstableApi::class)
    private fun refreshAudioOutputRouteAndTelemetry() {
        val dualStreamActive = InstrumentalSyncMath.shouldBypassBitPerfectForDualStream(
            dualStreamActive = instrumentalPlayer != null,
        )
        val result = usbDacAudioHelper.applyMode(
            mode = currentOutputMode,
            inputSampleRateHz = inputSampleRateHz,
            inputChannelCount = inputChannelCount,
            inputPcmEncoding = inputPcmEncoding,
            forceAllowMixing = dualStreamActive,
        )
        val bitPerfectChanged = result.bitPerfectActive != lastUsbApplyResult.bitPerfectActive
        val preferredChanged = result.preferredUsbDevice?.id != lastUsbApplyResult.preferredUsbDevice?.id
        lastUsbApplyResult = result

        val player = rawPlayer
        if (player != null && preferredChanged) {
            player.setPreferredAudioDevice(result.preferredUsbDevice)
            instrumentalPlayer?.setPreferredAudioDevice(result.preferredUsbDevice)
        }
        if (bitPerfectChanged && player != null) {
            applyReplayGain(player)
            applyInstrumentalReplayGain()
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
            instrumentalActive = instrumentalPlayer != null,
            instrumentalInputSampleRateHz = instrumentalInputSampleRateHz,
            instrumentalInputChannelCount = instrumentalInputChannelCount,
            instrumentalInputPcmEncoding = instrumentalInputPcmEncoding,
            bitPerfectBypassedForInstrumental = lastUsbApplyResult.bitPerfectBypassedForInstrumental,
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

    @OptIn(UnstableApi::class)
    private fun buildInstrumentalExoPlayer(processor: FloatReplayGainAudioProcessor): ExoPlayer {
        val enableFloat = if (instrumentalForceStandardPcm) false else currentOutputMode.wantsFloatOutput
        val extensionMode = if (instrumentalForceSoftware || currentDecoderMode == AudioDecoderMode.SOFTWARE) {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        } else {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
        }
        // Match the primary player's float output pipeline (unless fallen back for compatibility)
        // and attach a dedicated ReplayGain processor so switching Original <-> Instrumental stays balanced.
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloat)
                    // Keep ExoPlayer's in-process SonicAudioProcessor active for smooth, pitch-preserving
                    // micro-speed PLL drift locking across all OEMs, float PCM, and USB/Bluetooth outputs.
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
            }
        }
            .setExtensionRendererMode(extensionMode)
            .setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 45_000,
                /* bufferForPlaybackMs = */ 750,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500,
            )
            .setBackBuffer(5_000, /* retainBackBufferFromKeyframe = */ false)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        return ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ false,
            )
            .build()
            .also { inst ->
                inst.volume = 0f
                inst.addListener(instrumentalPlayerListener)
                inst.addAnalyticsListener(instrumentalAnalyticsListener)
                lastUsbApplyResult.preferredUsbDevice?.let { usbDevice ->
                    inst.setPreferredAudioDevice(usbDevice)
                }
            }
    }

    private fun rebuildInstrumentalPlayerIfActive() {
        val uri = instrumentalUriString ?: return
        val offset = instrumentalOffsetMs
        val auditionMode = instrumentalAuditionMode
        val gainDb = instrumentalReplayGainDb
        val peak = instrumentalReplayGainPeak
        val forMediaId = instrumentalForMediaId
        cancelInstGate()
        instrumentalPlayer?.removeListener(instrumentalPlayerListener)
        instrumentalPlayer?.removeAnalyticsListener(instrumentalAnalyticsListener)
        instrumentalPlayer?.release()
        instrumentalPlayer = null
        instrumentalUriString = null
        configureInstrumental(
            uri = uri,
            offsetMs = offset,
            auditionMode = auditionMode,
            replayGainDb = gainDb,
            replayGainPeak = peak,
            forMediaId = forMediaId,
        )
    }

    private fun configureInstrumental(
        uri: String?,
        offsetMs: Long,
        auditionMode: InstrumentalAuditionMode,
        replayGainDb: Float? = null,
        replayGainPeak: Float? = null,
        forMediaId: String? = null,
    ) {
        val clampedOffset = InstrumentalSyncMath.clampOffsetMs(offsetMs)
        if (uri.isNullOrBlank()) {
            releaseInstrumentalPlayer()
            return
        }
        val resolvedMediaId = forMediaId ?: rawPlayer?.currentMediaItem?.let { mediaKeyOf(it) }?.takeIf { it.isNotBlank() }
        val prevMediaId = instrumentalForMediaId
        val uriChanged = uri != instrumentalUriString || instrumentalPlayer == null
        val mediaIdChanged = resolvedMediaId != null && prevMediaId != null && resolvedMediaId != prevMediaId
        val offsetChanged = clampedOffset != instrumentalOffsetMs
        val gainChanged = replayGainDb != instrumentalReplayGainDb || replayGainPeak != instrumentalReplayGainPeak
        instrumentalOffsetMs = clampedOffset
        instrumentalReplayGainDb = replayGainDb
        instrumentalReplayGainPeak = replayGainPeak
        instrumentalForMediaId = resolvedMediaId
        if (uriChanged) {
            instrumentalCrossfadeJob?.cancel()
            instrumentalSyncJob?.cancel()
            cancelInstGate()
            instrumentalPlayer?.removeListener(instrumentalPlayerListener)
            instrumentalPlayer?.removeAnalyticsListener(instrumentalAnalyticsListener)
            instrumentalPlayer?.release()
            instrumentalPlayer = null
            instrumentalInputSampleRateHz = 0
            instrumentalInputChannelCount = 0
            instrumentalInputPcmEncoding = C.ENCODING_INVALID
            resetInstrumentalServoState()
            instUnderrunCount = 0
            instUnderrunWindowStartMs = 0L
            if (instrumentalFallbackAttemptedUri != uri) {
                instrumentalForceSoftware = false
                instrumentalForceStandardPcm = false
            }
            instrumentalUriString = uri
            val instProcessor = FloatReplayGainAudioProcessor()
            instrumentalReplayGainProcessor = instProcessor
            val created = buildInstrumentalExoPlayer(instProcessor)
            instrumentalPlayer = created
            // Release exclusive bit-perfect mixer before preparing the second stream so
            // mismatched sample rates/bit depths mix safely on USB DACs.
            refreshAudioOutputRouteAndTelemetry()
            val main = rawPlayer
            val mainMatchesTrack = resolvedMediaId == null ||
                main?.currentMediaItem?.let { mediaKeyOf(it) } == resolvedMediaId
            val mainPos = if (mainMatchesTrack) main?.currentPosition?.coerceAtLeast(0L) ?: 0L else 0L
            val baseSpeed = main?.playbackParameters?.speed ?: 1f
            val mainPlaying = mainMatchesTrack && (main?.let {
                it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playbackState != Player.STATE_IDLE
            } ?: false)
            val mainActivelyAdvancing = mainMatchesTrack && main?.isPlaying == true
            val waitingForStart = InstrumentalSyncMath.shouldWaitForStart(mainPos, clampedOffset)
            val nowMs = SystemClock.elapsedRealtime()
            val initialPos = if (mainActivelyAdvancing && !waitingForStart) {
                val leadMs = InstrumentalSyncMath.computeOvershootSeekLeadMs(
                    measuredSeekLatencyMs = measuredInstSeekLatencyMs,
                    baseSpeed = baseSpeed,
                )
                InstrumentalSyncMath.computeTargetInstrumentalPositionMs(mainPos + leadMs, clampedOffset)
            } else {
                InstrumentalSyncMath.computeTargetInstrumentalPositionMs(mainPos, clampedOffset)
            }
            lastInstrumentalSeekWallMs = nowMs
            val prepared = runCatching {
                created.setMediaItem(MediaItem.fromUri(Uri.parse(uri)), initialPos)
                created.prepare()
            }.onFailure { err ->
                Log.w("YunmuMediaSession", "Failed to prepare instrumental URI $uri", err)
            }.isSuccess
            if (!prepared) {
                releaseInstrumentalPlayer()
                val host = PlaybackSessionHost.getInstance(applicationContext)
                host.forceResetInstrumentalToOriginal()
                host.toastMessage.tryEmit(getString(R.string.inst_toast_playback_failed))
                return
            }
            // Never mute Original while the instrumental player is still buffering!
            // Keep Original at full volume and crossfade in only once STATE_READY + gate lock arrive.
            instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
            instrumentalBlend = 0f
            mainTargetVolume = 1f
            instrumentalTargetVolume = 0f
            rawPlayer?.volume = 1f
            created.volume = 0f
            applyInstrumentalReplayGain()
            if (mainPlaying && !waitingForStart) {
                created.playWhenReady = false
                instSeekStartedWallMs = nowMs
                waitingForGateRelease = true
                instGateRetriesRemaining = 1
            } else {
                created.playWhenReady = false
            }
            startInstrumentalSyncLoop()
            if (auditionMode != InstrumentalAuditionMode.ORIGINAL) {
                setInstrumentalAuditionMode(auditionMode)
            }
        } else {
            if (gainChanged) {
                applyInstrumentalReplayGain()
            }
            if (offsetChanged || mediaIdChanged) {
                syncInstrumentalPlayback(forceSeek = true)
            }
            val targetBlend = InstrumentalSyncMath.targetBlendFor(auditionMode)
            val alreadyAtTargetBlend = abs(instrumentalBlend - targetBlend) <= 0.01f
            if (auditionMode != instrumentalAuditionMode || !alreadyAtTargetBlend) {
                setInstrumentalAuditionMode(auditionMode)
            }
        }
    }

    private fun setInstrumentalAuditionMode(mode: InstrumentalAuditionMode) {
        if (instrumentalPlayer == null) {
            instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
            instrumentalBlend = 0f
            mainTargetVolume = 1f
            instrumentalTargetVolume = 0f
            rawPlayer?.volume = 1f
            return
        }
        val targetBlend = InstrumentalSyncMath.targetBlendFor(mode)
        val alreadyAtTargetBlend = abs(instrumentalBlend - targetBlend) <= 0.01f
        if (mode == instrumentalAuditionMode && alreadyAtTargetBlend && instrumentalCrossfadeJob?.isActive != true) {
            return
        }
        val wasAudible = InstrumentalSyncMath.isInstrumentalAudible(instrumentalAuditionMode)
        val willBeAudible = InstrumentalSyncMath.isInstrumentalAudible(mode)
        instrumentalAuditionMode = mode
        val expectedMediaId = instrumentalForMediaId
        if (willBeAudible && !wasAudible) {
            // Immediately lock instrumental to exact base playback speed (bypassing Sonic completely)
            // so the audible instrumental stream plays pure and distortion-free.
            resetInstrumentalServoState()
            rawPlayer?.let { main ->
                instrumentalPlayer?.let { inst ->
                    applyInstrumentalSpeedIfChanged(
                        inst = inst,
                        targetSpeed = main.playbackParameters.speed,
                        targetPitch = main.playbackParameters.pitch,
                        forceImmediate = true,
                    )
                    val mainPos = main.currentPosition.coerceAtLeast(0L)
                    val waitingForStart = InstrumentalSyncMath.shouldWaitForStart(mainPos, instrumentalOffsetMs)
                    val instDuration = inst.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    val targetPos = InstrumentalSyncMath.computeTargetInstrumentalPositionMs(
                        mainPosMs = mainPos,
                        offsetMs = instrumentalOffsetMs,
                        instDurationMs = instDuration,
                    )
                    val pastEnd = instDuration > 0L && targetPos >= instDuration &&
                        InstrumentalSyncMath.computeRawInstrumentalPositionMs(mainPos, instrumentalOffsetMs) >= instDuration
                    val instReady = inst.playbackState == Player.STATE_READY
                    if (instReady && main.isPlaying && !waitingForStart && !pastEnd &&
                        !waitingForGateRelease && instGateJob?.isActive != true
                    ) {
                        val driftMs = targetPos - inst.currentPosition
                        when {
                            driftMs < -90L -> startInstGateWaiter(main, inst)
                            driftMs > 90L -> startLeadAndGateSeek(main, inst, extraMarginMs = 140L, retries = 1)
                            else -> syncInstrumentalPlayback(forceSeek = false)
                        }
                    } else {
                        syncInstrumentalPlayback(forceSeek = false)
                    }
                }
            }
        }
        instrumentalCrossfadeJob?.cancel()
        val startBlend = instrumentalBlend
        instrumentalCrossfadeJob = serviceScope.launch {
            if (willBeAudible) {
                // Never fade Original down while instrumental is buffering or lead-gating.
                val waitStart = SystemClock.elapsedRealtime()
                while (isActive && InstrumentalSyncMath.isInstrumentalAudible(instrumentalAuditionMode)) {
                    if (expectedMediaId != null && instrumentalForMediaId != expectedMediaId) {
                        return@launch
                    }
                    val inst = instrumentalPlayer ?: return@launch
                    val readyOrEnded = inst.playbackState == Player.STATE_READY ||
                        inst.playbackState == Player.STATE_ENDED
                    val mainPlaying = rawPlayer?.isPlaying == true
                    val gateSettled = !mainPlaying || (!waitingForGateRelease && instGateJob?.isActive != true)
                    if (readyOrEnded && gateSettled) {
                        break
                    }
                    if (SystemClock.elapsedRealtime() - waitStart >= 8_000L) {
                        // Still not ready after 8s: stay safely on Original instead of going silent.
                        cancelInstGate()
                        instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
                        val host = PlaybackSessionHost.getInstance(applicationContext)
                        host.forceResetInstrumentalToOriginal()
                        host.toastMessage.tryEmit(getString(R.string.inst_toast_playback_failed))
                        return@launch
                    }
                    delay(20L)
                }
            }
            val startWall = SystemClock.elapsedRealtime()
            val durationMs = InstrumentalSyncMath.CROSSFADE_DURATION_MS
            while (isActive) {
                if (willBeAudible && expectedMediaId != null && instrumentalForMediaId != expectedMediaId) {
                    return@launch
                }
                val elapsed = (SystemClock.elapsedRealtime() - startWall).coerceAtLeast(0L)
                val fraction = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val blend = startBlend + (targetBlend - startBlend) * fraction
                val (mVol, iVol) = InstrumentalSyncMath.computeCrossfadeVolumes(blend)
                instrumentalBlend = blend
                mainTargetVolume = mVol
                instrumentalTargetVolume = iVol
                rawPlayer?.volume = mVol
                instrumentalPlayer?.volume = iVol
                if (fraction >= 1f) break
                delay(12L)
            }
        }
    }

    private fun setInstrumentalOffset(offsetMs: Long) {
        instrumentalOffsetMs = InstrumentalSyncMath.clampOffsetMs(offsetMs)
        cancelInstGate()
        // Debounce rapid slider previews so ExoPlayer isn't hammered with back-to-back seeks.
        instrumentalOffsetSeekJob?.cancel()
        instrumentalOffsetSeekJob = serviceScope.launch {
            delay(120L)
            syncInstrumentalPlayback(forceSeek = true)
        }
    }

    private fun cancelInstGate() {
        instGateJob?.cancel()
        instGateJob = null
        waitingForGateRelease = false
        instGateRetriesRemaining = 0
    }

    private fun safeSeekInstrumental(inst: ExoPlayer, positionMs: Long) {
        if (inst.playbackState == Player.STATE_IDLE) return
        runCatching {
            inst.seekTo(positionMs.coerceAtLeast(0L))
        }.onFailure { err ->
            Log.w("YunmuMediaSession", "Ignoring instrumental seek failure at ${positionMs}ms", err)
        }
    }

    private fun startLeadAndGateSeek(
        main: ExoPlayer,
        inst: ExoPlayer,
        extraMarginMs: Long = 140L,
        retries: Int = 2,
    ) {
        instGateJob?.cancel()
        instGateJob = null
        val mainPos = main.currentPosition.coerceAtLeast(0L)
        val baseSpeed = main.playbackParameters.speed
        val basePitch = main.playbackParameters.pitch
        val instDuration = inst.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val leadMs = InstrumentalSyncMath.computeOvershootSeekLeadMs(
            measuredSeekLatencyMs = measuredInstSeekLatencyMs,
            baseSpeed = baseSpeed,
            extraMarginMs = extraMarginMs,
        )
        val overshootTarget = InstrumentalSyncMath.computeTargetInstrumentalPositionMs(
            mainPosMs = mainPos + leadMs,
            offsetMs = instrumentalOffsetMs,
            instDurationMs = instDuration,
        )
        val nowMs = SystemClock.elapsedRealtime()
        lastInstrumentalSeekWallMs = nowMs
        instSeekStartedWallMs = nowMs
        waitingForGateRelease = true
        instGateRetriesRemaining = retries
        resetInstrumentalServoState()
        applyInstrumentalSpeedIfChanged(inst, baseSpeed, basePitch, forceImmediate = true)
        inst.playWhenReady = false
        safeSeekInstrumental(inst, overshootTarget)
    }

    private fun handleInstGateReady() {
        val main = rawPlayer ?: run {
            cancelInstGate()
            return
        }
        val inst = instrumentalPlayer ?: run {
            cancelInstGate()
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (instSeekStartedWallMs > 0L) {
            val elapsed = (nowMs - instSeekStartedWallMs).coerceIn(40L, 600L)
            measuredInstSeekLatencyMs = ((measuredInstSeekLatencyMs * 0.7) + (elapsed * 0.3))
                .toLong()
                .coerceIn(40L, 600L)
        }
        waitingForGateRelease = false
        val mainPos = main.currentPosition.coerceAtLeast(0L)
        val mainPlaying = main.playWhenReady &&
            main.playbackState != Player.STATE_ENDED &&
            main.playbackState != Player.STATE_IDLE
        val waitingForStart = InstrumentalSyncMath.shouldWaitForStart(mainPos, instrumentalOffsetMs)
        val instDuration = inst.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val targetPos = InstrumentalSyncMath.computeTargetInstrumentalPositionMs(
            mainPosMs = mainPos,
            offsetMs = instrumentalOffsetMs,
            instDurationMs = instDuration,
        )
        val pastEnd = instDuration > 0L && targetPos >= instDuration &&
            InstrumentalSyncMath.computeRawInstrumentalPositionMs(mainPos, instrumentalOffsetMs) >= instDuration
        val driftMs = targetPos - inst.currentPosition
        Log.i(
            "YunmuMediaSession",
            "InstGateReady: mainPos=$mainPos instPos=${inst.currentPosition} driftMs=$driftMs offsetMs=$instrumentalOffsetMs seekLatencyMs=$measuredInstSeekLatencyMs retriesLeft=$instGateRetriesRemaining",
        )
        if (!mainPlaying || waitingForStart || pastEnd) {
            inst.playWhenReady = false
            return
        }
        when {
            driftMs < -8L -> startInstGateWaiter(main, inst)
            abs(driftMs) <= 45L -> {
                resetInstrumentalServoState()
                lastInstrumentalSeekWallMs = nowMs
                inst.playWhenReady = true
            }
            driftMs > 45L && instGateRetriesRemaining > 0 -> {
                startLeadAndGateSeek(
                    main = main,
                    inst = inst,
                    extraMarginMs = driftMs + 140L,
                    retries = instGateRetriesRemaining - 1,
                )
            }
            else -> {
                resetInstrumentalServoState()
                lastInstrumentalSeekWallMs = nowMs
                inst.playWhenReady = true
            }
        }
    }

    private fun startInstGateWaiter(main: ExoPlayer, inst: ExoPlayer) {
        instGateJob?.cancel()
        waitingForGateRelease = false
        inst.playWhenReady = false
        var activeWaitStartedWallMs = 0L
        instGateJob = serviceScope.launch {
            while (isActive) {
                if (rawPlayer !== main || instrumentalPlayer !== inst) break
                val mainPlayRequested = main.playWhenReady &&
                    main.playbackState != Player.STATE_ENDED &&
                    main.playbackState != Player.STATE_IDLE
                if (!mainPlayRequested) {
                    inst.playWhenReady = false
                    break
                }
                // Wait quietly without burning the timeout while main is still buffering.
                if (!main.isPlaying) {
                    activeWaitStartedWallMs = 0L
                    delay(16L)
                    continue
                }
                val nowMs = SystemClock.elapsedRealtime()
                if (activeWaitStartedWallMs == 0L) {
                    activeWaitStartedWallMs = nowMs
                }
                val mainPos = main.currentPosition.coerceAtLeast(0L)
                val instDuration = inst.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                val targetPos = InstrumentalSyncMath.computeTargetInstrumentalPositionMs(
                    mainPosMs = mainPos,
                    offsetMs = instrumentalOffsetMs,
                    instDurationMs = instDuration,
                )
                val driftMs = targetPos - inst.currentPosition
                if (driftMs >= -InstrumentalSyncMath.DRIFT_GATE_TOLERANCE_MS ||
                    nowMs - activeWaitStartedWallMs >= 2_000L
                ) {
                    resetInstrumentalServoState()
                    lastInstrumentalSeekWallMs = nowMs
                    inst.playWhenReady = true
                    Log.i(
                        "YunmuMediaSession",
                        "InstGateRelease: mainPos=$mainPos instPos=${inst.currentPosition} driftMs=$driftMs offsetMs=$instrumentalOffsetMs",
                    )
                    break
                }
                delay(8L)
            }
            instGateJob = null
        }
    }

    private fun resetInstrumentalServoState() {
        smoothedInstDriftMs = 0.0
        hasSmoothedInstDrift = false
        isInstServoCorrecting = false
        lastInstSpeedUpdateWallMs = 0L
    }

    private fun syncInstrumentalPlayback(forceSeek: Boolean) {
        val main = rawPlayer ?: return
        val inst = instrumentalPlayer ?: return
        val mainPos = main.currentPosition.coerceAtLeast(0L)
        val mainParams = main.playbackParameters
        val baseSpeed = mainParams.speed
        val basePitch = mainParams.pitch
        val mainPlaying = main.playWhenReady &&
            main.playbackState != Player.STATE_ENDED &&
            main.playbackState != Player.STATE_IDLE
        val waitingForStart = InstrumentalSyncMath.shouldWaitForStart(mainPos, instrumentalOffsetMs)
        val instDuration = inst.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val targetPos = InstrumentalSyncMath.computeTargetInstrumentalPositionMs(
            mainPosMs = mainPos,
            offsetMs = instrumentalOffsetMs,
            instDurationMs = instDuration,
        )
        val pastEnd = instDuration > 0L && targetPos >= instDuration &&
            InstrumentalSyncMath.computeRawInstrumentalPositionMs(mainPos, instrumentalOffsetMs) >= instDuration
        val isAudible = InstrumentalSyncMath.isInstrumentalAudible(instrumentalAuditionMode) ||
            instrumentalBlend > 0.01f

        if (waitingForStart) {
            cancelInstGate()
            if (inst.playWhenReady) {
                inst.playWhenReady = false
            }
            resetInstrumentalServoState()
            applyInstrumentalSpeedIfChanged(inst, baseSpeed, basePitch, forceImmediate = true)
            val nowMs = SystemClock.elapsedRealtime()
            if (InstrumentalSyncMath.shouldPerformInstrumentalSeek(
                    forceSeek = forceSeek,
                    isReady = inst.playbackState == Player.STATE_READY,
                    expectedPosMs = 0L,
                    actualPosMs = inst.currentPosition,
                    elapsedSinceLastSeekMs = nowMs - lastInstrumentalSeekWallMs,
                    isAudible = isAudible,
                    thresholdMs = 60L,
                )
            ) {
                lastInstrumentalSeekWallMs = nowMs
                safeSeekInstrumental(inst, 0L)
            }
            return
        }

        if (pastEnd) {
            cancelInstGate()
            if (inst.playWhenReady) {
                inst.playWhenReady = false
            }
            resetInstrumentalServoState()
            applyInstrumentalSpeedIfChanged(inst, baseSpeed, basePitch, forceImmediate = true)
            return
        }

        if (!forceSeek && (waitingForGateRelease || instGateJob?.isActive == true)) {
            if (!mainPlaying) {
                cancelInstGate()
                if (inst.playWhenReady) {
                    inst.playWhenReady = false
                }
            }
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        val instReady = inst.playbackState == Player.STATE_READY
        val didSeek = InstrumentalSyncMath.shouldPerformInstrumentalSeek(
            forceSeek = forceSeek,
            isReady = instReady,
            expectedPosMs = targetPos,
            actualPosMs = inst.currentPosition,
            elapsedSinceLastSeekMs = nowMs - lastInstrumentalSeekWallMs,
            isAudible = isAudible,
        )
        if (didSeek) {
            if (mainPlaying) {
                startLeadAndGateSeek(main, inst, extraMarginMs = 140L, retries = 2)
                return
            } else {
                cancelInstGate()
                lastInstrumentalSeekWallMs = nowMs
                resetInstrumentalServoState()
                applyInstrumentalSpeedIfChanged(inst, baseSpeed, basePitch, forceImmediate = true)
                safeSeekInstrumental(inst, targetPos)
            }
        } else if (main.isPlaying && inst.isPlaying && instReady) {
            val rawDriftMsLong = targetPos - inst.currentPosition
            // Smooth raw drift with an EMA filter to ignore Android AudioTrack HAL burst jitter (±25–40 ms).
            val rawDriftMs = rawDriftMsLong.toDouble()
            smoothedInstDriftMs = if (!hasSmoothedInstDrift) {
                hasSmoothedInstDrift = true
                rawDriftMs
            } else {
                smoothedInstDriftMs + 0.25 * (rawDriftMs - smoothedInstDriftMs)
            }
            // Never hard-pause an audible stream for minor jitter — that causes choppy dropouts.
            // Only gate-pause audible streams on sustained severe drift past the seek cooldown.
            val aheadGateThreshold = if (isAudible) {
                -InstrumentalSyncMath.DRIFT_HARD_SEEK_MS.toDouble()
            } else {
                -60.0
            }
            val aheadGateCooldown = if (isAudible) {
                InstrumentalSyncMath.INSTRUMENTAL_SEEK_COOLDOWN_MS
            } else {
                1_000L
            }
            if (smoothedInstDriftMs <= aheadGateThreshold && nowMs - lastInstrumentalSeekWallMs >= aheadGateCooldown) {
                startInstGateWaiter(main, inst)
                return
            }
            val servoSpeed = InstrumentalSyncMath.computeDriftCorrectionSpeed(
                baseSpeed = baseSpeed,
                expectedPosMs = inst.currentPosition + smoothedInstDriftMs.toLong(),
                actualPosMs = inst.currentPosition,
                isAudible = isAudible,
                currentlyCorrecting = isInstServoCorrecting,
            )
            val returningToBase = abs(servoSpeed - baseSpeed) < 0.001f
            isInstServoCorrecting = !returningToBase
            applyInstrumentalSpeedIfChanged(
                inst = inst,
                targetSpeed = servoSpeed,
                targetPitch = basePitch,
                forceImmediate = returningToBase,
            )
        } else {
            resetInstrumentalServoState()
            applyInstrumentalSpeedIfChanged(inst, baseSpeed, basePitch, forceImmediate = true)
        }
        if (inst.playWhenReady != mainPlaying) {
            inst.playWhenReady = mainPlaying
        }
    }

    private fun applyInstrumentalSpeedIfChanged(
        inst: ExoPlayer,
        targetSpeed: Float,
        targetPitch: Float,
        forceImmediate: Boolean,
    ) {
        val current = inst.playbackParameters
        val speedDelta = abs(current.speed - targetSpeed)
        val pitchChanged = abs(current.pitch - targetPitch) >= 0.002f
        val nowMs = SystemClock.elapsedRealtime()
        if (pitchChanged || (forceImmediate && speedDelta >= 0.0005f)) {
            lastInstSpeedUpdateWallMs = nowMs
            inst.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
        } else if (
            speedDelta >= InstrumentalSyncMath.SPEED_UPDATE_MIN_DELTA &&
            nowMs - lastInstSpeedUpdateWallMs >= InstrumentalSyncMath.SPEED_UPDATE_COOLDOWN_MS
        ) {
            lastInstSpeedUpdateWallMs = nowMs
            inst.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
        }
    }

    private fun startInstrumentalSyncLoop() {
        instrumentalSyncJob?.cancel()
        instrumentalSyncJob = serviceScope.launch {
            while (isActive) {
                val main = rawPlayer
                val inst = instrumentalPlayer
                if (main == null || inst == null) break
                syncInstrumentalPlayback(forceSeek = false)
                val waitingNow = InstrumentalSyncMath.shouldWaitForStart(
                    main.currentPosition.coerceAtLeast(0L),
                    instrumentalOffsetMs,
                )
                delay(
                    when {
                        waitingNow -> 80L
                        isInstServoCorrecting -> 300L
                        else -> 450L
                    }
                )
            }
        }
    }

    private fun releaseInstrumentalPlayer() {
        val hadInstrumental = instrumentalPlayer != null
        instrumentalSyncJob?.cancel()
        instrumentalSyncJob = null
        instrumentalCrossfadeJob?.cancel()
        instrumentalCrossfadeJob = null
        instrumentalOffsetSeekJob?.cancel()
        instrumentalOffsetSeekJob = null
        cancelInstGate()
        instrumentalPlayer?.removeListener(instrumentalPlayerListener)
        instrumentalPlayer?.removeAnalyticsListener(instrumentalAnalyticsListener)
        instrumentalPlayer?.release()
        instrumentalPlayer = null
        instrumentalUriString = null
        instrumentalForMediaId = null
        instrumentalOffsetMs = 0L
        instrumentalAuditionMode = InstrumentalAuditionMode.ORIGINAL
        instrumentalBlend = 0f
        instrumentalReplayGainDb = null
        instrumentalReplayGainPeak = null
        instrumentalEffectiveGainDb = 0f
        lastInstrumentalSeekWallMs = 0L
        instSeekStartedWallMs = 0L
        resetInstrumentalServoState()
        instUnderrunCount = 0
        instUnderrunWindowStartMs = 0L
        instrumentalFallbackAttemptedUri = null
        instrumentalForceSoftware = false
        instrumentalForceStandardPcm = false
        instrumentalInputSampleRateHz = 0
        instrumentalInputChannelCount = 0
        instrumentalInputPcmEncoding = C.ENCODING_INVALID
        mainTargetVolume = 1f
        instrumentalTargetVolume = 0f
        rawPlayer?.volume = 1f
        if (hadInstrumental) {
            // Re-engage USB DAC bit-perfect mode if applicable now that only one stream plays.
            refreshAudioOutputRouteAndTelemetry()
        }
    }

    private fun handleClosePlayer() {
        releaseInstrumentalPlayer()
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
        releaseInstrumentalPlayer()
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
