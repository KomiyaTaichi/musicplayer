package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AppBackupManager
import com.example.model.LibraryDetailTarget
import com.example.model.LibraryGroups
import com.example.model.LibraryNavRequest
import com.example.model.LyricStylePresets
import com.example.ui.components.AmbientAuraBackground
import com.example.ui.components.CoverPaneBounds
import com.example.ui.components.InstrumentalLinkDialog
import com.example.ui.components.LocalCoverRefreshVersion
import com.example.ui.components.LocalLoadOriginalCover
import com.example.ui.components.LyricStyleSheet
import com.example.ui.components.MvBackgroundStyle
import com.example.ui.components.MvLyricEffectStyle
import com.example.ui.components.PlaybackQueueSheet
import com.example.ui.components.QueueSheetPresentation
import com.example.ui.components.TtmlInspectorDialog
import com.example.ui.components.smoothOrientationTransition
import com.example.ui.screens.LibraryDetailScrollSnapshots
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyriconHubScreen
import com.example.ui.screens.MvSubtitleScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.YunmuTheme
import com.example.ui.theme.rememberCoverColors

@Composable
fun YunmuApp(
    viewModel: PlayerViewModel,
    darkTheme: Boolean = true,
) {
    val context = LocalContext.current
    val playbackQueue by viewModel.playbackQueue.collectAsStateWithLifecycle()
    val hasRemovedQueueItems by viewModel.hasRemovedQueueItems.collectAsStateWithLifecycle()
    val removedTracks by viewModel.removedTracks.collectAsStateWithLifecycle()
    val hasUnseenTrash by viewModel.hasUnseenTrash.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val artistSortOption by viewModel.artistSortOption.collectAsStateWithLifecycle()
    val albumSortOption by viewModel.albumSortOption.collectAsStateWithLifecycle()
    val playbackMode by viewModel.playbackMode.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val document by viewModel.currentDocument.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isInstrumentalMode by viewModel.isInstrumentalMode.collectAsStateWithLifecycle()
    val instrumentalAuditionMode by viewModel.instrumentalAuditionMode.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val styleConfig by viewModel.styleConfig.collectAsStateWithLifecycle()
    val authorizedFolderUris by viewModel.authorizedFolderUris.collectAsStateWithLifecycle()
    val lyriconStatus by viewModel.lyriconStatus.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val pureBlackBg by viewModel.pureBlackBg.collectAsStateWithLifecycle()
    val monetColorEnabled by viewModel.monetColorEnabled.collectAsStateWithLifecycle()
    val monetColorSource by viewModel.monetColorSource.collectAsStateWithLifecycle()
    val screenOrientationMode by viewModel.screenOrientationMode.collectAsStateWithLifecycle()
    val globalDisplayScale by viewModel.globalDisplayScale.collectAsStateWithLifecycle()
    val globalFontConfig by viewModel.globalFontConfig.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val audioDecoderMode by viewModel.audioDecoderMode.collectAsStateWithLifecycle()
    val audioOutputMode by viewModel.audioOutputMode.collectAsStateWithLifecycle()
    val audioOutputTelemetry by viewModel.audioOutputTelemetry.collectAsStateWithLifecycle()
    val replayGainEnabled by viewModel.replayGainEnabled.collectAsStateWithLifecycle()
    val activeAudioOutput by viewModel.activeAudioOutput.collectAsStateWithLifecycle()
    val connectedAudioOutputs by viewModel.connectedAudioOutputs.collectAsStateWithLifecycle()
    val deviceLyricOffsets by viewModel.deviceLyricOffsets.collectAsStateWithLifecycle()
    val activeDeviceLyricOffsetMs by viewModel.activeDeviceLyricOffsetMs.collectAsStateWithLifecycle()
    val effectiveStyleConfig = remember(styleConfig, activeDeviceLyricOffsetMs) {
        if (activeDeviceLyricOffsetMs == 0L) {
            styleConfig
        } else {
            styleConfig.copy(
                lyricOffsetMs = com.example.model.AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
                    baseOffsetMs = styleConfig.lyricOffsetMs,
                    deviceOffsetMs = activeDeviceLyricOffsetMs,
                ),
                miniStyle = styleConfig.miniStyle.copy(
                    lyricOffsetMs = com.example.model.AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
                        baseOffsetMs = styleConfig.miniStyle.lyricOffsetMs,
                        deviceOffsetMs = activeDeviceLyricOffsetMs,
                    ),
                ),
            )
        }
    }
    val autoRefreshLibraryOnStart by viewModel.autoRefreshLibraryOnStart.collectAsStateWithLifecycle()
    val mvShowRuby by viewModel.mvShowRuby.collectAsStateWithLifecycle()
    val mvShowTranslation by viewModel.mvShowTranslation.collectAsStateWithLifecycle()
    val mvShowAgentLabel by viewModel.mvShowAgentLabel.collectAsStateWithLifecycle()
    val mvOrientationMode by viewModel.mvOrientationMode.collectAsStateWithLifecycle()
    val coverRefreshVersion by viewModel.coverRefreshVersion.collectAsStateWithLifecycle()
    val mvDynamicBackground by viewModel.mvDynamicBackground.collectAsStateWithLifecycle()
    val mvBackgroundStyleId by viewModel.mvBackgroundStyle.collectAsStateWithLifecycle()
    val mvUseCoverAsBg by viewModel.mvUseCoverAsBg.collectAsStateWithLifecycle()
    val mvBgDimPercent by viewModel.mvBgDimPercent.collectAsStateWithLifecycle()
    val mvCoverMotionEnabled by viewModel.mvCoverMotionEnabled.collectAsStateWithLifecycle()
    val mvFontSizeSp by viewModel.mvFontSizeSp.collectAsStateWithLifecycle()
    val mvTranslationFontSizeSp by viewModel.mvTranslationFontSizeSp.collectAsStateWithLifecycle()
    val mvFontWeight by viewModel.mvFontWeight.collectAsStateWithLifecycle()
    val mvRubySpacingDp by viewModel.mvRubySpacingDp.collectAsStateWithLifecycle()
    val mvHarmonyAsMainLine by viewModel.mvHarmonyAsMainLine.collectAsStateWithLifecycle()
    val mvHarmonyFollowMainStyle by viewModel.mvHarmonyFollowMainStyle.collectAsStateWithLifecycle()
    val mvHarmonyScale by viewModel.mvHarmonyScale.collectAsStateWithLifecycle()
    val mvHarmonyFontSizeSp by viewModel.mvHarmonyFontSizeSp.collectAsStateWithLifecycle()
    val mvHarmonyTranslationFontSizeSp by viewModel.mvHarmonyTranslationFontSizeSp.collectAsStateWithLifecycle()
    val mvHarmonyFontWeight by viewModel.mvHarmonyFontWeight.collectAsStateWithLifecycle()
    val mvHarmonyRubySizeRatio by viewModel.mvHarmonyRubySizeRatio.collectAsStateWithLifecycle()
    val mvHarmonyRubySpacingDp by viewModel.mvHarmonyRubySpacingDp.collectAsStateWithLifecycle()
    val mvTrackInfoScale by viewModel.mvTrackInfoScale.collectAsStateWithLifecycle()
    val mvLyricEffectStyleId by viewModel.mvLyricEffectStyle.collectAsStateWithLifecycle()
    val mvFollowCoverColor by viewModel.mvFollowCoverColor.collectAsStateWithLifecycle()
    val mvControlsAlwaysVisible by viewModel.mvControlsAlwaysVisible.collectAsStateWithLifecycle()
    val mvTrackInfoAlwaysVisible by viewModel.mvTrackInfoAlwaysVisible.collectAsStateWithLifecycle()
    val mvControlsTimeoutSec by viewModel.mvControlsTimeoutSec.collectAsStateWithLifecycle()
    val mvShowGestureHint by viewModel.mvShowGestureHint.collectAsStateWithLifecycle()
    val mvGestureHintOpacityPercent by viewModel.mvGestureHintOpacityPercent.collectAsStateWithLifecycle()
    val mvGestureHintScale by viewModel.mvGestureHintScale.collectAsStateWithLifecycle()
    val karaokeFontSizeSp by viewModel.karaokeFontSizeSp.collectAsStateWithLifecycle()
    val karaokeLineTimedFollowFontSize by viewModel.karaokeLineTimedFollowFontSize.collectAsStateWithLifecycle()
    val karaokeLineTimedFontSizeSp by viewModel.karaokeLineTimedFontSizeSp.collectAsStateWithLifecycle()
    val mvPreviewFontSizeSp by viewModel.mvPreviewFontSizeSp.collectAsStateWithLifecycle()
    val mvPreviewRubyFontSizeSp by viewModel.mvPreviewRubyFontSizeSp.collectAsStateWithLifecycle()
    val mvPreviewTranslationFontSizeSp by viewModel.mvPreviewTranslationFontSizeSp.collectAsStateWithLifecycle()
    val mvPreviewGapPortraitDp by viewModel.mvPreviewGapPortraitDp.collectAsStateWithLifecycle()
    val mvPreviewGapLandscapeDp by viewModel.mvPreviewGapLandscapeDp.collectAsStateWithLifecycle()
    val karaokeLineTimedPreviewFontSizeSp by viewModel.karaokeLineTimedPreviewFontSizeSp.collectAsStateWithLifecycle()
    val karaokeLineTimedPreviewTranslationFontSizeSp by viewModel.karaokeLineTimedPreviewTranslationFontSizeSp.collectAsStateWithLifecycle()
    val karaokeLineTimedPreviewGapPortraitDp by viewModel.karaokeLineTimedPreviewGapPortraitDp.collectAsStateWithLifecycle()
    val karaokeLineTimedPreviewGapLandscapeDp by viewModel.karaokeLineTimedPreviewGapLandscapeDp.collectAsStateWithLifecycle()
    val karaokeTranslationFontSizeSp by viewModel.karaokeTranslationFontSizeSp.collectAsStateWithLifecycle()
    val karaokeRubyFontSizeSp by viewModel.karaokeRubyFontSizeSp.collectAsStateWithLifecycle()
    val karaokeFontWeight by viewModel.karaokeFontWeight.collectAsStateWithLifecycle()
    val karaokeBorderWidthDp by viewModel.karaokeBorderWidthDp.collectAsStateWithLifecycle()
    val karaokeSungBorderColorArgb by viewModel.karaokeSungBorderColorArgb.collectAsStateWithLifecycle()
    val karaokeUnsungBorderColorArgb by viewModel.karaokeUnsungBorderColorArgb.collectAsStateWithLifecycle()
    val karaokeRubySpacingDp by viewModel.karaokeRubySpacingDp.collectAsStateWithLifecycle()
    val karaokeRubyPosition by viewModel.karaokeRubyPosition.collectAsStateWithLifecycle()
    val karaokeColorSourceId by viewModel.karaokeColorSource.collectAsStateWithLifecycle()
    val karaokeEnhancedColorContrast by viewModel.karaokeEnhancedColorContrast.collectAsStateWithLifecycle()
    val karaokeCustomColorArgb by viewModel.karaokeCustomColorArgb.collectAsStateWithLifecycle()
    val karaokeOverflowModeId by viewModel.karaokeOverflowMode.collectAsStateWithLifecycle()
    val karaokeCountdownStyleId by viewModel.karaokeCountdownStyle.collectAsStateWithLifecycle()
    val karaokeCountdownScale by viewModel.karaokeCountdownScale.collectAsStateWithLifecycle()
    val karaokeCountdownBorderWidthDp by viewModel.karaokeCountdownBorderWidthDp.collectAsStateWithLifecycle()
    val karaokeCountdownColorSourceId by viewModel.karaokeCountdownColorSource.collectAsStateWithLifecycle()
    val karaokeCountdownCustomColorArgb by viewModel.karaokeCountdownCustomColorArgb.collectAsStateWithLifecycle()
    val mvSweepBlurDp by viewModel.mvSweepBlurDp.collectAsStateWithLifecycle()
    val mvSweepFeatherDp by viewModel.mvSweepFeatherDp.collectAsStateWithLifecycle()
    val toastFontSizeSp by viewModel.toastFontSizeSp.collectAsStateWithLifecycle()
    val toastDurationSec by viewModel.toastDurationSec.collectAsStateWithLifecycle()
    val crashRecoveryEnabled by viewModel.crashRecoveryEnabled.collectAsStateWithLifecycle()
    val startupScreenMode by viewModel.startupScreenMode.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val storageBreakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
    val coverCacheOptions by viewModel.coverCacheOptions.collectAsStateWithLifecycle()
    val storageTaskProgress by viewModel.storageTaskProgress.collectAsStateWithLifecycle()
    val pendingCustomCoverCacheTarget by viewModel.pendingCustomCoverCacheTarget.collectAsStateWithLifecycle()
    val restoreSuccessSummary by viewModel.restoreSuccessSummary.collectAsStateWithLifecycle()
    val recoveryNotice by viewModel.recoveryNotice.collectAsStateWithLifecycle()
    val isDarkTheme = darkTheme

    val initialNav = viewModel.initialNavigationState
    var destination by rememberSaveable { mutableStateOf(initialNav.destination) }
    var showingLyrics by rememberSaveable { mutableStateOf(initialNav.showingLyrics) }
    var showStyleSheet by rememberSaveable { mutableStateOf(false) }
    var showTtmlInspector by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var instrumentalDialogTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var coverPaneBounds by remember { mutableStateOf<CoverPaneBounds?>(null) }
    var showMvMode by rememberSaveable { mutableStateOf(initialNav.showMvMode) }
    var lastLibraryTapMs by remember { mutableLongStateOf(0L) }
    var libraryScrollToTopToken by remember { mutableIntStateOf(0) }
    var libraryNavToken by remember { mutableIntStateOf(0) }
    var libraryNavRequest by remember { mutableStateOf<LibraryNavRequest?>(null) }
    var librarySearchVisible by rememberSaveable { mutableStateOf(false) }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
    var libraryCategoryPage by rememberSaveable { mutableIntStateOf(0) }
    var libraryDidAutoLocate by rememberSaveable { mutableStateOf(false) }
    val librarySongsListState = rememberLazyListState()
    val libraryArtistsListState = rememberLazyListState()
    val libraryAlbumsGridState = rememberLazyGridState()
    val libraryFoldersListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    var libraryDetailStack by rememberSaveable(stateSaver = libraryDetailStackSaver) {
        mutableStateOf(emptyList())
    }
    var libraryHandledNavToken by rememberSaveable { mutableIntStateOf(0) }
    val libraryDetailScrollSnapshots = remember { LibraryDetailScrollSnapshots() }

    val openArtistInLibrary: (String) -> Unit = { artistName ->
        libraryNavToken++
        libraryNavRequest = LibraryNavRequest(
            target = LibraryDetailTarget.Artist(artistName),
            token = libraryNavToken,
        )
        destination = AppDestination.LIBRARY
    }
    val openAlbumInLibrary: (String, String?) -> Unit = { albumName, artistHint ->
        libraryNavToken++
        libraryNavRequest = LibraryNavRequest(
            target = LibraryDetailTarget.Album(albumName, artistHint),
            token = libraryNavToken,
        )
        destination = AppDestination.LIBRARY
    }

    val onSelectDestination: (AppDestination) -> Unit = { target ->
        if (target == AppDestination.LIBRARY && destination == AppDestination.LIBRARY) {
            val now = android.os.SystemClock.uptimeMillis()
            if (lastLibraryTapMs > 0L && now - lastLibraryTapMs <= 400L) {
                libraryScrollToTopToken++
                lastLibraryTapMs = 0L
            } else {
                lastLibraryTapMs = now
            }
        } else {
            lastLibraryTapMs = 0L
            destination = target
        }
    }

    var activeToastText by remember { mutableStateOf<String?>(null) }
    var lastToastText by remember { mutableStateOf("") }
    var toastSeq by remember { mutableLongStateOf(0L) }
    val showFeedback: (String) -> Unit = { message ->
        lastToastText = message
        activeToastText = message
        toastSeq += 1L
    }
    val selectPlaybackModeWithToast: (com.example.model.PlaybackMode) -> Unit = { mode ->
        viewModel.updatePlaybackMode(mode)
        val labelRes = when (mode) {
            com.example.model.PlaybackMode.SINGLE_LOOP -> R.string.mode_single_loop
            com.example.model.PlaybackMode.SEQUENTIAL -> R.string.mode_sequential
            com.example.model.PlaybackMode.LIST_LOOP -> R.string.mode_list_loop
            com.example.model.PlaybackMode.SMART_SHUFFLE -> R.string.mode_smart_shuffle
            com.example.model.PlaybackMode.TRUE_RANDOM -> R.string.mode_true_random
        }
        showFeedback(context.getString(R.string.playback_mode_switched_toast, context.getString(labelRes)))
    }
    LaunchedEffect(toastSeq, toastDurationSec) {
        if (activeToastText == null) return@LaunchedEffect
        delay(toastDurationSec.coerceIn(1, 5) * 1000L)
        activeToastText = null
    }

    val audioReadPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    val mediaStorePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.scanSystemMediaStore(silentIfNoNew = false)
        }
    }

    // Request POST_NOTIFICATIONS on Android 13+ so Media3 playback notifications are visible
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* Media3 handles denied gracefully */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        // Defer the one-time cold-launch MediaStore scan until after the player UI has opened and rendered.
        androidx.compose.runtime.withFrameNanos { }
        delay(800L)
        val audioGranted = ContextCompat.checkSelfPermission(
            context,
            audioReadPermission,
        ) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            viewModel.maybeAutoScanMediaStore()
        }
    }

    val triggerMediaStoreScan: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            audioReadPermission,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.scanSystemMediaStore(silentIfNoNew = false)
        } else {
            mediaStorePermissionLauncher.launch(audioReadPermission)
        }
    }

    val triggerLibraryRefresh: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            audioReadPermission,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.refreshLibrary(canReadMediaStore = granted)
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            showFeedback(msg)
        }
    }

    LaunchedEffect(destination, showingLyrics, showMvMode) {
        viewModel.updateNavigationState(destination, showingLyrics, showMvMode)
    }

    LaunchedEffect(recoveryNotice) {
        val msg = recoveryNotice ?: return@LaunchedEffect
        showFeedback(msg)
        viewModel.consumeRecoveryNotice()
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(4000L)
        viewModel.markSessionHealthy()
    }

    val playerExitHint = stringResource(R.string.player_exit_double_back_hint)
    var lastPlayerBackPressMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(destination, showMvMode, showingLyrics) {
        if (destination != AppDestination.PLAYER || showMvMode || showingLyrics) {
            lastPlayerBackPressMs = 0L
        }
    }

    BackHandler(enabled = !showMvMode && destination != AppDestination.PLAYER) {
        destination = AppDestination.PLAYER
    }

    BackHandler(
        enabled = !showMvMode &&
            !showQueueSheet &&
            !showStyleSheet &&
            !showTtmlInspector &&
            destination == AppDestination.PLAYER,
    ) {
        val now = android.os.SystemClock.uptimeMillis()
        if (lastPlayerBackPressMs > 0L && now - lastPlayerBackPressMs <= PLAYER_DOUBLE_BACK_EXIT_MS) {
            lastPlayerBackPressMs = 0L
            (context as? Activity)?.moveTaskToBack(true)
        } else {
            lastPlayerBackPressMs = now
            showFeedback(playerExitHint)
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val hadTrack = currentTrack != null
            viewModel.importAudioFromUri(uri)
            if (!hadTrack) {
                destination = AppDestination.PLAYER
            }
        }
    }

    val ttmlPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importTtmlFromUri(uri)
            showTtmlInspector = false
        }
    }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importCoverFromUri(uri)
        }
    }

    val lyricsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            viewModel.addAndScanMusicFolder(uri)
        }
    }

    val coverCacheFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            viewModel.requestCustomCoverCacheFolder(uri)
        }
    }

    val backupExportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    val backupImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    val instrumentalPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val targetId = instrumentalDialogTrackId ?: currentTrack?.id
        if (uri != null && !targetId.isNullOrBlank()) {
            viewModel.linkInstrumentalFromPickedUri(targetId, uri)
        }
    }

    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomFont(uri)
        }
    }

    val handleLongPressPlaybackSettings: () -> Unit = {
        val active = currentTrack
        if (active != null) {
            instrumentalDialogTrackId = active.id
        }
    }

    val coverColors = rememberCoverColors(currentTrack?.coverUri, coverRefreshVersion)
    val palette = remember(styleConfig.preset, coverColors, isDarkTheme) {
        LyricStylePresets.resolve(styleConfig.preset, coverColors, isDark = isDarkTheme)
    }
    val miniPalette = remember(styleConfig.miniFollowFullStyle, styleConfig.preset, styleConfig.miniStyle.preset, coverColors, isDarkTheme) {
        if (styleConfig.miniFollowFullStyle) {
            palette
        } else {
            LyricStylePresets.resolve(styleConfig.miniStyle.preset, coverColors, isDark = isDarkTheme)
        }
    }
    val coverAccentFallback = currentTrack?.let { Color(it.accentHex) }
    val coverSecondaryFallback = currentTrack?.let { Color(it.secondaryAccentHex) }

    YunmuTheme(
        darkTheme = isDarkTheme,
        pureBlack = pureBlackBg,
        monetEnabled = monetColorEnabled,
        monetSource = monetColorSource,
        coverColors = coverColors,
        coverAccentFallback = coverAccentFallback,
        coverSecondaryFallback = coverSecondaryFallback,
        fontConfig = globalFontConfig,
    ) {
        val useWallpaperMonet = monetColorEnabled &&
            monetColorSource == com.example.model.MonetColorSource.WALLPAPER &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val useCoverAura = styleConfig.preset == com.example.model.LyricPresetId.COVER_DYNAMIC
        val themePrimary = androidx.compose.material3.MaterialTheme.colorScheme.primary
        val themeSecondary = androidx.compose.material3.MaterialTheme.colorScheme.secondary
        val themeTertiary = androidx.compose.material3.MaterialTheme.colorScheme.tertiary
        val auraPrimary = if (isDarkTheme) {
            when {
                useWallpaperMonet -> CoverPaletteExtractor.dimFallbackColor(themePrimary)
                useCoverAura && coverColors != null -> coverColors.auraPrimary
                useCoverAura && coverAccentFallback != null -> CoverPaletteExtractor.dimFallbackColor(coverAccentFallback)
                else -> CoverPaletteExtractor.dimFallbackColor(palette.activeStart)
            }
        } else {
            val base = when {
                useWallpaperMonet -> themePrimary
                useCoverAura && coverColors != null -> coverColors.readableLyricAccent
                useCoverAura && coverAccentFallback != null -> coverAccentFallback
                else -> palette.activeStart
            }
            CoverPaletteExtractor.softenForLightAura(base, maxSaturation = 0.44f, minValue = 0.80f)
        }
        val auraSecondary = if (isDarkTheme) {
            when {
                useWallpaperMonet -> CoverPaletteExtractor.dimFallbackColor(themeSecondary, maxValue = 0.36f)
                useCoverAura && coverColors != null -> coverColors.auraSecondary
                useCoverAura && coverSecondaryFallback != null -> CoverPaletteExtractor.dimFallbackColor(coverSecondaryFallback, maxValue = 0.36f)
                else -> CoverPaletteExtractor.dimFallbackColor(palette.activeEnd, maxValue = 0.36f)
            }
        } else {
            val base = when {
                useWallpaperMonet -> themeSecondary
                useCoverAura && coverColors != null -> coverColors.readableLyricEnd
                useCoverAura && coverSecondaryFallback != null -> coverSecondaryFallback
                else -> palette.activeEnd
            }
            CoverPaletteExtractor.softenForLightAura(base, maxSaturation = 0.38f, minValue = 0.84f)
        }
        val auraTertiary = if (isDarkTheme) {
            when {
                useWallpaperMonet -> CoverPaletteExtractor.dimFallbackColor(themeTertiary, maxValue = 0.32f)
                useCoverAura && coverColors != null -> coverColors.auraTertiary
                else -> CoverPaletteExtractor.dimFallbackColor(palette.glowColor, maxValue = 0.32f)
            }
        } else {
            val base = when {
                useWallpaperMonet -> themeTertiary
                useCoverAura && coverColors != null -> coverColors.readableGlow
                else -> palette.glowColor
            }
            CoverPaletteExtractor.softenForLightAura(base, maxSaturation = 0.34f, minValue = 0.86f)
        }
        val navAccent = if (monetColorEnabled) themePrimary else palette.activeStart

        // Position ticks are collected locally inside NowPlayingScreen / LyriconHubPreviewHost
        // so Library and the root scaffold never recompose every 32ms during playback.

        CompositionLocalProvider(
            LocalLoadOriginalCover provides styleConfig.loadOriginalCover,
            LocalCoverRefreshVersion provides coverRefreshVersion,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            AmbientAuraBackground(
                primaryAccent = auraPrimary,
                secondaryAccent = auraSecondary,
                tertiaryAccent = auraTertiary,
                glowIntensity = styleConfig.glowIntensity,
                isPlaying = isPlaying,
                dimForDarkMode = isDarkTheme,
                pureBlack = pureBlackBg,
            )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp
            val isLandscapeViewport = maxWidth >= maxHeight

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = if (useRail) {
                    WindowInsets(0)
                } else {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                },
                snackbarHost = {
                    if (!showMvMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (useRail) {
                                        Modifier.windowInsetsPadding(
                                            WindowInsets.safeDrawing.only(
                                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                                            )
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(bottom = 8.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            CompactToastBanner(
                                visible = activeToastText != null,
                                text = lastToastText,
                                fontSizeSp = toastFontSizeSp,
                                isDarkTheme = isDarkTheme,
                            )
                        }
                    }
                },
                bottomBar = {
                    AnimatedVisibility(
                        visible = !useRail,
                        enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 3 },
                        exit = fadeOut(tween(110, easing = FastOutSlowInEasing)),
                    ) {
                        YunmuNavigationBar(
                            current = destination,
                            accent = navAccent,
                            useMonetAccent = monetColorEnabled,
                            onSelect = onSelectDestination,
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (useRail) Modifier else Modifier.padding(innerPadding)),
                ) {
                    AnimatedVisibility(
                        visible = useRail,
                        enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 3 },
                        exit = fadeOut(tween(110, easing = FastOutSlowInEasing)),
                    ) {
                        YunmuNavigationRail(
                            current = destination,
                            accent = navAccent,
                            useMonetAccent = monetColorEnabled,
                            onSelect = onSelectDestination,
                            modifier = Modifier.fillMaxHeight(),
                        )
                    }

                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            if (forward) {
                                (slideInHorizontally(
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                ) { it / 6 } + fadeIn(
                                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                )) togetherWith (slideOutHorizontally(
                                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                ) { -it / 8 } + fadeOut(
                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                ))
                            } else {
                                (slideInHorizontally(
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                ) { -it / 6 } + fadeIn(
                                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                )) togetherWith (slideOutHorizontally(
                                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                ) { it / 8 } + fadeOut(
                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                ))
                            }
                        },
                        label = "nav_content",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .smoothOrientationTransition(isLandscape = isLandscapeViewport, slideOffset = 12.dp)
                            .then(
                                if (useRail) {
                                    Modifier.windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom
                                        )
                                    )
                                } else {
                                    Modifier
                                }
                            ),
                    ) { dest ->
                        when (dest) {
                            AppDestination.PLAYER -> {
                                NowPlayingScreen(
                                    track = currentTrack,
                                    document = document,
                                    isPlaying = isPlaying,
                                    positionMs = 0L,
                                    positionMsFlow = viewModel.positionMs,
                                    durationMs = durationMs,
                                    styleConfig = effectiveStyleConfig,
                                    showingLyrics = showingLyrics,
                                    onToggleView = { showingLyrics = !showingLyrics },
                                    onShowingLyricsChanged = { showingLyrics = it },
                                    onPlayPause = viewModel::togglePlayPause,
                                    onPrevious = viewModel::skipPrevious,
                                    onNext = viewModel::skipNext,
                                    onSeek = viewModel::seekTo,
                                    onOpenStyleSheet = { showStyleSheet = true },
                                    onOpenTtmlInspector = { showTtmlInspector = true },
                                    onImportAudio = {
                                        audioPicker.launch(arrayOf("audio/*"))
                                    },
                                    resolvedPalette = palette,
                                    miniResolvedPalette = miniPalette,
                                    playbackMode = playbackMode,
                                    onSelectPlaybackMode = selectPlaybackModeWithToast,
                                    onOpenArtist = openArtistInLibrary,
                                    onOpenAlbum = openAlbumInLibrary,
                                    onOpenQueue = { showQueueSheet = true },
                                    onCoverPaneBoundsChanged = { coverPaneBounds = it },
                                    onEnterMvMode = {
                                        viewModel.setMvModeActive(true)
                                        showMvMode = true
                                    },
                                    onShowMessage = showFeedback,
                                    replayGainEnabled = replayGainEnabled,
                                    isInstrumentalMode = isInstrumentalMode,
                                    onToggleInstrumental = viewModel::toggleInstrumentalMode,
                                    onOpenInstrumentalDialog = {
                                        currentTrack?.let { instrumentalDialogTrackId = it.id }
                                    },
                                    onLongPressPlaybackSettings = handleLongPressPlaybackSettings,
                                )
                            }
                            AppDestination.LIBRARY -> {
                                LibraryScreenHost(
                                    tracksFlow = viewModel.tracks,
                                    libraryGroupsFlow = viewModel.libraryGroups,
                                    scanProgressFlow = viewModel.folderScanProgress,
                                    currentTrackId = currentTrack?.id,
                                    isPlaying = isPlaying,
                                    authorizedFolderUris = authorizedFolderUris,
                                    sortOption = sortOption,
                                    onUpdateSortOption = viewModel::updateSortOption,
                                    artistSortOption = artistSortOption,
                                    onUpdateArtistSortOption = viewModel::updateArtistSortOption,
                                    albumSortOption = albumSortOption,
                                    onUpdateAlbumSortOption = viewModel::updateAlbumSortOption,
                                    onScanSystemMediaStore = triggerMediaStoreScan,
                                    onRefreshLibrary = triggerLibraryRefresh,
                                    onSelectTrack = { track ->
                                        viewModel.selectTrackFromLibrary(track, autoPlay = true)
                                        destination = AppDestination.PLAYER
                                    },
                                    onImportAudio = {
                                        audioPicker.launch(arrayOf("audio/*"))
                                    },
                                    onImportTtmlForCurrent = {
                                        ttmlPicker.launch(arrayOf("application/xml", "text/xml", "text/plain", "*/*"))
                                    },
                                    onPickCoverForCurrent = {
                                        coverPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onOpenTtmlEditor = { showTtmlInspector = true },
                                    onAuthorizeLyricsFolder = {
                                        lyricsFolderPicker.launch(null)
                                    },
                                    onRescanSameFolderTtml = viewModel::rescanAllAuthorizedFolders,
                                    onClearAuthorizedFolders = viewModel::clearAuthorizedFolders,
                                    onPlayNext = viewModel::playNext,
                                    onLinkInstrumental = { track ->
                                        instrumentalDialogTrackId = track.id
                                    },
                                    onPlayAlbum = { album ->
                                        viewModel.playAlbum(album)
                                        destination = AppDestination.PLAYER
                                    },
                                    onPlayFolder = { folder ->
                                        viewModel.playFolder(folder)
                                        destination = AppDestination.PLAYER
                                    },
                                    onDeleteTrack = viewModel::deleteTrack,
                                    removedTracks = removedTracks,
                                    hasUnseenTrash = hasUnseenTrash,
                                    onOpenTrash = viewModel::markTrashSeen,
                                    onRestoreTrack = viewModel::restoreTrack,
                                    onRestoreAllRemoved = viewModel::restoreAllRemovedTracks,
                                    scrollToTopToken = libraryScrollToTopToken,
                                    navRequest = libraryNavRequest,
                                    onConsumeNavRequest = { libraryNavRequest = null },
                                    persistedSearchVisible = librarySearchVisible,
                                    onPersistedSearchVisibleChange = { librarySearchVisible = it },
                                    persistedSearchQuery = librarySearchQuery,
                                    onPersistedSearchQueryChange = { librarySearchQuery = it },
                                    persistedCategoryPage = libraryCategoryPage,
                                    onPersistedCategoryPageChange = { libraryCategoryPage = it },
                                    persistedSongsListState = librarySongsListState,
                                    persistedArtistsListState = libraryArtistsListState,
                                    persistedAlbumsGridState = libraryAlbumsGridState,
                                    persistedFoldersListState = libraryFoldersListState,
                                    persistedDidAutoLocate = libraryDidAutoLocate,
                                    onPersistedDidAutoLocateChange = { libraryDidAutoLocate = it },
                                    persistedDetailStack = libraryDetailStack,
                                    onPersistedDetailStackChange = { libraryDetailStack = it },
                                    persistedHandledNavToken = libraryHandledNavToken,
                                    onPersistedHandledNavTokenChange = { libraryHandledNavToken = it },
                                    persistedDetailScrollSnapshots = libraryDetailScrollSnapshots,
                                    styleConfig = styleConfig,
                                    onShowMessage = showFeedback,
                                )
                            }
                            AppDestination.LYRICON -> {
                                LyriconHubPreviewHost(
                                    trackTitle = currentTrack?.title.orEmpty(),
                                    document = document,
                                    positionMsFlow = viewModel.positionMs,
                                    styleConfig = styleConfig,
                                    lyriconStatus = lyriconStatus,
                                    onUpdateConfig = viewModel::updateStyleConfig,
                                    onSendTestPing = viewModel::sendLyriconTestPing,
                                    resolvedPalette = palette,
                                    themeMode = themeMode,
                                    onSelectThemeMode = viewModel::updateThemeMode,
                                    pureBlackBg = pureBlackBg,
                                    onTogglePureBlackBg = viewModel::updatePureBlackBg,
                                    monetColorEnabled = monetColorEnabled,
                                    onToggleMonetColor = viewModel::updateMonetColorEnabled,
                                    monetColorSource = monetColorSource,
                                    onSelectMonetColorSource = viewModel::updateMonetColorSource,
                                    screenOrientationMode = screenOrientationMode,
                                    onSelectScreenOrientationMode = viewModel::updateScreenOrientationMode,
                                    startupScreenMode = startupScreenMode,
                                    onSelectStartupScreenMode = viewModel::updateStartupScreenMode,
                                    isLandscape = isLandscapeViewport,
                                    globalDisplayScale = globalDisplayScale,
                                    onUpdateGlobalDisplayScale = viewModel::updateGlobalDisplayScale,
                                    globalFontConfig = globalFontConfig,
                                    onSelectGlobalFontMode = viewModel::updateGlobalFontMode,
                                    onUpdateGlobalFontWeight = viewModel::updateGlobalFontWeight,
                                    onImportCustomFont = {
                                        fontPicker.launch(
                                            arrayOf(
                                                "font/ttf",
                                                "font/otf",
                                                "font/collection",
                                                "application/x-font-ttf",
                                                "application/x-font-opentype",
                                                "application/octet-stream",
                                                "*/*",
                                            )
                                        )
                                    },
                                    onClearCustomFont = viewModel::clearCustomFont,
                                    appLanguage = appLanguage,
                                    onSelectAppLanguage = { selected ->
                                        if (selected != appLanguage) {
                                            viewModel.updateAppLanguage(selected)
                                            var ctx: android.content.Context? = context
                                            while (ctx is android.content.ContextWrapper) {
                                                if (ctx is android.app.Activity) {
                                                    ctx.recreate()
                                                    break
                                                }
                                                ctx = ctx.baseContext
                                            }
                                        }
                                    },
                                    audioDecoderMode = audioDecoderMode,
                                    onSelectAudioDecoderMode = viewModel::updateAudioDecoderMode,
                                    audioOutputMode = audioOutputMode,
                                    audioOutputTelemetry = audioOutputTelemetry,
                                    onSelectAudioOutputMode = viewModel::updateAudioOutputMode,
                                    replayGainEnabled = replayGainEnabled,
                                    onToggleReplayGain = viewModel::updateReplayGainEnabled,
                                    activeAudioOutput = activeAudioOutput,
                                    connectedAudioOutputs = connectedAudioOutputs,
                                    deviceLyricOffsets = deviceLyricOffsets,
                                    activeDeviceLyricOffsetMs = activeDeviceLyricOffsetMs,
                                    onUpdateDeviceLyricOffset = viewModel::updateDeviceLyricOffset,
                                    onUpdateSavedDeviceLyricOffset = viewModel::updateSavedDeviceLyricOffset,
                                    onRemoveDeviceLyricOffset = viewModel::removeDeviceLyricOffset,
                                    onRefreshAudioOutputs = viewModel::refreshAudioOutputDevices,
                                    toastFontSizeSp = toastFontSizeSp,
                                    onUpdateToastFontSizeSp = viewModel::updateToastFontSizeSp,
                                    toastDurationSec = toastDurationSec,
                                    onUpdateToastDurationSec = viewModel::updateToastDurationSec,
                                    crashRecoveryEnabled = crashRecoveryEnabled,
                                    onToggleCrashRecovery = viewModel::updateCrashRecoveryEnabled,
                                    autoRefreshLibraryOnStart = autoRefreshLibraryOnStart,
                                    onToggleAutoRefreshLibraryOnStart = viewModel::updateAutoRefreshLibraryOnStart,
                                    backupBusy = backupBusy,
                                    onExportBackup = {
                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                        backupExportPicker.launch("fox_music_backup_$stamp.json")
                                    },
                                    onImportBackup = {
                                        backupImportPicker.launch(arrayOf("application/json", "*/*"))
                                    },
                                    storageBreakdown = storageBreakdown,
                                    coverCacheOptions = coverCacheOptions,
                                    storageTaskProgress = storageTaskProgress,
                                    pendingCustomCoverCacheTarget = pendingCustomCoverCacheTarget,
                                    onDismissPendingCustomCoverCacheTarget = viewModel::dismissPendingCustomCoverCacheTarget,
                                    onRefreshStorageStats = viewModel::refreshStorageStats,
                                    onChangeCoverCacheLocation = viewModel::changeCoverCacheLocation,
                                    onPickCustomCoverCacheFolder = {
                                        coverCacheFolderPicker.launch(null)
                                    },
                                    onClearCoverCache = viewModel::clearCoverCache,
                                    onOptimizeCoverCache = viewModel::optimizeCoverCache,
                                    listState = settingsListState,
                                    authorizedFolderUris = authorizedFolderUris,
                                    scanProgressFlow = viewModel.folderScanProgress,
                                    onScanSystemMediaStore = triggerMediaStoreScan,
                                    onImportAudio = {
                                        audioPicker.launch(arrayOf("audio/*"))
                                    },
                                    onImportTtmlForCurrent = {
                                        ttmlPicker.launch(arrayOf("application/xml", "text/xml", "text/plain", "*/*"))
                                    },
                                    onPickCoverForCurrent = {
                                        coverPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onOpenTtmlEditor = { showTtmlInspector = true },
                                    onAuthorizeLyricsFolder = {
                                        lyricsFolderPicker.launch(null)
                                    },
                                    onRescanSameFolderTtml = viewModel::rescanAllAuthorizedFolders,
                                    onClearAuthorizedFolders = viewModel::clearAuthorizedFolders,
                                )
                            }
                        }
                    }
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val showMiniLyricsSettings = maxWidth < 700.dp
            LyricStyleSheet(
                config = styleConfig,
                onUpdate = viewModel::updateStyleConfig,
                onReset = viewModel::resetStyleConfig,
                onDismiss = {
                    viewModel.flushStyleConfig()
                    showStyleSheet = false
                },
                resolvedPalette = palette,
                miniResolvedPalette = miniPalette,
                initialMiniTab = showMiniLyricsSettings && !showingLyrics,
                showMiniLyricsSettings = showMiniLyricsSettings,
                onCommitStyle = viewModel::flushStyleConfig,
                visible = showStyleSheet,
                activeDeviceName = activeAudioOutput.name,
                activeDeviceOffsetMs = activeDeviceLyricOffsetMs,
            )
        }

        if (showTtmlInspector) {
            TtmlInspectorDialog(
                trackTitle = currentTrack?.title ?: stringResource(R.string.common_no_track_selected),
                initialXml = currentTrack?.ttmlXml.orEmpty(),
                onPickTtmlFile = {
                    ttmlPicker.launch(arrayOf("application/xml", "text/xml", "text/plain", "*/*"))
                },
                onApply = { xml ->
                    viewModel.applyTtmlXml(xml)
                    showTtmlInspector = false
                    destination = AppDestination.PLAYER
                    showingLyrics = true
                },
                onDismiss = { showTtmlInspector = false },
            )
        }

        val targetInstTrackId = instrumentalDialogTrackId
        if (targetInstTrackId != null) {
            val libraryTracks by viewModel.tracks.collectAsStateWithLifecycle()
            val targetTrack = remember(targetInstTrackId, currentTrack, libraryTracks) {
                if (currentTrack?.id == targetInstTrackId) currentTrack
                else libraryTracks.firstOrNull { it.id == targetInstTrackId }
            }
            if (targetTrack != null) {
                InstrumentalLinkDialog(
                    track = targetTrack,
                    libraryTracks = libraryTracks,
                    auditionMode = instrumentalAuditionMode,
                    audioOutputTelemetry = audioOutputTelemetry,
                    accentColor = palette.activeStart,
                    isCurrentTrack = currentTrack?.id == targetTrack.id,
                    onSetAuditionMode = viewModel::setInstrumentalAuditionMode,
                    onPreviewOffset = viewModel::previewInstrumentalOffset,
                    onCommitOffset = { offset ->
                        viewModel.commitInstrumentalOffset(targetTrack.id, offset)
                    },
                    onLinkLibraryTrack = { chosen ->
                        val chosenUri = chosen.audioUri
                        if (!chosenUri.isNullOrBlank()) {
                            viewModel.linkInstrumental(
                                trackId = targetTrack.id,
                                uri = chosenUri,
                                title = chosen.title,
                                offsetMs = targetTrack.instrumentalOffsetMs,
                            )
                        }
                    },
                    onPickExternalFile = {
                        instrumentalPicker.launch(arrayOf("audio/*"))
                    },
                    onUnlink = {
                        viewModel.unlinkInstrumental(targetTrack.id)
                    },
                    onDismiss = {
                        viewModel.exitInstrumentalBothMode()
                        instrumentalDialogTrackId = null
                    },
                )
            } else {
                viewModel.exitInstrumentalBothMode()
                instrumentalDialogTrackId = null
            }
        }


        restoreSuccessSummary?.let { summary ->
            AlertDialog(
                onDismissRequest = viewModel::dismissRestoreSuccessDialog,
                title = { Text(stringResource(R.string.backup_restore_success_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.backup_restore_success_message,
                            summary.trackCount,
                            summary.settingsCount,
                        )
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val activity = context as? Activity
                            if (activity != null) {
                                AppBackupManager.restartApp(activity)
                            } else {
                                viewModel.dismissRestoreSuccessDialog()
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("restore_restart_now_button"),
                    ) {
                        Text(stringResource(R.string.backup_restart_now))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::dismissRestoreSuccessDialog,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.backup_restart_later))
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = showMvMode,
            enter = fadeIn(animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            MvSubtitleScreen(
                track = currentTrack,
                document = if (currentTrack != null) document else null,
                    positionMsFlow = viewModel.positionMs,
                    durationMs = durationMs,
                    isPlaying = isPlaying,
                    lyricOffsetMs = effectiveStyleConfig.lyricOffsetMs,
                    rubyPosition = styleConfig.rubyPosition,
                    palette = palette,
                    glowIntensity = styleConfig.glowIntensity,
                    showRuby = mvShowRuby,
                    showTranslation = mvShowTranslation,
                    showAgentLabel = mvShowAgentLabel,
                    mvOrientationMode = mvOrientationMode,
                    globalOrientationMode = screenOrientationMode,
                    dynamicBackgroundEnabled = mvDynamicBackground,
                    backgroundStyle = MvBackgroundStyle.fromId(mvBackgroundStyleId),
                    useCoverAsBg = mvUseCoverAsBg,
                    mvBgDimPercent = mvBgDimPercent,
                    mvCoverMotionEnabled = mvCoverMotionEnabled,
                    mvFontSizeSp = mvFontSizeSp,
                    mvTranslationFontSizeSp = mvTranslationFontSizeSp,
                    mvFontWeight = mvFontWeight,
                    mvRubySpacingDp = mvRubySpacingDp,
                    mvHarmonyAsMainLine = mvHarmonyAsMainLine,
                    mvHarmonyFollowMainStyle = mvHarmonyFollowMainStyle,
                    mvHarmonyScale = mvHarmonyScale,
                    mvHarmonyFontSizeSp = mvHarmonyFontSizeSp,
                    mvHarmonyTranslationFontSizeSp = mvHarmonyTranslationFontSizeSp,
                    mvHarmonyFontWeight = mvHarmonyFontWeight,
                    mvHarmonyRubySizeRatio = mvHarmonyRubySizeRatio,
                    mvHarmonyRubySpacingDp = mvHarmonyRubySpacingDp,
                    trackInfoScale = mvTrackInfoScale,
                    lyricEffectStyle = MvLyricEffectStyle.fromId(mvLyricEffectStyleId),
                    followCoverColor = mvFollowCoverColor,
                    pureBlackBg = pureBlackBg,
                    globalMonetEnabled = monetColorEnabled,
                    globalMonetSource = monetColorSource,
                    coverColors = coverColors,
                    karaokeFontSizeSp = karaokeFontSizeSp,
                    karaokeLineTimedFollowFontSize = karaokeLineTimedFollowFontSize,
                    karaokeLineTimedFontSizeSp = karaokeLineTimedFontSizeSp,
                    mvPreviewFontSizeSp = mvPreviewFontSizeSp,
                    mvPreviewRubyFontSizeSp = mvPreviewRubyFontSizeSp,
                    mvPreviewTranslationFontSizeSp = mvPreviewTranslationFontSizeSp,
                    mvPreviewGapPortraitDp = mvPreviewGapPortraitDp,
                    mvPreviewGapLandscapeDp = mvPreviewGapLandscapeDp,
                    karaokeLineTimedPreviewFontSizeSp = karaokeLineTimedPreviewFontSizeSp,
                    karaokeLineTimedPreviewTranslationFontSizeSp = karaokeLineTimedPreviewTranslationFontSizeSp,
                    karaokeLineTimedPreviewGapPortraitDp = karaokeLineTimedPreviewGapPortraitDp,
                    karaokeLineTimedPreviewGapLandscapeDp = karaokeLineTimedPreviewGapLandscapeDp,
                    karaokeTranslationFontSizeSp = karaokeTranslationFontSizeSp,
                    karaokeRubyFontSizeSp = karaokeRubyFontSizeSp,
                    karaokeFontWeight = karaokeFontWeight,
                    karaokeBorderWidthDp = karaokeBorderWidthDp,
                    karaokeSungBorderColorArgb = karaokeSungBorderColorArgb,
                    karaokeUnsungBorderColorArgb = karaokeUnsungBorderColorArgb,
                    karaokeRubySpacingDp = karaokeRubySpacingDp,
                    karaokeRubyPosition = karaokeRubyPosition,
                    karaokeColorSource = com.example.ui.components.KaraokeColorSource.fromId(karaokeColorSourceId),
                    karaokeEnhancedColorContrast = karaokeEnhancedColorContrast,
                    karaokeCustomColorArgb = karaokeCustomColorArgb,
                    karaokeOverflowMode = com.example.ui.components.KaraokeOverflowMode.fromId(karaokeOverflowModeId),
                    karaokeCountdownStyle = com.example.ui.components.KaraokeCountdownStyle.fromId(karaokeCountdownStyleId),
                    karaokeCountdownScale = karaokeCountdownScale,
                    karaokeCountdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                    karaokeCountdownColorSource = com.example.ui.components.KaraokeCountdownColorSource.fromId(karaokeCountdownColorSourceId),
                    karaokeCountdownCustomColorArgb = karaokeCountdownCustomColorArgb,
                    mvSweepBlurDp = mvSweepBlurDp,
                    mvSweepFeatherDp = mvSweepFeatherDp,
                    controlsAlwaysVisible = mvControlsAlwaysVisible,
                    trackInfoAlwaysVisible = mvTrackInfoAlwaysVisible,
                    controlsTimeoutSec = mvControlsTimeoutSec,
                    showGestureHint = mvShowGestureHint,
                    gestureHintOpacityPercent = mvGestureHintOpacityPercent,
                    gestureHintScale = mvGestureHintScale,
                    isQueueOpen = showQueueSheet,
                    onToggleShowRuby = viewModel::updateMvShowRuby,
                    onToggleShowTranslation = viewModel::updateMvShowTranslation,
                    onToggleShowAgentLabel = viewModel::updateMvShowAgentLabel,
                    onSelectMvOrientationMode = viewModel::updateMvOrientationMode,
                    onToggleDynamicBackground = viewModel::updateMvDynamicBackground,
                    onSelectBackgroundStyle = { viewModel.updateMvBackgroundStyle(it.name) },
                    onToggleUseCoverAsBg = viewModel::updateMvUseCoverAsBg,
                    onUpdateMvBgDimPercent = viewModel::updateMvBgDimPercent,
                    onToggleMvCoverMotion = viewModel::updateMvCoverMotionEnabled,
                    onUpdateMvFontSizeSp = viewModel::updateMvFontSizeSp,
                    onUpdateMvTranslationFontSizeSp = viewModel::updateMvTranslationFontSizeSp,
                    onUpdateMvFontWeight = viewModel::updateMvFontWeight,
                    onUpdateMvRubySpacingDp = viewModel::updateMvRubySpacingDp,
                    onToggleMvHarmonyAsMainLine = viewModel::updateMvHarmonyAsMainLine,
                    onToggleMvHarmonyFollowMainStyle = viewModel::updateMvHarmonyFollowMainStyle,
                    onUpdateMvHarmonyScale = viewModel::updateMvHarmonyScale,
                    onUpdateMvHarmonyFontSizeSp = viewModel::updateMvHarmonyFontSizeSp,
                    onUpdateMvHarmonyTranslationFontSizeSp = viewModel::updateMvHarmonyTranslationFontSizeSp,
                    onUpdateMvHarmonyFontWeight = viewModel::updateMvHarmonyFontWeight,
                    onUpdateMvHarmonyRubySizeRatio = viewModel::updateMvHarmonyRubySizeRatio,
                    onUpdateMvHarmonyRubySpacingDp = viewModel::updateMvHarmonyRubySpacingDp,
                    onUpdateTrackInfoScale = viewModel::updateMvTrackInfoScale,
                    onSelectLyricEffectStyle = { viewModel.updateMvLyricEffectStyle(it.name) },
                    onToggleFollowCoverColor = viewModel::updateMvFollowCoverColor,
                    onUpdateKaraokeFontSizeSp = viewModel::updateKaraokeFontSizeSp,
                    onUpdateKaraokeLineTimedFollowFontSize = viewModel::updateKaraokeLineTimedFollowFontSize,
                    onUpdateKaraokeLineTimedFontSizeSp = viewModel::updateKaraokeLineTimedFontSizeSp,
                    onUpdateMvPreviewFontSizeSp = viewModel::updateMvPreviewFontSizeSp,
                    onUpdateMvPreviewRubyFontSizeSp = viewModel::updateMvPreviewRubyFontSizeSp,
                    onUpdateMvPreviewTranslationFontSizeSp = viewModel::updateMvPreviewTranslationFontSizeSp,
                    onUpdateMvPreviewGapPortraitDp = viewModel::updateMvPreviewGapPortraitDp,
                    onUpdateMvPreviewGapLandscapeDp = viewModel::updateMvPreviewGapLandscapeDp,
                    onUpdateKaraokeLineTimedPreviewFontSizeSp = viewModel::updateKaraokeLineTimedPreviewFontSizeSp,
                    onUpdateKaraokeLineTimedPreviewTranslationFontSizeSp = viewModel::updateKaraokeLineTimedPreviewTranslationFontSizeSp,
                    onUpdateKaraokeLineTimedPreviewGapPortraitDp = viewModel::updateKaraokeLineTimedPreviewGapPortraitDp,
                    onUpdateKaraokeLineTimedPreviewGapLandscapeDp = viewModel::updateKaraokeLineTimedPreviewGapLandscapeDp,
                    onUpdateKaraokeTranslationFontSizeSp = viewModel::updateKaraokeTranslationFontSizeSp,
                    onUpdateKaraokeRubyFontSizeSp = viewModel::updateKaraokeRubyFontSizeSp,
                    onUpdateKaraokeFontWeight = viewModel::updateKaraokeFontWeight,
                    onUpdateKaraokeBorderWidthDp = viewModel::updateKaraokeBorderWidthDp,
                    onUpdateKaraokeSungBorderColorArgb = viewModel::updateKaraokeSungBorderColorArgb,
                    onUpdateKaraokeUnsungBorderColorArgb = viewModel::updateKaraokeUnsungBorderColorArgb,
                    onUpdateKaraokeRubySpacingDp = viewModel::updateKaraokeRubySpacingDp,
                    onSelectKaraokeRubyPosition = viewModel::updateKaraokeRubyPosition,
                    onSelectKaraokeColorSource = { viewModel.updateKaraokeColorSource(it.name) },
                    onToggleKaraokeEnhancedColorContrast = viewModel::updateKaraokeEnhancedColorContrast,
                    onUpdateKaraokeCustomColorArgb = viewModel::updateKaraokeCustomColorArgb,
                    onSelectKaraokeOverflowMode = { viewModel.updateKaraokeOverflowMode(it.name) },
                    onSelectKaraokeCountdownStyle = { viewModel.updateKaraokeCountdownStyle(it.name) },
                    onUpdateKaraokeCountdownScale = viewModel::updateKaraokeCountdownScale,
                    onUpdateKaraokeCountdownBorderWidthDp = viewModel::updateKaraokeCountdownBorderWidthDp,
                    onSelectKaraokeCountdownColorSource = { viewModel.updateKaraokeCountdownColorSource(it.name) },
                    onUpdateKaraokeCountdownCustomColorArgb = viewModel::updateKaraokeCountdownCustomColorArgb,
                    onUpdateMvSweepBlurDp = viewModel::updateMvSweepBlurDp,
                    onUpdateMvSweepFeatherDp = viewModel::updateMvSweepFeatherDp,
                    onToggleControlsAlwaysVisible = viewModel::updateMvControlsAlwaysVisible,
                    onToggleTrackInfoAlwaysVisible = viewModel::updateMvTrackInfoAlwaysVisible,
                    onUpdateControlsTimeoutSec = viewModel::updateMvControlsTimeoutSec,
                    onToggleShowGestureHint = viewModel::updateMvShowGestureHint,
                    onUpdateGestureHintOpacityPercent = viewModel::updateMvGestureHintOpacityPercent,
                    onUpdateGestureHintScale = viewModel::updateMvGestureHintScale,
                    onSeek = viewModel::seekTo,
                    onPlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipPrevious,
                    onNext = viewModel::skipNext,
                    onOpenQueue = { showQueueSheet = true },
                    playbackMode = playbackMode,
                    onSelectPlaybackMode = selectPlaybackModeWithToast,
                    isInstrumentalMode = isInstrumentalMode,
                    onToggleInstrumental = viewModel::toggleInstrumentalMode,
                    onOpenInstrumentalDialog = {
                        currentTrack?.let { instrumentalDialogTrackId = it.id }
                    },
                    onLongPressPlaybackSettings = handleLongPressPlaybackSettings,
                    onExit = {
                        viewModel.setMvModeActive(false)
                        showMvMode = false
                    },
                    onShowMessage = showFeedback,
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val isExpandedLayout = maxWidth >= 700.dp
            val queuePresentation = when {
                showMvMode && isLandscape -> QueueSheetPresentation.RIGHT_SIDE_DRAWER
                isExpandedLayout && isLandscape -> QueueSheetPresentation.COVER_PANE_BOTTOM
                else -> QueueSheetPresentation.BOTTOM_SHEET
            }
            PlaybackQueueSheet(
                queue = playbackQueue,
                currentTrackId = currentTrack?.id,
                isPlaying = isPlaying,
                accentColor = palette.activeStart,
                hasRemovedItems = hasRemovedQueueItems,
                playbackMode = playbackMode,
                visible = showQueueSheet,
                presentation = queuePresentation,
                coverPaneBounds = if (destination == AppDestination.PLAYER) coverPaneBounds else null,
                onSelectPlaybackMode = viewModel::updatePlaybackMode,
                onSelectTrack = { track ->
                    viewModel.selectTrack(track, autoPlay = true)
                },
                onMoveItem = viewModel::moveQueueItem,
                onRemoveItem = viewModel::removeFromQueue,
                onRestoreFullQueue = viewModel::restoreFullQueue,
                onClearQueue = viewModel::clearQueue,
                onDismiss = { showQueueSheet = false },
            )
        }

        if (showMvMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                CompactToastBanner(
                    visible = activeToastText != null,
                    text = lastToastText,
                    fontSizeSp = toastFontSizeSp,
                    isDarkTheme = isDarkTheme,
                )
            }
        }
    }
    }
    }
}

