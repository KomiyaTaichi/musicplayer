package com.example.playback

import android.app.Application
import android.content.Context
import com.example.R
import com.example.data.AppDatabase
import com.example.data.AppLanguageManager
import com.example.data.LaunchRecoveryResult
import com.example.data.PlayerStateCheckpoint
import com.example.data.PlayerStateCheckpointStore
import com.example.data.RecoveryMode
import com.example.data.StylePreferencesRepository
import com.example.data.TrackRepository
import com.example.lyricon.LyriconBridge
import com.example.model.AudioDecoderMode
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputDevice
import com.example.model.AudioOutputTelemetry
import com.example.model.LibraryCatalog
import com.example.model.LibraryGroups
import com.example.model.LibrarySortOption
import com.example.model.LyricGap
import com.example.model.LyricLine
import com.example.model.LyricStyleConfig
import com.example.model.PlaybackMode
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.model.TtmlDocument
import com.example.model.TtmlParseResult
import com.example.parser.LyricFormatParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Process-scoped playback, queue, and Lyricon coordinator.
 * Keeps [AudioPlaybackController] and [LyriconBridge] alive across Activity/ViewModel
 * teardown while [YunmuMediaSessionService] continues playing in the background so:
 * - Status-bar lyrics never vanish when leaving the player UI.
 * - Track auto-advance, notification Previous/Next, and loop/shuffle modes continue working
 *   after the current song finishes in the background.
 * - Startup recovery and cold-start auto-scan flags survive Activity recreation.
 */
class PlaybackSessionHost private constructor(appContext: Context) {

    val applicationContext: Context = appContext.applicationContext
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: AppDatabase = AppDatabase.getInstance(applicationContext)
    val trackRepository: TrackRepository = TrackRepository(database.trackDao())
    val styleRepository: StylePreferencesRepository = StylePreferencesRepository(applicationContext)
    val checkpointStore: PlayerStateCheckpointStore = PlayerStateCheckpointStore(applicationContext)

    val launchRecovery: LaunchRecoveryResult = checkpointStore.beginLaunchAndEvaluateRecovery()
    val initialCheckpoint: PlayerStateCheckpoint = launchRecovery.checkpoint

    val lyriconBridge: LyriconBridge = LyriconBridge(applicationContext)
    val queueController: PlaybackQueueController = PlaybackQueueController()
    val audioOutputMonitor: AudioOutputDeviceMonitor = AudioOutputDeviceMonitor(applicationContext)

