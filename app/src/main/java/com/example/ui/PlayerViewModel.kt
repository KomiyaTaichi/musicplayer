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
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppBackupManager
import com.example.data.AppDatabase
import com.example.data.AppLanguageManager
import com.example.data.BackupSummary
import com.example.data.CoverCacheLocationConfig
import com.example.data.CoverCacheLocationType
import com.example.data.CoverCacheMigrationMode
import com.example.data.CoverCacheOption
import com.example.data.CoverCacheStorageManager
import com.example.data.CoverCacheTaskProgress
import com.example.data.LaunchRecoveryResult
import com.example.data.PlayerStateCheckpoint
import com.example.data.PlayerStateCheckpointStore
import com.example.data.RecoveryMode
import com.example.data.StorageBreakdown
import com.example.data.StorageTaskPhase
import com.example.data.StylePreferencesRepository
import com.example.data.TrackRepository
import com.example.lyricon.LyriconBridge
import com.example.model.AlbumGroup
import com.example.model.AlbumSortOption
import com.example.model.ArtistSortOption
import com.example.model.AudioDecoderMode
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputDevice
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import com.example.model.LibraryCatalog
import com.example.model.LibraryGroups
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
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.GlobalFontManager
import com.example.util.TrackLiveSyncHelper
import com.example.util.TrackSourceSignature
import kotlin.math.roundToInt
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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

    private fun localizedCtx() = AppLanguageManager.wrapContext(getApplication<Application>())

    private fun s(@StringRes resId: Int, vararg args: Any): String =
        localizedCtx().getString(resId, *args)

    private val sessionHost = com.example.playback.PlaybackSessionHost.getInstance(application)
    private val database = sessionHost.database
    private val trackRepository = sessionHost.trackRepository
    private val styleRepository = sessionHost.styleRepository
    private val checkpointStore = sessionHost.checkpointStore
    private val launchRecovery: LaunchRecoveryResult = sessionHost.launchRecovery
    val initialCheckpoint: PlayerStateCheckpoint = sessionHost.initialCheckpoint

    private val lyriconBridge = sessionHost.lyriconBridge
    private val queueController = sessionHost.queueController
    private val playbackController = sessionHost.playbackController

    private val rawTracks: StateFlow<List<TrackItem>> = sessionHost.rawTracks

    val sortOption: StateFlow<LibrarySortOption> = sessionHost.sortOption

    val artistSortOption: StateFlow<ArtistSortOption> = styleRepository.artistSortOptionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ArtistSortOption(),
    )

    val albumSortOption: StateFlow<AlbumSortOption> = styleRepository.albumSortOptionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AlbumSortOption(),
    )

    val tracks: StateFlow<List<TrackItem>> = sessionHost.tracks

    val libraryGroups: StateFlow<LibraryGroups> = sessionHost.libraryGroups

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

    private val _queueSnapshotIds = sessionHost.queueSnapshotIds
    private val _removedFromQueueIds = sessionHost.removedFromQueueIds
    private val _restrictQueueToCustomOrder = sessionHost.restrictQueueToCustomOrder
    private val _albumSequentialOverride = sessionHost.albumSequentialOverride

    val playbackQueue: StateFlow<List<TrackItem>> = sessionHost.playbackQueue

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

    val playbackMode: StateFlow<PlaybackMode> = sessionHost.playbackMode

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
        styleRepository.screenOrientationModeFlow
            .onEach { checkpointStore.setScreenOrientationMode(it) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = checkpointStore.getScreenOrientationMode(),
            )

    val globalDisplayScale: StateFlow<Float> =
        styleRepository.globalDisplayScaleFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = StylePreferencesRepository.DEFAULT_GLOBAL_DISPLAY_SCALE,
        )

    val globalFontConfig: StateFlow<GlobalFontConfig> =
        styleRepository.globalFontConfigFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = GlobalFontConfig(),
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

    val audioOutputMode: StateFlow<com.example.model.AudioOutputMode> = styleRepository.audioOutputModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.example.model.AudioOutputMode.HIGH_PRECISION_FLOAT,
    )

    val audioOutputTelemetry: StateFlow<com.example.model.AudioOutputTelemetry> = sessionHost.audioOutputTelemetry

    val replayGainEnabled: StateFlow<Boolean> = styleRepository.replayGainEnabledFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val activeAudioOutput: StateFlow<AudioOutputDevice> = sessionHost.activeAudioOutput
    val connectedAudioOutputs: StateFlow<List<AudioOutputDevice>> = sessionHost.connectedAudioOutputs
    val deviceLyricOffsets: StateFlow<List<AudioDeviceOffsetProfile>> = sessionHost.deviceLyricOffsets
    val activeDeviceLyricOffsetMs: StateFlow<Long> = sessionHost.activeDeviceLyricOffsetMs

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
        styleRepository.mvOrientationModeFlow
            .onEach { checkpointStore.setMvOrientationMode(it) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = checkpointStore.getMvOrientationMode(),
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

    val mvShowGestureHint: StateFlow<Boolean> = styleRepository.mvShowGestureHintFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvGestureHintOpacityPercent: StateFlow<Int> = styleRepository.mvGestureHintOpacityPercentFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT,
    )

    val mvGestureHintScale: StateFlow<Float> = styleRepository.mvGestureHintScaleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_SCALE,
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

    val mvHarmonyAsMainLine: StateFlow<Boolean> = styleRepository.mvHarmonyAsMainLineFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val mvHarmonyFollowMainStyle: StateFlow<Boolean> = styleRepository.mvHarmonyFollowMainStyleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true,
    )

    val mvHarmonyScale: StateFlow<Float> = styleRepository.mvHarmonyScaleFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.example.model.LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    )

    val mvHarmonyFontSizeSp: StateFlow<Float> = styleRepository.mvHarmonyFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_SIZE_SP,
    )

    val mvHarmonyTranslationFontSizeSp: StateFlow<Float> = styleRepository.mvHarmonyTranslationFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
    )

    val mvHarmonyFontWeight: StateFlow<Int> = styleRepository.mvHarmonyFontWeightFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_WEIGHT,
    )

    val mvHarmonyRubySizeRatio: StateFlow<Float> = styleRepository.mvHarmonyRubySizeRatioFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO,
    )

    val mvHarmonyRubySpacingDp: StateFlow<Float> = styleRepository.mvHarmonyRubySpacingDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SPACING_DP,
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

    val karaokeLineTimedFollowFontSize: StateFlow<Boolean> = styleRepository.karaokeLineTimedFollowFontSizeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_FOLLOW_FONT_SIZE,
    )

    val karaokeLineTimedFontSizeSp: StateFlow<Float> = styleRepository.karaokeLineTimedFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_FONT_SIZE_SP,
    )

    val mvPreviewFontSizeSp: StateFlow<Float> = styleRepository.mvPreviewFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_PREVIEW_FONT_SIZE_SP,
    )

    val mvPreviewRubyFontSizeSp: StateFlow<Float> = styleRepository.mvPreviewRubyFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_PREVIEW_RUBY_FONT_SIZE_SP,
    )

    val mvPreviewTranslationFontSizeSp: StateFlow<Float> = styleRepository.mvPreviewTranslationFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_PREVIEW_TRANSLATION_FONT_SIZE_SP,
    )

    val mvPreviewGapPortraitDp: StateFlow<Float> = styleRepository.mvPreviewGapPortraitDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_PREVIEW_GAP_PORTRAIT_DP,
    )

    val mvPreviewGapLandscapeDp: StateFlow<Float> = styleRepository.mvPreviewGapLandscapeDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_MV_PREVIEW_GAP_LANDSCAPE_DP,
    )

    val karaokeLineTimedPreviewFontSizeSp: StateFlow<Float> = styleRepository.karaokeLineTimedPreviewFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_FONT_SIZE_SP,
    )

    val karaokeLineTimedPreviewTranslationFontSizeSp: StateFlow<Float> = styleRepository.karaokeLineTimedPreviewTranslationFontSizeSpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_TRANSLATION_FONT_SIZE_SP,
    )

    val karaokeLineTimedPreviewGapPortraitDp: StateFlow<Float> = styleRepository.karaokeLineTimedPreviewGapPortraitDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_PORTRAIT_DP,
    )

    val karaokeLineTimedPreviewGapLandscapeDp: StateFlow<Float> = styleRepository.karaokeLineTimedPreviewGapLandscapeDpFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_LINE_TIMED_PREVIEW_GAP_LANDSCAPE_DP,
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

    val karaokeEnhancedColorContrast: StateFlow<Boolean> = styleRepository.karaokeEnhancedColorContrastFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StylePreferencesRepository.DEFAULT_KARAOKE_ENHANCED_COLOR_CONTRAST,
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

    private val _isMvModeActive = MutableStateFlow(initialNavigationState.showMvMode)
    val isMvModeActive: StateFlow<Boolean> = _isMvModeActive.asStateFlow()

    val resolvedOrientationMode: StateFlow<com.example.model.ScreenOrientationMode> =
        combine(
            _isMvModeActive,
            mvOrientationMode,
            screenOrientationMode,
        ) { mvActive, mvMode, globalMode ->
            resolveTargetOrientationMode(
                isMvModeActive = mvActive,
                mvOrientationMode = mvMode,
                globalOrientationMode = globalMode,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = resolveTargetOrientationMode(
                isMvModeActive = initialNavigationState.showMvMode,
                mvOrientationMode = mvOrientationMode.value,
                globalOrientationMode = screenOrientationMode.value,
            ),
        )

    private val _startupScreenMode = MutableStateFlow(checkpointStore.getStartupScreenMode())
    val startupScreenMode: StateFlow<com.example.model.StartupScreenMode> = _startupScreenMode.asStateFlow()

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    private val _restoreSuccessSummary = MutableStateFlow<BackupSummary?>(null)
    val restoreSuccessSummary: StateFlow<BackupSummary?> = _restoreSuccessSummary.asStateFlow()

    private val _storageBreakdown = MutableStateFlow(StorageBreakdown())
    val storageBreakdown: StateFlow<StorageBreakdown> = _storageBreakdown.asStateFlow()

    private val _coverCacheOptions = MutableStateFlow<List<CoverCacheOption>>(emptyList())
    val coverCacheOptions: StateFlow<List<CoverCacheOption>> = _coverCacheOptions.asStateFlow()

    private val _storageTaskProgress = MutableStateFlow(CoverCacheTaskProgress())
    val storageTaskProgress: StateFlow<CoverCacheTaskProgress> = _storageTaskProgress.asStateFlow()

    private val _pendingCustomCoverCacheTarget = MutableStateFlow<CoverCacheOption?>(null)
    val pendingCustomCoverCacheTarget: StateFlow<CoverCacheOption?> = _pendingCustomCoverCacheTarget.asStateFlow()
    private var storageTaskJob: Job? = null

    private val _styleConfig = sessionHost.styleConfig
    val styleConfig: StateFlow<LyricStyleConfig> = _styleConfig.asStateFlow()
    private var styleSaveJob: Job? = null

    val authorizedFolderUris: StateFlow<Set<String>> = sessionHost.authorizedFolderUris

    val isPlaying: StateFlow<Boolean> = playbackController.isPlaying
    val positionMs: StateFlow<Long> = playbackController.positionMs
    val durationMs: StateFlow<Long> = playbackController.durationMs
    val lyriconStatus: StateFlow<LyriconStatus> = lyriconBridge.status

    private val _currentTrackId = sessionHost.currentTrackId
    val currentTrack: StateFlow<TrackItem?> = sessionHost.currentTrack

    private val _currentDocument = sessionHost.currentDocument
    val currentDocument: StateFlow<TtmlDocument?> = _currentDocument.asStateFlow()

    private val _toastMessage = sessionHost.toastMessage
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _recoveryNotice = MutableStateFlow<String?>(
        if (sessionHost.recoveryNoticeConsumed) {
            null
        } else {
            when (launchRecovery.mode) {
                RecoveryMode.NORMAL_RESUME -> null
                RecoveryMode.ROLLBACK_TO_LAST_GOOD -> s(R.string.vm_recovery_rollback)
                RecoveryMode.SAFE_RESET -> s(R.string.vm_recovery_safe_reset)
            }
        }
    )
    val recoveryNotice: StateFlow<String?> = _recoveryNotice.asStateFlow()

    private val _folderScanProgress = MutableStateFlow(FolderScanProgress())
    val folderScanProgress: StateFlow<FolderScanProgress> = _folderScanProgress.asStateFlow()

    private val _coverRefreshVersion = MutableStateFlow(0)
    val coverRefreshVersion: StateFlow<Int> = _coverRefreshVersion.asStateFlow()

    private var loadedTrackKey: String?
        get() = sessionHost.loadedTrackKey
        set(value) { sessionHost.loadedTrackKey = value }
    private var failedParseTrackKey: String?
        get() = sessionHost.failedParseTrackKey
        set(value) { sessionHost.failedParseTrackKey = value }
    private var loadedTrackMetaKey: String?
        get() = sessionHost.loadedTrackMetaKey
        set(value) { sessionHost.loadedTrackMetaKey = value }
    private var loadedTrackDurationMs: Long
        get() = sessionHost.loadedTrackDurationMs
        set(value) { sessionHost.loadedTrackDurationMs = value }
    private var loadedTrackCanonicalPath: String?
        get() = sessionHost.loadedTrackCanonicalPath
        set(value) { sessionHost.loadedTrackCanonicalPath = value }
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
    private var libraryCoverSweepJob: Job? = null
    private val attemptedBackfillIds = mutableSetOf<String>()
    private val attemptedReplayGainIds = mutableSetOf<String>()
    private val attemptedEmbeddedUpgradeIds = mutableSetOf<String>()
    private var pendingRestoreTrackId: String?
        get() = sessionHost.pendingRestoreTrackId
        set(value) { sessionHost.pendingRestoreTrackId = value }
    private var pendingRestorePositionMs: Long
        get() = sessionHost.pendingRestorePositionMs
        set(value) { sessionHost.pendingRestorePositionMs = value }
    private var lastDestinationName: String
        get() = sessionHost.lastDestinationName
        set(value) { sessionHost.lastDestinationName = value }
    private var lastShowingLyrics: Boolean
        get() = sessionHost.lastShowingLyrics
        set(value) { sessionHost.lastShowingLyrics = value }
    private var lastShowMvMode: Boolean
        get() = sessionHost.lastShowMvMode
        set(value) { sessionHost.lastShowMvMode = value }

    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleMediaStoreLiveRefresh()
        }
    }

    init {
        sessionHost.attachUi { playbackTrack ->
            tryLazyEnrichTrackMetadata(playbackTrack)
            tryLazyExtractReplayGain(playbackTrack)
            tryAutoLoadSameFolderTtml(playbackTrack, force = false)
        }
        runCatching {
            getApplication<Application>().contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaStoreObserver,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            CoverCacheStorageManager.performLightweightHousekeeping(app)
            val currentFont = styleRepository.globalFontConfigFlow.first()
            val migratedFontPath = GlobalFontManager.migrateLegacyFontToExternalIfNeeded(app, currentFont)
            if (migratedFontPath != null) {
                styleRepository.saveCustomFont(
                    info = com.example.ui.theme.ImportedFontInfo(
                        displayName = currentFont.customFontName.orEmpty().ifBlank { File(migratedFontPath).name },
                        path = migratedFontPath,
                        isVariable = currentFont.customFontIsVariable,
                        wghtAxis = com.example.model.FontWeightAxis(
                            min = currentFont.customFontWghtMin,
                            defaultValue = currentFont.customFontWghtDefault,
                            max = currentFont.customFontWghtMax,
                        ),
                    ),
                    initialWeight = currentFont.weight,
                )
            }
            val migratedCoverResult = CoverCacheStorageManager.migrateDefaultCacheToExternalFilesIfNeeded(app)
            if (migratedCoverResult != null && migratedCoverResult.remappedCoverUrisByFileName.isNotEmpty()) {
                val targetLocalDir = CoverCacheStorageManager.resolveCoversDirForConfig(
                    app,
                    CoverCacheLocationConfig(CoverCacheLocationType.EXTERNAL_FILES, 0, null),
                )
                val remapped = rawTracks.value.mapNotNull { track ->
                    if (track.isDemo || track.coverUri.isNullOrBlank()) return@mapNotNull null
                    val updated = CoverCacheStorageManager.resolveMovedCoverUri(
                        currentCoverUri = track.coverUri,
                        movedUriByFileName = migratedCoverResult.remappedCoverUrisByFileName,
                        targetLocalDir = targetLocalDir,
                    )
                    if (updated != null) track.copy(coverUri = updated) else null
                }
                if (remapped.isNotEmpty()) {
                    trackRepository.applyMerge(remapped, emptyList())
                    _coverRefreshVersion.value += 1
                }
            }
            val breakdown = CoverCacheStorageManager.computeStorageBreakdown(app)
            val options = CoverCacheStorageManager.listAvailableOptions(app)
            _storageBreakdown.value = breakdown
            _coverCacheOptions.value = options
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
            trackRepository.tracks.collect { list ->
                if (!sessionHost.didRunInitialDedup) {
                    sessionHost.didRunInitialDedup = true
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

                val currentLoadedKey = loadedTrackKey
                if (isSamePhysicalFile && currentLoadedKey != null && !currentLoadedKey.startsWith("${track.id}|")) {
                    // Track ID changed due to path-based deduplication merge; keep audio playing uninterrupted!
                    loadedTrackKey = trackKey
                    loadedTrackMetaKey = metaKey
                    loadedTrackDurationMs = track.durationMs
                    _currentTrackId.value = track.id
                    playbackController.remapCurrentMediaId(track.id)
                    playbackController.updateCurrentCover(track)
                    if (!track.ttmlXml.isNullOrBlank() || _currentDocument.value == null) {
                        parseAndPublishTtml(track.ttmlXml, track.durationMs, trackKey)
                    }
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                    return@collect
                }

                if (currentLoadedKey == null || !currentLoadedKey.startsWith("${track.id}|")) {
                    // Never interrupt an already-playing session with a background-driven auto-load,
                    // but still parse & publish lyrics if the ViewModel reconnected with _currentDocument == null.
                    if (isPlaying.value && playbackController.hasLoadedMediaItem()) {
                        if (_currentDocument.value == null &&
                            !track.ttmlXml.isNullOrBlank() &&
                            failedParseTrackKey != trackKey &&
                            !sessionHost.isParsingTtmlFor(trackKey)
                        ) {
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
                    parseAndPublishTtml(playbackTrack.ttmlXml, playbackTrack.durationMs, trackKey)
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
                    parseAndPublishTtml(track.ttmlXml, track.durationMs, trackKey)
                    playbackController.updateCurrentCover(track)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                } else {
                    loadedTrackCanonicalPath = newPath
                    val needsRecoveryParse = _currentDocument.value == null &&
                        !track.ttmlXml.isNullOrBlank() &&
                        failedParseTrackKey != trackKey &&
                        !sessionHost.isParsingTtmlFor(trackKey)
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

    }

    private fun parseAndPublishTtml(
        rawXml: String?,
        fallbackDurationMs: Long = currentTrack.value?.durationMs ?: 0L,
        trackKey: String? = loadedTrackKey,
    ) = sessionHost.parseAndPublishTtml(rawXml, fallbackDurationMs, trackKey)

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
            sessionHost.selectTrackInternal(track, autoPlay = autoPlay)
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

    val isInstrumentalMode: StateFlow<Boolean> = sessionHost.isInstrumentalMode.asStateFlow()
    val instrumentalAuditionMode: StateFlow<com.example.playback.InstrumentalAuditionMode> =
        sessionHost.instrumentalAuditionMode.asStateFlow()

    fun toggleInstrumentalMode() = sessionHost.toggleInstrumentalMode()

    fun setInstrumentalMode(enabled: Boolean) = sessionHost.setInstrumentalMode(enabled)

    fun setInstrumentalAuditionMode(mode: com.example.playback.InstrumentalAuditionMode) =
        sessionHost.setInstrumentalAuditionMode(mode)

    fun exitInstrumentalBothMode() = sessionHost.exitInstrumentalBothMode()

    fun previewInstrumentalOffset(offsetMs: Long) = sessionHost.previewInstrumentalOffset(offsetMs)

    fun commitInstrumentalOffset(trackId: String, offsetMs: Long) =
        sessionHost.commitInstrumentalOffset(trackId, offsetMs)

    fun linkInstrumental(trackId: String, uri: String, title: String, offsetMs: Long = 0L) =
        sessionHost.linkInstrumental(trackId, uri, title, offsetMs)

    fun linkInstrumentalFromPickedUri(trackId: String, uri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val displayName = queryFileColumns(uri).first
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?: app.getString(R.string.inst_unknown_title)
        val currentOffset = currentTrack.value?.takeIf { it.id == trackId }?.instrumentalOffsetMs ?: 0L
        sessionHost.linkInstrumental(trackId, uri.toString(), displayName, currentOffset)
    }

    fun unlinkInstrumental(trackId: String) = sessionHost.unlinkInstrumental(trackId)

    fun seekTo(targetMs: Long) {
        playbackController.seekTo(targetMs)
        lyriconBridge.onSeek(sessionHost.adjustedLyriconPositionMs(targetMs))
        saveCheckpointAsync(positionOverrideMs = targetMs)
    }

    fun setMvModeActive(active: Boolean) {
        if (_isMvModeActive.value != active) {
            _isMvModeActive.value = active
        }
    }

    fun updateNavigationState(
        destination: AppDestination,
        showingLyrics: Boolean,
        showMvMode: Boolean = false,
    ) {
        _isMvModeActive.value = showMvMode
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
        sessionHost.recoveryNoticeConsumed = true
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
            if (enabled) s(R.string.vm_startup_protection_enabled) else s(R.string.vm_startup_protection_disabled)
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
                    _toastMessage.tryEmit(s(R.string.vm_backup_done, summary.trackCount, summary.settingsCount))
                }.onFailure { err ->
                    _toastMessage.tryEmit(s(R.string.vm_backup_failed, err.message ?: s(R.string.common_unknown)))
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
                    _toastMessage.tryEmit(s(R.string.vm_restore_failed, err.message ?: s(R.string.vm_err_invalid_format)))
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun dismissRestoreSuccessDialog() {
        _restoreSuccessSummary.value = null
    }

    private fun effectiveTrackForPlayback(track: TrackItem): TrackItem =
        sessionHost.effectiveTrackForPlayback(track)

    private fun saveCheckpointAsync(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
    ) = sessionHost.saveCheckpointAsync(trackIdOverride, positionOverrideMs)

    private fun saveCheckpointSync(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
    ) = sessionHost.saveCheckpointSync(trackIdOverride, positionOverrideMs)

    private fun buildCurrentCheckpoint(
        trackIdOverride: String? = currentTrack.value?.id ?: _currentTrackId.value,
        positionOverrideMs: Long = positionMs.value,
    ): PlayerStateCheckpoint = sessionHost.buildCurrentCheckpoint(trackIdOverride, positionOverrideMs)

    private fun currentEffectivePlaybackMode(): PlaybackMode =
        sessionHost.currentEffectivePlaybackMode()

    fun skipNext() {
        sessionHost.skipNext()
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
        _toastMessage.tryEmit(s(R.string.vm_playing_collection_album, album.name, sorted.size))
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
        _toastMessage.tryEmit(s(R.string.vm_playing_collection_folder, folder.name, sorted.size))
    }

    fun skipPrevious() {
        sessionHost.skipPrevious()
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
            _toastMessage.tryEmit(s(R.string.vm_track_already_playing, track.title))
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
        _toastMessage.tryEmit(s(R.string.vm_track_added_play_next, track.title))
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

    fun updateArtistSortOption(option: ArtistSortOption) {
        viewModelScope.launch {
            styleRepository.saveArtistSortOption(option)
        }
    }

    fun updateAlbumSortOption(option: AlbumSortOption) {
        viewModelScope.launch {
            styleRepository.saveAlbumSortOption(option)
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
        checkpointStore.setScreenOrientationMode(mode)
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

    fun updateGlobalFontMode(mode: GlobalFontMode) {
        if (mode == GlobalFontMode.CUSTOM && !globalFontConfig.value.hasCustomFont) return
        viewModelScope.launch {
            styleRepository.saveGlobalFontMode(mode)
        }
    }

    fun updateGlobalFontWeight(weight: Int) {
        val current = globalFontConfig.value
        val clamped = weight.coerceIn(current.effectiveMinWeight, current.effectiveMaxWeight)
        viewModelScope.launch {
            styleRepository.saveGlobalFontWeight(clamped)
        }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val result = GlobalFontManager.importCustomFont(getApplication(), uri)
            result.onSuccess { info ->
                val initialWeight = if (info.isVariable) {
                    info.wghtAxis.defaultValue.roundToInt().coerceIn(
                        GlobalFontConfig.MIN_FONT_WEIGHT,
                        GlobalFontConfig.MAX_FONT_WEIGHT,
                    )
                } else {
                    GlobalFontConfig.DEFAULT_FONT_WEIGHT
                }
                styleRepository.saveCustomFont(info, initialWeight)
                val msg = if (info.isVariable) {
                    s(
                        R.string.vm_font_import_success_vf,
                        info.displayName,
                        info.wghtAxis.min.roundToInt(),
                        info.wghtAxis.max.roundToInt(),
                    )
                } else {
                    s(R.string.vm_font_import_success, info.displayName)
                }
                _toastMessage.tryEmit(msg)
            }.onFailure { error ->
                _toastMessage.tryEmit(
                    s(
                        R.string.vm_font_import_failed,
                        error.message ?: s(R.string.common_unknown_error),
                    )
                )
            }
        }
    }

    fun clearCustomFont() {
        val oldPath = globalFontConfig.value.customFontPath
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                GlobalFontManager.deleteCustomFont(getApplication(), oldPath)
            }
            styleRepository.clearCustomFont()
            _toastMessage.tryEmit(s(R.string.vm_font_cleared))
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
                AudioDecoderMode.HARDWARE -> s(R.string.vm_decoder_switched_hardware)
                AudioDecoderMode.SOFTWARE -> s(R.string.vm_decoder_switched_software)
            }
            _toastMessage.tryEmit(label)
        }
    }

    fun updateAudioOutputMode(mode: com.example.model.AudioOutputMode) {
        if (audioOutputMode.value == mode) return
        viewModelScope.launch {
            styleRepository.saveAudioOutputMode(mode)
            val label = when (mode) {
                com.example.model.AudioOutputMode.STANDARD -> s(R.string.vm_audio_output_switched_standard)
                com.example.model.AudioOutputMode.HIGH_PRECISION_FLOAT -> s(R.string.vm_audio_output_switched_float)
                com.example.model.AudioOutputMode.USB_DAC_BIT_PERFECT -> s(R.string.vm_audio_output_switched_usb)
            }
            _toastMessage.tryEmit(label)
        }
    }

    fun updateReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveReplayGainEnabled(enabled)
            _toastMessage.tryEmit(
                if (enabled) s(R.string.vm_replay_gain_enabled) else s(R.string.vm_replay_gain_disabled)
            )
            if (enabled) {
                currentTrack.value?.let { track ->
                    tryLazyExtractReplayGain(track, force = true)
                }
            }
        }
    }

    fun refreshAudioOutputDevices() {
        sessionHost.audioOutputMonitor.refresh()
    }

    fun updateDeviceLyricOffset(device: AudioOutputDevice, offsetMs: Long) {
        val clamped = AudioDeviceOffsetRules.clampOffsetMs(offsetMs)
        viewModelScope.launch {
            styleRepository.upsertDeviceLyricOffset(
                AudioDeviceOffsetProfile(
                    key = device.key,
                    name = device.name,
                    category = device.category,
                    offsetMs = clamped,
                    lastConnectedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun updateSavedDeviceLyricOffset(profile: AudioDeviceOffsetProfile, offsetMs: Long) {
        val clamped = AudioDeviceOffsetRules.clampOffsetMs(offsetMs)
        viewModelScope.launch {
            styleRepository.upsertDeviceLyricOffset(
                profile.copy(offsetMs = clamped)
            )
        }
    }

    fun removeDeviceLyricOffset(deviceKey: String) {
        viewModelScope.launch {
            styleRepository.removeDeviceLyricOffset(deviceKey)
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
        _toastMessage.tryEmit(s(R.string.vm_style_reset_default))
    }

    fun applyTtmlXml(rawXml: String) {
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit(s(R.string.vm_import_audio_first))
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
                    val ctx = localizedCtx()
                    val formatLabel = LyricFormatParser.detectFormatLabel(ctx, rawXml)
                    val transCount = result.document.lines.count { !it.translation.isNullOrBlank() }
                    val extras = buildList {
                        if (result.document.totalRubyAnnotations > 0) add(ctx.getString(R.string.vm_lyrics_extra_ruby, result.document.totalRubyAnnotations))
                        if (transCount > 0) add(ctx.getString(R.string.vm_lyrics_extra_translation, transCount))
                    }
                    val message = if (extras.isNotEmpty()) {
                        ctx.getString(
                            R.string.vm_lyrics_parsed_summary_with_extras,
                            formatLabel,
                            result.document.lines.size,
                            extras.joinToString(" · "),
                        )
                    } else {
                        ctx.getString(R.string.vm_lyrics_parsed_summary, formatLabel, result.document.lines.size)
                    }
                    _toastMessage.tryEmit(message)
                }
            }
            is TtmlParseResult.Error -> {
                _toastMessage.tryEmit(LyricFormatParser.localizedErrorMessage(localizedCtx(), result.message))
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

            val ctx = localizedCtx()
            val loadedExtras = buildList {
                if (!newTrack.coverUri.isNullOrBlank()) add(ctx.getString(R.string.vm_import_extra_cover))
                if (!newTrack.ttmlXml.isNullOrBlank()) {
                    add(ctx.getString(R.string.vm_import_extra_lyrics, LyricFormatParser.detectFormatLabel(ctx, newTrack.ttmlXml)))
                }
            }
            val msg = if (loadedExtras.isNotEmpty()) {
                val joined = loadedExtras.joinToString(ctx.getString(R.string.vm_import_extra_separator))
                val resId = if (hadActiveTrack) {
                    R.string.vm_import_added_to_library_with_extras
                } else {
                    R.string.vm_import_audio_done_with_extras
                }
                ctx.getString(resId, newTrack.title, joined)
            } else {
                val resId = if (hadActiveTrack) {
                    R.string.vm_import_added_to_library
                } else {
                    R.string.vm_import_audio_done
                }
                ctx.getString(resId, newTrack.title)
            }
            _toastMessage.tryEmit(msg)
        }
    }

    fun authorizeLyricsFolder(uri: Uri) {
        addAndScanMusicFolder(uri)
    }

    fun addAndScanMusicFolder(uri: Uri) {
        val app = getApplication<Application>()
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit(s(R.string.vm_folder_scanning_wait))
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
            _toastMessage.tryEmit(s(R.string.vm_add_music_folder_first))
            return
        }
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit(s(R.string.vm_folder_scanning_wait))
            return
        }
        folderScanJob = viewModelScope.launch {
            try {
                val summary = executeFolderScan(uris, forceTtmlRescan = true)
                refreshCoversAfterManualScan(
                    app = getApplication(),
                    summary = summary,
                )
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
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
        checkpointStore.setMvOrientationMode(mode)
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

    fun updateMvShowGestureHint(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvShowGestureHint(enabled)
        }
    }

    fun updateMvGestureHintOpacityPercent(percent: Int) {
        viewModelScope.launch {
            styleRepository.saveMvGestureHintOpacityPercent(percent)
        }
    }

    fun updateMvGestureHintScale(scale: Float) {
        viewModelScope.launch {
            styleRepository.saveMvGestureHintScale(scale)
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

    fun updateMvHarmonyAsMainLine(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyAsMainLine(enabled)
        }
    }

    fun updateMvHarmonyFollowMainStyle(follow: Boolean) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyFollowMainStyle(follow)
        }
    }

    fun updateMvHarmonyScale(scale: Float) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyScale(scale)
        }
    }

    fun updateMvHarmonyFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyFontSizeSp(sizeSp)
        }
    }

    fun updateMvHarmonyTranslationFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyTranslationFontSizeSp(sizeSp)
        }
    }

    fun updateMvHarmonyFontWeight(weight: Int) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyFontWeight(weight)
        }
    }

    fun updateMvHarmonyRubySizeRatio(ratio: Float) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyRubySizeRatio(ratio)
        }
    }

    fun updateMvHarmonyRubySpacingDp(spacingDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvHarmonyRubySpacingDp(spacingDp)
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

    fun updateKaraokeLineTimedFollowFontSize(follow: Boolean) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedFollowFontSize(follow)
        }
    }

    fun updateKaraokeLineTimedFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedFontSizeSp(sizeSp)
        }
    }

    fun updateMvPreviewFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvPreviewFontSizeSp(sizeSp)
        }
    }

    fun updateMvPreviewRubyFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvPreviewRubyFontSizeSp(sizeSp)
        }
    }

    fun updateMvPreviewTranslationFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvPreviewTranslationFontSizeSp(sizeSp)
        }
    }

    fun updateMvPreviewGapPortraitDp(gapDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvPreviewGapPortraitDp(gapDp)
        }
    }

    fun updateMvPreviewGapLandscapeDp(gapDp: Float) {
        viewModelScope.launch {
            styleRepository.saveMvPreviewGapLandscapeDp(gapDp)
        }
    }

    fun updateKaraokeLineTimedPreviewFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedPreviewFontSizeSp(sizeSp)
        }
    }

    fun updateKaraokeLineTimedPreviewTranslationFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedPreviewTranslationFontSizeSp(sizeSp)
        }
    }

    fun updateKaraokeLineTimedPreviewGapPortraitDp(gapDp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedPreviewGapPortraitDp(gapDp)
        }
    }

    fun updateKaraokeLineTimedPreviewGapLandscapeDp(gapDp: Float) {
        viewModelScope.launch {
            styleRepository.saveKaraokeLineTimedPreviewGapLandscapeDp(gapDp)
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

    fun updateKaraokeEnhancedColorContrast(enabled: Boolean) {
        viewModelScope.launch {
            styleRepository.saveKaraokeEnhancedColorContrast(enabled)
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
        if (sessionHost.hasAttemptedAutoMediaStoreScan) return
        sessionHost.hasAttemptedAutoMediaStoreScan = true
        viewModelScope.launch {
            val enabled = styleRepository.autoRefreshLibraryOnStartFlow.first()
            if (enabled) {
                scanSystemMediaStore(silentIfNoNew = true)
            }
        }
    }

    private data class ModifiedTrackRef(
        val beforeTrack: TrackItem,
        val modifiedHintMs: Long = 0L,
        val sizeHintBytes: Long = 0L,
    )

    private data class ScanSummary(
        val addedIds: Set<String> = emptySet(),
        val removedIds: Set<String> = emptySet(),
        val modifiedBeforeUpdate: List<ModifiedTrackRef> = emptyList(),
    )

    private data class MediaStoreScanPlan(
        val mergeResult: TrackDeduplicator.MergeResult,
        val survivingPlusScanned: List<TrackItem>,
        val newTracks: List<TrackItem>,
        val toUpsert: List<TrackItem>,
        val refreshedIds: Set<String>,
        val staleIds: List<String>,
        val idsToDelete: List<String>,
        val modifiedBeforeUpdate: List<ModifiedTrackRef>,
    )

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
                val app = getApplication<Application>()
                val initialIds = rawTracks.value.mapTo(HashSet()) { it.id }
                val allAddedIds = HashSet<String>()
                val allRemovedIds = HashSet<String>()
                val modifiedBeforeById = LinkedHashMap<String, ModifiedTrackRef>()

                // 1. Clean up any lingering duplicates in DB first
                val currentList = rawTracks.value
                if (currentList.size > 1) {
                    val dedup = withContext(Dispatchers.Default) {
                        TrackDeduplicator.deduplicateAndMerge(currentList)
                    }
                    if (dedup.updatedTracks.isNotEmpty() || dedup.idsToDelete.isNotEmpty()) {
                        val latestList = rawTracks.value
                        val safeDedup = if (latestList !== currentList) {
                            withContext(Dispatchers.Default) {
                                TrackDeduplicator.deduplicateAndMerge(latestList)
                            }
                        } else dedup
                        if (safeDedup.updatedTracks.isNotEmpty() || safeDedup.idsToDelete.isNotEmpty()) {
                            if (safeDedup.idsToDelete.isNotEmpty()) {
                                allRemovedIds.addAll(safeDedup.idsToDelete)
                                remapCurrentTrackAfterMerge(safeDedup, latestList)
                            }
                            trackRepository.applyMerge(safeDedup.updatedTracks, safeDedup.idsToDelete)
                        }
                    }
                }

                // 2. Re-scan system MediaStore if permission is granted (verifying file existence for File Manager deletions)
                var didScanAny = false
                if (canReadMediaStore) {
                    didScanAny = true
                    val msSummary = executeMediaStoreScan(
                        silentIfNoNew = true,
                        verifyExistence = true,
                    )
                    allAddedIds.addAll(msSummary.addedIds)
                    allRemovedIds.addAll(msSummary.removedIds)
                    msSummary.modifiedBeforeUpdate.forEach { modifiedBeforeById.putIfAbsent(it.beforeTrack.id, it) }
                }

                // 3. Re-scan any authorized SAF folders (pruning files removed from disk)
                val folders = authorizedFolderUris.value
                if (folders.isNotEmpty()) {
                    didScanAny = true
                    val folderSummary = executeFolderScan(
                        folderUris = folders,
                        forceTtmlRescan = true,
                        runBfsFallback = false,
                    )
                    allAddedIds.addAll(folderSummary.addedIds)
                    allRemovedIds.addAll(folderSummary.removedIds)
                    folderSummary.modifiedBeforeUpdate.forEach { modifiedBeforeById.putIfAbsent(it.beforeTrack.id, it) }
                }

                // 4. Prune manually imported single-file tracks whose underlying file was deleted (parallelized)
                val singleFileCandidates = withContext(Dispatchers.Default) {
                    rawTracks.value.filter { track ->
                        track.id !in allRemovedIds &&
                            !TrackDeduplicator.isMediaStoreTrack(track) &&
                            !FolderAudioScanner.belongsToAnyTreeUri(track.audioUri, folders)
                    }
                }
                if (singleFileCandidates.isNotEmpty()) {
                    val missingSemaphore = Semaphore(8)
                    val missingSingleIds = withContext(Dispatchers.IO) {
                        coroutineScope {
                            singleFileCandidates.map { track ->
                                async {
                                    missingSemaphore.withPermit {
                                        if (MediaStoreAudioScanner.isAudioTrackFileMissing(app, track)) track.id else null
                                    }
                                }
                            }.awaitAll().filterNotNull()
                        }
                    }
                    if (missingSingleIds.isNotEmpty()) {
                        trackRepository.deleteTracks(missingSingleIds)
                        handleTracksRemoved(missingSingleIds)
                        allRemovedIds.addAll(missingSingleIds)
                    }
                }

                // 5. Clear transient verification state without wiping warm Coil / content-addressed orig_ caches
                val reloadVersion = System.currentTimeMillis()
                libraryCoverSweepJob?.cancel()
                val modifiedSnapshot = modifiedBeforeById.toMap()
                val excludedSnapshot = (allAddedIds + allRemovedIds).toSet()

                val incompleteTargets = withContext(Dispatchers.Default) {
                    rawTracks.value.filter { needsFolderMetadataBackfill(it) }
                }
                if (incompleteTargets.isNotEmpty()) {
                    backfillIncompleteFolderTracks(incompleteTargets, force = true)
                }

                val remainingCount = (initialIds + allAddedIds - allRemovedIds).size
                val removedCount = allRemovedIds.size
                if (!didScanAny || (canReadMediaStore && folders.isEmpty())) {
                    val msg = if (removedCount > 0) {
                        s(R.string.vm_library_reloaded_removed, remainingCount, removedCount)
                    } else {
                        s(R.string.vm_library_reloaded, remainingCount)
                    }
                    _toastMessage.tryEmit(msg)
                }

                // 6. Run cover byte-verification (modified, active, album mates, then remaining tracks)
                //    in the background so the refresh indicator finishes immediately.
                libraryCoverSweepJob = viewModelScope.launch {
                    val checkedIds = refreshModifiedTracksCovers(
                        app = app,
                        modifiedBeforeById = modifiedSnapshot,
                        excludedIds = excludedSnapshot,
                        reloadVersion = reloadVersion,
                    )
                    withContext(Dispatchers.IO) {
                        EmbeddedMediaMetadataExtractor.invalidateCoverCaches(app, clearAllCaches = false)
                    }
                    launchBackgroundCoverSweep(
                        app = app,
                        alreadyCheckedIds = checkedIds + excludedSnapshot,
                        reloadVersion = reloadVersion,
                    )
                }
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
        }
    }

    fun scanSystemMediaStore(silentIfNoNew: Boolean = false) {
        if (folderScanJob?.isActive == true) {
            if (!silentIfNoNew) _toastMessage.tryEmit(s(R.string.vm_media_scanning_wait))
            return
        }
        folderScanJob = viewModelScope.launch {
            try {
                val summary = executeMediaStoreScan(
                    silentIfNoNew = silentIfNoNew,
                    verifyExistence = !silentIfNoNew,
                )
                if (!silentIfNoNew) {
                    refreshCoversAfterManualScan(
                        app = getApplication(),
                        summary = summary,
                    )
                }
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
        }
    }

    private suspend fun executeMediaStoreScan(
        silentIfNoNew: Boolean,
        verifyExistence: Boolean = false,
    ): ScanSummary {
        val app = getApplication<Application>()
        _folderScanProgress.value = FolderScanProgress(
            isScanning = true,
            folderLabel = "MediaStore",
            foundAudio = 0,
            addedTracks = 0,
        )
        val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
        val removedLookup = withContext(Dispatchers.Default) { buildRemovedLookup(removedSnapshot) }

        val scanResult = withContext(Dispatchers.IO) {
            MediaStoreAudioScanner.scanAllAudioWithStatus(app, includeSiblingLyrics = false) { found ->
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = "MediaStore",
                    foundAudio = found,
                    addedTracks = 0,
                )
            }
        }
        // When explicitly refreshing, filter out stale MediaStore rows whose files were deleted via File Manager (parallelized)
        val liveScanned = if (verifyExistence && scanResult.querySucceeded && scanResult.tracks.isNotEmpty()) {
            val existenceSemaphore = Semaphore(8)
            withContext(Dispatchers.IO) {
                coroutineScope {
                    scanResult.tracks.map { candidate ->
                        async {
                            existenceSemaphore.withPermit {
                                if (MediaStoreAudioScanner.isAudioTrackFileMissing(app, candidate)) null else candidate
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
            }
        } else {
            scanResult.tracks
        }
        val filteredScanned = withContext(Dispatchers.Default) {
            liveScanned.filterNot { candidate -> removedLookup.matches(candidate) }
        }
        // Re-read rawTracks AFTER slow MediaStore I/O so concurrent lyric/tag enrichments are never overwritten.
        val existingSnapshot = rawTracks.value

        val scanPlan = withContext(Dispatchers.Default) {
            val staleIds = if (scanResult.querySucceeded) {
                MediaStoreAudioScanner.findStaleTrackIds(existingSnapshot, liveScanned)
            } else {
                emptyList()
            }
            val staleIdSet = staleIds.toHashSet()
            val survivingExisting = if (staleIds.isEmpty()) {
                existingSnapshot
            } else {
                existingSnapshot.filterNot { it.id in staleIdSet }
            }
            val existingById = HashMap<String, TrackItem>(survivingExisting.size * 2)
            val existingByUri = HashMap<String, TrackItem>(survivingExisting.size * 2)
            val existingByPath = HashMap<String, TrackItem>(survivingExisting.size * 2)
            var hasChangesOrDuplicates = staleIds.isNotEmpty()

            for (item in survivingExisting) {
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
                val survivingIds = existingById.keys
                val modifiedBeforeUpdate = mutableListOf<ModifiedTrackRef>()
                val updatedById = HashMap<String, TrackItem>()
                val unmatchedFresh = mutableListOf<TrackItem>()

                for (fresh in filteredScanned) {
                    val existing = existingById[fresh.id]
                        ?: fresh.audioUri?.takeIf { it.isNotBlank() }?.let { existingByUri[it] }
                        ?: TrackDeduplicator.canonicalPathOf(fresh)?.let { existingByPath[it] }
                    if (existing == null) {
                        unmatchedFresh.add(fresh)
                    } else if (!isMediaStoreRowUnchanged(existing, fresh)) {
                        val preUpdate = updatedById[existing.id] ?: existing
                        val merged = TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(preUpdate, fresh)
                        if (merged != null) {
                            updatedById[existing.id] = merged
                            if (modifiedBeforeUpdate.none { it.beforeTrack.id == existing.id }) {
                                modifiedBeforeUpdate.add(
                                    ModifiedTrackRef(
                                        beforeTrack = existing,
                                        modifiedHintMs = maxOf(existing.modifiedAtMs, fresh.modifiedAtMs),
                                        sizeHintBytes = maxOf(existing.fileSizeBytes, fresh.fileSizeBytes),
                                    )
                                )
                            }
                        }
                    }
                }

                val effectiveExisting = survivingExisting.map { updatedById[it.id] ?: it }
                val survivingPlusScanned = effectiveExisting + unmatchedFresh
                val mergeResult = TrackDeduplicator.deduplicateAndMerge(survivingPlusScanned)
                val newTracks = mergeResult.mergedTracks.filter { it.id !in survivingIds }
                val refreshedExisting = mergeResult.mergedTracks.filter { it.id in updatedById.keys }
                val toUpsert = (newTracks + refreshedExisting + mergeResult.updatedTracks)
                    .distinctBy { it.id }
                    .filterNot { it.id in staleIdSet }
                val idsToDelete = (mergeResult.idsToDelete + staleIds).distinct()
                MediaStoreScanPlan(
                    mergeResult = mergeResult,
                    survivingPlusScanned = survivingPlusScanned,
                    newTracks = newTracks,
                    toUpsert = toUpsert,
                    refreshedIds = updatedById.keys,
                    staleIds = staleIds,
                    idsToDelete = idsToDelete,
                    modifiedBeforeUpdate = modifiedBeforeUpdate,
                )
            }
        }

        if (scanPlan == null) {
            val wavBackfillTargets = rawTracks.value.filter { needsFolderMetadataBackfill(it) }
            if (wavBackfillTargets.isNotEmpty()) {
                backfillIncompleteFolderTracks(wavBackfillTargets, force = false)
            }
            if (!silentIfNoNew) {
                _toastMessage.tryEmit(s(R.string.vm_media_scan_no_new, liveScanned.size))
            }
            return ScanSummary()
        }

        if (scanPlan.toUpsert.isNotEmpty() || scanPlan.idsToDelete.isNotEmpty()) {
            if (scanPlan.mergeResult.idsToDelete.isNotEmpty()) {
                remapCurrentTrackAfterMerge(scanPlan.mergeResult, scanPlan.survivingPlusScanned)
            }
            // Preserve any lyrics/metadata updated while scanPlan was being computed on Dispatchers.Default.
            val latestById = rawTracks.value.associateBy { it.id }
            val safeUpserts = scanPlan.toUpsert.map { planned ->
                val latest = latestById[planned.id] ?: return@map planned
                when {
                    latest == planned -> planned
                    planned.id in scanPlan.refreshedIds ->
                        TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(latest, planned) ?: latest
                    else -> TrackDeduplicator.mergePair(latest, planned)
                }
            }
            trackRepository.applyMerge(safeUpserts, scanPlan.idsToDelete)
            if (scanPlan.staleIds.isNotEmpty()) {
                handleTracksRemoved(scanPlan.staleIds)
            }
            _folderScanProgress.value = FolderScanProgress(
                isScanning = true,
                folderLabel = "MediaStore",
                foundAudio = liveScanned.size,
                addedTracks = scanPlan.newTracks.size,
            )
        }
        val mergedCount = scanPlan.mergeResult.idsToDelete.size
        val removedCount = scanPlan.staleIds.size
        if (scanPlan.toUpsert.isNotEmpty() || removedCount > 0) {
            // Never change or auto-select the current track when a scan finishes
            val ctx = localizedCtx()
            val details = buildList {
                if (scanPlan.newTracks.isNotEmpty() || (mergedCount == 0 && removedCount == 0)) {
                    add(ctx.getString(R.string.vm_media_scan_added, scanPlan.newTracks.size))
                }
                if (removedCount > 0) add(ctx.getString(R.string.vm_media_scan_removed, removedCount))
                if (mergedCount > 0) add(ctx.getString(R.string.vm_media_scan_merged, mergedCount))
            }
            if (!silentIfNoNew || removedCount > 0) {
                _toastMessage.tryEmit(
                    ctx.getString(
                        R.string.vm_media_scan_summary,
                        details.joinToString(ctx.getString(R.string.vm_comma_separator)),
                        liveScanned.size,
                    )
                )
            }
        } else if (!silentIfNoNew) {
            _toastMessage.tryEmit(s(R.string.vm_media_scan_no_new, liveScanned.size))
        }

        if (scanPlan.newTracks.isNotEmpty()) {
            scheduleSiblingLyricBackfill(scanPlan.newTracks)
        }
        scanPlan.modifiedBeforeUpdate.forEach { attemptedBackfillIds.remove(it.beforeTrack.id) }
        val wavBackfillTargets = (scanPlan.newTracks + rawTracks.value)
            .distinctBy { it.id }
            .filter { needsFolderMetadataBackfill(it) }
        if (wavBackfillTargets.isNotEmpty()) {
            backfillIncompleteFolderTracks(wavBackfillTargets, force = false)
        }
        return ScanSummary(
            addedIds = scanPlan.newTracks.mapTo(HashSet()) { it.id },
            removedIds = scanPlan.idsToDelete.toHashSet(),
            modifiedBeforeUpdate = scanPlan.modifiedBeforeUpdate,
        )
    }

    private suspend fun executeFolderScan(
        folderUris: Set<String>,
        forceTtmlRescan: Boolean,
        runBfsFallback: Boolean = true,
    ): ScanSummary {
        val app = getApplication<Application>()
        var totalFound = 0
        var totalAdded = 0
        val addedIds = HashSet<String>()
        val removedIds = HashSet<String>()
        val modifiedBeforeUpdate = mutableListOf<ModifiedTrackRef>()
        val scannedAudioUris = HashSet<String>()
        val scannedLyricByUri = HashMap<String, String>()
        val scannedEntryByUri = HashMap<String, com.example.parser.ScannedAudioEntry>()
        val existingUris = rawTracks.value.mapNotNullTo(HashSet()) { it.audioUri }
        val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
        val removedLookup = withContext(Dispatchers.Default) { buildRemovedLookup(removedSnapshot) }
        val removedUris = removedLookup.uris
        val semaphore = Semaphore(4)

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
                val scanResult = withContext(Dispatchers.IO) {
                    FolderAudioScanner.scanFolderTreeWithStatus(app, folderUri) { found ->
                        _folderScanProgress.value = FolderScanProgress(
                            isScanning = true,
                            folderLabel = label,
                            foundAudio = baseFound + found,
                            addedTracks = totalAdded,
                        )
                    }
                }
                val entries = scanResult.entries
                totalFound += entries.size
                for (entry in entries) {
                    scannedAudioUris.add(entry.audioUri)
                    scannedEntryByUri[entry.audioUri] = entry
                    entry.matchedLyricUri?.let { scannedLyricByUri[entry.audioUri] = it }
                }

                if (scanResult.complete) {
                    val staleIds = withContext(Dispatchers.Default) {
                        FolderAudioScanner.findStaleTrackIds(rawTracks.value, folderUri, entries)
                    }
                    if (staleIds.isNotEmpty()) {
                        trackRepository.deleteTracks(staleIds)
                        handleTracksRemoved(staleIds)
                        removedIds.addAll(staleIds)
                    }
                }

                val candidates = entries.filter { it.audioUri !in existingUris && it.audioUri !in removedUris }
                var offset = 0
                var batchIndex = 0

                while (offset < candidates.size) {
                    val batchSize = if (batchIndex == 0) 24 else 100
                    val batchEnd = minOf(offset + batchSize, candidates.size)
                    val batch = candidates.subList(offset, batchEnd)
                    offset = batchEnd
                    batchIndex++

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
                                            displayNameHint = entry.displayName,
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
                        if (mergeResult.idsToDelete.isNotEmpty()) {
                            removedIds.addAll(mergeResult.idsToDelete)
                            remapCurrentTrackAfterMerge(mergeResult, existingSnapshot + notRemovedBatch)
                        }
                        val latestById = rawTracks.value.associateBy { it.id }
                        val safeUpserts = toUpsert.map { planned ->
                            val latest = latestById[planned.id] ?: return@map planned
                            if (latest == planned) planned else TrackDeduplicator.mergePair(latest, planned)
                        }
                        trackRepository.applyMerge(safeUpserts, mergeResult.idsToDelete)
                    }
                    preparedBatch.forEach { it.audioUri?.let(existingUris::add) }
                    // Never change or auto-select the current track when a scan finishes
                    genuinelyNew.forEach { addedIds.add(it.id) }
                    totalAdded += genuinelyNew.size
                    _folderScanProgress.value = FolderScanProgress(
                        isScanning = true,
                        folderLabel = label,
                        foundAudio = totalFound,
                        addedTracks = totalAdded,
                    )
                }
            }

            // Match sibling lyrics for already-imported tracks in O(1) using the folder index collected above,
            // avoiding expensive per-track SAF BFS directory scans and keeping XML/regex parsing off Main.
            val existingTracksSnapshot = rawTracks.value
            val indexEval = withContext(Dispatchers.IO) {
                val excludeIds = HashSet<String>(addedIds)
                val modifiedRefs = mutableListOf<ModifiedTrackRef>()
                val matchedUpdates = mutableListOf<Triple<TrackItem, String, com.example.model.TtmlDocument>>()
                for (track in existingTracksSnapshot) {
                    val trackUri = track.audioUri ?: continue
                    if (trackUri !in scannedAudioUris) continue
                    excludeIds.add(track.id)
                    if (track.id in addedIds) continue
                    scannedEntryByUri[trackUri]?.let { entry ->
                        val modChanged = entry.lastModifiedMs > 0L && track.modifiedAtMs > 0L &&
                            kotlin.math.abs(entry.lastModifiedMs - track.modifiedAtMs) > 1_000L
                        val sizeChanged = entry.sizeBytes > 0L && track.fileSizeBytes > 0L &&
                            entry.sizeBytes != track.fileSizeBytes
                        if (modChanged || sizeChanged) {
                            modifiedRefs.add(
                                ModifiedTrackRef(
                                    beforeTrack = track,
                                    modifiedHintMs = entry.lastModifiedMs,
                                    sizeHintBytes = entry.sizeBytes,
                                )
                            )
                        }
                    }
                    val hasEmbeddedTtml = LyricFormatParser.hasEmbeddedTtml(track.ttmlXml, track.lyricsSource)
                    if (hasEmbeddedTtml) continue
                    val hasCurrentTtml = LyricFormatParser.isTtmlContent(track.ttmlXml)
                    if (!forceTtmlRescan && hasCurrentTtml) continue
                    val lyricUri = scannedLyricByUri[trackUri] ?: continue
                    val content = FolderAudioScanner.readLyricText(app, lyricUri) ?: continue
                    if (content == track.ttmlXml) continue
                    val parsed = LyricFormatParser.parse(content, track.durationMs)
                    if (parsed !is TtmlParseResult.Success) continue
                    matchedUpdates.add(Triple(track, content, parsed.document))
                }
                Triple(excludeIds, modifiedRefs, matchedUpdates)
            }
            val alreadyIndexedExcludeIds = indexEval.first
            modifiedBeforeUpdate.addAll(indexEval.second)
            var matchedLyrics = 0
            for ((track, content, document) in indexEval.third) {
                trackRepository.updateTtml(track.id, content, TrackItem.LYRICS_SOURCE_EXTERNAL)
                matchedLyrics++
                if (currentTrack.value?.id == track.id) {
                    loadedTrackKey = "${track.id}|${content.hashCode()}"
                    if (_currentDocument.value != document) {
                        _currentDocument.value = document
                    }
                    lyriconBridge.syncSong(
                        track.copy(ttmlXml = content, lyricsSource = TrackItem.LYRICS_SOURCE_EXTERNAL),
                        document,
                        styleConfig.value,
                    )
                }
            }

            // Only fall back to BFS lookup for tracks not covered by the scanned folder index
            if (runBfsFallback && (forceTtmlRescan || existingTracksSnapshot.size <= 300)) {
                matchedLyrics += scanTracksForSameFolderTtml(
                    uris = authorizedFolderUris.value + folderUris,
                    force = forceTtmlRescan,
                    excludeIds = alreadyIndexedExcludeIds,
                )
            }

            // Avoid re-extracting freshly added tracks or tracks already checked and found to have no cover.
            val existingIncomplete = rawTracks.value.filter {
                it.id !in addedIds && it.id !in attemptedBackfillIds && needsFolderMetadataBackfill(it)
            }
            if (existingIncomplete.isNotEmpty()) {
                backfillIncompleteFolderTracks(existingIncomplete, force = false)
            }

            val ctx = localizedCtx()
            val summary = buildList {
                if (totalAdded > 0) add(ctx.getString(R.string.vm_folder_scan_added, totalAdded))
                if (removedIds.isNotEmpty()) add(ctx.getString(R.string.vm_folder_scan_removed, removedIds.size))
                if (matchedLyrics > 0) add(ctx.getString(R.string.vm_folder_scan_matched_lyrics, matchedLyrics))
                if (existingIncomplete.isNotEmpty()) add(ctx.getString(R.string.vm_folder_scan_backfilled, existingIncomplete.size))
            }
            if (summary.isNotEmpty()) {
                _toastMessage.tryEmit(
                    ctx.getString(
                        R.string.vm_folder_scan_summary,
                        summary.joinToString(ctx.getString(R.string.vm_list_separator)),
                    )
                )
            } else {
                _toastMessage.tryEmit(ctx.getString(R.string.vm_folder_scan_no_new, totalFound))
            }
        } finally {
            _folderScanProgress.value = FolderScanProgress(isScanning = false)
        }
        return ScanSummary(
            addedIds = addedIds,
            removedIds = removedIds,
            modifiedBeforeUpdate = modifiedBeforeUpdate,
        )
    }

    private suspend fun refreshCoversAfterManualScan(
        app: Application,
        summary: ScanSummary,
    ) {
        val modifiedBeforeById = LinkedHashMap<String, ModifiedTrackRef>()
        summary.modifiedBeforeUpdate.forEach { modifiedBeforeById.putIfAbsent(it.beforeTrack.id, it) }
        val excludedIds = summary.addedIds + summary.removedIds
        val reloadVersion = System.currentTimeMillis()
        libraryCoverSweepJob?.cancel()
        val checkedIds = refreshModifiedTracksCovers(
            app = app,
            modifiedBeforeById = modifiedBeforeById,
            excludedIds = excludedIds,
            reloadVersion = reloadVersion,
        )
        withContext(Dispatchers.IO) {
            EmbeddedMediaMetadataExtractor.invalidateCoverCaches(app, clearAllCaches = false)
        }
        launchBackgroundCoverSweep(
            app = app,
            alreadyCheckedIds = checkedIds + excludedIds,
            reloadVersion = reloadVersion,
        )
    }

    private fun isAutoCoverUri(coverUri: String?, app: Application): Boolean {
        if (coverUri.isNullOrBlank()) return true
        return CoverCacheStorageManager.isManagedCoverUri(app, coverUri)
    }

    private suspend fun refreshModifiedTracksCovers(
        app: Application,
        modifiedBeforeById: Map<String, ModifiedTrackRef>,
        excludedIds: Set<String>,
        reloadVersion: Long,
        includeActiveAndAlbumMates: Boolean = true,
    ): Set<String> {
        val currentSnapshot = rawTracks.value
        val activeId = _currentTrackId.value
        val activeTrack = activeId?.let { id -> currentSnapshot.firstOrNull { it.id == id && !it.isDemo } }
        val activeAlbumNorm = activeTrack?.album?.trim()?.lowercase()?.takeIf {
            it.isNotEmpty() && !isPlaceholderAlbumValue(activeTrack.album)
        }
        val targets = LinkedHashMap<String, ModifiedTrackRef>()
        val metadataModifiedIds = HashSet<String>()

        // 1. Always include tracks reported as modified by MediaStore / SAF scans (with pre-update baseline)
        for ((id, ref) in modifiedBeforeById) {
            if (id in excludedIds || ref.beforeTrack.isDemo) continue
            val current = currentSnapshot.firstOrNull { it.id == id }
            targets[id] = ref.copy(
                modifiedHintMs = maxOf(ref.modifiedHintMs, ref.beforeTrack.modifiedAtMs, current?.modifiedAtMs ?: 0L),
                sizeHintBytes = maxOf(ref.sizeHintBytes, ref.beforeTrack.fileSizeBytes, current?.fileSizeBytes ?: 0L),
            )
            metadataModifiedIds.add(id)
        }

        // 2. Also detect audio files modified directly on disk even before MediaStore bumps DATE_MODIFIED
        withContext(Dispatchers.IO) {
            for (track in currentSnapshot) {
                if (track.id in excludedIds || track.id in targets || track.isDemo) continue
                val path = track.filePath.takeIf { it.isNotBlank() }
                    ?: TrackDeduplicator.canonicalPathOf(track)
                if (!path.isNullOrBlank()) {
                    val file = File(path)
                    if (file.isFile) {
                        val fileMod = file.lastModified().coerceAtLeast(0L)
                        val fileSize = file.length().coerceAtLeast(0L)
                        val modChanged = fileMod > 0L && track.modifiedAtMs > 0L &&
                            kotlin.math.abs(fileMod - track.modifiedAtMs) > 1_000L
                        val sizeChanged = fileSize > 0L && track.fileSizeBytes > 0L &&
                            fileSize != track.fileSizeBytes
                        if (modChanged || sizeChanged) {
                            targets[track.id] = ModifiedTrackRef(track, fileMod, fileSize)
                            metadataModifiedIds.add(track.id)
                        }
                    }
                }
            }
        }

        // 3. Always include the active track and its album mates on manual reload so covers update immediately
        if (includeActiveAndAlbumMates) {
            if (activeTrack != null && activeTrack.id !in excludedIds && activeTrack.id !in targets) {
                targets[activeTrack.id] = ModifiedTrackRef(activeTrack, activeTrack.modifiedAtMs, activeTrack.fileSizeBytes)
            }
            if (activeAlbumNorm != null) {
                for (track in currentSnapshot) {
                    if (track.id in excludedIds || track.id in targets || track.isDemo) continue
                    if (track.album.trim().lowercase() == activeAlbumNorm) {
                        targets[track.id] = ModifiedTrackRef(track, track.modifiedAtMs, track.fileSizeBytes)
                    }
                }
            }
        }

        if (targets.isEmpty()) return emptySet()

        targets.keys.forEach { attemptedBackfillIds.remove(it) }

        val folderUris = authorizedFolderUris.value
        val semaphore = Semaphore(4)
        val refreshedPairs = withContext(Dispatchers.IO) {
            coroutineScope {
                targets.values.map { ref ->
                    async {
                        semaphore.withPermit {
                            val baselineTrack = ref.beforeTrack
                            val audioUriStr = baselineTrack.audioUri?.takeIf { it.isNotBlank() }
                                ?: return@withPermit null
                            val preserveCustomCover = !isAutoCoverUri(baselineTrack.coverUri, app)
                            val checkMetadata = baselineTrack.id in metadataModifiedIds || baselineTrack.id == activeId

                            var working = baselineTrack
                            var changed = false

                            if (checkMetadata) {
                                val fileStats = baselineTrack.filePath.takeIf { it.isNotBlank() }?.let { path ->
                                    val f = File(path)
                                    if (f.isFile) f.lastModified().coerceAtLeast(0L) to f.length().coerceAtLeast(0L) else null
                                }
                                val resolvedMod = maxOf(ref.modifiedHintMs, fileStats?.first ?: 0L)
                                val resolvedSize = maxOf(ref.sizeHintBytes, fileStats?.second ?: 0L)
                                val result = TrackLiveSyncHelper.refreshTrackFromSource(
                                    context = app,
                                    track = baselineTrack,
                                    authorizedFolderUris = folderUris,
                                    refreshMetadata = true,
                                    refreshLyric = false,
                                    checkSafLyrics = false,
                                    audioModifiedMsHint = resolvedMod,
                                    audioSizeBytesHint = resolvedSize,
                                )
                                if (result != null) {
                                    working = if (preserveCustomCover && result.updatedTrack.coverUri != baselineTrack.coverUri) {
                                        result.updatedTrack.copy(coverUri = baselineTrack.coverUri)
                                    } else {
                                        result.updatedTrack
                                    }
                                    changed = working != baselineTrack
                                }
                            }

                            // Force full cache rebuild when tags/modified time/size changed; otherwise
                            // byte-compare embedded cover bytes so previously modified covers and stale
                            // MediaStore albumart thumbnails ALWAYS refresh.
                            val forceRebuild = baselineTrack.id in metadataModifiedIds
                            if (!preserveCustomCover) {
                                val coverCheck = EmbeddedMediaMetadataExtractor.refreshEmbeddedCoverIfChanged(
                                    context = app,
                                    uri = Uri.parse(audioUriStr),
                                    trackId = baselineTrack.id,
                                    currentCoverUri = working.coverUri,
                                    version = reloadVersion,
                                    forceRebuild = forceRebuild,
                                )
                                if (coverCheck.changed && !coverCheck.coverUri.isNullOrBlank()) {
                                    working = working.copy(coverUri = coverCheck.coverUri)
                                    changed = true
                                }
                            }

                            if (changed || forceRebuild) {
                                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, baselineTrack.coverUri)
                                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, working.coverUri)
                                CoverPaletteExtractor.removeCacheForUri(baselineTrack.coverUri)
                                CoverPaletteExtractor.removeCacheForUri(working.coverUri)
                            }
                            if (changed) {
                                baselineTrack to working
                            } else {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

        val activeModified = activeId != null && activeId in metadataModifiedIds
        if (refreshedPairs.isNotEmpty()) {
            val latestById = rawTracks.value.associateBy { it.id }
            val safeRefreshed = refreshedPairs.mapNotNull { (baseline, refreshed) ->
                val latest = latestById[baseline.id] ?: return@mapNotNull null
                val keepLatestLyrics = !latest.ttmlXml.isNullOrBlank() && latest.ttmlXml != baseline.ttmlXml
                val keepLatestCustomCover = !isAutoCoverUri(latest.coverUri, app) && latest.coverUri != baseline.coverUri
                refreshed.copy(
                    coverUri = if (keepLatestCustomCover) latest.coverUri else refreshed.coverUri,
                    ttmlXml = if (keepLatestLyrics) latest.ttmlXml else refreshed.ttmlXml,
                    lyricsSource = if (keepLatestLyrics) latest.lyricsSource else refreshed.lyricsSource,
                    preferredDecoder = latest.preferredDecoder,
                    decoderFingerprint = latest.decoderFingerprint,
                    instrumentalUri = latest.instrumentalUri,
                    instrumentalTitle = latest.instrumentalTitle,
                    instrumentalOffsetMs = latest.instrumentalOffsetMs,
                )
            }
            if (safeRefreshed.isNotEmpty()) {
                trackRepository.applyMerge(safeRefreshed, emptyList())
                _coverRefreshVersion.value += 1
                val activeRefreshed = safeRefreshed.firstOrNull { it.id == activeId }
                if (activeRefreshed != null) {
                    val activeBefore = modifiedBeforeById[activeRefreshed.id]?.beforeTrack
                        ?: targets[activeRefreshed.id]?.beforeTrack
                    val shouldReloadSource = activeRefreshed.id in metadataModifiedIds ||
                        (activeBefore != null && activeRefreshed.durationMs != activeBefore.durationMs)
                    loadedTrackMetaKey = buildTrackMetaKey(activeRefreshed)
                    playbackController.reloadCurrentTrack(
                        track = activeRefreshed,
                        reloadMediaSource = shouldReloadSource,
                        forceMetadataRefresh = true,
                    )
                    lyriconBridge.syncSong(activeRefreshed, _currentDocument.value, styleConfig.value)
                }
            }
        } else if (activeModified && activeTrack != null && _currentTrackId.value == activeTrack.id) {
            _coverRefreshVersion.value += 1
            playbackController.reloadCurrentTrack(
                track = activeTrack,
                reloadMediaSource = true,
                forceMetadataRefresh = true,
            )
            lyriconBridge.syncSong(activeTrack, _currentDocument.value, styleConfig.value)
        }
        return targets.keys.toHashSet()
    }

    private fun launchBackgroundCoverSweep(
        app: Application,
        alreadyCheckedIds: Set<String>,
        reloadVersion: Long,
    ) {
        val candidates = rawTracks.value.filter { track ->
            !track.isDemo &&
                track.id !in alreadyCheckedIds &&
                !track.audioUri.isNullOrBlank() &&
                isAutoCoverUri(track.coverUri, app)
        }
        if (candidates.isEmpty()) return

        libraryCoverSweepJob = viewModelScope.launch {
            val semaphore = Semaphore(2)
            var totalUpdated = 0
            for (batch in candidates.chunked(16)) {
                val updatedPairs = withContext(Dispatchers.IO) {
                    coroutineScope {
                        batch.map { track ->
                            async {
                                semaphore.withPermit {
                                    val audioUriStr = track.audioUri ?: return@withPermit null
                                    val coverCheck = EmbeddedMediaMetadataExtractor.refreshEmbeddedCoverIfChanged(
                                        context = app,
                                        uri = Uri.parse(audioUriStr),
                                        trackId = track.id,
                                        currentCoverUri = track.coverUri,
                                        version = reloadVersion,
                                    )
                                    if (coverCheck.changed && !coverCheck.coverUri.isNullOrBlank()) {
                                        track to coverCheck.coverUri
                                    } else {
                                        null
                                    }
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }
                if (updatedPairs.isNotEmpty()) {
                    val latestById = rawTracks.value.associateBy { it.id }
                    val safeBatch = updatedPairs.mapNotNull { (orig, newCoverUri) ->
                        val latest = latestById[orig.id] ?: return@mapNotNull null
                        if (!isAutoCoverUri(latest.coverUri, app)) return@mapNotNull null
                        if (latest.coverUri == newCoverUri) return@mapNotNull null
                        latest.copy(coverUri = newCoverUri)
                    }
                    if (safeBatch.isNotEmpty()) {
                        val safeIds = safeBatch.mapTo(HashSet()) { it.id }
                        withContext(Dispatchers.IO) {
                            updatedPairs.forEach { (orig, newCoverUri) ->
                                if (orig.id in safeIds) {
                                    EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, orig.coverUri)
                                    EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, newCoverUri)
                                }
                            }
                        }
                        updatedPairs.forEach { (orig, newCoverUri) ->
                            if (orig.id in safeIds) {
                                CoverPaletteExtractor.removeCacheForUri(orig.coverUri)
                                CoverPaletteExtractor.removeCacheForUri(newCoverUri)
                            }
                        }
                        trackRepository.applyMerge(safeBatch, emptyList())
                        totalUpdated += safeBatch.size
                        val activeId = _currentTrackId.value
                        safeBatch.firstOrNull { it.id == activeId }?.let { activeRefreshed ->
                            CoverPaletteExtractor.clearCache()
                            _coverRefreshVersion.value += 1
                            loadedTrackMetaKey = buildTrackMetaKey(activeRefreshed)
                            playbackController.updateCurrentCover(activeRefreshed)
                            lyriconBridge.syncSong(activeRefreshed, _currentDocument.value, styleConfig.value)
                        }
                    }
                }
            }
            if (totalUpdated > 0) {
                CoverPaletteExtractor.clearCache()
                _coverRefreshVersion.value += 1
            }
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
                _toastMessage.tryEmit(s(R.string.vm_folder_cleared_removed, idsToRemove.size))
            } else {
                _toastMessage.tryEmit(s(R.string.vm_folder_cleared))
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
            val parsed = withContext(Dispatchers.Default) {
                LyricFormatParser.parse(matched.content, track.durationMs)
            }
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
                _toastMessage.tryEmit(s(R.string.vm_auto_loaded_lyrics, matched.fileName))
            }
        }
    }

    private suspend fun scanTracksForSameFolderTtml(
        uris: Set<String>,
        force: Boolean,
        excludeIds: Set<String> = emptySet(),
    ): Int {
        val app = getApplication<Application>()
        val currentList = if (excludeIds.isEmpty()) tracks.value else tracks.value.filter { it.id !in excludeIds }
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
            _toastMessage.tryEmit(s(R.string.vm_import_audio_first))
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
                _toastMessage.tryEmit(s(R.string.vm_lyrics_read_failed))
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
            val newCoverUri = uri.toString()
            withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, track.coverUri)
                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, newCoverUri)
            }
            CoverPaletteExtractor.removeCacheForUri(track.coverUri)
            CoverPaletteExtractor.removeCacheForUri(newCoverUri)
            val updated = track.copy(coverUri = newCoverUri)
            trackRepository.updateCover(track.id, newCoverUri)
            _coverRefreshVersion.value += 1
            playbackController.updateCurrentCover(updated)
            _toastMessage.tryEmit(s(R.string.vm_cover_updated))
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
        val oldTrack = oldTrackById[currentId]
        val winner = mergeResult.mergedTracks.firstOrNull { it.id == winnerId } ?: return
        val winnerKey = "${winner.id}|${winner.ttmlXml.hashCode()}"
        _currentTrackId.value = winner.id
        loadedTrackKey = winnerKey
        loadedTrackMetaKey = buildTrackMetaKey(winner)
        loadedTrackDurationMs = winner.durationMs
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(winner)
        playbackController.remapCurrentMediaId(winner.id)
        if (!winner.ttmlXml.isNullOrBlank() &&
            (_currentDocument.value == null || winner.ttmlXml != oldTrack?.ttmlXml)
        ) {
            parseAndPublishTtml(winner.ttmlXml, winner.durationMs, winnerKey)
            lyriconBridge.syncSong(winner, _currentDocument.value, styleConfig.value)
        }
    }

    private fun handleTracksRemoved(removedIds: List<String>) {
        if (removedIds.isEmpty()) return
        val removedSet = removedIds.toHashSet()
        _queueSnapshotIds.value = _queueSnapshotIds.value?.filterNot { it in removedSet }
        val removedFromQueue = _removedFromQueueIds.value
        if (removedFromQueue.any { it in removedSet }) {
            _removedFromQueueIds.value = removedFromQueue.filterNotTo(HashSet()) { it in removedSet }
        }
        if (_currentTrackId.value in removedSet) {
            sameFolderLookupJob?.cancel()
            _currentTrackId.value = null
            loadedTrackKey = null
            loadedTrackCanonicalPath = null
            _currentDocument.value = null
            playbackController.clear()
            lyriconBridge.onStopped()
        }
    }

    fun deleteTrack(trackId: String) {
        viewModelScope.launch {
            trackRepository.markTrackRemoved(trackId)
            styleRepository.setHasUnseenTrash(true)
            handleTracksRemoved(listOf(trackId))
            _toastMessage.tryEmit(s(R.string.vm_track_removed_from_library))
        }
    }

    fun restoreTrack(trackId: String) {
        viewModelScope.launch {
            trackRepository.restoreTrack(trackId)
            _toastMessage.tryEmit(s(R.string.vm_track_restored))
        }
    }

    fun restoreAllRemovedTracks() {
        viewModelScope.launch {
            val count = removedTracks.value.size
            if (count == 0) return@launch
            trackRepository.restoreAllRemovedTracks()
            _toastMessage.tryEmit(s(R.string.vm_tracks_restored_count, count))
        }
    }

    fun sendLyriconTestPing() {
        lyriconBridge.sendTestPing()
        _toastMessage.tryEmit(s(R.string.vm_lyricon_test_sent))
    }

    private fun isWavTrack(track: TrackItem): Boolean = TrackDeduplicator.isWavTrack(track)

    private fun isPlaceholderArtistValue(value: String): Boolean {
        return value.isBlank() ||
            value.equals("Local Folder", ignoreCase = true) ||
            value.equals("Unknown Artist", ignoreCase = true) ||
            value.equals("<unknown>", ignoreCase = true)
    }

    private fun isPlaceholderAlbumValue(value: String): Boolean {
        return value.isBlank() ||
            value.equals("Local Import", ignoreCase = true) ||
            value.equals("Local Folder", ignoreCase = true) ||
            value.equals("System Library", ignoreCase = true) ||
            value.equals("<unknown>", ignoreCase = true)
    }

    private fun needsFolderMetadataBackfill(track: TrackItem): Boolean {
        if (track.audioUri.isNullOrBlank()) return false
        if (TrackDeduplicator.isMediaStoreTrack(track)) {
            return isWavTrack(track)
        }
        return track.artist == "Local Folder" ||
            track.artist.isBlank() ||
            track.durationMs <= 0L ||
            track.durationMs == 180_000L ||
            track.coverUri.isNullOrBlank() ||
            track.audioFormat.isBlank() ||
            track.filePath.isBlank()
    }

    private fun mergeEnrichedPreservingLatest(
        original: TrackItem,
        enriched: TrackItem,
        latest: TrackItem,
    ): TrackItem {
        if (latest == original) return enriched
        val keepLatestLyrics = !latest.ttmlXml.isNullOrBlank() && latest.ttmlXml != original.ttmlXml
        return latest.copy(
            title = if (latest.title == original.title) enriched.title else latest.title,
            artist = if (latest.artist == original.artist) enriched.artist else latest.artist,
            album = if (latest.album == original.album) enriched.album else latest.album,
            albumArtist = if (latest.albumArtist == original.albumArtist) enriched.albumArtist else latest.albumArtist,
            durationMs = if (latest.durationMs == original.durationMs) enriched.durationMs else latest.durationMs,
            coverUri = if (latest.coverUri == original.coverUri) enriched.coverUri else latest.coverUri,
            ttmlXml = if (keepLatestLyrics) latest.ttmlXml else (enriched.ttmlXml ?: latest.ttmlXml),
            lyricsSource = if (keepLatestLyrics) latest.lyricsSource else (enriched.lyricsSource.ifBlank { latest.lyricsSource }),
            filePath = latest.filePath.ifBlank { enriched.filePath },
            audioFormat = latest.audioFormat.ifBlank { enriched.audioFormat },
            bitrateKbps = if (latest.bitrateKbps > 0) latest.bitrateKbps else enriched.bitrateKbps,
            sampleRateHz = if (latest.sampleRateHz > 0) latest.sampleRateHz else enriched.sampleRateHz,
            bitDepth = if (latest.bitDepth > 0) latest.bitDepth else enriched.bitDepth,
            trackNumber = if (latest.trackNumber > 0) latest.trackNumber else enriched.trackNumber,
            discNumber = if (latest.discNumber > 0) latest.discNumber else enriched.discNumber,
            replayGainDb = latest.replayGainDb ?: enriched.replayGainDb,
            replayGainPeak = latest.replayGainPeak ?: enriched.replayGainPeak,
            instrumentalUri = latest.instrumentalUri,
            instrumentalTitle = latest.instrumentalTitle,
            instrumentalOffsetMs = latest.instrumentalOffsetMs,
        )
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
                                    val enriched = runCatching {
                                        buildEnrichedTrack(app, track)
                                    }.onSuccess {
                                        attemptedBackfillIds.add(track.id)
                                    }.getOrNull() ?: return@withPermit null
                                    if (enriched != track) track to enriched else null
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }
                if (updatedBatch.isNotEmpty()) {
                    val activeById = rawTracks.value.associateBy { it.id }
                    val safeBatch = updatedBatch.mapNotNull { (original, enriched) ->
                        val latest = activeById[original.id] ?: return@mapNotNull null
                        val merged = mergeEnrichedPreservingLatest(original, enriched, latest)
                        if (merged != latest) merged else null
                    }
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
        val displayNameHint = track.filePath.substringAfterLast('/').takeIf { it.isNotBlank() }
        val extracted = EmbeddedMediaMetadataExtractor.extract(app, uri, track.id, displayNameHint = displayNameHint)

        val isPlaceholderArtist = isPlaceholderArtistValue(track.artist)
        val isPlaceholderAlbum = isPlaceholderAlbumValue(track.album)
        val isWav = isWavTrack(track)

        val newTitle = if (isWav) {
            extracted.title?.takeIf { it.isNotBlank() } ?: track.title
        } else if (track.title.isBlank() || isPlaceholderArtist) {
            extracted.title?.takeIf { it.isNotBlank() } ?: track.title
        } else {
            track.title
        }
        val newArtist = if (isWav) {
            extracted.artist?.takeIf { it.isNotBlank() } ?: track.artist
        } else if (isPlaceholderArtist) {
            extracted.artist?.takeIf { it.isNotBlank() } ?: track.artist
        } else track.artist
        val newAlbumArtist = if (isWav) {
            extracted.albumArtist?.takeIf { it.isNotBlank() } ?: track.albumArtist
        } else {
            track.albumArtist.takeIf { it.isNotBlank() } ?: extracted.albumArtist.orEmpty()
        }
        val newAlbum = if (isWav) {
            extracted.album?.takeIf { it.isNotBlank() } ?: track.album
        } else if (isPlaceholderAlbum || isPlaceholderArtist) {
            extracted.album?.takeIf { it.isNotBlank() } ?: track.album
        } else track.album
        val newDuration = if ((track.durationMs <= 0L || track.durationMs == 180_000L) && extracted.durationMs > 0L) {
            extracted.durationMs
        } else track.durationMs
        val newCover = if (track.coverUri.isNullOrBlank() ||
            ((isWav || isPlaceholderAlbum) && track.coverUri.startsWith("content://media/", ignoreCase = true))
        ) {
            extracted.coverUri ?: track.coverUri
        } else {
            track.coverUri
        }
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
        val newTrackNumber = if (isWav && extracted.trackNumber > 0) {
            extracted.trackNumber
        } else if (track.trackNumber > 0) {
            track.trackNumber
        } else {
            extracted.trackNumber
        }
        val newDiscNumber = if (isWav && extracted.discNumber > 0) {
            extracted.discNumber
        } else if (track.discNumber > 0) {
            track.discNumber
        } else {
            extracted.discNumber
        }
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
            val latest = rawTracks.value.firstOrNull { it.id == track.id } ?: return@launch
            val merged = mergeEnrichedPreservingLatest(track, enriched, latest)
            if (merged == latest) return@launch
            trackRepository.addTrack(merged)
            if (merged.coverUri != latest.coverUri && merged.coverUri != null) {
                playbackController.updateCurrentCover(merged)
            }
            val newLyrics = merged.ttmlXml
            if (newLyrics != latest.ttmlXml && !newLyrics.isNullOrBlank()) {
                val parsed = withContext(Dispatchers.Default) {
                    LyricFormatParser.parse(newLyrics, merged.durationMs)
                }
                if (parsed is TtmlParseResult.Success && _currentTrackId.value == merged.id) {
                    loadedTrackKey = "${merged.id}|${newLyrics.hashCode()}"
                    if (_currentDocument.value != parsed.document) {
                        _currentDocument.value = parsed.document
                    }
                    lyriconBridge.syncSong(merged, parsed.document, styleConfig.value)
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
            val latest = rawTracks.value.firstOrNull { it.id == track.id } ?: return@launch
            val updated = latest.copy(
                replayGainDb = info.gainDb ?: latest.replayGainDb,
                replayGainPeak = info.peak ?: latest.replayGainPeak,
            )
            if (updated == latest) return@launch
            trackRepository.addTrack(updated)
            if (_currentTrackId.value == updated.id) {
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
        displayNameHint: String? = null,
    ): TrackItem {
        val app = getApplication<Application>()
        val trackId = explicitId ?: "local_${UUID.randomUUID()}"
        val extracted = EmbeddedMediaMetadataExtractor.extract(
            context = app,
            uri = uri,
            trackId = trackId,
            displayNameHint = displayNameHint,
        )
        val needQuery = fallbackNameOverride.isNullOrBlank() || sizeHint <= 0L
        val queried = if (needQuery) queryFileColumns(uri) else (displayNameHint to sizeHint)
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
        val tagOrTimestampChanged: Boolean
        val shouldReloadMediaSource: Boolean

        val recoverCurrentDocumentIfMissing = {
            val activeKey = "${track.id}|${track.ttmlXml.hashCode()}"
            if (_currentDocument.value == null &&
                !track.ttmlXml.isNullOrBlank() &&
                failedParseTrackKey != activeKey &&
                !sessionHost.isParsingTtmlFor(activeKey)
            ) {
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
            tagOrTimestampChanged = audioStale
            // ExoPlayer already opened the live file on disk for this freshly started track;
            // only metadata/cover/lyric DB fields need updating, never a mid-playback MediaSource reload.
            shouldReloadMediaSource = false
            refreshMetadata = audioStale || forceDeepCheck
            refreshLyric = newSig.lyricFilePath != null || checkSafLyrics
            externalLyricRemoved = false
            if (!refreshMetadata && !refreshLyric) {
                val audioUriStr = track.audioUri?.takeIf { it.isNotBlank() }
                if (audioUriStr != null && !track.isDemo && isAutoCoverUri(track.coverUri, app)) {
                    val coverCheck = withContext(Dispatchers.IO) {
                        EmbeddedMediaMetadataExtractor.refreshEmbeddedCoverIfChanged(
                            context = app,
                            uri = Uri.parse(audioUriStr),
                            trackId = track.id,
                            currentCoverUri = track.coverUri,
                            version = System.currentTimeMillis(),
                            forceRebuild = false,
                        )
                    }
                    val latest = rawTracks.value.firstOrNull { it.id == track.id }
                    val stillAuto = latest == null || isAutoCoverUri(latest.coverUri, app)
                    if (_currentTrackId.value == track.id && stillAuto && coverCheck.changed && !coverCheck.coverUri.isNullOrBlank()) {
                        val updated = (latest ?: track).copy(coverUri = coverCheck.coverUri)
                        withContext(Dispatchers.IO) {
                            EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, track.coverUri)
                            EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, updated.coverUri)
                        }
                        CoverPaletteExtractor.removeCacheForUri(track.coverUri)
                        CoverPaletteExtractor.removeCacheForUri(updated.coverUri)
                        _coverRefreshVersion.value += 1
                        trackRepository.updateCover(updated.id, updated.coverUri.orEmpty())
                        loadedTrackMetaKey = buildTrackMetaKey(updated)
                        playbackController.updateCurrentCover(updated)
                        lyriconBridge.syncSong(updated, _currentDocument.value, styleConfig.value)
                    }
                }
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
            tagOrTimestampChanged = audioChanged || msChanged
            shouldReloadMediaSource = audioChanged || msChanged
            refreshMetadata = tagOrTimestampChanged || forceDeepCheck
            refreshLyric = lyricChanged || audioChanged || checkSafLyrics || genuinelyRemoved
            externalLyricRemoved = genuinelyRemoved
        }

        val preserveCustomCover = !isAutoCoverUri(track.coverUri, app)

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
        if (_currentTrackId.value != track.id) return

        var updated = result?.updatedTrack ?: track
        if (preserveCustomCover && updated.coverUri != track.coverUri) {
            updated = updated.copy(coverUri = track.coverUri)
        }

        var coverCacheRebuilt = false
        val audioUriStr = updated.audioUri?.takeIf { it.isNotBlank() }
        val shouldCheckCover = tagOrTimestampChanged || forceDeepCheck || updated.coverUri != track.coverUri
        if (shouldCheckCover && !preserveCustomCover && audioUriStr != null) {
            val coverCheck = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.refreshEmbeddedCoverIfChanged(
                    context = app,
                    uri = Uri.parse(audioUriStr),
                    trackId = track.id,
                    currentCoverUri = updated.coverUri,
                    version = System.currentTimeMillis(),
                    forceRebuild = tagOrTimestampChanged,
                )
            }
            if (_currentTrackId.value != track.id) return
            if (coverCheck.changed && !coverCheck.coverUri.isNullOrBlank()) {
                updated = updated.copy(coverUri = coverCheck.coverUri)
                coverCacheRebuilt = true
            }
        }

        if (result == null && !coverCacheRebuilt && !tagOrTimestampChanged) {
            recoverCurrentDocumentIfMissing()
            return
        }

        val latest = rawTracks.value.firstOrNull { it.id == track.id }
        if (latest != null && !isAutoCoverUri(latest.coverUri, app) && latest.coverUri != track.coverUri) {
            updated = updated.copy(coverUri = latest.coverUri)
        }

        if (coverCacheRebuilt || tagOrTimestampChanged || updated.coverUri != track.coverUri) {
            withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, track.coverUri)
                EmbeddedMediaMetadataExtractor.evictCoverUriFromCoil(app, updated.coverUri)
            }
            CoverPaletteExtractor.removeCacheForUri(track.coverUri)
            CoverPaletteExtractor.removeCacheForUri(updated.coverUri)
            _coverRefreshVersion.value += 1
        }

        if (updated != track) {
            trackRepository.addTrack(updated)
        }

        val updatedKey = "${updated.id}|${updated.ttmlXml.hashCode()}"
        loadedTrackKey = updatedKey
        loadedTrackMetaKey = buildTrackMetaKey(updated)
        loadedTrackDurationMs = updated.durationMs
        loadedTrackCanonicalPath = TrackDeduplicator.canonicalPathOf(updated)

        val needsRecoveryParse = _currentDocument.value == null &&
            !updated.ttmlXml.isNullOrBlank() &&
            failedParseTrackKey != updatedKey &&
            !sessionHost.isParsingTtmlFor(updatedKey)
        if (result?.lyricsChanged == true || result?.durationChanged == true || updated.durationMs != track.durationMs || needsRecoveryParse) {
            parseAndPublishTtml(updated.ttmlXml, updated.durationMs, updatedKey)
        }
        playbackController.reloadCurrentTrack(
            track = updated,
            reloadMediaSource = shouldReloadMediaSource,
            forceMetadataRefresh = coverCacheRebuilt || tagOrTimestampChanged || updated != track,
        )
        lyriconBridge.syncSong(updated, _currentDocument.value, styleConfig.value)
    }

    private fun executeSilentMediaStoreLiveRefresh() {
        if (!hasAudioReadPermission()) return
        if (folderScanJob?.isActive == true || liveMediaStoreRefreshJob?.isActive == true) return
        val app = getApplication<Application>()
        liveMediaStoreRefreshJob = viewModelScope.launch {
            val scanResult = withContext(Dispatchers.IO) {
                MediaStoreAudioScanner.scanAllAudioWithStatus(app, includeSiblingLyrics = false)
            }
            if (!scanResult.querySucceeded) return@launch
            val scanned = scanResult.tracks
            val existingList = rawTracks.value
            val removedSnapshot = withContext(Dispatchers.IO) { trackRepository.getRemovedTrackItems() }
            val activeId = _currentTrackId.value

            data class LiveScanDelta(
                val added: List<TrackItem>,
                val upserts: List<TrackItem>,
                val staleIds: List<String>,
                val modifiedBeforeUpdate: List<ModifiedTrackRef>,
            )

            val delta = withContext(Dispatchers.Default) {
                val stale = MediaStoreAudioScanner.findStaleTrackIds(existingList, scanned)
                val staleSet = stale.toHashSet()
                val removedLookup = buildRemovedLookup(removedSnapshot)
                val surviving = if (staleSet.isEmpty()) existingList else existingList.filterNot { it.id in staleSet }
                val existingById = surviving.associateBy { it.id }
                val existingByPath = HashMap<String, TrackItem>(surviving.size * 2)
                for (item in surviving) {
                    TrackDeduplicator.canonicalPathOf(item)?.let { existingByPath[it] = item }
                }

                val added = mutableListOf<TrackItem>()
                val upserts = mutableListOf<TrackItem>()
                val modifiedBefore = mutableListOf<ModifiedTrackRef>()
                for (fresh in scanned) {
                    if (removedLookup.matches(fresh)) continue
                    val existing = existingById[fresh.id]
                        ?: TrackDeduplicator.canonicalPathOf(fresh)?.let { existingByPath[it] }
                    if (existing == null) {
                        added.add(fresh)
                        upserts.add(fresh)
                    } else if (!isMediaStoreRowUnchanged(existing, fresh)) {
                        modifiedBefore.add(
                            ModifiedTrackRef(
                                beforeTrack = existing,
                                modifiedHintMs = maxOf(existing.modifiedAtMs, fresh.modifiedAtMs),
                                sizeHintBytes = maxOf(existing.fileSizeBytes, fresh.fileSizeBytes),
                            )
                        )
                        if (existing.id != activeId) {
                            TrackLiveSyncHelper.mergeMediaStoreLibraryUpdate(existing, fresh)?.let { updated ->
                                upserts.add(updated)
                            }
                        }
                    }
                }
                LiveScanDelta(
                    added = added,
                    upserts = upserts.distinctBy { it.id },
                    staleIds = stale,
                    modifiedBeforeUpdate = modifiedBefore,
                )
            }

            if (delta.upserts.isNotEmpty() || delta.staleIds.isNotEmpty()) {
                trackRepository.applyMerge(delta.upserts, delta.staleIds)
                if (delta.staleIds.isNotEmpty()) {
                    handleTracksRemoved(delta.staleIds)
                }
                if (delta.added.isNotEmpty()) {
                    scheduleSiblingLyricBackfill(delta.added)
                }
            }
            if (delta.modifiedBeforeUpdate.isNotEmpty()) {
                val modifiedBeforeById = LinkedHashMap<String, ModifiedTrackRef>()
                delta.modifiedBeforeUpdate.forEach { modifiedBeforeById.putIfAbsent(it.beforeTrack.id, it) }
                refreshModifiedTracksCovers(
                    app = app,
                    modifiedBeforeById = modifiedBeforeById,
                    excludedIds = delta.added.mapTo(HashSet()) { it.id } + delta.staleIds,
                    reloadVersion = System.currentTimeMillis(),
                    includeActiveAndAlbumMates = false,
                )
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
        val isWav = isWavTrack(existing) || isWavTrack(fresh)
        val tagsMatch = if (isWav) {
            // Android MediaStore cannot parse WAV ID3 chunks reliably (often returning the parent
            // folder name as album and the filename as title), so never treat tag diffs as changes.
            true
        } else {
            existing.title == fresh.title &&
                existing.artist == fresh.artist &&
                existing.album == fresh.album &&
                existing.albumArtist == fresh.albumArtist &&
                existing.trackNumber == fresh.trackNumber &&
                existing.discNumber == fresh.discNumber
        }
        return existing.id == fresh.id &&
            tagsMatch &&
            existing.durationMs == fresh.durationMs &&
            existing.fileSizeBytes == fresh.fileSizeBytes &&
            existing.modifiedAtMs == fresh.modifiedAtMs &&
            existing.filePath == fresh.filePath &&
            existing.audioFormat == fresh.audioFormat &&
            existing.bitrateKbps == fresh.bitrateKbps &&
            (!existing.coverUri.isNullOrBlank() || fresh.coverUri.isNullOrBlank()) &&
            !(
                !fresh.coverUri.isNullOrBlank() &&
                    existing.coverUri?.startsWith("content://media/", ignoreCase = true) == true &&
                    existing.coverUri != fresh.coverUri
                )
    }

    fun refreshStorageStats() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            _storageBreakdown.value = CoverCacheStorageManager.computeStorageBreakdown(app)
            _coverCacheOptions.value = CoverCacheStorageManager.listAvailableOptions(app)
        }
    }

    fun requestCustomCoverCacheFolder(treeUri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val previous = CoverCacheStorageManager.getActiveConfig(app)
        val uriStr = treeUri.toString()
        if (previous.type == CoverCacheLocationType.CUSTOM_SAF && previous.customTreeUri == uriStr) {
            return
        }
        _pendingCustomCoverCacheTarget.value = CoverCacheOption(
            id = CoverCacheLocationType.CUSTOM_SAF.name,
            type = CoverCacheLocationType.CUSTOM_SAF,
            volumeIndex = 0,
            displayLabel = s(R.string.storage_loc_custom_folder),
            pathSummary = CoverCacheStorageManager.formatSafDisplayPath(uriStr),
            availableBytes = 0L,
            customTreeUri = uriStr,
            isSelected = false,
        )
    }

    fun dismissPendingCustomCoverCacheTarget() {
        _pendingCustomCoverCacheTarget.value = null
    }

    fun selectCustomCoverCacheFolder(
        treeUri: Uri,
        mode: CoverCacheMigrationMode = CoverCacheMigrationMode.MOVE,
    ) {
        val app = getApplication<Application>()
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        changeCoverCacheLocation(
            CoverCacheLocationConfig(
                type = CoverCacheLocationType.CUSTOM_SAF,
                volumeIndex = 0,
                customTreeUri = treeUri.toString(),
            ),
            mode = mode,
        )
    }

    fun clearCoverCache() {
        if (_storageTaskProgress.value.isBusy) return
        val app = getApplication<Application>()
        libraryCoverSweepJob?.cancel()
        storageTaskJob = viewModelScope.launch {
            _storageTaskProgress.value = CoverCacheTaskProgress(StorageTaskPhase.CLEARING)
            try {
                val freedBytes = withContext(Dispatchers.IO) {
                    CoverCacheStorageManager.clearAllCoverCaches(app)
                }
                CoverPaletteExtractor.clearCache()
                val staleTracks = rawTracks.value.filter { track ->
                    !track.isDemo &&
                        !track.coverUri.isNullOrBlank() &&
                        CoverCacheStorageManager.isManagedCoverUri(app, track.coverUri) &&
                        !track.coverUri.startsWith("content://media/external/audio/albumart", ignoreCase = true)
                }.map { it.copy(coverUri = null) }
                if (staleTracks.isNotEmpty()) {
                    trackRepository.applyMerge(staleTracks, emptyList())
                }
                _coverRefreshVersion.value += 1
                currentTrack.value?.let { active ->
                    playbackController.updateCurrentCover(active)
                }
                withContext(Dispatchers.IO) {
                    _storageBreakdown.value = CoverCacheStorageManager.computeStorageBreakdown(app)
                    _coverCacheOptions.value = CoverCacheStorageManager.listAvailableOptions(app)
                }
                _toastMessage.emit(
                    s(R.string.storage_toast_cleared, CoverCacheStorageManager.formatBytes(freedBytes))
                )
            } finally {
                _storageTaskProgress.value = CoverCacheTaskProgress()
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun optimizeCoverCache() {
        if (_storageTaskProgress.value.isBusy) return
        val app = getApplication<Application>()
        libraryCoverSweepJob?.cancel()
        storageTaskJob = viewModelScope.launch {
            val activeConfig = CoverCacheStorageManager.getActiveConfig(app)
            _storageTaskProgress.value = CoverCacheTaskProgress(StorageTaskPhase.OPTIMIZING)
            try {
                val result = rebuildManagedCoversAtActiveLocation(
                    app = app,
                    incrementalOptimize = true,
                )
                val pruneResult = withContext(Dispatchers.IO) {
                    val pruned = CoverCacheStorageManager.pruneStaleCoverCaches(
                        context = app,
                        activeConfig = activeConfig,
                        activeCoverFileNames = result.session?.activeFileNames.orEmpty(),
                        activeContentHashes = result.session?.activeHashes.orEmpty(),
                        safFolderUri = result.session?.safFolderUri,
                        knownSafFileNames = result.session?.existingByFileName?.keys,
                    )
                    if (result.changedCount > 0 || pruned.deletedActiveCount > 0) {
                        runCatching {
                            val loader = coil.Coil.imageLoader(app)
                            loader.memoryCache?.clear()
                            loader.diskCache?.clear()
                        }
                    }
                    pruned
                }
                if (result.changedCount > 0 || pruneResult.deletedActiveCount > 0) {
                    CoverPaletteExtractor.clearCache()
                }
                withContext(Dispatchers.IO) {
                    val after = CoverCacheStorageManager.computeStorageBreakdown(app)
                    val options = CoverCacheStorageManager.listAvailableOptions(app)
                    _storageBreakdown.value = after
                    _coverCacheOptions.value = options
                    _toastMessage.emit(
                        s(
                            R.string.storage_toast_optimized,
                            CoverCacheStorageManager.formatBytes(pruneResult.freedBytes),
                            result.rebuiltCount,
                        )
                    )
                }
            } finally {
                _storageTaskProgress.value = CoverCacheTaskProgress()
            }
        }
    }

    fun changeCoverCacheLocation(
        config: CoverCacheLocationConfig,
        mode: CoverCacheMigrationMode = CoverCacheMigrationMode.MOVE,
    ) {
        if (_storageTaskProgress.value.isBusy) return
        val app = getApplication<Application>()
        _pendingCustomCoverCacheTarget.value = null
        val previous = CoverCacheStorageManager.getActiveConfig(app)
        if (previous.optionId == config.optionId &&
            (config.type != CoverCacheLocationType.CUSTOM_SAF || previous.customTreeUri == config.customTreeUri)
        ) {
            return
        }
        libraryCoverSweepJob?.cancel()
        storageTaskJob = viewModelScope.launch {
            try {
                if (mode == CoverCacheMigrationMode.MOVE) {
                    _storageTaskProgress.value = CoverCacheTaskProgress(StorageTaskPhase.MOVING)
                    val moveResult = withContext(Dispatchers.IO) {
                        val result = CoverCacheStorageManager.moveCoverCaches(
                            context = app,
                            fromConfig = previous,
                            toConfig = config,
                            onProgress = { processed, total ->
                                _storageTaskProgress.value = CoverCacheTaskProgress(
                                    phase = StorageTaskPhase.MOVING,
                                    processed = processed,
                                    total = total,
                                )
                            },
                        )
                        CoverCacheStorageManager.saveActiveConfig(app, config)
                        CoverCacheStorageManager.installCoilImageLoader(app, forceReinstall = true)
                        result
                    }
                    val targetLocalDir = if (config.type == CoverCacheLocationType.CUSTOM_SAF) {
                        null
                    } else {
                        CoverCacheStorageManager.resolveCoversDirForConfig(app, config)
                    }
                    val remappedTracks = rawTracks.value.mapNotNull { track ->
                        if (track.isDemo || track.coverUri.isNullOrBlank()) return@mapNotNull null
                        val updatedUri = CoverCacheStorageManager.resolveMovedCoverUri(
                            currentCoverUri = track.coverUri,
                            movedUriByFileName = moveResult.remappedCoverUrisByFileName,
                            targetLocalDir = targetLocalDir,
                        )
                        if (updatedUri != null) track.copy(coverUri = updatedUri) else null
                    }
                    if (remappedTracks.isNotEmpty()) {
                        trackRepository.applyMerge(remappedTracks, emptyList())
                    }
                    _coverRefreshVersion.value += 1
                    currentTrack.value?.let { active ->
                        playbackController.updateCurrentCover(active)
                        lyriconBridge.syncSong(active, _currentDocument.value, styleConfig.value)
                    }
                    val breakdown = withContext(Dispatchers.IO) {
                        CoverCacheStorageManager.performLightweightHousekeeping(app)
                        CoverCacheStorageManager.computeStorageBreakdown(app)
                    }
                    val options = withContext(Dispatchers.IO) {
                        CoverCacheStorageManager.listAvailableOptions(app)
                    }
                    _storageBreakdown.value = breakdown
                    _coverCacheOptions.value = options
                    val label = options.firstOrNull { it.isSelected }?.displayLabel
                        ?: CoverCacheStorageManager.formatSafDisplayPath(config.customTreeUri.orEmpty())
                    val toast = if (moveResult.failedFileCount > 0) {
                        s(
                            R.string.storage_toast_moved_partial,
                            label,
                            moveResult.movedFileCount,
                            moveResult.failedFileCount,
                        )
                    } else {
                        s(R.string.storage_toast_moved, label, moveResult.movedFileCount)
                    }
                    _toastMessage.emit(toast)
                } else {
                    _storageTaskProgress.value = CoverCacheTaskProgress(StorageTaskPhase.CLEARING)
                    withContext(Dispatchers.IO) {
                        CoverCacheStorageManager.clearAllCoverCaches(app, previous.customTreeUri)
                        CoverCacheStorageManager.saveActiveConfig(app, config)
                        CoverCacheStorageManager.installCoilImageLoader(app, forceReinstall = true)
                    }
                    CoverPaletteExtractor.clearCache()
                    val rebuilt = rebuildManagedCoversAtActiveLocation(app).rebuiltCount
                    val breakdown = withContext(Dispatchers.IO) {
                        CoverCacheStorageManager.performLightweightHousekeeping(app)
                        CoverCacheStorageManager.computeStorageBreakdown(app)
                    }
                    val options = withContext(Dispatchers.IO) {
                        CoverCacheStorageManager.listAvailableOptions(app)
                    }
                    _storageBreakdown.value = breakdown
                    _coverCacheOptions.value = options
                    val label = options.firstOrNull { it.isSelected }?.displayLabel
                        ?: CoverCacheStorageManager.formatSafDisplayPath(config.customTreeUri.orEmpty())
                    _toastMessage.emit(
                        s(R.string.storage_toast_migrated, label, rebuilt)
                    )
                }
            } finally {
                _storageTaskProgress.value = CoverCacheTaskProgress()
            }
        }
    }

    private data class RebuildCoversResult(
        val rebuiltCount: Int,
        val changedCount: Int,
        val session: EmbeddedMediaMetadataExtractor.CoverRebuildSession?,
    )

    private suspend fun rebuildManagedCoversAtActiveLocation(
        app: Application,
        incrementalOptimize: Boolean = false,
    ): RebuildCoversResult {
        val targets = rawTracks.value.filter { track ->
            !track.isDemo &&
                !track.audioUri.isNullOrBlank() &&
                isAutoCoverUri(track.coverUri, app)
        }
        val total = targets.size
        val session = withContext(Dispatchers.IO) {
            EmbeddedMediaMetadataExtractor.createRebuildSession(app)
        }
        if (total == 0) {
            _coverRefreshVersion.value += 1
            currentTrack.value?.let { playbackController.updateCurrentCover(it) }
            return RebuildCoversResult(rebuiltCount = 0, changedCount = 0, session = session)
        }
        _storageTaskProgress.value = CoverCacheTaskProgress(
            phase = StorageTaskPhase.REBUILDING,
            processed = 0,
            total = total,
        )
        val version = System.currentTimeMillis()
        val parallelism = CoverCacheStorageManager.computeRebuildParallelism(
            Runtime.getRuntime().availableProcessors(),
        )
        val semaphore = Semaphore(parallelism)
        val processedCount = AtomicInteger(0)
        val changedCount = AtomicInteger(0)
        val lastProgressPushMs = AtomicLong(0L)
        val updatedTracks = coroutineScope {
            targets.map { track ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val audioUriStr = track.audioUri ?: return@withPermit null
                        val check = EmbeddedMediaMetadataExtractor.refreshEmbeddedCoverIfChanged(
                            context = app,
                            uri = Uri.parse(audioUriStr),
                            trackId = track.id,
                            currentCoverUri = if (incrementalOptimize) track.coverUri else null,
                            version = version,
                            forceRebuild = !incrementalOptimize,
                            session = session,
                        )
                        if (check.changed) {
                            changedCount.incrementAndGet()
                        }
                        val done = processedCount.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val lastPush = lastProgressPushMs.get()
                        if (done == total || total <= 40 || now - lastPush >= 50L) {
                            if (lastProgressPushMs.compareAndSet(lastPush, now) || done == total) {
                                _storageTaskProgress.value = CoverCacheTaskProgress(
                                    phase = StorageTaskPhase.REBUILDING,
                                    processed = done.coerceAtMost(total),
                                    total = total,
                                )
                            }
                        }
                        if (incrementalOptimize && !check.changed) {
                            null
                        } else if (!check.coverUri.isNullOrBlank()) {
                            track.copy(coverUri = check.coverUri)
                        } else if (!track.coverUri.isNullOrBlank() &&
                            !track.coverUri.startsWith("content://media/external/audio/albumart", ignoreCase = true)
                        ) {
                            track.copy(coverUri = null)
                        } else {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val activeCount = if (incrementalOptimize) {
            changedCount.get()
        } else {
            updatedTracks.count { !it.coverUri.isNullOrBlank() }
        }
        if (updatedTracks.isNotEmpty()) {
            trackRepository.applyMerge(updatedTracks, emptyList())
        }
        if (!incrementalOptimize || changedCount.get() > 0) {
            _coverRefreshVersion.value += 1
            currentTrack.value?.let { active ->
                playbackController.updateCurrentCover(active)
                lyriconBridge.syncSong(active, _currentDocument.value, styleConfig.value)
            }
        }
        return RebuildCoversResult(
            rebuiltCount = activeCount,
            changedCount = changedCount.get(),
            session = session,
        )
    }

    override fun onCleared() {
        runCatching {
            getApplication<Application>().contentResolver.unregisterContentObserver(mediaStoreObserver)
        }
        liveSyncJob?.cancel()
        mediaStoreDebounceJob?.cancel()
        liveMediaStoreRefreshJob?.cancel()
        siblingLyricBackfillJob?.cancel()
        libraryCoverSweepJob?.cancel()
        storageTaskJob?.cancel()
        sessionHost.detachUi()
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

        internal fun resolveTargetOrientationMode(
            isMvModeActive: Boolean,
            mvOrientationMode: com.example.model.ScreenOrientationMode,
            globalOrientationMode: com.example.model.ScreenOrientationMode,
        ): com.example.model.ScreenOrientationMode {
            return if (isMvModeActive && mvOrientationMode != com.example.model.ScreenOrientationMode.SYSTEM) {
                mvOrientationMode
            } else {
                globalOrientationMode
            }
        }
    }
}