@Composable
private fun CompactToastBanner(
    visible: Boolean,
    text: String,
    fontSizeSp: Float,
    isDarkTheme: Boolean,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        ),
        exit = fadeOut(
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        ),
    ) {
        val bg = if (isDarkTheme) {
            Color(0xE61C2230)
        } else {
            Color(0xEB222836)
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = bg,
            contentColor = Color.White,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
            shadowElevation = 4.dp,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 4.dp)
                .widthIn(max = 360.dp)
                .testTag("app_toast_banner"),
        ) {
            Text(
                text = text,
                fontSize = fontSizeSp.coerceIn(10f, 16f).sp,
                lineHeight = (fontSizeSp.coerceIn(10f, 16f) + 4f).sp,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.96f),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun YunmuNavigationBar(
    current: AppDestination,
    accent: Color,
    useMonetAccent: Boolean = false,
    onSelect: (AppDestination) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    val containerColor = if (isDark) Color.Black else Color.White
    val selectedColor = if (isDark || useMonetAccent) accent else Color.Black
    val indicatorColor = if (isDark || useMonetAccent) accent.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val unselectedColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.60f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)

    Column {
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
        NavigationBar(
            containerColor = containerColor,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
            ),
        ) {
            val colors = NavigationBarItemDefaults.colors(
                selectedIconColor = selectedColor,
                selectedTextColor = selectedColor,
                indicatorColor = indicatorColor,
                unselectedIconColor = unselectedColor,
                unselectedTextColor = unselectedColor,
            )

            NavigationBarItem(
                selected = current == AppDestination.PLAYER,
                onClick = { onSelect(AppDestination.PLAYER) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.PLAYER) Icons.Rounded.MusicNote else Icons.Outlined.MusicNote,
                        contentDescription = stringResource(R.string.nav_player),
                    )
                },
                label = { Text(stringResource(R.string.nav_player)) },
                colors = colors,
                modifier = Modifier.testTag("nav_player_tab"),
            )
            NavigationBarItem(
                selected = current == AppDestination.LIBRARY,
                onClick = { onSelect(AppDestination.LIBRARY) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.LIBRARY) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                        contentDescription = stringResource(R.string.nav_library),
                    )
                },
                label = { Text(stringResource(R.string.nav_library)) },
                colors = colors,
                modifier = Modifier.testTag("nav_library_tab"),
            )
            NavigationBarItem(
                selected = current == AppDestination.LYRICON,
                onClick = { onSelect(AppDestination.LYRICON) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.LYRICON) Icons.Rounded.Settings else Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.nav_lyricon),
                    )
                },
                label = { Text(stringResource(R.string.nav_lyricon)) },
                colors = colors,
                modifier = Modifier.testTag("nav_lyricon_tab"),
            )
        }
    }
}

