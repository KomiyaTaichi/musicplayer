package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppBackupManager
import com.example.data.AppDatabase
import com.example.data.BackupSummary
import com.example.data.LaunchRecoveryResult
import com.example.data.PlayerStateCheckpoint
import com.example.data.PlayerStateCheckpointStore
import com.example.data.RecoveryMode
import com.example.data.StylePreferencesRepository
import com.example.data.TrackRepository
import com.example.lyricon.LyriconBridge
import com.example.model.AlbumGroup
import com.example.model.AudioDecoderMode
import com.example.model.LibraryCatalog
import com.example.model.LibrarySortOption
import com.example.model.LyricStyleConfig
import com.example.model.LyriconStatus
import com.example.model.PlaybackMode
import com.example.model.ThemeMode
import com.example.model.TrackDeduplicator
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.model.TtmlDocument
import com.example.model.TtmlParseResult
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.FolderAudioScanner
import com.example.parser.LyricFormatParser
import com.example.parser.MediaStoreAudioScanner
import com.example.parser.SameFolderTtmlFinder
import com.example.playback.AudioPlaybackController
import com.example.playback.PlaybackQueueController
import com.example.util.TrackLiveSyncHelper
import com.example.util.TrackSourceSignature
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppDestination {
    PLAYER,
    LIBRARY,
    LYRICON,
}

data class InitialNavigationState(
    val destination: AppDestination,
    val showingLyrics: Boolean,
    val showMvMode: Boolean,
)