    val activeAudioOutput: StateFlow<AudioOutputDevice> = audioOutputMonitor.activeDevice
    val connectedAudioOutputs: StateFlow<List<AudioOutputDevice>> = audioOutputMonitor.connectedDevices
    val audioOutputTelemetry: MutableStateFlow<AudioOutputTelemetry> = MutableStateFlow(AudioOutputTelemetry())
    val deviceLyricOffsets: StateFlow<List<AudioDeviceOffsetProfile>> =
        styleRepository.deviceLyricOffsetsFlow.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )
    val activeDeviceLyricOffsetMs: StateFlow<Long> = combine(
        activeAudioOutput,
        deviceLyricOffsets,
    ) { active, profiles ->
        profiles.firstOrNull { it.key == active.key }?.offsetMs ?: 0L
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = 0L,
    )

    val toastMessage: MutableSharedFlow<String> = MutableSharedFlow(extraBufferCapacity = 4)

    val rawTracks: StateFlow<List<TrackItem>> = trackRepository.tracks.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val sortOption: StateFlow<LibrarySortOption> = styleRepository.sortOptionFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = LibrarySortOption(),
    )

    val tracks: StateFlow<List<TrackItem>> = combine(rawTracks, sortOption) { list, option ->
        val merged = TrackDeduplicator.deduplicateAndMerge(list).mergedTracks
        TrackSorter.sortTracks(merged, option)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val libraryGroups: StateFlow<LibraryGroups> = tracks
        .map { LibraryCatalog.buildGroups(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = LibraryGroups(),
        )

    val authorizedFolderUris: StateFlow<Set<String>> = styleRepository.authorizedFolderUrisFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptySet(),
    )

    val queueSnapshotIds: MutableStateFlow<List<String>?> = MutableStateFlow(null)
    val removedFromQueueIds: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())
    val restrictQueueToCustomOrder: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val albumSequentialOverride: MutableStateFlow<Boolean> = MutableStateFlow(false)

    val playbackQueue: StateFlow<List<TrackItem>> = combine(
        tracks,
        queueSnapshotIds,
        removedFromQueueIds,
    ) { libraryTracks, snapshotIds, removedIds ->
        val filtered = if (removedIds.isEmpty()) libraryTracks else libraryTracks.filter { it.id !in removedIds }
        if (snapshotIds == null) {
            filtered
        } else {
            val byId = filtered.associateBy { it.id }
            snapshotIds.mapNotNull { byId[it] }
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    val playbackMode: StateFlow<PlaybackMode> = combine(
        styleRepository.playbackModeFlow,
        albumSequentialOverride,
    ) { saved, overrideSequential ->
        if (overrideSequential) PlaybackMode.SEQUENTIAL else saved
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = PlaybackMode.LIST_LOOP,
    )

    val currentTrackId: MutableStateFlow<String?> = MutableStateFlow(initialCheckpoint.trackId)

    @Volatile
    private var lastResolvedCurrentTrack: TrackItem? = null

    val currentTrack: StateFlow<TrackItem?> = combine(tracks, currentTrackId) { list, id ->
        val resolved = if (id == null) {
            null
        } else {
            list.firstOrNull { it.id == id }
                ?: lastResolvedCurrentTrack?.let { prev ->
                    val prevPath = TrackDeduplicator.canonicalPathOf(prev)
                    val prevUri = prev.audioUri?.takeIf { it.isNotBlank() }
                    when {
                        prevPath != null -> list.firstOrNull { TrackDeduplicator.canonicalPathOf(it) == prevPath }
                        prevUri != null -> list.firstOrNull { it.audioUri == prevUri }
                        else -> null
                    }
                }
                ?: lastResolvedCurrentTrack?.takeIf { it.id == id }
        }
        lastResolvedCurrentTrack = resolved
        resolved
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = null,
    )

    val currentDocument: MutableStateFlow<TtmlDocument?> = MutableStateFlow(null)
    val styleConfig: MutableStateFlow<LyricStyleConfig> = MutableStateFlow(LyricStyleConfig())

    @Volatile
    var loadedTrackKey: String? = null
    @Volatile
    var failedParseTrackKey: String? = null
    @Volatile
    var loadedTrackMetaKey: String? = null
    @Volatile
    var loadedTrackDurationMs: Long = 0L
    @Volatile
    var loadedTrackCanonicalPath: String? = null
    @Volatile
    var pendingRestoreTrackId: String? = initialCheckpoint.trackId
    @Volatile
    var pendingRestorePositionMs: Long = initialCheckpoint.positionMs
    @Volatile
    var lastDestinationName: String = initialCheckpoint.destination
    @Volatile
    var lastShowingLyrics: Boolean = initialCheckpoint.showingLyrics
    @Volatile
    var lastShowMvMode: Boolean = initialCheckpoint.showMvMode
    @Volatile
    var hasAttemptedAutoMediaStoreScan: Boolean = false
    @Volatile
    var didRunInitialDedup: Boolean = false
    @Volatile
    var recoveryNoticeConsumed: Boolean = false

    private var lastPeriodicSaveMs: Long = 0L
    private var uiAttachCount: Int = 0
    private var onBackgroundTrackSelected: ((TrackItem) -> Unit)? = null

    val isInstrumentalMode: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val instrumentalAuditionMode: MutableStateFlow<InstrumentalAuditionMode> =
        MutableStateFlow(InstrumentalAuditionMode.ORIGINAL)
    private var lastCommittedOffsetTrackId: String? = null
    private var lastCommittedOffsetMs: Long? = null
    private var instrumentalOffsetPersistJob: Job? = null

    val playbackController: AudioPlaybackController = AudioPlaybackController(
        context = applicationContext,
        scope = scope,
        onTrackEnded = { handleTrackEnded() },
        onSkipPrevious = { skipPrevious() },
        onSkipNext = { skipNext() },
        onPlayerClosed = {
            lyriconBridge.onStopped()
            saveCheckpointSync(positionOverrideMs = 0L)
        },
        onDecoderFallbackToSoftware = {
            toastMessage.tryEmit(
                AppLanguageManager.wrapContext(applicationContext).getString(R.string.decoder_fallback_to_software)
            )
        },
        onDecoderFallbackSucceeded = { mediaId, decoderMode ->
            handleDecoderFallbackSucceeded(mediaId, decoderMode)
        },
        onAutoAdvancedToTrack = { nextMediaId ->
            handleAutoAdvancedToTrack(nextMediaId)
        },
    )

    private var styleLoadedJob: Job? = null
    private var ttmlParseJob: Job? = null
    @Volatile
    private var pendingParseTrackKey: String? = null

    init {
        scope.launch {
            trackRepository.clearLegacyDemoTracks()
        }
        scope.launch {
            tracks.collect { list ->
                if (queueSnapshotIds.value == null && list.isNotEmpty()) {
                    queueSnapshotIds.value = list.map { it.id }
                }
            }
        }
        styleLoadedJob = scope.launch {
            if (launchRecovery.mode != RecoveryMode.NORMAL_RESUME) {
                val restoredStyle = if (launchRecovery.mode == RecoveryMode.SAFE_RESET) {
                    LyricStyleConfig()
                } else {
                    val persistedBase = styleRepository.styleConfigFlow.first()
                    initialCheckpoint.applyStyleOverrides(persistedBase)
                }
                styleConfig.value = restoredStyle
                styleRepository.save(restoredStyle)
            } else {
                val persisted = styleRepository.styleConfigFlow.first()
                styleConfig.value = persisted
            }
        }

        // Keep Lyricon initialized and re-synced whenever relevant settings change
        scope.launch {
            styleConfig
                .distinctUntilChangedBy { cfg ->
                    listOf(
                        cfg.lyriconEnabled,
                        cfg.lyriconPushRuby,
                        cfg.lyriconPushTranslation,
                        cfg.lyriconWordByWord,
                        cfg.showRomanization,
                    )
                }
                .collect { cfg ->
                    lyriconBridge.initialize(cfg.lyriconEnabled)
                    currentTrack.value?.let { track ->
                        lyriconBridge.syncSong(track, currentDocument.value, cfg)
                    }
                }
        }

        // Push live playback & Lyricon updates independently of Activity/ViewModel lifetime
        scope.launch {
            val effectivePlayingFlow = combine(
                playbackController.isPlaying,
                playbackController.isBufferingToPlay,
            ) { playing, bufferingToPlay ->
                playing || bufferingToPlay
            }.distinctUntilChanged()

            combine(
                effectivePlayingFlow,
                playbackController.positionMs,
                currentDocument,
                styleConfig,
                activeDeviceLyricOffsetMs,
            ) { playing, pos, doc, cfg, deviceOffsetMs ->
                val effectiveOffset = AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
                    baseOffsetMs = cfg.lyricOffsetMs,
                    deviceOffsetMs = deviceOffsetMs,
                )
                val adjusted = (pos + effectiveOffset).coerceAtLeast(0L)
                val idx = doc?.findActiveLineIndex(adjusted) ?: -1
                val activeGap = doc?.findActiveGap(adjusted)
                val activeLine = if (activeGap == null && idx >= 0) doc?.lines?.getOrNull(idx) else null
                PlaybackSyncSnapshot(playing, pos, adjusted, effectiveOffset, activeLine, activeGap, cfg)
            }.collect { snap ->
                val activeTrack = currentTrack.value
                if (snap.isPlaying && snap.config.lyriconEnabled) {
                    val hasDocLines = currentDocument.value?.lines?.isNotEmpty() == true
                    if (!lyriconBridge.hasSyncedSong() || (!lyriconBridge.hasSyncedLyrics() && hasDocLines)) {
                        activeTrack?.let { track ->
                            lyriconBridge.syncSong(track, currentDocument.value, snap.config)
                        }
                    }
                }
                lyriconBridge.syncPlayback(
                    isPlaying = snap.isPlaying,
                    positionMs = snap.adjustedPositionMs,
                    activeLine = snap.activeLine,
                    activeGap = snap.activeGap,
                    config = snap.config,
                    effectiveOffsetMs = snap.effectiveOffsetMs,
                    trackTitle = activeTrack?.title.orEmpty(),
                )
                if (playbackController.isPlaying.value) {
                    val now = System.currentTimeMillis()
                    if (now - lastPeriodicSaveMs >= 2000L) {
                        lastPeriodicSaveMs = now
                        checkpointStore.saveCurrentCheckpointAsync(
                            buildCurrentCheckpoint(positionOverrideMs = snap.positionMs)
                        )
                    }
                }
            }
        }

        // Keep ExoPlayer pre-buffered with the upcoming track whenever queue, track, or mode changes.
        scope.launch {
            combine(
                currentTrackId,
                playbackQueue,
                playbackMode,
                albumSequentialOverride,
            ) { activeId, _, _, _ -> activeId }
                .collect { activeId ->
                    refreshPreloadedNextTrack(activeId)
                }
        }

        // Keep the lazy companion instrumental player synchronized with the active track.
        scope.launch {
            var lastObservedTrackId: String? = null
            currentTrack
                .map { track ->
                    Triple(
                        track?.id,
                        track?.instrumentalUri?.takeIf { it.isNotBlank() },
                        track?.instrumentalOffsetMs ?: 0L,
                    )
                }
                .distinctUntilChanged()
                .collect { (trackId, uri, offsetMs) ->
                    val trackChanged = lastObservedTrackId != null && trackId != lastObservedTrackId
                    lastObservedTrackId = trackId
                    if (trackChanged && instrumentalAuditionMode.value == InstrumentalAuditionMode.BOTH) {
                        instrumentalAuditionMode.value = if (isInstrumentalMode.value) {
                            InstrumentalAuditionMode.INSTRUMENTAL
                        } else {
                            InstrumentalAuditionMode.ORIGINAL
                        }
                    }
                    val effectiveMode = if (uri == null) {
                        InstrumentalAuditionMode.ORIGINAL
                    } else {
                        instrumentalAuditionMode.value
                    }
                    if (uri == null) {
                        if (isInstrumentalMode.value) isInstrumentalMode.value = false
                        if (instrumentalAuditionMode.value != InstrumentalAuditionMode.ORIGINAL) {
                            instrumentalAuditionMode.value = InstrumentalAuditionMode.ORIGINAL
                        }
                    }
                    val pendingOffset = if (trackId != null && trackId == lastCommittedOffsetTrackId) {
                        lastCommittedOffsetMs
                    } else {
                        null
                    }
                    val effectiveOffsetMs = if (pendingOffset != null) {
                        if (offsetMs == pendingOffset) {
                            lastCommittedOffsetTrackId = null
                            lastCommittedOffsetMs = null
                        }
                        pendingOffset
                    } else {
                        offsetMs
                    }
                    val (instGainDb, instPeak) = resolveInstrumentalReplayGain(uri)
                    playbackController.sendInstrumentalState(
                        uri = uri,
                        offsetMs = effectiveOffsetMs,
                        auditionMode = effectiveMode,
                        replayGainDb = instGainDb,
                        replayGainPeak = instPeak,
                        forMediaId = trackId,
                    )
                }
        }
    }

    fun attachUi(onTrackSelected: (TrackItem) -> Unit) {
        synchronized(lock) {
            uiAttachCount += 1
            onBackgroundTrackSelected = onTrackSelected
        }
    }

    fun detachUi() {
        synchronized(lock) {
            uiAttachCount = (uiAttachCount - 1).coerceAtLeast(0)
            if (uiAttachCount == 0) {
                onBackgroundTrackSelected = null
            }
        }
    }

    fun adjustedLyriconPositionMs(rawPositionMs: Long): Long {
        val effectiveOffset = AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
            baseOffsetMs = styleConfig.value.lyricOffsetMs,
            deviceOffsetMs = activeDeviceLyricOffsetMs.value,
        )
        return (rawPositionMs + effectiveOffset).coerceAtLeast(0L)
    }

    fun currentEffectivePlaybackMode(): PlaybackMode =
        if (albumSequentialOverride.value) PlaybackMode.SEQUENTIAL else playbackMode.value

    fun handleTrackEnded() {
        val list = playbackQueue.value
        if (list.isEmpty()) return
        val mode = currentEffectivePlaybackMode()
        val next = queueController.nextTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id ?: currentTrackId.value,
            mode = mode,
            fromTrackEnded = true,
        )
        if (next != null) {
            if (mode == PlaybackMode.SINGLE_LOOP && next.id == (currentTrack.value?.id ?: currentTrackId.value)) {
                playbackController.seekTo(0L)
                lyriconBridge.onSeek(adjustedLyriconPositionMs(0L))
                playbackController.play()
                saveCheckpointAsync(positionOverrideMs = 0L)
            } else {
                selectTrackInternal(next, autoPlay = true)
            }
        } else {
            playbackController.pause()
            saveCheckpointSync()
        }
    }

    fun skipNext() {
        val list = playbackQueue.value
        if (list.isEmpty()) return
        val next = queueController.nextTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id ?: currentTrackId.value,
            mode = currentEffectivePlaybackMode(),
            fromTrackEnded = false,
        ) ?: return
        selectTrackInternal(next, autoPlay = true)
    }

    fun skipPrevious() {
        val list = playbackQueue.value
        if (list.isEmpty()) return
        if (playbackController.positionMs.value > 3500L) {
            playbackController.seekTo(0L)
            lyriconBridge.onSeek(adjustedLyriconPositionMs(0L))
            saveCheckpointAsync(positionOverrideMs = 0L)
            return
        }
        val prev = queueController.previousTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id ?: currentTrackId.value,
            mode = currentEffectivePlaybackMode(),
        ) ?: return
        selectTrackInternal(prev, autoPlay = true)
    }

    fun selectTrackInternal(track: TrackItem, autoPlay: Boolean = true): TrackItem {
        val latestTrack = rawTracks.value.firstOrNull { it.id == track.id } ?: track
        if (latestTrack.id in removedFromQueueIds.value) {
            removedFromQueueIds.value = removedFromQueueIds.value - latestTrack.id
        }
        pendingRestoreTrackId = null
        pendingRestorePositionMs = 0L
        val trackKey = "${latestTrack.id}|${latestTrack.ttmlXml.hashCode()}"
        currentTrackId.value = latestTrack.id
        loadedTrackKey = trackKey
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(latestTrack)
        val playbackTrack = effectiveTrackForPlayback(latestTrack)
        if (playbackTrack.instrumentalUri.isNullOrBlank()) {
            forceResetInstrumentalToOriginal()
        } else if (instrumentalAuditionMode.value == InstrumentalAuditionMode.BOTH) {
            instrumentalAuditionMode.value = if (isInstrumentalMode.value) {
                InstrumentalAuditionMode.INSTRUMENTAL
            } else {
                InstrumentalAuditionMode.ORIGINAL
            }
        }
        loadedTrackDurationMs = playbackTrack.durationMs
        playbackController.loadTrack(playbackTrack, autoPlay = autoPlay)
        refreshPreloadedNextTrack(playbackTrack.id)
        parseAndPublishTtmlAsync(playbackTrack, trackKey)
        saveCheckpointAsync(trackIdOverride = playbackTrack.id, positionOverrideMs = 0L)
        onBackgroundTrackSelected?.invoke(playbackTrack)
        return playbackTrack
    }

    private fun refreshPreloadedNextTrack(activeTrackId: String? = currentTrack.value?.id ?: currentTrackId.value) {
        val list = playbackQueue.value
        if (activeTrackId == null || list.isEmpty()) {
            playbackController.updatePreloadedNextTrack(null)
            return
        }
        val next = queueController.peekNextTrack(
            tracks = list,
            currentTrackId = activeTrackId,
            mode = currentEffectivePlaybackMode(),
        )
        val effectiveNext = next?.let { effectiveTrackForPlayback(it) }
        playbackController.updatePreloadedNextTrack(effectiveNext)
    }

    private fun handleAutoAdvancedToTrack(nextMediaId: String) {
        val previousId = currentTrackId.value
        val matched = rawTracks.value.firstOrNull { it.id == nextMediaId }
            ?: playbackQueue.value.firstOrNull { it.id == nextMediaId }
            ?: return
        queueController.consumePreloadedNext(previousId, matched.id)
        if (matched.id in removedFromQueueIds.value) {
            removedFromQueueIds.value = removedFromQueueIds.value - matched.id
        }
        pendingRestoreTrackId = null
        pendingRestorePositionMs = 0L
        val trackKey = "${matched.id}|${matched.ttmlXml.hashCode()}"
        currentTrackId.value = matched.id
        loadedTrackKey = trackKey
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(matched)
        val playbackTrack = effectiveTrackForPlayback(matched)
        if (playbackTrack.instrumentalUri.isNullOrBlank()) {
            forceResetInstrumentalToOriginal()
        } else if (instrumentalAuditionMode.value == InstrumentalAuditionMode.BOTH) {
            instrumentalAuditionMode.value = if (isInstrumentalMode.value) {
                InstrumentalAuditionMode.INSTRUMENTAL
            } else {
                InstrumentalAuditionMode.ORIGINAL
            }
        }
        loadedTrackDurationMs = playbackTrack.durationMs
        parseAndPublishTtmlAsync(playbackTrack, trackKey)
        saveCheckpointAsync(trackIdOverride = playbackTrack.id, positionOverrideMs = 0L)
        onBackgroundTrackSelected?.invoke(playbackTrack)
        refreshPreloadedNextTrack(playbackTrack.id)
    }

    fun isParsingTtmlFor(trackKey: String): Boolean = pendingParseTrackKey == trackKey

    private fun parseAndPublishTtmlAsync(playbackTrack: TrackItem, trackKey: String) {
        ttmlParseJob?.cancel()
        ttmlParseJob = null
        pendingParseTrackKey = null
        val rawXml = playbackTrack.ttmlXml
        if (rawXml.isNullOrBlank()) {
            failedParseTrackKey = null
            if (currentDocument.value != null) {
                currentDocument.value = null
            }
            lyriconBridge.syncSong(
                track = playbackTrack,
                document = null,
                config = styleConfig.value,
                forceImmediatePush = true,
            )
            return
        }

        // Clear the previous song's document and reset Lyricon immediately so old lyrics never linger
        // while the new track's TTML XML parses off the main thread.
        if (currentDocument.value != null) {
            currentDocument.value = null
        }
        lyriconBridge.syncSong(
            track = playbackTrack,
            document = null,
            config = styleConfig.value,
            forceImmediatePush = true,
        )

        val fallbackDurationMs = playbackTrack.durationMs
        pendingParseTrackKey = trackKey
        ttmlParseJob = scope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    LyricFormatParser.parse(rawXml, fallbackDurationMs)
                }
            } finally {
                if (pendingParseTrackKey == trackKey) {
                    pendingParseTrackKey = null
                }
            }
            if (loadedTrackKey != trackKey) return@launch
            when (result) {
                is TtmlParseResult.Success -> {
                    failedParseTrackKey = null
                    if (currentDocument.value != result.document) {
                        currentDocument.value = result.document
                    }
                    val latestTrack = rawTracks.value.firstOrNull { it.id == playbackTrack.id } ?: playbackTrack
                    lyriconBridge.syncSong(
                        track = latestTrack,
                        document = result.document,
                        config = styleConfig.value,
                        forceImmediatePush = playbackController.positionMs.value <= 200L,
                    )
                }
                is TtmlParseResult.Error -> {
                    failedParseTrackKey = trackKey
                    if (currentDocument.value != null) {
                        currentDocument.value = null
                    }
                    toastMessage.tryEmit(result.message)
                }
            }
        }
    }

    fun setInstrumentalMode(enabled: Boolean) {
        val hasLink = !currentTrack.value?.instrumentalUri.isNullOrBlank()
        val target = enabled && hasLink
        val targetMode = if (target) {
            InstrumentalAuditionMode.INSTRUMENTAL
        } else {
            InstrumentalAuditionMode.ORIGINAL
        }
        isInstrumentalMode.value = target
        instrumentalAuditionMode.value = targetMode
        playbackController.sendInstrumentalAuditionMode(targetMode)
    }

    fun setInstrumentalAuditionMode(mode: InstrumentalAuditionMode) {
        val hasLink = !currentTrack.value?.instrumentalUri.isNullOrBlank()
        val effectiveMode = if (hasLink) mode else InstrumentalAuditionMode.ORIGINAL
        instrumentalAuditionMode.value = effectiveMode
        if (effectiveMode != InstrumentalAuditionMode.BOTH) {
            isInstrumentalMode.value = effectiveMode == InstrumentalAuditionMode.INSTRUMENTAL
        }
        playbackController.sendInstrumentalAuditionMode(effectiveMode)
    }

    fun exitInstrumentalBothMode() {
        if (instrumentalAuditionMode.value == InstrumentalAuditionMode.BOTH) {
            val restore = if (isInstrumentalMode.value) {
                InstrumentalAuditionMode.INSTRUMENTAL
            } else {
                InstrumentalAuditionMode.ORIGINAL
            }
            instrumentalAuditionMode.value = restore
            playbackController.sendInstrumentalAuditionMode(restore)
        }
    }

    fun forceResetInstrumentalToOriginal() {
        isInstrumentalMode.value = false
        instrumentalAuditionMode.value = InstrumentalAuditionMode.ORIGINAL
    }

    fun toggleInstrumentalMode() {
        setInstrumentalMode(!isInstrumentalMode.value)
    }

    fun previewInstrumentalOffset(offsetMs: Long) {
        playbackController.sendInstrumentalOffset(InstrumentalSyncMath.clampOffsetMs(offsetMs))
    }

    private fun resolveInstrumentalReplayGain(uri: String?): Pair<Float?, Float?> {
        if (uri.isNullOrBlank()) return null to null
        val matched = rawTracks.value.firstOrNull { it.audioUri == uri } ?: return null to null
        return matched.replayGainDb to matched.replayGainPeak
    }

    fun linkInstrumental(trackId: String, uri: String, title: String, offsetMs: Long = 0L) {
        val clamped = InstrumentalSyncMath.clampOffsetMs(offsetMs)
        if (trackId == lastCommittedOffsetTrackId) {
            instrumentalOffsetPersistJob?.cancel()
            instrumentalOffsetPersistJob = null
            lastCommittedOffsetTrackId = null
            lastCommittedOffsetMs = null
        }
        scope.launch {
            trackRepository.updateInstrumentalLink(trackId, uri, title, clamped)
        }
        if (currentTrack.value?.id == trackId) {
            val (instGainDb, instPeak) = resolveInstrumentalReplayGain(uri)
            playbackController.sendInstrumentalState(
                uri = uri,
                offsetMs = clamped,
                auditionMode = instrumentalAuditionMode.value,
                replayGainDb = instGainDb,
                replayGainPeak = instPeak,
                forMediaId = trackId,
            )
        }
    }

    fun unlinkInstrumental(trackId: String) {
        if (trackId == lastCommittedOffsetTrackId) {
            instrumentalOffsetPersistJob?.cancel()
            instrumentalOffsetPersistJob = null
            lastCommittedOffsetTrackId = null
            lastCommittedOffsetMs = null
        }
        scope.launch {
            trackRepository.updateInstrumentalLink(trackId, null, null, 0L)
        }
        if (currentTrack.value?.id == trackId) {
            forceResetInstrumentalToOriginal()
            playbackController.sendInstrumentalState(
                uri = null,
                offsetMs = 0L,
                auditionMode = InstrumentalAuditionMode.ORIGINAL,
                forMediaId = trackId,
            )
        }
    }

    fun commitInstrumentalOffset(trackId: String, offsetMs: Long) {
        val clamped = InstrumentalSyncMath.clampOffsetMs(offsetMs)
        val existing = rawTracks.value.firstOrNull { it.id == trackId }
            ?: currentTrack.value?.takeIf { it.id == trackId }
            ?: return
        existing.instrumentalUri?.takeIf { it.isNotBlank() } ?: return
        lastCommittedOffsetTrackId = trackId
        lastCommittedOffsetMs = clamped
        if (currentTrack.value?.id == trackId) {
            playbackController.sendInstrumentalOffset(clamped)
        }
        instrumentalOffsetPersistJob?.cancel()
        instrumentalOffsetPersistJob = scope.launch {
            delay(180L)
            val latest = rawTracks.value.firstOrNull { it.id == trackId }
                ?: currentTrack.value?.takeIf { it.id == trackId }
                ?: existing
            val latestUri = latest.instrumentalUri?.takeIf { it.isNotBlank() } ?: return@launch
            trackRepository.updateInstrumentalLink(trackId, latestUri, latest.instrumentalTitle, clamped)
        }
    }

    fun effectiveTrackForPlayback(track: TrackItem): TrackItem {
        track.preferredDecoder ?: return track
        val currentFingerprint = track.computeDecoderFingerprint()
        return if (track.decoderFingerprint != currentFingerprint) {
            scope.launch {
                trackRepository.updatePreferredDecoder(track.id, null, null)
            }
            track.copy(preferredDecoder = null, decoderFingerprint = null)
        } else {
            track
        }
    }

    fun parseAndPublishTtml(
        rawXml: String?,
        fallbackDurationMs: Long = currentTrack.value?.durationMs ?: 0L,
        trackKey: String? = loadedTrackKey,
    ) {
        ttmlParseJob?.cancel()
        ttmlParseJob = null
        pendingParseTrackKey = null
        if (rawXml.isNullOrBlank()) {
            failedParseTrackKey = null
            if (currentDocument.value != null) {
                currentDocument.value = null
            }
            return
        }
        when (val result = LyricFormatParser.parse(rawXml, fallbackDurationMs)) {
            is TtmlParseResult.Success -> {
                failedParseTrackKey = null
                if (currentDocument.value != result.document) {
                    currentDocument.value = result.document
                }
            }
            is TtmlParseResult.Error -> {
                failedParseTrackKey = trackKey
                if (currentDocument.value != null) {
                    currentDocument.value = null
                }
                toastMessage.tryEmit(result.message)
            }
        }
    }

    fun saveCheckpointAsync(
        trackIdOverride: String? = currentTrack.value?.id ?: currentTrackId.value,
        positionOverrideMs: Long = playbackController.positionMs.value,
    ) {
        checkpointStore.saveCurrentCheckpointAsync(
            buildCurrentCheckpoint(
                trackIdOverride = trackIdOverride,
                positionOverrideMs = positionOverrideMs,
            )
        )
    }

    fun saveCheckpointSync(
        trackIdOverride: String? = currentTrack.value?.id ?: currentTrackId.value,
        positionOverrideMs: Long = playbackController.positionMs.value,
    ) {
        checkpointStore.saveCurrentCheckpoint(
            buildCurrentCheckpoint(
                trackIdOverride = trackIdOverride,
                positionOverrideMs = positionOverrideMs,
            )
        )
    }

    fun buildCurrentCheckpoint(
        trackIdOverride: String? = currentTrack.value?.id ?: currentTrackId.value,
        positionOverrideMs: Long = playbackController.positionMs.value,
    ): PlayerStateCheckpoint {
        return PlayerStateCheckpoint.fromStyle(
            trackId = trackIdOverride,
            positionMs = positionOverrideMs,
            destination = lastDestinationName,
            showingLyrics = lastShowingLyrics,
            showMvMode = lastShowMvMode,
            style = styleConfig.value,
        )
    }

    private fun handleDecoderFallbackSucceeded(mediaId: String, decoderMode: String) {
        val target = rawTracks.value.firstOrNull { it.id == mediaId }
            ?: currentTrack.value?.takeIf { it.id == mediaId }
            ?: return
        val fingerprint = target.computeDecoderFingerprint()
        scope.launch {
            trackRepository.updatePreferredDecoder(target.id, decoderMode, fingerprint)
            val localized = AppLanguageManager.wrapContext(applicationContext)
            val modeLabel = if (decoderMode == AudioDecoderMode.SOFTWARE.name) {
                localized.getString(R.string.decoder_mode_software_short)
            } else {
                localized.getString(R.string.decoder_mode_hardware_short)
            }
            toastMessage.tryEmit(localized.getString(R.string.decoder_remembered_for_track, target.title, modeLabel))
        }
    }

    private fun shutdown() {
        ttmlParseJob?.cancel()
        ttmlParseJob = null
        pendingParseTrackKey = null
        lyriconBridge.release()
        playbackController.release()
        scope.cancel()
    }

    private data class PlaybackSyncSnapshot(
        val isPlaying: Boolean,
        val positionMs: Long,
        val adjustedPositionMs: Long,
        val effectiveOffsetMs: Long,
        val activeLine: LyricLine?,
        val activeGap: LyricGap?,
        val config: LyricStyleConfig,
    )

    companion object {
        private val lock = Any()

        @Volatile
        private var instance: PlaybackSessionHost? = null

        fun getInstance(context: Context): PlaybackSessionHost {
            instance?.let { return it }
            return synchronized(lock) {
                instance ?: PlaybackSessionHost(context.applicationContext).also {
                    instance = it
                }
            }
        }

        fun getInstance(application: Application): PlaybackSessionHost =
            getInstance(application as Context)

        /**
         * Releases background playback resources only when no UI is attached and
         * playback is no longer active (e.g., user tapped Close Player or swiped
         * away the paused app and the MediaSessionService was destroyed).
         */
        fun releaseIfIdle() {
            val target = synchronized(lock) {
                val current = instance ?: return
                if (current.uiAttachCount > 0 || current.playbackController.isPlaying.value) {
                    return
                }
                instance = null
                current
            }
            target.shutdown()
        }
    }
}