@Composable
private fun YunmuNavigationRail(
    current: AppDestination,
    accent: Color,
    useMonetAccent: Boolean = false,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val containerColor = if (isDark) Color.Black else Color.White
    val selectedColor = if (isDark || useMonetAccent) accent else Color.Black
    val indicatorColor = if (isDark || useMonetAccent) accent.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val unselectedColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.60f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)

    Row(modifier = modifier) {
        NavigationRail(
            containerColor = containerColor,
            windowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Start + WindowInsetsSides.Top + WindowInsetsSides.Bottom
            ),
            modifier = Modifier.fillMaxHeight(),
        ) {
            val colors = NavigationRailItemDefaults.colors(
                selectedIconColor = selectedColor,
                selectedTextColor = selectedColor,
                indicatorColor = indicatorColor,
                unselectedIconColor = unselectedColor,
                unselectedTextColor = unselectedColor,
            )

            // Anchor the 3 main destinations to the bottom-left, stacked top-to-bottom
            Spacer(modifier = Modifier.weight(1f))

            NavigationRailItem(
                selected = current == AppDestination.PLAYER,
                onClick = { onSelect(AppDestination.PLAYER) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.PLAYER) Icons.Rounded.MusicNote else Icons.Outlined.MusicNote,
                        contentDescription = stringResource(R.string.nav_player),
                    )
                },
                label = { Text(stringResource(R.string.nav_player)) },
                colors = colors,
                modifier = Modifier.testTag("nav_player_tab"),
            )
            NavigationRailItem(
                selected = current == AppDestination.LIBRARY,
                onClick = { onSelect(AppDestination.LIBRARY) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.LIBRARY) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                        contentDescription = stringResource(R.string.nav_library),
                    )
                },
                label = { Text(stringResource(R.string.nav_library)) },
                colors = colors,
                modifier = Modifier.testTag("nav_library_tab"),
            )
            NavigationRailItem(
                selected = current == AppDestination.LYRICON,
                onClick = { onSelect(AppDestination.LYRICON) },
                icon = {
                    Icon(
                        imageVector = if (current == AppDestination.LYRICON) Icons.Rounded.Settings else Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.nav_lyricon),
                    )
                },
                label = { Text(stringResource(R.string.nav_lyricon)) },
                colors = colors,
                modifier = Modifier.testTag("nav_lyricon_tab"),
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
        VerticalDivider(thickness = 0.5.dp, color = dividerColor)
    }
}