data class FolderScanProgress(
    val isScanning: Boolean = false,
    val folderLabel: String = "",
    val foundAudio: Int = 0,
    val addedTracks: Int = 0,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val trackRepository = TrackRepository(database.trackDao())
    private val styleRepository = StylePreferencesRepository(application)
    private val checkpointStore = PlayerStateCheckpointStore(application)
    private val launchRecovery: LaunchRecoveryResult = checkpointStore.beginLaunchAndEvaluateRecovery()
    val initialCheckpoint: PlayerStateCheckpoint = launchRecovery.checkpoint

    private val lyriconBridge = LyriconBridge(application)
    private val queueController = PlaybackQueueController()

    private val playbackController = AudioPlaybackController(
        context = application,
        scope = viewModelScope,
        onTrackEnded = { handleTrackEnded() },
        onSkipPrevious = { skipPrevious() },
        onSkipNext = { skipNext() },
        onPlayerClosed = {
            lyriconBridge.onStopped()
            saveCheckpointSync(positionOverrideMs = 0L)
        },
        onDecoderFallbackToSoftware = {
            _toastMessage.tryEmit("硬體解碼無法播放此音檔，已自動切換為 FFmpeg 軟體解碼")
        },
        onDecoderFallbackSucceeded = { mediaId, decoderMode ->
            handleDecoderFallbackSucceeded(mediaId, decoderMode)
        },
    )

    private val rawTracks: StateFlow<List<TrackItem>> = trackRepository.tracks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val sortOption: StateFlow<LibrarySortOption> = styleRepository.sortOptionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibrarySortOption(),
    )

    val tracks: StateFlow<List<TrackItem>> = combine(rawTracks, sortOption) { list, option ->
        val merged = TrackDeduplicator.deduplicateAndMerge(list).mergedTracks
        TrackSorter.sortTracks(merged, option)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val removedTracks: StateFlow<List<TrackItem>> = trackRepository.removedTracks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val hasUnseenTrash: StateFlow<Boolean> = styleRepository.hasUnseenTrashFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    private val _queueSnapshotIds = MutableStateFlow<List<String>?>(null)
    private val _removedFromQueueIds = MutableStateFlow<Set<String>>(emptySet())
    private val _restrictQueueToCustomOrder = MutableStateFlow(false)
    private val _albumSequentialOverride = MutableStateFlow(false)

    val playbackQueue: StateFlow<List<TrackItem>> = combine(
        tracks,
        _queueSnapshotIds,
        _removedFromQueueIds,
    ) { libraryTracks, snapshotIds, removedIds ->
        val filtered = if (removedIds.isEmpty()) libraryTracks else libraryTracks.filter { it.id !in removedIds }
        if (snapshotIds == null) {
            filtered
        } else {
            val byId = filtered.associateBy { it.id }
            snapshotIds.mapNotNull { byId[it] }
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val hasRemovedQueueItems: StateFlow<Boolean> = combine(
        _removedFromQueueIds,
        _restrictQueueToCustomOrder,
    ) { removed, restricted ->
        removed.isNotEmpty() || restricted
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val playbackMode: StateFlow<PlaybackMode> = combine(
        styleRepository.playbackModeFlow,
        _albumSequentialOverride,
    ) { saved, overrideSequential ->
        if (overrideSequential) PlaybackMode.SEQUENTIAL else saved
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaybackMode.LIST_LOOP,
    )

    val themeMode: StateFlow<ThemeMode> = styleRepository.themeModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ThemeMode.SYSTEM,
    )

    val pureBlackBg: StateFlow<Boolean> = styleRepository.pureBlackBgFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    val monetColorEnabled: StateFlow<Boolean> = styleRepository.monetColorEnabledFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    val monetColorSource: StateFlow<com.example.model.MonetColorSource> =
        styleRepository.monetColorSourceFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.example.model.MonetColorSource.WALLPAPER,
        )

    val screenOrientationMode: StateFlow<com.example.model.ScreenOrientationMode> =
        styleRepository.screenOrientationModeFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.example.model.ScreenOrientationMode.SYSTEM,
        )

    val globalDisplayScale: StateFlow<Float> =
        styleRepository.globalDisplayScaleFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = StylePreferencesRepository.DEFAULT_GLOBAL_DISPLAY_SCALE,
        )

    private val _appLanguage = MutableStateFlow(
        com.example.data.AppLanguageManager.getSavedLanguage(application)
    )
    val appLanguage: StateFlow<com.example.data.AppLanguage> = _appLanguage.asStateFlow()

    val audioDecoderMode: StateFlow<AudioDecoderMode> = styleRepository.audioDecoderModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AudioDecoderMode.HARDWARE,
    )

    val replayGainEnabled: StateFlow<Boolean> = styleRepository.replayGainEnabledFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val autoRefreshLibraryOnStart: StateFlow<Boolean> = styleRepository.autoRefreshLibraryOnStartFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvShowRuby: StateFlow<Boolean> = styleRepository.mvShowRubyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvShowTranslation: StateFlow<Boolean> = styleRepository.mvShowTranslationFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvShowAgentLabel: StateFlow<Boolean> = styleRepository.mvShowAgentLabelFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvOrientationMode: StateFlow<com.example.model.ScreenOrientationMode> =
        styleRepository.mvOrientationModeFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.example.model.ScreenOrientationMode.LANDSCAPE,
        )

    val mvControlsAlwaysVisible: StateFlow<Boolean> = styleRepository.mvControlsAlwaysVisibleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvTrackInfoAlwaysVisible: StateFlow<Boolean> = styleRepository.mvTrackInfoAlwaysVisibleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvControlsTimeoutSec: StateFlow<Int> = styleRepository.mvControlsTimeoutSecFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_CONTROLS_TIMEOUT_SEC,
    )

    val mvDynamicBackground: StateFlow<Boolean> = styleRepository.mvDynamicBackgroundFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvFontSizeSp: StateFlow<Float> = styleRepository.mvFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_FONT_SIZE_SP,
    )

    val mvTranslationFontSizeSp: StateFlow<Float> = styleRepository.mvTranslationFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_TRANSLATION_FONT_SIZE_SP,
    )

    val mvFontWeight: StateFlow<Int> = styleRepository.mvFontWeightFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_FONT_WEIGHT,
    )

    val mvRubySpacingDp: StateFlow<Float> = styleRepository.mvRubySpacingDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_RUBY_SPACING_DP,
    )

    val mvBackgroundStyle: StateFlow<String> = styleRepository.mvBackgroundStyleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_BACKGROUND_STYLE,
    )

    val mvUseCoverAsBg: StateFlow<Boolean> = styleRepository.mvUseCoverAsBgFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvBgDimPercent: StateFlow<Int> = styleRepository.mvBgDimPercentFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_BG_DIM_PERCENT,
    )

    val mvCoverMotionEnabled: StateFlow<Boolean> = styleRepository.mvCoverMotionEnabledFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvTrackInfoScale: StateFlow<Float> = styleRepository.mvTrackInfoScaleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_TRACK_INFO_SCALE,
    )

    val mvLyricEffectStyle: StateFlow<String> = styleRepository.mvLyricEffectStyleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_LYRIC_EFFECT_STYLE,
    )

    val mvFollowCoverColor: StateFlow<Boolean> = styleRepository.mvFollowCoverColorFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val karaokeFontSizeSp: StateFlow<Float> = styleRepository.karaokeFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_FONT_SIZE_SP,
    )

    val karaokeTranslationFontSizeSp: StateFlow<Float> = styleRepository.karaokeTranslationFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_TRANSLATION_FONT_SIZE_SP,
    )

    val karaokeRubyFontSizeSp: StateFlow<Float> = styleRepository.karaokeRubyFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_RUBY_FONT_SIZE_SP,
    )

    val karaokeFontWeight: StateFlow<Int> = styleRepository.karaokeFontWeightFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_FONT_WEIGHT,
    )

    val karaokeBorderWidthDp: StateFlow<Float> = styleRepository.karaokeBorderWidthDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_BORDER_WIDTH_DP,
    )

    val karaokeSungBorderColorArgb: StateFlow<Int> = styleRepository.karaokeSungBorderColorArgbFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_SUNG_BORDER_COLOR_ARGB,
    )

    val karaokeUnsungBorderColorArgb: StateFlow<Int> = styleRepository.karaokeUnsungBorderColorArgbFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_UNSUNG_BORDER_COLOR_ARGB,
    )

    val karaokeRubySpacingDp: StateFlow<Float> = styleRepository.karaokeRubySpacingDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_RUBY_SPACING_DP,
    )

    val karaokeRubyPosition: StateFlow<com.example.model.RubyPosition> = styleRepository.karaokeRubyPositionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.example.model.RubyPosition.OVER,
    )

    val karaokeColorSource: StateFlow<String> = styleRepository.karaokeColorSourceFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COLOR_SOURCE,
    )

    val karaokeCustomColorArgb: StateFlow<Int> = styleRepository.karaokeCustomColorArgbFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB,
    )

    val karaokeOverflowMode: StateFlow<String> = styleRepository.karaokeOverflowModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_OVERFLOW_MODE,
    )

    val karaokeCountdownStyle: StateFlow<String> = styleRepository.karaokeCountdownStyleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_STYLE,
    )

    val karaokeCountdownScale: StateFlow<Float> = styleRepository.karaokeCountdownScaleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_SCALE,
    )

    val karaokeCountdownBorderWidthDp: StateFlow<Float> = styleRepository.karaokeCountdownBorderWidthDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    )

    val karaokeCountdownColorSource: StateFlow<String> = styleRepository.karaokeCountdownColorSourceFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_COLOR_SOURCE,
    )

    val karaokeCountdownCustomColorArgb: StateFlow<Int> = styleRepository.karaokeCountdownCustomColorArgbFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_CUSTOM_COLOR_ARGB,
    )

    val mvSweepBlurDp: StateFlow<Float> = styleRepository.mvSweepBlurDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    )

    val mvSweepFeatherDp: StateFlow<Float> = styleRepository.mvSweepFeatherDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    )

    val toastFontSizeSp: StateFlow<Float> = styleRepository.toastFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_TOAST_FONT_SIZE_SP,
    )

    val toastDurationSec: StateFlow<Int> = styleRepository.toastDurationSecFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_TOAST_DURATION_SEC,
    )

    private val _crashRecoveryEnabled = MutableStateFlow(checkpointStore.isCrashRecoveryEnabled())
    val crashRecoveryEnabled: StateFlow<Boolean> = _crashRecoveryEnabled.asStateFlow()

    val initialNavigationState: InitialNavigationState = resolveInitialNavigationState(
        configuredMode = checkpointStore.getStartupScreenMode(),
        recoveryMode = launchRecovery.mode,
        checkpoint = initialCheckpoint,
    )

    private val _startupScreenMode = MutableStateFlow(checkpointStore.getStartupScreenMode())
    val startupScreenMode: StateFlow<com.example.model.StartupScreenMode> = _startupScreenMode.asStateFlow()

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    private val _restoreSuccessSummary = MutableStateFlow<BackupSummary?>(null)
    val restoreSuccessSummary: StateFlow<BackupSummary?> = _restoreSuccessSummary.asStateFlow()

    private val _styleConfig = MutableStateFlow(LyricStyleConfig())
    val styleConfig: StateFlow<LyricStyleConfig> = _styleConfig.asStateFlow()
    private var styleSaveJob: Job? = null

    val authorizedFolderUris: StateFlow<Set<String>> = styleRepository.authorizedFolderUrisFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet(),
    )

    val isPlaying: StateFlow<Boolean> = playbackController.isPlaying
    val positionMs: StateFlow<Long> = playbackController.positionMs
    val durationMs: StateFlow<Long> = playbackController.durationMs
    val lyriconStatus: StateFlow<LyriconStatus> = lyriconBridge.status

    private val _currentTrackId = MutableStateFlow<String?>(initialCheckpoint.trackId)
    @Volatile
    private var lastResolvedCurrentTrack: TrackItem? = null
    val currentTrack: StateFlow<TrackItem?> = combine(tracks, _currentTrackId) { list, id ->
        val resolved = if (id == null) {
            null
        } else {
            list.firstOrNull { it.id == id }
                ?: lastResolvedCurrentTrack?.let { prev ->
                    val prevPath = TrackDeduplicator.canonicalPathOf(prev)
                    if (prevPath != null) {
                        list.firstOrNull { TrackDeduplicator.canonicalPathOf(it) == prevPath }
                    } else {
                        null
                    }
                }
                ?: lastResolvedCurrentTrack?.takeIf { it.id == id }
        }
        lastResolvedCurrentTrack = resolved
        resolved
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
    )

    private val _currentDocument = MutableStateFlow<TtmlDocument?>(null)
    val currentDocument: StateFlow<TtmlDocument?> = _currentDocument.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _recoveryNotice = MutableStateFlow<String?>(
        when (launchRecovery.mode) {
            RecoveryMode.NORMAL_RESUME -> null
            RecoveryMode.ROLLBACK_TO_LAST_GOOD -> "偵測到上次啟動失敗，已自動回溯至上次正常狀態"
            RecoveryMode.SAFE_RESET -> "連續發生啟動失敗，已自動重設播放狀態並恢復安全預設值"
        }
    )
    val recoveryNotice: StateFlow<String?> = _recoveryNotice.asStateFlow()

    private val _folderScanProgress = MutableStateFlow(FolderScanProgress())
    val folderScanProgress: StateFlow<FolderScanProgress> = _folderScanProgress.asStateFlow()

    private var loadedTrackKey: String? = null
    private var failedParseTrackKey: String? = null
    private var loadedTrackMetaKey: String? = null
    private var loadedTrackDurationMs: Long = 0L
    private var loadedTrackCanonicalPath: String? = null
    private var lastObservedTrackId: String? = null
    private var lastObservedSignature: TrackSourceSignature? = null
    private var liveSyncJob: Job? = null
    private var mediaStoreDebounceJob: Job? = null
    private var liveMediaStoreRefreshJob: Job? = null
    private var siblingLyricBackfillJob: Job? = null
    private var isAppForeground: Boolean = true
    private var sameFolderLookupJob: Job? = null
    private var lazyEnrichJob: Job? = null
    private var lazyReplayGainJob: Job? = null
    private var folderScanJob: Job? = null
    private var folderBackfillJob: Job? = null
    private var embeddedUpgradeJob: Job? = null
    private val attemptedBackfillIds = mutableSetOf<String>()
    private val attemptedReplayGainIds = mutableSetOf<String>()
    private val attemptedEmbeddedUpgradeIds = mutableSetOf<String>()
    private var hasAttemptedAutoMediaStoreScan = false
    private var pendingRestoreTrackId: String? = initialCheckpoint.trackId
    private var pendingRestorePositionMs: Long = initialCheckpoint.positionMs
    private var lastDestinationName: String = initialCheckpoint.destination
    private var lastShowingLyrics: Boolean = initialCheckpoint.showingLyrics
    private var lastShowMvMode: Boolean = initialCheckpoint.showMvMode
    private var lastPeriodicSaveMs: Long = 0L

    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleMediaStoreLiveRefresh()
        }
    }

    init {
        runCatching {
            getApplication<Application>().contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaStoreObserver,
            )
        }
        viewModelScope.launch {
            while (isActive) {
                delay(ACTIVE_TRACK_POLL_INTERVAL_MS)
                if (!isAppForeground && !isPlaying.value) continue
                if (liveSyncJob?.isActive == true) continue
                val track = currentTrack.value ?: continue
                if (track.isDemo) continue
                checkActiveTrackForLiveChanges(
                    track = track,
                    forceDeepCheck = false,
                    checkSafLyrics = false,
                )
            }
        }
        viewModelScope.launch {
            trackRepository.clearLegacyDemoTracks()
        }
        viewModelScope.launch {
            tracks.collect { list ->
                if (_queueSnapshotIds.value == null && list.isNotEmpty()) {
                    _queueSnapshotIds.value = list.map { it.id }
                }
            }
        }
        viewModelScope.launch {
            if (launchRecovery.mode != RecoveryMode.NORMAL_RESUME) {
                val restoredStyle = if (launchRecovery.mode == RecoveryMode.SAFE_RESET) {
                    LyricStyleConfig()
                } else {
                    val persistedBase = styleRepository.styleConfigFlow.first()
                    initialCheckpoint.applyStyleOverrides(persistedBase)
                }
                _styleConfig.value = restoredStyle
                styleRepository.save(restoredStyle)
            } else {
                val persisted = styleRepository.styleConfigFlow.first()
                _styleConfig.value = persisted
            }
        }
        viewModelScope.launch {
            var didRunInitialDedup = false
            trackRepository.tracks.collect { list ->
                if (!didRunInitialDedup) {
                    didRunInitialDedup = true
                    if (list.size > 1) {
                        val mergeResult = withContext(Dispatchers.Default) {
                            TrackDeduplicator.deduplicateAndMerge(list)
                        }
                        if (mergeResult.updatedTracks.isNotEmpty() || mergeResult.idsToDelete.isNotEmpty()) {
                            trackRepository.applyMerge(mergeResult.updatedTracks, mergeResult.idsToDelete)
                            if (mergeResult.idsToDelete.isNotEmpty()) {
                                remapCurrentTrackAfterMerge(mergeResult, list)
                            }
                        }
                    }
                    if (list.any { needsFolderMetadataBackfill(it) }) {
                        backfillIncompleteFolderTracks(list, force = false)
                    }
                }
            }
        }

        // Observe track changes to load audio + parse TTML lyrics without ever interrupting active playback on scan/merge
        viewModelScope.launch {
            currentTrack.collect { track ->
                if (track == null) {
                    if (!isPlaying.value && !playbackController.hasLoadedMediaItem()) {
                        loadedTrackKey = null
                        failedParseTrackKey = null
                        loadedTrackMetaKey = null
                        loadedTrackDurationMs = 0L
                        loadedTrackCanonicalPath = null
                        lastObservedTrackId = null
                        lastObservedSignature = null
                        _currentDocument.value = null
                    }
                    return@collect
                }
                val trackKey = "${track.id}|${track.ttmlXml.hashCode()}"
                val metaKey = buildTrackMetaKey(track)
                val newPath = TrackDeduplicator.canonicalPathOf(track)
                val isSamePhysicalFile = loadedTrackCanonicalPath != null &&
                    newPath != null &&
                    loadedTrackCanonicalPath == newPath

                if (isSamePhysicalFile && loadedTrackKey != null && !loadedTrackKey!!.startsWith("${track.id}|")) {
                    // Track ID changed due to path-based deduplication merge; keep audio playing uninterrupted!
                    loadedTrackKey = trackKey
                    loadedTrackMetaKey = metaKey
                    loadedTrackDurationMs = track.durationMs
                    _currentTrackId.value = track.id
                    playbackController.remapCurrentMediaId(track.id)
                    playbackController.updateCurrentCover(track)
                    parseAndPublishTtml(track.ttmlXml, track.durationMs)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                    return@collect
                }

                if (loadedTrackKey == null || !loadedTrackKey!!.startsWith("${track.id}|")) {
                    // Never interrupt an already-playing session with a background-driven auto-load,
                    // but still parse & publish lyrics if the ViewModel reconnected with _currentDocument == null.
                    if (isPlaying.value && playbackController.hasLoadedMediaItem()) {
                        if (_currentDocument.value == null && !track.ttmlXml.isNullOrBlank() && failedParseTrackKey != trackKey) {
                            loadedTrackKey = trackKey
                            loadedTrackMetaKey = metaKey
                            loadedTrackDurationMs = track.durationMs
                            loadedTrackCanonicalPath = newPath
                            parseAndPublishTtml(track.ttmlXml, track.durationMs, trackKey)
                            lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                        }
                        return@collect
                    }
                    val isInitialRestore = loadedTrackKey == null &&
                        pendingRestoreTrackId == track.id &&
                        pendingRestorePositionMs > 0L
                    val restorePos = if (isInitialRestore) pendingRestorePositionMs else 0L
                    if (loadedTrackKey == null) {
                        pendingRestoreTrackId = null
                        pendingRestorePositionMs = 0L
                    }
                    loadedTrackKey = trackKey
                    loadedTrackMetaKey = metaKey
                    loadedTrackDurationMs = track.durationMs
                    loadedTrackCanonicalPath = newPath
                    _currentTrackId.value = track.id
                    val playbackTrack = effectiveTrackForPlayback(track)
                    parseAndPublishTtml(playbackTrack.ttmlXml, playbackTrack.durationMs)
                    playbackController.loadTrack(
                        track = playbackTrack,
                        autoPlay = false,
                        initialPositionMs = restorePos,
                    )
                    lyriconBridge.syncSong(playbackTrack, _currentDocument.value, styleConfig.value)
                    tryLazyExtractReplayGain(playbackTrack)
                    tryAutoLoadSameFolderTtml(playbackTrack, force = false)
                } else if (loadedTrackKey != trackKey) {
                    loadedTrackKey = trackKey
                    loadedTrackMetaKey = metaKey
                    loadedTrackDurationMs = track.durationMs
                    loadedTrackCanonicalPath = newPath
                    parseAndPublishTtml(track.ttmlXml, track.durationMs)
                    playbackController.updateCurrentCover(track)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                } else {
                    loadedTrackCanonicalPath = newPath
                    val needsRecoveryParse = _currentDocument.value == null &&
                        !track.ttmlXml.isNullOrBlank() &&
                        failedParseTrackKey != trackKey
                    if (loadedTrackMetaKey != metaKey) {
                        val durationChanged = loadedTrackDurationMs != track.durationMs
                        loadedTrackMetaKey = metaKey
                        loadedTrackDurationMs = track.durationMs
                        if (durationChanged || needsRecoveryParse) {
                            parseAndPublishTtml(track.ttmlXml, track.durationMs, trackKey)
                        }
                        playbackController.updateCurrentCover(track)
                        lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                    } else if (needsRecoveryParse) {
                        parseAndPublishTtml(track.ttmlXml, track.durationMs, trackKey)
                        lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                    } else {
                        // Ensure updated cover artwork propagates to the media notification
                        playbackController.updateCurrentCover(track)
                    }
                }
            }
        }

        // Auto-attempt same-folder TTML pairing once authorized folders finish loading from DataStore
        viewModelScope.launch {
            authorizedFolderUris.collect { uris ->
                if (uris.isNotEmpty()) {
                    currentTrack.value?.let { track ->
                        tryAutoLoadSameFolderTtml(track, force = false)
                    }
                }
            }
        }

        // Heal existing tracks mistakenly flagged as EXTERNAL when the audio file itself embeds TTML
        viewModelScope.launch {
            rawTracks.collect { list ->
                val needsUpgrade = list.filter { track ->
                    track.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true) &&
                        !track.audioUri.isNullOrBlank() &&
                        track.id !in attemptedEmbeddedUpgradeIds
                }
                if (needsUpgrade.isNotEmpty()) {
                    upgradeExternalTracksWithEmbeddedTtml(needsUpgrade)
                }
            }
        }

        // Observe only Lyricon-relevant config fields so dragging visual sliders never triggers IPC churn
        viewModelScope.launch {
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
                        lyriconBridge.syncSong(track, _currentDocument.value, cfg)
                    }
                }
        }

        // Observe playback position & state to push live Lyricon updates (including 5s+ gap countdown)
        viewModelScope.launch {
            combine(isPlaying, positionMs, currentDocument, styleConfig) { playing, pos, doc, cfg ->
                val adjusted = (pos + cfg.lyricOffsetMs).coerceAtLeast(0L)
                val idx = doc?.findActiveLineIndex(adjusted) ?: -1
                val activeGap = doc?.findActiveGap(adjusted)
                val activeLine = if (activeGap == null && idx >= 0) doc?.lines?.getOrNull(idx) else null
                PlaybackSyncSnapshot(playing, pos, activeLine, activeGap, cfg)
            }.collect { snap ->
                if (snap.isPlaying && snap.config.lyriconEnabled) {
                    val hasDocLines = currentDocument.value?.lines?.isNotEmpty() == true
                    if (!lyriconBridge.hasSyncedSong() || (!lyriconBridge.hasSyncedLyrics() && hasDocLines)) {
                        currentTrack.value?.let { track ->
                            lyriconBridge.syncSong(track, currentDocument.value, snap.config)
                        }
                    }
                }
                lyriconBridge.syncPlayback(
                    isPlaying = snap.isPlaying,
                    positionMs = snap.positionMs,
                    activeLine = snap.activeLine,
                    activeGap = snap.activeGap,
                    config = snap.config,
                )
                if (snap.isPlaying) {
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
    }

    private data class PlaybackSyncSnapshot(
        val isPlaying: Boolean,
        val positionMs: Long,
        val activeLine: com.example.model.LyricLine?,
        val activeGap: com.example.model.LyricGap?,
        val config: LyricStyleConfig,
    )

    private fun parseAndPublishTtml(
        rawXml: String?,
        fallbackDurationMs: Long = currentTrack.value?.durationMs ?: 0L,
        trackKey: String? = loadedTrackKey,
    ) {
        if (rawXml.isNullOrBlank()) {
            failedParseTrackKey = null
            if (_currentDocument.value != null) {
                _currentDocument.value = null
            }
            return
        }
        when (val result = LyricFormatParser.parse(rawXml, fallbackDurationMs)) {
            is TtmlParseResult.Success -> {
                failedParseTrackKey = null
                if (_currentDocument.value != result.document) {
                    _currentDocument.value = result.document
                }
            }
            is TtmlParseResult.Error -> {
                failedParseTrackKey = trackKey
                if (_currentDocument.value != null) {
                    _currentDocument.value = null
                }
                _toastMessage.tryEmit(result.message)
            }
        }
    }

    /**
     * Plays a track clicked explicitly from the Library (Songs / Artists / Albums / Folders).
     * Snapshots the current library order into the playback queue and restores the user's
     * saved playback mode (clearing any temporary Album/Folder Play All sequential override).
     */
    fun selectTrackFromLibrary(track: TrackItem, autoPlay: Boolean = true) {
        val currentLibraryIds = tracks.value.map { it.id }
        val snapshot = if (track.id in currentLibraryIds) {
            currentLibraryIds
        } else {
            listOf(track.id) + currentLibraryIds
        }
        queueController.clearUpNext()
        queueController.resetShuffleState()
        _removedFromQueueIds.value = emptySet()
        _restrictQueueToCustomOrder.value = false
        _albumSequentialOverride.value = false
        _queueSnapshotIds.value = snapshot
        selectTrack(track, autoPlay = autoPlay)
    }

    fun selectTrack(track: TrackItem, autoPlay: Boolean = true) {
        viewModelScope.launch {
            val latestTrack = rawTracks.value.firstOrNull { it.id == track.id } ?: track
            if (latestTrack.id in _removedFromQueueIds.value) {
                _removedFromQueueIds.value = _removedFromQueueIds.value - latestTrack.id
            }
            pendingRestoreTrackId = null
            pendingRestorePositionMs = 0L
            val trackKey = "${latestTrack.id}|${latestTrack.ttmlXml.hashCode()}"
            _currentTrackId.value = latestTrack.id
            loadedTrackKey = trackKey
            loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(latestTrack)
            val playbackTrack = effectiveTrackForPlayback(latestTrack)
            parseAndPublishTtml(playbackTrack.ttmlXml, playbackTrack.durationMs, trackKey)
            playbackController.loadTrack(playbackTrack, autoPlay = autoPlay)
            lyriconBridge.syncSong(playbackTrack, _currentDocument.value, styleConfig.value)
            saveCheckpointSync(trackIdOverride = playbackTrack.id, positionOverrideMs = 0L)
            tryLazyEnrichTrackMetadata(playbackTrack)
            tryLazyExtractReplayGain(playbackTrack)
            tryAutoLoadSameFolderTtml(playbackTrack, force = false)
        }
    }

    fun togglePlayPause() {
        val track = currentTrack.value ?: return
        if (!isPlaying.value) {
            tryLazyEnrichTrackMetadata(track)
            tryLazyExtractReplayGain(track)
            tryAutoLoadSameFolderTtml(track, force = false)
            lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
            if (!playbackController.hasLoadedMediaItem()) {
                playbackController.loadTrack(
                    track = track,
                    autoPlay = true,
                    initialPositionMs = positionMs.value,
                )
                return
            }
        }
        playbackController.togglePlayPause()
        saveCheckpointSync()
    }

    fun seekTo(targetMs: Long) {
        playbackController.seekTo(targetMs)
        lyriconBridge.onSeek(targetMs)
        saveCheckpointAsync(positionOverrideMs = targetMs)
    }

    fun updateNavigationState(
        destination: AppDestination,
        showingLyrics: Boolean,
        showMvMode: Boolean = false,
    ) {
        if (lastDestinationName == destination.name &&
            lastShowingLyrics == showingLyrics &&
            lastShowMvMode == showMvMode
        ) {
            return
        }
        lastDestinationName = destination.name
        lastShowingLyrics = showingLyrics
        lastShowMvMode = showMvMode
        saveCheckpointAsync()
    }

    fun consumeRecoveryNotice() {
        _recoveryNotice.value = null
    }

    fun markStartupComplete() {
        checkpointStore.markStartupComplete()
    }

    fun markSessionHealthy() {
        checkpointStore.markSessionHealthy(buildCurrentCheckpoint())
    }

    fun saveCheckpointOnBackground() {
        flushStyleConfig()
        checkpointStore.markCleanExitSync(buildCurrentCheckpoint())
    }

    fun recordCrashSync(throwable: Throwable) {
        checkpointStore.markCrashedSync(throwable)
    }

    fun updateCrashRecoveryEnabled(enabled: Boolean) {
        _crashRecoveryEnabled.value = enabled
        checkpointStore.setCrashRecoveryEnabled(enabled)
        viewModelScope.launch {
            styleRepository.saveCrashRecoveryEnabled(enabled)
        }
        _toastMessage.tryEmit(
            if (enabled) "已開啟啟動失敗回溯保護" else "已關閉啟動失敗回溯保護"
        )
    }

    fun updateStartupScreenMode(mode: com.example.model.StartupScreenMode) {
        _startupScreenMode.value = mode
        checkpointStore.setStartupScreenMode(mode)
        viewModelScope.launch {
            styleRepository.saveStartupScreenMode(mode)
        }
    }

    fun updateToastFontSizeSp(sp: Float) {
        viewModelScope.launch {
            styleRepository.saveToastFontSizeSp(sp)
        }
    }

    fun updateToastDurationSec(seconds: Int) {
        viewModelScope.launch {
            styleRepository.saveToastDurationSec(seconds)
        }
    }

    fun exportBackupToUri(uri: Uri) {
        if (_backupBusy.value) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                flushStyleConfig()
                styleSaveJob?.join()
                checkpointStore.saveCurrentCheckpoint(buildCurrentCheckpoint())
                val result = AppBackupManager.exportBackup(
                    context = app,
                    uri = uri,
                    styleRepository = styleRepository,
                    checkpointStore = checkpointStore,
                    trackRepository = trackRepository,
                )
                result.onSuccess { summary ->
                    _toastMessage.tryEmit("備份完成：${summary.trackCount} 首歌曲、${summary.settingsCount} 項設定")
                }.onFailure { err ->
                    _toastMessage.tryEmit("備份失敗：${err.message ?: "未知錯誤"}")
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        if (_backupBusy.value) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                val result = AppBackupManager.importBackup(
                    context = app,
                    uri = uri,
                    styleRepository = styleRepository,
                    checkpointStore = checkpointStore,
                    trackRepository = trackRepository,
                )
                result.onSuccess { summary ->
                    _crashRecoveryEnabled.value = checkpointStore.isCrashRecoveryEnabled()
                    val restoredStartup = styleRepository.startupScreenModeFlow.first()
                    checkpointStore.setStartupScreenMode(restoredStartup)
                    _startupScreenMode.value = restoredStartup
                    _restoreSuccessSummary.value = summary
                }.onFailure { err ->
                    _toastMessage.tryEmit("恢復失敗：${err.message ?: "檔案格式不正確"}")
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun dismissRestoreSuccessDialog() {
        _restoreSuccessSummary.value = null
    }

    private fun handleDecoderFallbackSucceeded(mediaId: String, decoderMode: String) {
        val target = rawTracks.value.firstOrNull { it.id == mediaId }
            ?: currentTrack.value?.takeIf { it.id == mediaId }
            ?: return
        val fingerprint = target.computeDecoderFingerprint()
        viewModelScope.launch {
            trackRepository.updatePreferredDecoder(target.id, decoderMode, fingerprint)
            val modeLabel = if (decoderMode == AudioDecoderMode.SOFTWARE.name) "軟體解碼" else "硬體解碼"
            _toastMessage.tryEmit("已記住「${target.title}」使用$modeLabel")
        }
    }

    private fun effectiveTrackForPlayback(track: TrackItem): TrackItem {
        val savedDecoder = track.preferredDecoder ?: return track
        val currentFingerprint = track.computeDecoderFingerprint()
        return if (track.decoderFingerprint != currentFingerprint) {
            viewModelScope.launch {
                trackRepository.updatePreferredDecoder(track.id, null, null)
            }
            track.copy(preferredDecoder = null, decoderFingerprint = null)
        } else {
            track
        }
    }

    private fun saveCheckpointAsync(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
    ) {
        checkpointStore.saveCurrentCheckpointAsync(
            buildCurrentCheckpoint(
                trackIdOverride = trackIdOverride,
                positionOverrideMs = positionOverrideMs,
            )
        )
    }

    private fun saveCheckpointSync(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
    ) {
        checkpointStore.saveCurrentCheckpoint(
            buildCurrentCheckpoint(
                trackIdOverride = trackIdOverride,
                positionOverrideMs = positionOverrideMs,
            )
        )
    }

    private fun buildCurrentCheckpoint(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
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

    private fun currentEffectivePlaybackMode(): PlaybackMode =
        if (_albumSequentialOverride.value) PlaybackMode.SEQUENTIAL else playbackMode.value

    private fun handleTrackEnded() {
        val list = playbackQueue.value
        if (list.isEmpty()) return
        val mode = currentEffectivePlaybackMode()
        val next = queueController.nextTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id,
            mode = mode,
            fromTrackEnded = true,
        )
        if (next != null) {
            if (mode == PlaybackMode.SINGLE_LOOP && next.id == currentTrack.value?.id) {
                seekTo(0L)
                playbackController.togglePlayPause()
            } else {
                selectTrack(next, autoPlay = true)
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
            currentTrackId = currentTrack.value?.id,
            mode = currentEffectivePlaybackMode(),
            fromTrackEnded = false,
        ) ?: return
        selectTrack(next, autoPlay = true)
    }

    fun playAlbum(album: AlbumGroup) {
        val sorted = LibraryCatalog.sortAlbumTracks(album.tracks)
        if (sorted.isEmpty()) return
        queueController.clearUpNext()
        queueController.resetShuffleState()
        _removedFromQueueIds.value = emptySet()
        _queueSnapshotIds.value = sorted.map { it.id }
        _restrictQueueToCustomOrder.value = true
        _albumSequentialOverride.value = true
        selectTrack(sorted.first(), autoPlay = true)
        _toastMessage.tryEmit("已開始播放「${album.name}」（共 ${sorted.size} 首，順序播放）")
    }

    fun playFolder(folder: com.example.model.FolderGroup) {
        val sorted = LibraryCatalog.sortFolderTracks(folder.tracks)
        if (sorted.isEmpty()) return
        queueController.clearUpNext()
        queueController.resetShuffleState()
        _removedFromQueueIds.value = emptySet()
        _queueSnapshotIds.value = sorted.map { it.id }
        _restrictQueueToCustomOrder.value = true
        _albumSequentialOverride.value = true
        selectTrack(sorted.first(), autoPlay = true)
        _toastMessage.tryEmit("已開始播放「${folder.name}」（共 ${sorted.size} 首，順序播放）")
    }

    fun skipPrevious() {
        val list = playbackQueue.value
        if (list.isEmpty()) return
        if (positionMs.value > 3500L) {
            seekTo(0L)
            return
        }
        val prev = queueController.previousTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id,
            mode = currentEffectivePlaybackMode(),
        ) ?: return
        selectTrack(prev, autoPlay = true)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val currentIds = playbackQueue.value.map { it.id }.toMutableList()
        if (fromIndex !in currentIds.indices || toIndex !in currentIds.indices || fromIndex == toIndex) return
        val moved = currentIds.removeAt(fromIndex)
        currentIds.add(toIndex, moved)
        _queueSnapshotIds.value = currentIds
    }

    fun playNext(track: TrackItem) {
        val currentId = currentTrack.value?.id
        if (currentId == track.id) {
            _toastMessage.tryEmit("「${track.title}」正在播放中")
            return
        }
        if (currentId == null) {
            selectTrackFromLibrary(track, autoPlay = true)
            return
        }
        if (track.id in _removedFromQueueIds.value) {
            _removedFromQueueIds.value = _removedFromQueueIds.value - track.id
        }
        val orderedIds = playbackQueue.value.map { it.id }.toMutableList()
        orderedIds.remove(track.id)
        val currentIdx = orderedIds.indexOf(currentId)
        if (currentIdx >= 0) {
            orderedIds.add(currentIdx + 1, track.id)
        } else {
            orderedIds.add(0, track.id)
        }
        _queueSnapshotIds.value = orderedIds
        queueController.enqueueNext(track.id)
        _toastMessage.tryEmit("已將「${track.title}」添加至下一首播放")
    }

    fun removeFromQueue(trackId: String) {
        val currentQueue = playbackQueue.value
        val wasCurrent = currentTrack.value?.id == trackId
        val wasPlaying = isPlaying.value
        val nextCandidate = if (wasCurrent) {
            val idx = currentQueue.indexOfFirst { it.id == trackId }
            currentQueue.getOrNull(idx + 1) ?: currentQueue.getOrNull(idx - 1)
        } else null

        queueController.removeUpNext(trackId)
        _queueSnapshotIds.value = currentQueue.map { it.id }.filterNot { it == trackId }
        _removedFromQueueIds.value = _removedFromQueueIds.value + trackId

        if (wasCurrent) {
            if (nextCandidate != null) {
                selectTrack(nextCandidate, autoPlay = wasPlaying)
            } else {
                sameFolderLookupJob?.cancel()
                _currentTrackId.value = null
                loadedTrackKey = null
                loadedTrackCanonicalPath = null
                _currentDocument.value = null
                playbackController.clear()
                lyriconBridge.onStopped()
            }
        }
    }

    fun clearQueue() {
        val allIds = tracks.value.mapTo(linkedSetOf()) { it.id }
        val currentIds = playbackQueue.value.map { it.id }
        queueController.clearUpNext()
        queueController.resetShuffleState()
        _queueSnapshotIds.value = emptyList()
        _removedFromQueueIds.value = allIds + currentIds
        _restrictQueueToCustomOrder.value = false
        _albumSequentialOverride.value = false
        sameFolderLookupJob?.cancel()
        _currentTrackId.value = null
        loadedTrackKey = null
        loadedTrackCanonicalPath = null
        _currentDocument.value = null
        playbackController.clear()
        lyriconBridge.onStopped()
        saveCheckpointSync(trackIdOverride = null, positionOverrideMs = 0L)
    }

    fun restoreFullQueue() {
        queueController.clearUpNext()
        _removedFromQueueIds.value = emptySet()
        _queueSnapshotIds.value = tracks.value.map { it.id }
        _restrictQueueToCustomOrder.value = false
        _albumSequentialOverride.value = false
    }

    fun updateSortOption(option: LibrarySortOption) {
        viewModelScope.launch {
            styleRepository.saveSortOption(option)
        }
    }

    fun updatePlaybackMode(mode: PlaybackMode) {
        _albumSequentialOverride.value = false
        viewModelScope.launch {
            styleRepository.savePlaybackMode(mode)
        }
    }

    fun cyclePlaybackMode(): PlaybackMode {
        val values = PlaybackMode.entries
        val next = values[(values.indexOf(playbackMode.value) + 1) % values.size]
        updatePlaybackMode(next)
        return next
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            styleRepository.saveThemeMode(mode)
        }
    }

    fun updatePureBlackBg(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.savePureBlackBg(enabled)
        }
    }

    fun updateMonetColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMonetColorEnabled(enabled)
        }
    }

    fun updateMonetColorSource(source: com.example.model.MonetColorSource) {
        viewModelScope.launch {
            styleRepository.saveMonetColorSource(source)
        }
    }

    fun updateScreenOrientationMode(mode: com.example.model.ScreenOrientationMode) {
        viewModelScope.launch {
            styleRepository.saveScreenOrientationMode(mode)
        }
    }

    fun updateGlobalDisplayScale(scale: Float) {
        val clamped = scale.coerceIn(
            StylePreferencesRepository.MIN_GLOBAL_DISPLAY_SCALE,
            StylePreferencesRepository.MAX_GLOBAL_DISPLAY_SCALE,
        )
        viewModelScope.launch {
            styleRepository.saveGlobalDisplayScale(clamped)
        }
    }

    fun updateAppLanguage(language: com.example.data.AppLanguage) {
        com.example.data.AppLanguageManager.saveLanguage(getApplication(), language)
        _appLanguage.value = language
    }

    fun updateAudioDecoderMode(mode: AudioDecoderMode) {
        if (audioDecoderMode.value == mode) return
        viewModelScope.launch {
            styleRepository.saveAudioDecoderMode(mode)
            val label = when (mode) {
                AudioDecoderMode.HARDWARE -> "已切換為硬體解碼（失敗時自動回退）"
                AudioDecoderMode.SOFTWARE -> "已切換為軟體解碼（FFmpeg 優先）"
            }
            _toastMessage.tryEmit(label)
        }
    }

    fun updateReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveReplayGainEnabled(enabled)
            _toastMessage.tryEmit(
                if (enabled) "已開啟回放增益 (ReplayGain)" else "已關閉回放增益 (ReplayGain)"
            )
            if (enabled) {
                currentTrack.value?.let { track ->
                    tryLazyExtractReplayGain(track, force = true)
                }
            }
        }
    }

    fun updateStyleConfig(newConfig: LyricStyleConfig) {
        _styleConfig.value = newConfig
        styleSaveJob?.cancel()
        styleSaveJob = viewModelScope.launch {
            delay(180L)
            styleRepository.save(newConfig)
        }
    }

    fun flushStyleConfig() {
        styleSaveJob?.cancel()
        val snapshot = _styleConfig.value
        styleSaveJob = viewModelScope.launch {
            styleRepository.save(snapshot)
        }
    }

    fun resetStyleConfig() {
        val defaults = LyricStyleConfig()
        _styleConfig.value = defaults
        styleSaveJob?.cancel()
        styleSaveJob = viewModelScope.launch {
            styleRepository.save(defaults)
        }
        _toastMessage.tryEmit("已恢復預設歌詞樣式")
    }

    fun applyTtmlXml(rawXml: String) {
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit("請先匯入一首本機音訊")
            return
        }
        when (val result = LyricFormatParser.parse(rawXml, track.durationMs)) {
            is TtmlParseResult.Success -> {
                viewModelScope.launch {
                    trackRepository.updateTtml(track.id, rawXml, TrackItem.LYRICS_SOURCE_EXTERNAL)
                    _currentDocument.value = result.document
                    loadedTrackKey = "${track.id}|${rawXml.hashCode()}"
                    lyriconBridge.syncSong(
                        track.copy(ttmlXml = rawXml, lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL),
                        result.document,
                        styleConfig.value,
                    )
                    val formatLabel = LyricFormatParser.detectFormatLabel(rawXml)
                    val transCount = result.document.lines.count { !it.translation.isNullOrBlank() }
                    val extras = buildList {
                        if (result.document.totalRubyAnnotations > 0) add("注音 ${result.document.totalRubyAnnotations}")
                        if (transCount > 0) add("翻譯 $transCount")
                    }
                    val suffix = if (extras.isNotEmpty()) "（${extras.joinToString("・")}）" else ""
                    _toastMessage.tryEmit("[$formatLabel] 已解析 ${result.document.lines.size} 行$suffix")
                }
            }
            is TtmlParseResult.Error -> {
                _toastMessage.tryEmit(result.message)
            }
        }
    }

    fun importAudioFromUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val newTrack = withContext(Dispatchers.IO) {
                val baseTrack = extractAudioMetadata(uri)
                val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(
                    baseTrack.ttmlXml,
                    baseTrack.lyricsSource,
                )
                if (!hasEmbeddedTtml) {
                    val matched = SameFolderTtmlFinder.findMatchingTtml(
                        context = app,
                        audioUriString = baseTrack.audioUri,
                        fallbackTitle = baseTrack.title,
                        authorizedFolderUris = authorizedFolderUris.value,
                    )
                    if (matched != null &&
                        LyricFormatParser.isTtmlContent(matched.content) &&
                        LyricFormatParser.parse(matched.content, baseTrack.durationMs) is TtmlParseResult.Success
                    ) {
                        baseTrack.copy(
                            ttmlXml = matched.content,
                            lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
                        )
                    } else {
                        baseTrack
                    }
                } else {
                    baseTrack
                }
            }
            val hadActiveTrack = currentTrack.value != null
            if (!hadActiveTrack) {
                // Pre-set active track key so the Room emission doesn't trigger a duplicate autoPlay=false load
                _currentTrackId.value = newTrack.id
                if (_queueSnapshotIds.value.isNullOrEmpty()) {
                    _queueSnapshotIds.value = listOf(newTrack.id)
                }
                loadedTrackKey = "${newTrack.id}|${newTrack.ttmlXml.hashCode()}"
                trackRepository.addTrack(newTrack)
                parseAndPublishTtml(newTrack.ttmlXml, newTrack.durationMs)
                playbackController.loadTrack(newTrack, autoPlay = true)
                lyriconBridge.syncSong(newTrack, _currentDocument.value, styleConfig.value)
            } else {
                trackRepository.addTrack(newTrack)
            }

            val loadedExtras = buildList {
                if (!newTrack.coverUri.isNullOrBlank()) add("封面")
                if (!newTrack.ttmlXml.isNullOrBlank()) {
                    add("${LyricFormatParser.detectFormatLabel(newTrack.ttmlXml)} 歌詞")
                }
            }
            val extraText = if (loadedExtras.isNotEmpty()) "（已自動讀取${loadedExtras.joinToString("與")}）" else ""
            val prefix = if (hadActiveTrack) "已加入曲庫" else "已匯入音訊"
            _toastMessage.tryEmit("$prefix：${newTrack.title}$extraText")
        }
    }

    fun authorizeLyricsFolder(uri: Uri) {
        addAndScanMusicFolder(uri)
    }

    fun addAndScanMusicFolder(uri: Uri) {
        val app = getApplication<Application>()
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit("正在掃描資料夾中，請稍候…")
            return
        }
        val uriString = uri.toString()
        folderScanJob = viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            styleRepository.addAuthorizedFolder(uriString)
            executeFolderScan(setOf(uriString), forceTtmlRescan = false)
        }
    }

    fun rescanSameFolderTtml() {
        rescanAllAuthorizedFolders()
    }

    fun rescanAllAuthorizedFolders() {
        val uris = authorizedFolderUris.value
        if (uris.isEmpty()) {
            _toastMessage.tryEmit("請先添加音樂資料夾")
            return
        }
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit("正在掃描資料夾中，請稍候…")
            return
        }
        folderScanJob = viewModelScope.launch {
            executeFolderScan(uris, forceTtmlRescan = true)
        }
    }

    fun updateAutoRefreshLibraryOnStart(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveAutoRefreshLibraryOnStart(enabled)
        }
    }

    fun updateMvShowRuby(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvShowRuby(enabled)
        }
    }

    fun updateMvShowTranslation(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvShowTranslation(enabled)
        }
    }

    fun updateMvShowAgentLabel(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvShowAgentLabel(enabled)
        }
    }

    fun updateMvOrientationMode(mode: com.example.model.ScreenOrientationMode) {
        viewModelScope.launch {
            styleRepository.saveMvOrientationMode(mode)
        }
    }

    fun updateMvControlsAlwaysVisible(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvControlsAlwaysVisible(enabled)
        }
    }

    fun updateMvTrackInfoAlwaysVisible(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvTrackInfoAlwaysVisible(enabled)
        }
    }

    fun updateMvControlsTimeoutSec(seconds: Int) {
        viewModelScope.launch {
            styleRepository.saveMvControlsTimeoutSec(seconds)
        }
    }

    fun updateMvDynamicBackground(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvDynamicBackground(enabled)
        }
    }

    fun updateMvFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvFontSizeSp(sizeSp)
        }
    }

    fun updateMvTranslationFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvTranslationFontSizeSp(sizeSp)
        }
    }

    fun updateMvFontWeight(weight: Int) {
        viewModelScope.launch {
            styleRepository.saveMvFontWeight(weight)
        }
    }

    fun updateMvRubySpacingDp(spacingDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvRubySpacingDp(spacingDp)
        }
    }

    fun updateMvBackgroundStyle(styleId: String) {
        viewModelScope.launch {
            styleRepository.saveMvBackgroundStyle(styleId)
        }
    }

    fun updateMvUseCoverAsBg(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvUseCoverAsBg(enabled)
        }
    }

    fun updateMvBgDimPercent(percent: Int) {
        viewModelScope.launch {
            styleRepository.saveMvBgDimPercent(percent)
        }
    }

    fun updateMvCoverMotionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvCoverMotionEnabled(enabled)
        }
    }

    fun updateMvTrackInfoScale(scale: Float) {
        viewModelScope.launch {
            styleRepository.saveMvTrackInfoScale(scale)
        }
    }

    fun updateMvLyricEffectStyle(styleId: String) {
        viewModelScope.launch {
            styleRepository.saveMvLyricEffectStyle(styleId)
        }
    }

    fun updateMvFollowCoverColor(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvFollowCoverColor(enabled)
        }
    }

    fun updateKaraokeFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeFontSizeSp(sizeSp)
        }
    }

    fun updateKaraokeTranslationFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeTranslationFontSizeSp(sizeSp)
        }
    }

    fun updateKaraokeRubyFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeRubyFontSizeSp(sizeSp)
        }
    }

    fun updateKaraokeFontWeight(weight: Int) {
        viewModelScope.launch {
            styleRepository.saveKaraokeFontWeight(weight)
        }
    }

    fun updateKaraokeBorderWidthDp(widthDp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeBorderWidthDp(widthDp)
        }
    }

    fun updateKaraokeSungBorderColorArgb(argb: Int) {
        viewModelScope.launch {
            styleRepository.saveKaraokeSungBorderColorArgb(argb)
        }
    }

    fun updateKaraokeUnsungBorderColorArgb(argb: Int) {
        viewModelScope.launch {
            styleRepository.saveKaraokeUnsungBorderColorArgb(argb)
        }
    }

    fun updateKaraokeRubySpacingDp(spacingDp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeRubySpacingDp(spacingDp)
        }
    }

    fun updateKaraokeRubyPosition(position: com.example.model.RubyPosition) {
        viewModelScope.launch {
            styleRepository.saveKaraokeRubyPosition(position)
        }
    }

    fun updateKaraokeColorSource(sourceId: String) {
        viewModelScope.launch {
            styleRepository.saveKaraokeColorSource(sourceId)
        }
    }

    fun updateKaraokeCustomColorArgb(argb: Int) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCustomColorArgb(argb)
        }
    }

    fun updateKaraokeOverflowMode(modeId: String) {
        viewModelScope.launch {
            styleRepository.saveKaraokeOverflowMode(modeId)
        }
    }

    fun updateKaraokeCountdownStyle(styleId: String) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCountdownStyle(styleId)
        }
    }

    fun updateKaraokeCountdownScale(scale: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCountdownScale(scale)
        }
    }

    fun updateKaraokeCountdownBorderWidthDp(widthDp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCountdownBorderWidthDp(widthDp)
        }
    }

    fun updateKaraokeCountdownColorSource(sourceId: String) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCountdownColorSource(sourceId)
        }
    }

    fun updateKaraokeCountdownCustomColorArgb(argb: Int) {
        viewModelScope.launch {
            styleRepository.saveKaraokeCountdownCustomColorArgb(argb)
        }
    }

    fun updateMvSweepBlurDp(blurDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvSweepBlurDp(blurDp)
        }
    }

    fun updateMvSweepFeatherDp(featherDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvSweepFeatherDp(featherDp)
        }
    }

    fun maybeAutoScanMediaStore() {
        if (hasAttemptedAutoMediaStoreScan) return
        hasAttemptedAutoMediaStoreScan = true
        viewModelScope.launch {
            val enabled = styleRepository.autoRefreshLibraryOnStartFlow.first()
            if (enabled) {
                scanSystemMediaStore(silentIfNoNew = true)
            }
        }
    }

    fun refreshLibrary(canReadMediaStore: Boolean) {
        if (folderScanJob?.isActive == true) return
        folderScanJob = viewModelScope.launch {
            try {
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = if (canReadMediaStore) "MediaStore" else "Library",
                    foundAudio = 0,
                    addedTracks = 0,
                )
                // 1. Clean up any lingering duplicates in DB first
                val currentList = rawTracks.value
                if (currentList.size > 1) {
                    val dedup = withContext(Dispatchers.Default) {
                        TrackDeduplicator.deduplicateAndMerge(currentList)
                    }
                    if (dedup.updatedTracks.isNotEmpty() || dedup.idsToDelete.isNotEmpty()) {
                        trackRepository.applyMerge(dedup.updatedTracks, dedup.idsToDelete)
                        if (dedup.idsToDelete.isNotEmpty()) {
                            remapCurrentTrackAfterMerge(dedup, currentList)
                        }
                    }
                }

                // 2. Re-scan system MediaStore if permission is granted
                var didScanAny = false
                if (canReadMediaStore) {
                    didScanAny = true
                    executeMediaStoreScan(silentIfNoNew = true)
                }

                // 3. Re-scan any authorized SAF folders
                val folders = authorizedFolderUris.value
                if (folders.isNotEmpty()) {
                    didScanAny = true
                    executeFolderScan(folders, forceTtmlRescan = true)
                }

                if (!didScanAny) {
                    _toastMessage.tryEmit("音樂庫已重載（共 ${tracks.value.size} 首）")
                } else if (canReadMediaStore && folders.isEmpty()) {
                    _toastMessage.tryEmit("音樂庫已重載（共 ${tracks.value.size} 首）")
                }
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
        }
    }

    fun scanSystemMediaStore(silentIfNoNew: Boolean = false) {
        if (folderScanJob?.isActive == true) {
            if (!silentIfNoNew) _toastMessage.tryEmit("正在掃描媒體庫中，請稍候…")
            return
        }
        folderScanJob = viewModelScope.launch {
            try {
                executeMediaStoreScan(silentIfNoNew = silentIfNoNew)
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
        }
    }

    private suspend fun executeMediaStoreScan(silentIfNoNew: Boolean) {
        val app = getApplication<Application>()
        _folderScanProgress.value = FolderScanProgress(
            isScanning = true,
            folderLabel = "MediaStore",
            foundAudio = 0,
            addedTracks = 0,
        )
        val existingSnapshot = rawTracks.value
        val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
        val removedLookup = withContext(Dispatchers.Default) { buildRemovedLookup(removedSnapshot) }

        val scanned = withContext(Dispatchers.IO) {
            MediaStoreAudioScanner.scanAllAudio(app, includeSiblingLyrics = false) { found ->
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = "MediaStore",
                    foundAudio = found,
                    addedTracks = 0,
                )
            }
        }
        val filteredScanned = withContext(Dispatchers.Default) {
            scanned.filterNot { candidate -> removedLookup.matches(candidate) }
        }

        val scanPlan = withContext(Dispatchers.Default) {
            val existingById = HashMap<String, TrackItem>(existingSnapshot.size * 2)
            val existingByUri = HashMap<String, TrackItem>(existingSnapshot.size * 2)
            val existingByPath = HashMap<String, TrackItem>(existingSnapshot.size * 2)
            var hasChangesOrDuplicates = false

            for (item in existingSnapshot) {
                if (existingById.put(item.id, item) != null) hasChangesOrDuplicates = true
                item.audioUri?.takeIf { it.isNotBlank() }?.let { uri ->
                    if (existingByUri.put(uri, item) != null) hasChangesOrDuplicates = true
                }
                TrackDeduplicator.canonicalPathOf(item)?.let { path ->
                    if (existingByPath.put(path, item) != null) hasChangesOrDuplicates = true
                }
            }

            if (!hasChangesOrDuplicates) {
                val seenScannedIds = HashSet<String>(filteredScanned.size * 2)
                for (candidate in filteredScanned) {
                    if (!seenScannedIds.add(candidate.id)) {
                        hasChangesOrDuplicates = true
                        break
                    }
                    val existing = existingById[candidate.id]
                        ?: candidate.audioUri?.takeIf { it.isNotBlank() }?.let { existingByUri[it] }
                        ?: TrackDeduplicator.canonicalPathOf(candidate)?.let { existingByPath[it] }
                    if (existing == null || !isMediaStoreRowUnchanged(existing, candidate)) {
                        hasChangesOrDuplicates = true
                        break
                    }
                }
            }

            if (!hasChangesOrDuplicates) {
                null
            } else {
                val existingIds = existingById.keys
                val mergeResult = TrackDeduplicator.deduplicateAndMerge(existingSnapshot + filteredScanned)
                val newTracks = mergeResult.mergedTracks.filter { it.id !in existingIds }
                val toUpsert = (newTracks + mergeResult.updatedTracks).distinctBy { it.id }
                Triple(mergeResult, newTracks, toUpsert)
            }
        }

        if (scanPlan == null) {
            if (!silentIfNoNew) {
                _toastMessage.tryEmit("系統媒體庫掃描完成（共 ${scanned.size} 首，無新增曲目）")
            }
            return
        }

        val (mergeResult, newTracks, toUpsert) = scanPlan
        if (toUpsert.isNotEmpty() || mergeResult.idsToDelete.isNotEmpty()) {
            trackRepository.applyMerge(toUpsert, mergeResult.idsToDelete)
            if (mergeResult.idsToDelete.isNotEmpty()) {
                remapCurrentTrackAfterMerge(mergeResult, existingSnapshot + filteredScanned)
            }
            _folderScanProgress.value = FolderScanProgress(
                isScanning = true,
                folderLabel = "MediaStore",
                foundAudio = scanned.size,
                addedTracks = newTracks.size,
            )
        }
        if (toUpsert.isNotEmpty()) {
            // Never change or auto-select the current track when a scan finishes
            val mergedCount = mergeResult.idsToDelete.size
            val msg = buildString {
                append("系統媒體庫掃描完成：新增 ${newTracks.size} 首")
                if (mergedCount > 0) append("，合併 $mergedCount 首重複曲目")
                append("（共 ${scanned.size} 首）")
            }
            _toastMessage.tryEmit(msg)
        } else if (!silentIfNoNew) {
            _toastMessage.tryEmit("系統媒體庫掃描完成（共 ${scanned.size} 首，無新增曲目）")
        }

        if (newTracks.isNotEmpty()) {
            scheduleSiblingLyricBackfill(newTracks)
        }
    }

    private suspend fun executeFolderScan(folderUris: Set<String>, forceTtmlRescan: Boolean) {
        val app = getApplication<Application>()
        var totalFound = 0
        var totalAdded = 0
        val existingUris = rawTracks.value.mapNotNullTo(HashSet()) { it.audioUri }
        val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
        val removedLookup = withContext(Dispatchers.Default) { buildRemovedLookup(removedSnapshot) }
        val removedUris = removedLookup.uris
        val semaphore = Semaphore(4)
        val importedNow = System.currentTimeMillis()

        try {
            for (folderUri in folderUris) {
                val label = SameFolderTtmlFinder.extractFolderDisplayLabel(folderUri)
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = label,
                    foundAudio = totalFound,
                    addedTracks = totalAdded,
                )

                val baseFound = totalFound
                val entries = withContext(Dispatchers.IO) {
                    FolderAudioScanner.scanFolderTree(app, folderUri) { found ->
                        _folderScanProgress.value = FolderScanProgress(
                            isScanning = true,
                            folderLabel = label,
                            foundAudio = baseFound + found,
                            addedTracks = totalAdded,
                        )
                    }
                }
                totalFound += entries.size
                val candidates = entries.filter { it.audioUri !in existingUris && it.audioUri !in removedUris }

                for (batch in candidates.chunked(24)) {
                    val preparedBatch = withContext(Dispatchers.IO) {
                        coroutineScope {
                            batch.map { entry ->
                                async {
                                    semaphore.withPermit {
                                        val externalLyric = entry.matchedLyricUri?.let {
                                            FolderAudioScanner.readLyricText(app, it)
                                        }?.takeIf { raw ->
                                            LyricFormatParser.parse(raw, 180_000L) is TtmlParseResult.Success
                                        }
                                        val trackId = "local_${UUID.nameUUIDFromBytes(entry.audioUri.toByteArray(Charsets.UTF_8))}"
                                        // Always extract full metadata, embedded cover, lyrics, duration, and audio quality
                                        // so folder-imported tracks match MediaStore-imported tracks completely.
                                        val base = extractAudioMetadata(
                                            uri = Uri.parse(entry.audioUri),
                                            fallbackNameOverride = entry.baseName,
                                            explicitId = trackId,
                                            sizeHint = entry.sizeBytes,
                                            modifiedHint = entry.lastModifiedMs,
                                        )
                                        val resolvedTrack = if (base.album == "Local Import" && label.isNotBlank()) {
                                            base.copy(album = label)
                                        } else {
                                            base
                                        }
                                        val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(
                                            resolvedTrack.ttmlXml,
                                            resolvedTrack.lyricsSource,
                                        )
                                        val externalIsTtml = externalLyric != null &&
                                            LyricFormatParser.isTtmlContent(externalLyric)
                                        if (externalLyric != null &&
                                            (resolvedTrack.ttmlXml.isNullOrBlank() || (!hasEmbeddedTtml && externalIsTtml))
                                        ) {
                                            resolvedTrack.copy(
                                                ttmlXml = externalLyric,
                                                lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
                                            )
                                        } else {
                                            resolvedTrack
                                        }
                                    }
                                }
                            }.awaitAll()
                        }
                    }

                    val existingSnapshot = rawTracks.value
                    val notRemovedBatch = withContext(Dispatchers.Default) {
                        preparedBatch.filterNot { candidate -> removedLookup.matches(candidate) }
                    }
                    val mergeResult = withContext(Dispatchers.Default) {
                        TrackDeduplicator.deduplicateAndMerge(existingSnapshot + notRemovedBatch)
                    }
                    val existingIds = existingSnapshot.mapTo(HashSet()) { it.id }
                    val genuinelyNew = mergeResult.mergedTracks.filter { it.id !in existingIds }
                    val toUpsert = (genuinelyNew + mergeResult.updatedTracks).distinctBy { it.id }

                    if (toUpsert.isNotEmpty() || mergeResult.idsToDelete.isNotEmpty()) {
                        trackRepository.applyMerge(toUpsert, mergeResult.idsToDelete)
                        if (mergeResult.idsToDelete.isNotEmpty()) {
                            remapCurrentTrackAfterMerge(mergeResult, existingSnapshot + notRemovedBatch)
                        }
                    }
                    preparedBatch.forEach { it.audioUri?.let(existingUris::add) }
                    // Never change or auto-select the current track when a scan finishes
                    totalAdded += genuinelyNew.size
                    _folderScanProgress.value = FolderScanProgress(
                        isScanning = true,
                        folderLabel = label,
                        foundAudio = totalFound,
                        addedTracks = totalAdded,
                    )
                }
            }

            // Also update same-folder TTML lyrics on previously imported tracks (only for small counts or forced)
            val matchedLyrics = if (forceTtmlRescan || rawTracks.value.size <= 300) {
                scanTracksForSameFolderTtml(
                    uris = authorizedFolderUris.value + folderUris,
                    force = forceTtmlRescan,
                )
            } else {
                0
            }

            val existingIncomplete = rawTracks.value.filter { needsFolderMetadataBackfill(it) }
            if (existingIncomplete.isNotEmpty()) {
                backfillIncompleteFolderTracks(existingIncomplete, force = forceTtmlRescan)
            }

            val summary = buildList {
                if (totalAdded > 0) add("新增 $totalAdded 首音訊")
                if (matchedLyrics > 0) add("配對 $matchedLyrics 首歌詞")
                if (existingIncomplete.isNotEmpty()) add("背景補全 ${existingIncomplete.size} 首資訊")
            }
            if (summary.isNotEmpty()) {
                _toastMessage.tryEmit("資料夾掃描完成：${summary.joinToString("、")}")
            } else {
                _toastMessage.tryEmit("掃描完成（共發現 $totalFound 首音訊，無新增曲目）")
            }
        } finally {
            _folderScanProgress.value = FolderScanProgress(isScanning = false)
        }
    }

    fun clearAuthorizedFolders() {
        folderScanJob?.cancel()
        viewModelScope.launch {
            val foldersToClear = authorizedFolderUris.value
            val idsToRemove = rawTracks.value
                .filter { track ->
                    !TrackDeduplicator.isMediaStoreTrack(track) &&
                        FolderAudioScanner.belongsToAnyTreeUri(track.audioUri, foldersToClear)
                }
                .map { it.id }

            val activeRemoved = _currentTrackId.value in idsToRemove
            if (idsToRemove.isNotEmpty()) {
                trackRepository.deleteTracks(idsToRemove)
            }
            styleRepository.clearAuthorizedFolders()

            if (activeRemoved) {
                val remaining = rawTracks.value.filter { it.id !in idsToRemove }
                val next = remaining.firstOrNull()
                _currentTrackId.value = next?.id
                if (next == null) {
                    playbackController.clear()
                    lyriconBridge.onStopped()
                    _currentDocument.value = null
                    loadedTrackKey = null
                }
            }

            if (idsToRemove.isNotEmpty()) {
                _toastMessage.tryEmit("已清除授權資料夾，並自音樂庫移除 ${idsToRemove.size} 首曲目（未刪除原檔案，其他來源已保留）")
            } else {
                _toastMessage.tryEmit("已清除已授權的音樂資料夾")
            }
        }
    }

    private fun tryAutoLoadSameFolderTtml(track: TrackItem, force: Boolean) {
        val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(track.ttmlXml, track.lyricsSource)
        if (hasEmbeddedTtml) return
        val hasCurrentTtml = LyricFormatParser.isTtmlContent(track.ttmlXml)
        if (!force && hasCurrentTtml) return
        val app = getApplication<Application>()
        val folderUris = authorizedFolderUris.value
        sameFolderLookupJob?.cancel()
        sameFolderLookupJob = viewModelScope.launch {
            val matched = withContext(Dispatchers.IO) {
                SameFolderTtmlFinder.findMatchingTtml(
                    context = app,
                    audioUriString = track.audioUri,
                    fallbackTitle = track.title,
                    authorizedFolderUris = folderUris,
                )
            } ?: return@launch

            if (matched.content == track.ttmlXml) return@launch
            val parsed = LyricFormatParser.parse(matched.content, track.durationMs)
            if (parsed !is TtmlParseResult.Success) return@launch

            trackRepository.updateTtml(track.id, matched.content, TrackItem.LYRICS_SOURCE_EXTERNAL)
            if (_currentTrackId.value == track.id) {
                loadedTrackKey = "${track.id}|${matched.content.hashCode()}"
                if (_currentDocument.value != parsed.document) {
                    _currentDocument.value = parsed.document
                }
                lyriconBridge.syncSong(
                    track.copy(ttmlXml = matched.content, lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL),
                    parsed.document,
                    styleConfig.value,
                )
                _toastMessage.tryEmit("已自動讀取同名歌詞：${matched.fileName}")
            }
        }
    }

    private suspend fun scanTracksForSameFolderTtml(uris: Set<String>, force: Boolean): Int {
        val app = getApplication<Application>()
        val currentList = tracks.value
        if (currentList.isEmpty()) return 0

        var matchedCount = 0
        for (track in currentList) {
            val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(track.ttmlXml, track.lyricsSource)
            if (hasEmbeddedTtml) continue
            if (track.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true) && !track.audioUri.isNullOrBlank()) {
                val embedded = withContext(Dispatchers.IO) {
                    EmbeddedMediaMetadataExtractor.extractEmbeddedLyrics(app, Uri.parse(track.audioUri))
                }
                if (embedded != null && LyricFormatParser.isTtmlContent(embedded)) {
                    val parsedEmbedded = LyricFormatParser.parse(embedded, track.durationMs)
                    if (parsedEmbedded is TtmlParseResult.Success) {
                        trackRepository.updateTtml(track.id, embedded, TrackItem.LYRICS_SOURCE_EMBEDDED)
                        matchedCount++
                        if (currentTrack.value?.id == track.id) {
                            loadedTrackKey = "${track.id}|${embedded.hashCode()}"
                            if (_currentDocument.value != parsedEmbedded.document) {
                                _currentDocument.value = parsedEmbedded.document
                            }
                            lyriconBridge.syncSong(
                                track.copy(ttmlXml = embedded, lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED),
                                parsedEmbedded.document,
                                styleConfig.value,
                            )
                        }
                        continue
                    }
                }
            }
            val hasCurrentTtml = LyricFormatParser.isTtmlContent(track.ttmlXml)
            if (!force && hasCurrentTtml) continue
            val matched = withContext(Dispatchers.IO) {
                SameFolderTtmlFinder.findMatchingTtml(
                    context = app,
                    audioUriString = track.audioUri,
                    fallbackTitle = track.title,
                    authorizedFolderUris = uris,
                )
            } ?: continue
            if (matched.content == track.ttmlXml) continue
            val parsed = LyricFormatParser.parse(matched.content, track.durationMs)
            if (parsed !is TtmlParseResult.Success) continue

            trackRepository.updateTtml(track.id, matched.content, TrackItem.LYRICS_SOURCE_EXTERNAL)
            matchedCount++
            if (currentTrack.value?.id == track.id) {
                loadedTrackKey = "${track.id}|${matched.content.hashCode()}"
                if (_currentDocument.value != parsed.document) {
                    _currentDocument.value = parsed.document
                }
                lyriconBridge.syncSong(
                    track.copy(ttmlXml = matched.content, lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL),
                    parsed.document,
                    styleConfig.value,
                )
            }
        }
        return matchedCount
    }

    fun importTtmlFromUri(uri: Uri) {
        val app = getApplication<Application>()
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit("請先匯入一首本機音訊")
            return
        }
        viewModelScope.launch {
            val resultText = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }
                }.getOrNull()
            }
            if (resultText.isNullOrBlank()) {
                _toastMessage.tryEmit("無法讀取所選歌詞檔案（支援 .ttml / .elrc / .lrc / .txt）")
                return@launch
            }
            applyTtmlXml(resultText)
        }
    }

    fun importCoverFromUri(uri: Uri) {
        val app = getApplication<Application>()
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val updated = track.copy(coverUri = uri.toString())
            trackRepository.updateCover(track.id, uri.toString())
            playbackController.updateCurrentCover(updated)
            _toastMessage.tryEmit("已更新專輯封面")
        }
    }

    fun markTrashSeen() {
        viewModelScope.launch {
            styleRepository.setHasUnseenTrash(false)
        }
    }

    private fun remapCurrentTrackAfterMerge(
        mergeResult: TrackDeduplicator.MergeResult,
        beforeTracks: List<TrackItem>,
    ) {
        if (mergeResult.idsToDelete.isEmpty()) return

        val winnerByPath = HashMap<String, TrackItem>()
        val winnerByUri = HashMap<String, TrackItem>()
        for (candidate in mergeResult.mergedTracks) {
            TrackDeduplicator.canonicalPathOf(candidate)?.let { winnerByPath[it] = candidate }
            candidate.audioUri?.takeIf { it.isNotBlank() }?.let { winnerByUri[it] = candidate }
        }
        val oldTrackById = beforeTracks.associateBy { it.id }
        val idRemap = HashMap<String, String>()
        for (deletedId in mergeResult.idsToDelete) {
            val oldTrack = oldTrackById[deletedId] ?: continue
            val oldPath = TrackDeduplicator.canonicalPathOf(oldTrack)
            val winner = (if (oldPath != null) winnerByPath[oldPath] else null)
                ?: oldTrack.audioUri?.takeIf { it.isNotBlank() }?.let { winnerByUri[it] }
            if (winner != null && winner.id != deletedId) {
                idRemap[deletedId] = winner.id
            }
        }
        if (idRemap.isEmpty()) return

        // Keep every track in the frozen playback queue at its exact slot when duplicate IDs merge
        val snapshot = _queueSnapshotIds.value
        if (snapshot != null && snapshot.any { it in idRemap }) {
            _queueSnapshotIds.value = snapshot.map { idRemap[it] ?: it }.distinct()
        }
        val removed = _removedFromQueueIds.value
        if (removed.any { it in idRemap }) {
            _removedFromQueueIds.value = removed.mapTo(HashSet()) { idRemap[it] ?: it }
        }

        val currentId = _currentTrackId.value ?: return
        val winnerId = idRemap[currentId] ?: return
        val winner = mergeResult.mergedTracks.firstOrNull { it.id == winnerId } ?: return
        val winnerKey = "${winner.id}|${winner.ttmlXml.hashCode()}"
        _currentTrackId.value = winner.id
        loadedTrackKey = winnerKey
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(winner)
        playbackController.remapCurrentMediaId(winner.id)
        if (_currentDocument.value == null && !winner.ttmlXml.isNullOrBlank()) {
            parseAndPublishTtml(winner.ttmlXml, winner.durationMs, winnerKey)
            lyriconBridge.syncSong(winner, _currentDocument.value, styleConfig.value)
        }
    }

    fun deleteTrack(trackId: String) {
        viewModelScope.launch {
            val wasCurrent = currentTrack.value?.id == trackId
            trackRepository.markTrackRemoved(trackId)
            styleRepository.setHasUnseenTrash(true)
            _queueSnapshotIds.value = _queueSnapshotIds.value?.filterNot { it == trackId }
            if (wasCurrent) {
                sameFolderLookupJob?.cancel()
                _currentTrackId.value = null
                loadedTrackKey = null
                loadedTrackCanonicalPath = null
                _currentDocument.value = null
                playbackController.clear()
                lyriconBridge.onStopped()
            }
            _toastMessage.tryEmit("已從音樂庫中移除（不會再自動掃描加入）")
        }
    }

    fun restoreTrack(trackId: String) {
        viewModelScope.launch {
            trackRepository.restoreTrack(trackId)
            _toastMessage.tryEmit("已還原到音樂庫")
        }
    }

    fun restoreAllRemovedTracks() {
        viewModelScope.launch {
            val count = removedTracks.value.size
            if (count == 0) return@launch
            trackRepository.restoreAllRemovedTracks()
            _toastMessage.tryEmit("已還原 $count 首曲目到音樂庫")
        }
    }

    fun sendLyriconTestPing() {
        lyriconBridge.sendTestPing()
        _toastMessage.tryEmit("已發送測試歌詞至詞幕 Provider")
    }

    private fun needsFolderMetadataBackfill(track: TrackItem): Boolean {
        if (track.audioUri.isNullOrBlank()) return false
        if (TrackDeduplicator.isMediaStoreTrack(track)) return false
        return track.artist == "Local Folder" ||
            track.artist.isBlank() ||
            track.durationMs <= 0L ||
            track.durationMs == 180_000L ||
            track.coverUri.isNullOrBlank() ||
            track.audioFormat.isBlank() ||
            track.filePath.isBlank()
    }

    private fun backfillIncompleteFolderTracks(sourceTracks: List<TrackItem>, force: Boolean) {
        if (!force && folderBackfillJob?.isActive == true) return
        val targets = sourceTracks.filter { track ->
            needsFolderMetadataBackfill(track) && (force || track.id !in attemptedBackfillIds)
        }
        if (targets.isEmpty()) return
        if (force) {
            folderBackfillJob?.cancel()
        }
        val app = getApplication<Application>()
        val semaphore = Semaphore(3)
        folderBackfillJob = viewModelScope.launch {
            for (batch in targets.chunked(16)) {
                val updatedBatch = withContext(Dispatchers.IO) {
                    coroutineScope {
                        batch.map { track ->
                            async {
                                semaphore.withPermit {
                                    attemptedBackfillIds.add(track.id)
                                    val enriched = buildEnrichedTrack(app, track)
                                    if (enriched != track) enriched else null
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }
                if (updatedBatch.isNotEmpty()) {
                    val activeIds = rawTracks.value.mapTo(HashSet()) { it.id }
                    val safeBatch = updatedBatch.filter { it.id in activeIds }
                    if (safeBatch.isNotEmpty()) {
                        trackRepository.addTracks(safeBatch)
                        val activeId = _currentTrackId.value
                        safeBatch.firstOrNull { it.id == activeId }?.let { active ->
                            playbackController.updateCurrentCover(active)
                            if (!active.ttmlXml.isNullOrBlank() && loadedTrackKey != "${active.id}|${active.ttmlXml.hashCode()}") {
                                val parsed = LyricFormatParser.parse(active.ttmlXml, active.durationMs)
                                if (parsed is TtmlParseResult.Success) {
                                    loadedTrackKey = "${active.id}|${active.ttmlXml.hashCode()}"
                                    if (_currentDocument.value != parsed.document) {
                                        _currentDocument.value = parsed.document
                                    }
                                    lyriconBridge.syncSong(active, parsed.document, styleConfig.value)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun buildEnrichedTrack(app: Application, track: TrackItem): TrackItem {
        val audioUriStr = track.audioUri ?: return track
        val uri = Uri.parse(audioUriStr)
        val extracted = EmbeddedMediaMetadataExtractor.extract(app, uri, track.id)

        val isPlaceholderArtist = track.artist.isBlank() ||
            track.artist.equals("Local Folder", ignoreCase = true) ||
            track.artist.equals("Unknown Artist", ignoreCase = true)
        val isPlaceholderAlbum = track.album.isBlank() ||
            track.album.equals("Local Import", ignoreCase = true) ||
            track.album.equals("Local Folder", ignoreCase = true)

        val newTitle = if (track.title.isBlank()) {
            extracted.title?.takeIf { it.isNotBlank() } ?: track.title
        } else {
            extracted.title?.takeIf { it.isNotBlank() && track.artist.equals("Local Folder", ignoreCase = true) }
                ?: track.title
        }
        val newArtist = if (isPlaceholderArtist) {
            extracted.artist?.takeIf { it.isNotBlank() } ?: track.artist
        } else track.artist
        val newAlbumArtist = track.albumArtist.takeIf { it.isNotBlank() }
            ?: extracted.albumArtist.orEmpty()
        val newAlbum = if (isPlaceholderAlbum || track.artist.equals("Local Folder", ignoreCase = true)) {
            extracted.album?.takeIf { it.isNotBlank() } ?: track.album
        } else track.album
        val newDuration = if ((track.durationMs <= 0L || track.durationMs == 180_000L) && extracted.durationMs > 0L) {
            extracted.durationMs
        } else track.durationMs
        val newCover = track.coverUri?.takeIf { it.isNotBlank() } ?: extracted.coverUri
        val embeddedValid = extracted.embeddedLyrics?.takeIf { raw ->
            LyricFormatParser.parse(raw, newDuration) is TtmlParseResult.Success
        }
        val embeddedIsTtml = LyricFormatParser.isTtmlContent(embeddedValid)
        val hasCurrentEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(track.ttmlXml, track.lyricsSource)
        val shouldUseEmbedded = !embeddedValid.isNullOrBlank() && (
            track.ttmlXml.isNullOrBlank() || (!hasCurrentEmbeddedTtml && embeddedIsTtml)
        )
        val newLyrics = when {
            shouldUseEmbedded -> embeddedValid
            !track.ttmlXml.isNullOrBlank() -> track.ttmlXml
            else -> embeddedValid
        }
        val newLyricsSource = when {
            shouldUseEmbedded -> TrackItem.LYRICS_SOURCE_EMBEDDED
            !track.ttmlXml.isNullOrBlank() -> track.lyricsSource
            !embeddedValid.isNullOrBlank() -> TrackItem.LYRICS_SOURCE_EMBEDDED
            else -> ""
        }
        val newPath = track.filePath.takeIf { it.isNotBlank() }
            ?: TrackDeduplicator.resolveCanonicalPathFromUri(audioUriStr).orEmpty()
        val newFormat = track.audioFormat.takeIf { it.isNotBlank() } ?: extracted.audioFormat
        val newBitrate = if (track.bitrateKbps > 0) track.bitrateKbps else extracted.bitrateKbps
        val newSampleRate = if (track.sampleRateHz > 0) track.sampleRateHz else extracted.sampleRateHz
        val newBitDepth = if (track.bitDepth > 0) track.bitDepth else extracted.bitDepth
        val newTrackNumber = if (track.trackNumber > 0) track.trackNumber else extracted.trackNumber
        val newDiscNumber = if (track.discNumber > 0) track.discNumber else extracted.discNumber
        val newReplayGainDb = track.replayGainDb ?: extracted.replayGainDb
        val newReplayGainPeak = track.replayGainPeak ?: extracted.replayGainPeak

        return track.copy(
            title = newTitle,
            artist = newArtist,
            album = newAlbum,
            albumArtist = newAlbumArtist,
            durationMs = newDuration,
            coverUri = newCover,
            ttmlXml = newLyrics,
            lyricsSource = newLyricsSource,
            filePath = newPath,
            audioFormat = newFormat,
            bitrateKbps = newBitrate,
            sampleRateHz = newSampleRate,
            bitDepth = newBitDepth,
            trackNumber = newTrackNumber,
            discNumber = newDiscNumber,
            replayGainDb = newReplayGainDb,
            replayGainPeak = newReplayGainPeak,
        )
    }

    private fun upgradeExternalTracksWithEmbeddedTtml(candidates: List<TrackItem>) {
        if (embeddedUpgradeJob?.isActive == true) return
        val app = getApplication<Application>()
        val targets = candidates.filter { it.id !in attemptedEmbeddedUpgradeIds }
        if (targets.isEmpty()) return
        targets.forEach { attemptedEmbeddedUpgradeIds.add(it.id) }
        val semaphore = Semaphore(3)
        embeddedUpgradeJob = viewModelScope.launch {
            for (batch in targets.chunked(16)) {
                val upgraded = withContext(Dispatchers.IO) {
                    coroutineScope {
                        batch.map { track ->
                            async {
                                semaphore.withPermit {
                                    val uriStr = track.audioUri ?: return@withPermit null
                                    val embedded = EmbeddedMediaMetadataExtractor.extractEmbeddedLyrics(
                                        app,
                                        Uri.parse(uriStr),
                                    ) ?: return@withPermit null
                                    if (!LyricFormatParser.isTtmlContent(embedded)) return@withPermit null
                                    val parsed = LyricFormatParser.parse(embedded, track.durationMs)
                                    if (parsed is TtmlParseResult.Success) {
                                        Triple(track, embedded, parsed.document)
                                    } else {
                                        null
                                    }
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }
                for ((track, embedded, doc) in upgraded) {
                    trackRepository.updateTtml(track.id, embedded, TrackItem.LYRICS_SOURCE_EMBEDDED)
                    if (_currentTrackId.value == track.id) {
                        loadedTrackKey = "${track.id}|${embedded.hashCode()}"
                        if (_currentDocument.value != doc) {
                            _currentDocument.value = doc
                        }
                        lyriconBridge.syncSong(
                            track.copy(ttmlXml = embedded, lyricsSource = TrackItem.LYRICS_SOURCE_EMBEDDED),
                            doc,
                            styleConfig.value,
                        )
                    }
                }
            }
        }
    }

    private fun tryLazyEnrichTrackMetadata(track: TrackItem) {
        val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(track.ttmlXml, track.lyricsSource)
        if (hasEmbeddedTtml && !track.coverUri.isNullOrBlank() &&
            !needsFolderMetadataBackfill(track)
        ) return
        val app = getApplication<Application>()
        lazyEnrichJob?.cancel()
        lazyEnrichJob = viewModelScope.launch {
            val enriched = withContext(Dispatchers.IO) {
                buildEnrichedTrack(app, track)
            }
            if (enriched == track) return@launch
            trackRepository.addTrack(enriched)
            if (enriched.coverUri != track.coverUri && enriched.coverUri != null) {
                playbackController.updateCurrentCover(enriched)
            }
            val newLyrics = enriched.ttmlXml
            if (newLyrics != track.ttmlXml && !newLyrics.isNullOrBlank()) {
                val parsed = LyricFormatParser.parse(newLyrics, enriched.durationMs)
                if (parsed is TtmlParseResult.Success && _currentTrackId.value == track.id) {
                    loadedTrackKey = "${track.id}|${newLyrics.hashCode()}"
                    if (_currentDocument.value != parsed.document) {
                        _currentDocument.value = parsed.document
                    }
                    lyriconBridge.syncSong(enriched, parsed.document, styleConfig.value)
                }
            }
        }
    }

    private fun tryLazyExtractReplayGain(track: TrackItem, force: Boolean = false) {
        if (track.replayGainDb != null) return
        val uriStr = track.audioUri?.takeIf { it.isNotBlank() } ?: return
        if (!force && track.id in attemptedReplayGainIds) return
        val app = getApplication<Application>()
        lazyReplayGainJob?.cancel()
        lazyReplayGainJob = viewModelScope.launch {
            if (!force && !styleRepository.replayGainEnabledFlow.first()) return@launch
            attemptedReplayGainIds.add(track.id)
            val info = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractReplayGain(app, Uri.parse(uriStr))
            }
            if (info.gainDb == null && info.peak == null) return@launch
            val updated = track.copy(
                replayGainDb = info.gainDb ?: track.replayGainDb,
                replayGainPeak = info.peak ?: track.replayGainPeak,
            )
            if (updated == track) return@launch
            trackRepository.addTrack(updated)
            if (_currentTrackId.value == track.id) {
                playbackController.updateCurrentCover(updated)
            }
        }
    }

    private fun extractAudioMetadata(
        uri: Uri,
        fallbackNameOverride: String? = null,
        explicitId: String? = null,
        sizeHint: Long = 0L,
        modifiedHint: Long = 0L,
    ): TrackItem {
        val app = getApplication<Application>()
        val trackId = explicitId ?: "local_${UUID.randomUUID()}"
        val extracted = EmbeddedMediaMetadataExtractor.extract(app, uri, trackId)
        val queried = queryFileColumns(uri)
        val fallbackName = fallbackNameOverride?.takeIf { it.isNotBlank() }
            ?: queried.first?.substringBeforeLast('.')
            ?: "Local Audio"
        val sizeBytes = if (sizeHint > 0L) sizeHint else queried.second
        val modMs = if (modifiedHint > 0L) modifiedHint else System.currentTimeMillis()
        return TrackItem(
            id = trackId,
            title = extracted.title?.takeIf { it.isNotBlank() } ?: fallbackName,
            artist = extracted.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
            album = extracted.album?.takeIf { it.isNotBlank() } ?: "Local Import",
            albumArtist = extracted.albumArtist.orEmpty(),
            durationMs = extracted.durationMs,
            audioUri = uri.toString(),
            coverUri = extracted.coverUri,
            ttmlXml = extracted.embeddedLyrics,
            lyricsSource = if (!extracted.embeddedLyrics.isNullOrBlank()) TrackItem.LYRICS_SOURCE_EMBEDDED else "",
            isDemo = false,
            accentHex = 0xFF5CE1E6,
            secondaryAccentHex = 0xFF9F7AEA,
            createdAtMs = modMs,
            modifiedAtMs = modMs,
            importedAtMs = System.currentTimeMillis(),
            fileSizeBytes = sizeBytes,
            filePath = TrackDeduplicator.resolveCanonicalPathFromUri(uri.toString()).orEmpty(),
            audioFormat = extracted.audioFormat.ifBlank {
                com.example.model.AudioQualityClassifier.normalizeCodecLabel(null, queried.first).orEmpty()
            },
            bitrateKbps = extracted.bitrateKbps,
            sampleRateHz = extracted.sampleRateHz,
            bitDepth = extracted.bitDepth,
            trackNumber = extracted.trackNumber,
            discNumber = extracted.discNumber,
            replayGainDb = extracted.replayGainDb,
            replayGainPeak = extracted.replayGainPeak,
        )
    }

    private fun queryFileColumns(uri: Uri): Pair<String?, Long> {
        val app = getApplication<Application>()
        return runCatching {
            app.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = if (!cursor.isNull(0)) cursor.getString(0) else null
                    val size = if (!cursor.isNull(1)) cursor.getLong(1).coerceAtLeast(0L) else 0L
                    name to size
                } else {
                    null to 0L
                }
            } ?: (null to 0L)
        }.getOrDefault(null to 0L)
    }

    fun onAppResumed() {
        isAppForeground = true
        val cfg = styleConfig.value
        if (cfg.lyriconEnabled) {
            lyriconBridge.initialize(true)
            val track = currentTrack.value
            val hasDocLines = _currentDocument.value?.lines?.isNotEmpty() == true
            if (track != null && (!lyriconBridge.hasSyncedSong() || (!lyriconBridge.hasSyncedLyrics() && hasDocLines))) {
                lyriconBridge.syncSong(track, _currentDocument.value, cfg)
            }
        }
        refreshCurrentTrackLiveNow(checkSafLyrics = true, forceDeepCheck = false)
    }

    fun onAppStopped() {
        isAppForeground = false
    }

    fun refreshCurrentTrackLiveNow(
        checkSafLyrics: Boolean = false,
        forceDeepCheck: Boolean = false,
    ) {
        val track = currentTrack.value ?: return
        if (track.isDemo) return
        liveSyncJob?.cancel()
        liveSyncJob = viewModelScope.launch {
            checkActiveTrackForLiveChanges(
                track = track,
                forceDeepCheck = forceDeepCheck,
                checkSafLyrics = checkSafLyrics,
            )
        }
    }

    private fun buildTrackMetaKey(track: TrackItem): String {
        return buildString {
            append(track.id)
            append('|').append(track.title)
            append('|').append(track.artist)
            append('|').append(track.album)
            append('|').append(track.albumArtist)
            append('|').append(track.durationMs)
            append('|').append(track.coverUri.orEmpty())
            append('|').append(track.lyricsSource)
            append('|').append(track.audioFormat)
            append('|').append(track.bitrateKbps)
            append('|').append(track.sampleRateHz)
            append('|').append(track.bitDepth)
            append('|').append(track.trackNumber)
            append('|').append(track.discNumber)
        }
    }

    private fun scheduleMediaStoreLiveRefresh() {
        mediaStoreDebounceJob?.cancel()
        mediaStoreDebounceJob = viewModelScope.launch {
            delay(MEDIASTORE_DEBOUNCE_MS)
            refreshCurrentTrackLiveNow(checkSafLyrics = true, forceDeepCheck = true)
            executeSilentMediaStoreLiveRefresh()
        }
    }

    private fun hasAudioReadPermission(): Boolean {
        val app = getApplication<Application>()
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
    }

    private suspend fun checkActiveTrackForLiveChanges(
        track: TrackItem,
        forceDeepCheck: Boolean,
        checkSafLyrics: Boolean,
    ) {
        val app = getApplication<Application>()
        val folderUris = authorizedFolderUris.value
        val newSig = withContext(Dispatchers.IO) {
            TrackLiveSyncHelper.readSourceSignature(app, track)
        }
        if (_currentTrackId.value != track.id) return

        val isNewObservation = lastObservedTrackId != track.id || lastObservedSignature == null
        val prevSig = lastObservedSignature
        val refreshMetadata: Boolean
        val refreshLyric: Boolean
        val externalLyricRemoved: Boolean

        val recoverCurrentDocumentIfMissing = {
            val activeKey = "${track.id}|${track.ttmlXml.hashCode()}"
            if (_currentDocument.value == null && !track.ttmlXml.isNullOrBlank() && failedParseTrackKey != activeKey) {
                loadedTrackKey = activeKey
                loadedTrackMetaKey = buildTrackMetaKey(track)
                loadedTrackDurationMs = track.durationMs
                loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(track)
                parseAndPublishTtml(track.ttmlXml, track.durationMs, activeKey)
                lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
            }
        }

        if (isNewObservation || prevSig == null) {
            lastObservedTrackId = track.id
            lastObservedSignature = newSig
            val audioStale = TrackLiveSyncHelper.isAudioFileStaleComparedToTrack(newSig, track)
            refreshMetadata = audioStale || forceDeepCheck
            refreshLyric = newSig.lyricFilePath != null || checkSafLyrics
            externalLyricRemoved = false
            if (!refreshMetadata && !refreshLyric) {
                recoverCurrentDocumentIfMissing()
                return
            }
        } else {
            val audioChanged = newSig.hasAudioChangedFrom(prevSig)
            val msChanged = newSig.hasMediaStoreChangedFrom(prevSig)
            val lyricChanged = newSig.hasLyricChangedFrom(prevSig)
            // Treat a sibling lyric as deleted only when its parent folder is accessible/readable
            // AND the previous file genuinely no longer exists on disk (avoids clearing lyrics
            // during a transient 0-byte rewrite or brief background storage restriction).
            val prevLyricPath = prevSig.lyricFilePath
            val genuinelyRemoved = prevLyricPath != null &&
                newSig.lyricFilePath == null &&
                withContext(Dispatchers.IO) {
                    runCatching {
                        val prevFile = File(prevLyricPath)
                        val parent = prevFile.parentFile
                        parent != null && parent.isDirectory && parent.canRead() && !prevFile.exists()
                    }.getOrDefault(false)
                }

            if (!forceDeepCheck && !audioChanged && !msChanged && !lyricChanged && !checkSafLyrics) {
                recoverCurrentDocumentIfMissing()
                return
            }

            lastObservedSignature = newSig
            refreshMetadata = audioChanged || msChanged || forceDeepCheck
            refreshLyric = lyricChanged || audioChanged || checkSafLyrics || genuinelyRemoved
            externalLyricRemoved = genuinelyRemoved
        }

        val result = withContext(Dispatchers.IO) {
            TrackLiveSyncHelper.refreshTrackFromSource(
                context = app,
                track = track,
                authorizedFolderUris = folderUris,
                refreshMetadata = refreshMetadata,
                refreshLyric = refreshLyric,
                checkSafLyrics = checkSafLyrics,
                externalLyricRemoved = externalLyricRemoved,
                audioModifiedMsHint = newSig.audioModifiedMs,
                audioSizeBytesHint = newSig.audioSizeBytes,
            )
        }
        if (result == null) {
            if (_currentTrackId.value == track.id) {
                recoverCurrentDocumentIfMissing()
            }
            return
        }

        if (_currentTrackId.value != track.id) return
        val updated = result.updatedTrack
        trackRepository.addTrack(updated)

        val updatedKey = "${updated.id}|${updated.ttmlXml.hashCode()}"
        loadedTrackKey = updatedKey
        loadedTrackMetaKey = buildTrackMetaKey(updated)
        loadedTrackDurationMs = updated.durationMs
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(updated)

        val needsRecoveryParse = _currentDocument.value == null &&
            !updated.ttmlXml.isNullOrBlank() &&
            failedParseTrackKey != updatedKey
        if (result.lyricsChanged || result.durationChanged || needsRecoveryParse) {
            parseAndPublishTtml(updated.ttmlXml, updated.durationMs, updatedKey)
        }
        playbackController.updateCurrentCover(updated)
        lyriconBridge.syncSong(updated, _currentDocument.value, styleConfig.value)
    }

    private fun executeSilentMediaStoreLiveRefresh() {
        if (!hasAudioReadPermission()) return
        if (folderScanJob?.isActive == true || liveMediaStoreRefreshJob?.isActive == true) return
        val app = getApplication<Application>()
        liveMediaStoreRefreshJob = viewModelScope.launch {
            val scanned = withContext(Dispatchers.IO) {
                MediaStoreAudioScanner.scanAllAudio(app, includeSiblingLyrics = false)
            }
            if (scanned.isEmpty()) return@launch
            val existingList = rawTracks.value
            val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
            val activeId = _currentTrackId.value

            val (newTracks, toUpsert) = withContext(Dispatchers.Default) {
                val removedLookup = buildRemovedLookup(removedSnapshot)
                val existingById = existingList.associateBy { it.id }
                val existingByPath = HashMap<String, TrackItem>(existingList.size * 2)
                for (item in existingList) {
                    TrackDeduplicator.canonicalPathOf(item)?.let { existingByPath[it] = item }
                }

                val added = mutableListOf<TrackItem>()
                val upserts = mutableListOf<TrackItem>()
                for (fresh in scanned) {
                    if (removedLookup.matches(fresh)) continue
                    val existing = existingById[fresh.id]
                        ?: TrackDeduplicator.canonicalPathOf(fresh)?.let { existingByPath[it] }
                    if (existing == null) {
                        added.add(fresh)
                        upserts.add(fresh)
                    } else if (existing.id != activeId && !isMediaStoreRowUnchanged(existing, fresh)) {
                        TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existing, fresh)?.let { updated ->
                            upserts.add(updated)
                        }
                    }
                }
                added to upserts.distinctBy { it.id }
            }

            if (toUpsert.isNotEmpty()) {
                trackRepository.applyMerge(toUpsert, emptyList())
                if (newTracks.isNotEmpty()) {
                    scheduleSiblingLyricBackfill(newTracks)
                }
            }
        }
    }

    private fun scheduleSiblingLyricBackfill(candidates: List<TrackItem>) {
        val targets = candidates.filter { it.ttmlXml.isNullOrBlank() && it.filePath.isNotBlank() }
        if (targets.isEmpty()) return
        siblingLyricBackfillJob?.cancel()
        siblingLyricBackfillJob = viewModelScope.launch {
            val matchedById = withContext(Dispatchers.IO) {
                MediaStoreAudioScanner.backfillSiblingLyricsByDirectory(targets)
            }
            if (matchedById.isEmpty()) return@launch
            val latestById = rawTracks.value.associateBy { it.id }
            val updated = matchedById.mapNotNull { (id, lyric) ->
                val current = latestById[id] ?: return@mapNotNull null
                if (!current.ttmlXml.isNullOrBlank()) return@mapNotNull null
                current.copy(
                    ttmlXml = lyric,
                    lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL,
                )
            }
            if (updated.isNotEmpty()) {
                trackRepository.applyMerge(updated, emptyList())
            }
        }
    }

    private class RemovedTrackLookup(
        val ids: Set<String>,
        val uris: Set<String>,
        val paths: Set<String>,
    ) {
        fun matches(candidate: TrackItem): Boolean {
            if (candidate.id in ids) return true
            val uri = candidate.audioUri
            if (!uri.isNullOrBlank() && uri in uris) return true
            val path = TrackDeduplicator.canonicalPathOf(candidate)
            return path != null && path in paths
        }
    }

    private fun buildRemovedLookup(removedSnapshot: List<TrackItem>): RemovedTrackLookup {
        if (removedSnapshot.isEmpty()) {
            return RemovedTrackLookup(emptySet(), emptySet(), emptySet())
        }
        val ids = HashSet<String>(removedSnapshot.size * 2)
        val uris = HashSet<String>(removedSnapshot.size * 2)
        val paths = HashSet<String>(removedSnapshot.size * 2)
        for (item in removedSnapshot) {
            ids.add(item.id)
            item.audioUri?.takeIf { it.isNotBlank() }?.let(uris::add)
            TrackDeduplicator.canonicalPathOf(item)?.let(paths::add)
        }
        return RemovedTrackLookup(ids, uris, paths)
    }

    private fun isMediaStoreRowUnchanged(existing: TrackItem, fresh: TrackItem): Boolean {
        return existing.id == fresh.id &&
            existing.title == fresh.title &&
            existing.artist == fresh.artist &&
            existing.album == fresh.album &&
            existing.albumArtist == fresh.albumArtist &&
            existing.durationMs == fresh.durationMs &&
            existing.fileSizeBytes == fresh.fileSizeBytes &&
            existing.modifiedAtMs == fresh.modifiedAtMs &&
            existing.filePath == fresh.filePath &&
            existing.audioFormat == fresh.audioFormat &&
            existing.bitrateKbps == fresh.bitrateKbps &&
            existing.trackNumber == fresh.trackNumber &&
            existing.discNumber == fresh.discNumber &&
            (!existing.coverUri.isNullOrBlank() || fresh.coverUri.isNullOrBlank())
    }

    override fun onCleared() {
        runCatching {
            getApplication<Application>().contentResolver.unregisterContentObserver(mediaStoreObserver)
        }
        liveSyncJob?.cancel()
        mediaStoreDebounceJob?.cancel()
        liveMediaStoreRefreshJob?.cancel()
        siblingLyricBackfillJob?.cancel()
        lyriconBridge.release()
        playbackController.release()
        super.onCleared()
    }

    companion object {
        private const val ACTIVE_TRACK_POLL_INTERVAL_MS = 2_000L
        private const val MEDIASTORE_DEBOUNCE_MS = 600L

        internal fun resolveInitialNavigationState(
            configuredMode: com.example.model.StartupScreenMode,
            recoveryMode: RecoveryMode,
            checkpoint: PlayerStateCheckpoint,
        ): InitialNavigationState {
            if (recoveryMode != RecoveryMode.NORMAL_RESUME ||
                configuredMode == com.example.model.StartupScreenMode.LAST_EXIT
            ) {
                val restoredDest = runCatching {
                    AppDestination.valueOf(checkpoint.destination)
                }.getOrDefault(AppDestination.PLAYER)
                return InitialNavigationState(
                    destination = restoredDest,
                    showingLyrics = checkpoint.showingLyrics,
                    showMvMode = checkpoint.showMvMode && restoredDest == AppDestination.PLAYER,
                )
            }
            return when (configuredMode) {
                com.example.model.StartupScreenMode.FULLSCREEN_MV -> InitialNavigationState(
                    destination = AppDestination.PLAYER,
                    showingLyrics = false,
                    showMvMode = true,
                )
                com.example.model.StartupScreenMode.COVER -> InitialNavigationState(
                    destination = AppDestination.PLAYER,
                    showingLyrics = false,
                    showMvMode = false,
                )
                com.example.model.StartupScreenMode.LYRICS -> InitialNavigationState(
                    destination = AppDestination.PLAYER,
                    showingLyrics = true,
                    showMvMode = false,
                )
                com.example.model.StartupScreenMode.LIBRARY -> InitialNavigationState(
                    destination = AppDestination.LIBRARY,
                    showingLyrics = false,
                    showMvMode = false,
                )
                com.example.model.StartupScreenMode.LAST_EXIT -> InitialNavigationState(
                    destination = AppDestination.PLAYER,
                    showingLyrics = true,
                    showMvMode = false,
                )
            }
        }
    }
}