@Composable
private fun LyriconHubPreviewHost(
    trackTitle: String,
    document: com.example.model.TtmlDocument?,
    positionMsFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    styleConfig: com.example.model.LyricStyleConfig,
    lyriconStatus: com.example.model.LyriconStatus,
    onUpdateConfig: (com.example.model.LyricStyleConfig) -> Unit,
    onSendTestPing: () -> Unit,
    resolvedPalette: com.example.model.LyricThemePalette,
    themeMode: com.example.model.ThemeMode,
    onSelectThemeMode: (com.example.model.ThemeMode) -> Unit,
    pureBlackBg: Boolean,
    onTogglePureBlackBg: (Boolean) -> Unit,
    monetColorEnabled: Boolean,
    onToggleMonetColor: (Boolean) -> Unit,
    monetColorSource: com.example.model.MonetColorSource,
    onSelectMonetColorSource: (com.example.model.MonetColorSource) -> Unit,
    screenOrientationMode: com.example.model.ScreenOrientationMode,
    onSelectScreenOrientationMode: (com.example.model.ScreenOrientationMode) -> Unit,
    startupScreenMode: com.example.model.StartupScreenMode,
    onSelectStartupScreenMode: (com.example.model.StartupScreenMode) -> Unit,
    isLandscape: Boolean,
    globalDisplayScale: Float,
    onUpdateGlobalDisplayScale: (Float) -> Unit,
    globalFontConfig: com.example.model.GlobalFontConfig,
    onSelectGlobalFontMode: (com.example.model.GlobalFontMode) -> Unit,
    onUpdateGlobalFontWeight: (Int) -> Unit,
    onImportCustomFont: () -> Unit,
    onClearCustomFont: () -> Unit,
    appLanguage: com.example.data.AppLanguage,
    onSelectAppLanguage: (com.example.data.AppLanguage) -> Unit,
    audioDecoderMode: com.example.model.AudioDecoderMode,
    onSelectAudioDecoderMode: (com.example.model.AudioDecoderMode) -> Unit,
    audioOutputMode: com.example.model.AudioOutputMode,
    audioOutputTelemetry: com.example.model.AudioOutputTelemetry,
    onSelectAudioOutputMode: (com.example.model.AudioOutputMode) -> Unit,
    replayGainEnabled: Boolean,
    onToggleReplayGain: (Boolean) -> Unit,
    activeAudioOutput: com.example.model.AudioOutputDevice,
    connectedAudioOutputs: List<com.example.model.AudioOutputDevice>,
    deviceLyricOffsets: List<com.example.model.AudioDeviceOffsetProfile>,
    activeDeviceLyricOffsetMs: Long,
    onUpdateDeviceLyricOffset: (com.example.model.AudioOutputDevice, Long) -> Unit,
    onUpdateSavedDeviceLyricOffset: (com.example.model.AudioDeviceOffsetProfile, Long) -> Unit,
    onRemoveDeviceLyricOffset: (String) -> Unit,
    onRefreshAudioOutputs: () -> Unit,
    toastFontSizeSp: Float,
    onUpdateToastFontSizeSp: (Float) -> Unit,
    toastDurationSec: Int,
    onUpdateToastDurationSec: (Int) -> Unit,
    crashRecoveryEnabled: Boolean,
    onToggleCrashRecovery: (Boolean) -> Unit,
    autoRefreshLibraryOnStart: Boolean,
    onToggleAutoRefreshLibraryOnStart: (Boolean) -> Unit,
    backupBusy: Boolean,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    storageBreakdown: com.example.data.StorageBreakdown,
    coverCacheOptions: List<com.example.data.CoverCacheOption>,
    storageTaskProgress: com.example.data.CoverCacheTaskProgress,
    pendingCustomCoverCacheTarget: com.example.data.CoverCacheOption?,
    onDismissPendingCustomCoverCacheTarget: () -> Unit,
    onRefreshStorageStats: () -> Unit,
    onChangeCoverCacheLocation: (com.example.data.CoverCacheLocationConfig, com.example.data.CoverCacheMigrationMode) -> Unit,
    onPickCustomCoverCacheFolder: () -> Unit,
    onClearCoverCache: () -> Unit,
    onOptimizeCoverCache: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    authorizedFolderUris: Set<String>,
    scanProgressFlow: kotlinx.coroutines.flow.StateFlow<FolderScanProgress>,
    onScanSystemMediaStore: () -> Unit,
    onImportAudio: () -> Unit,
    onImportTtmlForCurrent: () -> Unit,
    onPickCoverForCurrent: () -> Unit,
    onOpenTtmlEditor: () -> Unit,
    onAuthorizeLyricsFolder: () -> Unit,
    onRescanSameFolderTtml: () -> Unit,
    onClearAuthorizedFolders: () -> Unit,
) {
    val positionMs by positionMsFlow.collectAsStateWithLifecycle()
    val scanProgress by scanProgressFlow.collectAsStateWithLifecycle()
    val adjustedPreviewPos = (
        positionMs + com.example.model.AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
            baseOffsetMs = styleConfig.lyricOffsetMs,
            deviceOffsetMs = activeDeviceLyricOffsetMs,
        )
    ).coerceAtLeast(0L)
    val activeGap = remember(document, adjustedPreviewPos) {
        document?.findActiveGap(adjustedPreviewPos)
    }
    val activeLine = remember(document, adjustedPreviewPos, activeGap) {
        if (activeGap != null) return@remember null
        val doc = document ?: return@remember null
        val idx = doc.findActiveLineIndex(adjustedPreviewPos)
        if (idx >= 0) doc.lines.getOrNull(idx) else null
    }
    val firstLineStartMs = remember(document) { document?.lines?.firstOrNull()?.startMs ?: 0L }
    val isBeforeFirstLyric = document != null && firstLineStartMs > 0L && adjustedPreviewPos < firstLineStartMs
    val previewLineText = when {
        isBeforeFirstLyric && trackTitle.isNotBlank() -> trackTitle
        activeGap != null -> com.example.lyricon.LyriconBridge.formatCountdownLabel(activeGap.remainingSeconds(adjustedPreviewPos))
        styleConfig.lyriconPushRuby && (activeLine?.rubyCount ?: 0) > 0 -> activeLine?.rubyAnnotatedText.orEmpty()
        else -> activeLine?.plainText.orEmpty()
    }
    val previewTranslation = if (activeGap != null || isBeforeFirstLyric) "" else activeLine?.distinctTranslation.orEmpty()

    LyriconHubScreen(
        styleConfig = styleConfig,
        lyriconStatus = lyriconStatus,
        currentLineText = previewLineText,
        currentTranslation = previewTranslation,
        onUpdateConfig = onUpdateConfig,
        onSendTestPing = onSendTestPing,
        resolvedPalette = resolvedPalette,
        themeMode = themeMode,
        onSelectThemeMode = onSelectThemeMode,
        pureBlackBg = pureBlackBg,
        onTogglePureBlackBg = onTogglePureBlackBg,
        monetColorEnabled = monetColorEnabled,
        onToggleMonetColor = onToggleMonetColor,
        monetColorSource = monetColorSource,
        onSelectMonetColorSource = onSelectMonetColorSource,
        screenOrientationMode = screenOrientationMode,
        onSelectScreenOrientationMode = onSelectScreenOrientationMode,
        startupScreenMode = startupScreenMode,
        onSelectStartupScreenMode = onSelectStartupScreenMode,
        isLandscape = isLandscape,
        globalDisplayScale = globalDisplayScale,
        onUpdateGlobalDisplayScale = onUpdateGlobalDisplayScale,
        globalFontConfig = globalFontConfig,
        onSelectGlobalFontMode = onSelectGlobalFontMode,
        onUpdateGlobalFontWeight = onUpdateGlobalFontWeight,
        onImportCustomFont = onImportCustomFont,
        onClearCustomFont = onClearCustomFont,
        appLanguage = appLanguage,
        onSelectAppLanguage = onSelectAppLanguage,
        audioDecoderMode = audioDecoderMode,
        onSelectAudioDecoderMode = onSelectAudioDecoderMode,
        audioOutputMode = audioOutputMode,
        audioOutputTelemetry = audioOutputTelemetry,
        onSelectAudioOutputMode = onSelectAudioOutputMode,
        replayGainEnabled = replayGainEnabled,
        onToggleReplayGain = onToggleReplayGain,
        activeAudioOutput = activeAudioOutput,
        connectedAudioOutputs = connectedAudioOutputs,
        deviceLyricOffsets = deviceLyricOffsets,
        onUpdateDeviceLyricOffset = onUpdateDeviceLyricOffset,
        onUpdateSavedDeviceLyricOffset = onUpdateSavedDeviceLyricOffset,
        onRemoveDeviceLyricOffset = onRemoveDeviceLyricOffset,
        onRefreshAudioOutputs = onRefreshAudioOutputs,
        toastFontSizeSp = toastFontSizeSp,
        onUpdateToastFontSizeSp = onUpdateToastFontSizeSp,
        toastDurationSec = toastDurationSec,
        onUpdateToastDurationSec = onUpdateToastDurationSec,
        crashRecoveryEnabled = crashRecoveryEnabled,
        onToggleCrashRecovery = onToggleCrashRecovery,
        autoRefreshLibraryOnStart = autoRefreshLibraryOnStart,
        onToggleAutoRefreshLibraryOnStart = onToggleAutoRefreshLibraryOnStart,
        backupBusy = backupBusy,
        onExportBackup = onExportBackup,
        onImportBackup = onImportBackup,
        storageBreakdown = storageBreakdown,
        coverCacheOptions = coverCacheOptions,
        storageTaskProgress = storageTaskProgress,
        pendingCustomCoverCacheTarget = pendingCustomCoverCacheTarget,
        onDismissPendingCustomCoverCacheTarget = onDismissPendingCustomCoverCacheTarget,
        onRefreshStorageStats = onRefreshStorageStats,
        onChangeCoverCacheLocation = onChangeCoverCacheLocation,
        onPickCustomCoverCacheFolder = onPickCustomCoverCacheFolder,
        onClearCoverCache = onClearCoverCache,
        onOptimizeCoverCache = onOptimizeCoverCache,
        listState = listState,
        authorizedFolderUris = authorizedFolderUris,
        scanProgress = scanProgress,
        onScanSystemMediaStore = onScanSystemMediaStore,
        onImportAudio = onImportAudio,
        onImportTtmlForCurrent = onImportTtmlForCurrent,
        onPickCoverForCurrent = onPickCoverForCurrent,
        onOpenTtmlEditor = onOpenTtmlEditor,
        onAuthorizeLyricsFolder = onAuthorizeLyricsFolder,
        onRescanSameFolderTtml = onRescanSameFolderTtml,
        onClearAuthorizedFolders = onClearAuthorizedFolders,
    )
}

@Composable
private fun LibraryScreenHost(
    tracksFlow: kotlinx.coroutines.flow.StateFlow<List<com.example.model.TrackItem>>,
    libraryGroupsFlow: kotlinx.coroutines.flow.StateFlow<LibraryGroups>,
    scanProgressFlow: kotlinx.coroutines.flow.StateFlow<FolderScanProgress>,
    currentTrackId: String?,
    isPlaying: Boolean,
    authorizedFolderUris: Set<String>,
    sortOption: com.example.model.LibrarySortOption,
    onUpdateSortOption: (com.example.model.LibrarySortOption) -> Unit,
    artistSortOption: com.example.model.ArtistSortOption,
    onUpdateArtistSortOption: (com.example.model.ArtistSortOption) -> Unit,
    albumSortOption: com.example.model.AlbumSortOption,
    onUpdateAlbumSortOption: (com.example.model.AlbumSortOption) -> Unit,
    onScanSystemMediaStore: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onSelectTrack: (com.example.model.TrackItem) -> Unit,
    onImportAudio: () -> Unit,
    onImportTtmlForCurrent: () -> Unit,
    onPickCoverForCurrent: () -> Unit,
    onOpenTtmlEditor: () -> Unit,
    onAuthorizeLyricsFolder: () -> Unit,
    onRescanSameFolderTtml: () -> Unit,
    onClearAuthorizedFolders: () -> Unit,
    onPlayNext: (com.example.model.TrackItem) -> Unit,
    onLinkInstrumental: (com.example.model.TrackItem) -> Unit,
    onPlayAlbum: (com.example.model.AlbumGroup) -> Unit,
    onPlayFolder: (com.example.model.FolderGroup) -> Unit,
    onDeleteTrack: (String) -> Unit,
    removedTracks: List<com.example.model.TrackItem>,
    hasUnseenTrash: Boolean,
    onOpenTrash: () -> Unit,
    onRestoreTrack: (String) -> Unit,
    onRestoreAllRemoved: () -> Unit,
    scrollToTopToken: Int,
    navRequest: LibraryNavRequest?,
    onConsumeNavRequest: () -> Unit,
    persistedSearchVisible: Boolean,
    onPersistedSearchVisibleChange: (Boolean) -> Unit,
    persistedSearchQuery: String,
    onPersistedSearchQueryChange: (String) -> Unit,
    persistedCategoryPage: Int,
    onPersistedCategoryPageChange: (Int) -> Unit,
    persistedSongsListState: LazyListState,
    persistedArtistsListState: LazyListState,
    persistedAlbumsGridState: LazyGridState,
    persistedFoldersListState: LazyListState,
    persistedDidAutoLocate: Boolean,
    onPersistedDidAutoLocateChange: (Boolean) -> Unit,
    persistedDetailStack: List<LibraryDetailTarget>,
    onPersistedDetailStackChange: (List<LibraryDetailTarget>) -> Unit,
    persistedHandledNavToken: Int,
    onPersistedHandledNavTokenChange: (Int) -> Unit,
    persistedDetailScrollSnapshots: LibraryDetailScrollSnapshots,
    styleConfig: com.example.model.LyricStyleConfig,
    onShowMessage: (String) -> Unit,
) {
    val tracks by tracksFlow.collectAsStateWithLifecycle()
    val libraryGroups by libraryGroupsFlow.collectAsStateWithLifecycle()
    val scanProgress by scanProgressFlow.collectAsStateWithLifecycle()

    LibraryScreen(
        tracks = tracks,
        precomputedGroups = libraryGroups,
        currentTrackId = currentTrackId,
        isPlaying = isPlaying,
        authorizedFolderUris = authorizedFolderUris,
        scanProgress = scanProgress,
        sortOption = sortOption,
        onUpdateSortOption = onUpdateSortOption,
        artistSortOption = artistSortOption,
        onUpdateArtistSortOption = onUpdateArtistSortOption,
        albumSortOption = albumSortOption,
        onUpdateAlbumSortOption = onUpdateAlbumSortOption,
        onScanSystemMediaStore = onScanSystemMediaStore,
        onRefreshLibrary = onRefreshLibrary,
        onSelectTrack = onSelectTrack,
        onImportAudio = onImportAudio,
        onImportTtmlForCurrent = onImportTtmlForCurrent,
        onPickCoverForCurrent = onPickCoverForCurrent,
        onOpenTtmlEditor = onOpenTtmlEditor,
        onAuthorizeLyricsFolder = onAuthorizeLyricsFolder,
        onRescanSameFolderTtml = onRescanSameFolderTtml,
        onClearAuthorizedFolders = onClearAuthorizedFolders,
        onPlayNext = onPlayNext,
        onLinkInstrumental = onLinkInstrumental,
        onPlayAlbum = onPlayAlbum,
        onPlayFolder = onPlayFolder,
        onDeleteTrack = onDeleteTrack,
        removedTracks = removedTracks,
        hasUnseenTrash = hasUnseenTrash,
        onOpenTrash = onOpenTrash,
        onRestoreTrack = onRestoreTrack,
        onRestoreAllRemoved = onRestoreAllRemoved,
        scrollToTopToken = scrollToTopToken,
        navRequest = navRequest,
        onConsumeNavRequest = onConsumeNavRequest,
        persistedSearchVisible = persistedSearchVisible,
        onPersistedSearchVisibleChange = onPersistedSearchVisibleChange,
        persistedSearchQuery = persistedSearchQuery,
        onPersistedSearchQueryChange = onPersistedSearchQueryChange,
        persistedCategoryPage = persistedCategoryPage,
        onPersistedCategoryPageChange = onPersistedCategoryPageChange,
        persistedSongsListState = persistedSongsListState,
        persistedArtistsListState = persistedArtistsListState,
        persistedAlbumsGridState = persistedAlbumsGridState,
        persistedFoldersListState = persistedFoldersListState,
        persistedDidAutoLocate = persistedDidAutoLocate,
        onPersistedDidAutoLocateChange = onPersistedDidAutoLocateChange,
        persistedDetailStack = persistedDetailStack,
        onPersistedDetailStackChange = onPersistedDetailStackChange,
        persistedHandledNavToken = persistedHandledNavToken,
        onPersistedHandledNavTokenChange = onPersistedHandledNavTokenChange,
        persistedDetailScrollSnapshots = persistedDetailScrollSnapshots,
        styleConfig = styleConfig,
        onShowMessage = onShowMessage,
    )
}

private val libraryDetailStackSaver = listSaver<List<LibraryDetailTarget>, String>(
    save = { stack ->
        buildList(stack.size * 3) {
            stack.forEach { target ->
                when (target) {
                    is LibraryDetailTarget.Artist -> {
                        add("A")
                        add(target.name)
                        add("")
                    }
                    is LibraryDetailTarget.Album -> {
                        add(if (target.artistHint != null) "B1" else "B0")
                        add(target.name)
                        add(target.artistHint.orEmpty())
                    }
                    is LibraryDetailTarget.Folder -> {
                        add("F")
                        add(target.path)
                        add("")
                    }
                }
            }
        }
    },
    restore = { flat ->
        buildList {
            var i = 0
            while (i + 2 < flat.size) {
                val type = flat[i]
                val first = flat[i + 1]
                val second = flat[i + 2]
                when (type) {
                    "A" -> add(LibraryDetailTarget.Artist(first))
                    "B1" -> add(LibraryDetailTarget.Album(first, second))
                    "B0" -> add(LibraryDetailTarget.Album(first, null))
                    "F" -> add(LibraryDetailTarget.Folder(first))
                }
                i += 3
            }
        }
    },
)

private const val PLAYER_DOUBLE_BACK_EXIT_MS = 2_000L

