package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.LibraryDetailTarget
import com.example.model.LibraryNavRequest
import com.example.model.LyricStylePresets
import com.example.ui.components.AmbientAuraBackground
import com.example.ui.components.LocalLoadOriginalCover
import com.example.ui.components.LyricStyleSheet
import com.example.ui.components.PlaybackQueueSheet
import com.example.ui.components.TtmlInspectorDialog
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyriconHubScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.rememberCoverColors

@Composable
fun YunmuApp(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val playbackQueue by viewModel.playbackQueue.collectAsStateWithLifecycle()
    val hasRemovedQueueItems by viewModel.hasRemovedQueueItems.collectAsStateWithLifecycle()
    val removedTracks by viewModel.removedTracks.collectAsStateWithLifecycle()
    val hasUnseenTrash by viewModel.hasUnseenTrash.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val playbackMode by viewModel.playbackMode.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val document by viewModel.currentDocument.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val styleConfig by viewModel.styleConfig.collectAsStateWithLifecycle()
    val authorizedFolderUris by viewModel.authorizedFolderUris.collectAsStateWithLifecycle()
    val folderScanProgress by viewModel.folderScanProgress.collectAsStateWithLifecycle()
    val lyriconStatus by viewModel.lyriconStatus.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val audioDecoderMode by viewModel.audioDecoderMode.collectAsStateWithLifecycle()
    val replayGainEnabled by viewModel.replayGainEnabled.collectAsStateWithLifecycle()
    val recoveryNotice by viewModel.recoveryNotice.collectAsStateWithLifecycle()
    val isDarkTheme = LocalIsDarkTheme.current

    val initialDestination = remember(viewModel.initialCheckpoint.destination) {
        runCatching { AppDestination.valueOf(viewModel.initialCheckpoint.destination) }
            .getOrDefault(AppDestination.PLAYER)
    }
    var destination by rememberSaveable { mutableStateOf(initialDestination) }
    var showingLyrics by rememberSaveable { mutableStateOf(viewModel.initialCheckpoint.showingLyrics) }
    var showStyleSheet by rememberSaveable { mutableStateOf(false) }
    var showTtmlInspector by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var lastLibraryTapMs by remember { mutableLongStateOf(0L) }
    var libraryScrollToTopToken by remember { mutableIntStateOf(0) }
    var libraryNavToken by remember { mutableIntStateOf(0) }
    var libraryNavRequest by remember { mutableStateOf<LibraryNavRequest?>(null) }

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

    val snackbarHostState = remember { SnackbarHostState() }
    val appScope = rememberCoroutineScope()
    val showFeedback: (String) -> Unit = { message ->
        appScope.launch { snackbarHostState.showSnackbar(message) }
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
        // Prefer reading system MediaStore library automatically when permission is already granted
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
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(destination, showingLyrics) {
        viewModel.updateNavigationState(destination, showingLyrics)
    }

    LaunchedEffect(recoveryNotice) {
        val msg = recoveryNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeRecoveryNotice()
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(4000L)
        viewModel.markSessionHealthy()
    }

    BackHandler(enabled = destination != AppDestination.PLAYER) {
        destination = AppDestination.PLAYER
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

    val coverColors = rememberCoverColors(currentTrack?.coverUri)
    val palette = remember(styleConfig.preset, coverColors) {
        LyricStylePresets.resolve(styleConfig.preset, coverColors)
    }
    val miniPalette = remember(styleConfig.miniFollowFullStyle, styleConfig.preset, styleConfig.miniStyle.preset, coverColors) {
        if (styleConfig.miniFollowFullStyle) {
            palette
        } else {
            LyricStylePresets.resolve(styleConfig.miniStyle.preset, coverColors)
        }
    }
    val useCoverAura = styleConfig.preset == com.example.model.LyricPresetId.COVER_DYNAMIC
    val auraPrimary = when {
        useCoverAura && coverColors != null -> coverColors.auraPrimary
        useCoverAura && currentTrack != null -> CoverPaletteExtractor.dimFallbackColor(Color(currentTrack!!.accentHex))
        else -> CoverPaletteExtractor.dimFallbackColor(palette.activeStart)
    }
    val auraSecondary = when {
        useCoverAura && coverColors != null -> coverColors.auraSecondary
        useCoverAura && currentTrack != null -> CoverPaletteExtractor.dimFallbackColor(Color(currentTrack!!.secondaryAccentHex), maxValue = 0.36f)
        else -> CoverPaletteExtractor.dimFallbackColor(palette.activeEnd, maxValue = 0.36f)
    }
    val auraTertiary = when {
        useCoverAura && coverColors != null -> coverColors.auraTertiary
        else -> CoverPaletteExtractor.dimFallbackColor(palette.glowColor, maxValue = 0.32f)
    }

    // Position ticks are collected locally inside NowPlayingScreen / LyriconHubPreviewHost
    // so Library and the root scaffold never recompose every 32ms during playback.

    CompositionLocalProvider(LocalLoadOriginalCover provides styleConfig.loadOriginalCover) {
        Box(modifier = Modifier.fillMaxSize()) {
        AmbientAuraBackground(
            primaryAccent = auraPrimary,
            secondaryAccent = auraSecondary,
            tertiaryAccent = auraTertiary,
            glowIntensity = styleConfig.glowIntensity,
            isPlaying = isPlaying,
            dimForDarkMode = isDarkTheme,
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        YunmuNavigationBar(
                            current = destination,
                            accent = palette.activeStart,
                            onSelect = onSelectDestination,
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail) {
                        YunmuNavigationRail(
                            current = destination,
                            accent = palette.activeStart,
                            onSelect = onSelectDestination,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets(0)),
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
                            .fillMaxHeight(),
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
                                    styleConfig = styleConfig,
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
                                    onSelectPlaybackMode = viewModel::updatePlaybackMode,
                                    onOpenArtist = openArtistInLibrary,
                                    onOpenAlbum = openAlbumInLibrary,
                                    onOpenQueue = { showQueueSheet = true },
                                    onShowMessage = showFeedback,
                                    replayGainEnabled = replayGainEnabled,
                                )
                            }
                            AppDestination.LIBRARY -> {
                                LibraryScreen(
                                    tracks = tracks,
                                    currentTrackId = currentTrack?.id,
                                    isPlaying = isPlaying,
                                    authorizedFolderUris = authorizedFolderUris,
                                    scanProgress = folderScanProgress,
                                    sortOption = sortOption,
                                    onUpdateSortOption = viewModel::updateSortOption,
                                    onScanSystemMediaStore = triggerMediaStoreScan,
                                    onRefreshLibrary = triggerLibraryRefresh,
                                    onSelectTrack = { track ->
                                        viewModel.selectTrack(track, autoPlay = true)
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
                                    onPlayAlbum = { album ->
                                        viewModel.playAlbum(album)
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
                                    styleConfig = styleConfig,
                                    onShowMessage = showFeedback,
                                )
                            }
                            AppDestination.LYRICON -> {
                                LyriconHubPreviewHost(
                                    document = document,
                                    positionMsFlow = viewModel.positionMs,
                                    styleConfig = styleConfig,
                                    lyriconStatus = lyriconStatus,
                                    onUpdateConfig = viewModel::updateStyleConfig,
                                    onSendTestPing = viewModel::sendLyriconTestPing,
                                    resolvedPalette = palette,
                                    themeMode = themeMode,
                                    onSelectThemeMode = viewModel::updateThemeMode,
                                    audioDecoderMode = audioDecoderMode,
                                    onSelectAudioDecoderMode = viewModel::updateAudioDecoderMode,
                                    replayGainEnabled = replayGainEnabled,
                                    onToggleReplayGain = viewModel::updateReplayGainEnabled,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showStyleSheet) {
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
                initialMiniTab = !showingLyrics,
                onCommitStyle = viewModel::flushStyleConfig,
            )
        }

        if (showTtmlInspector) {
            TtmlInspectorDialog(
                trackTitle = currentTrack?.title ?: "未選取曲目",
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

        if (showQueueSheet) {
            PlaybackQueueSheet(
                queue = playbackQueue,
                currentTrackId = currentTrack?.id,
                isPlaying = isPlaying,
                accentColor = palette.activeStart,
                hasRemovedItems = hasRemovedQueueItems,
                onSelectTrack = { track ->
                    viewModel.selectTrack(track, autoPlay = true)
                },
                onMoveItem = viewModel::moveQueueItem,
                onRemoveItem = viewModel::removeFromQueue,
                onRestoreFullQueue = viewModel::restoreFullQueue,
                onDismiss = { showQueueSheet = false },
            )
        }
    }
    }
}

@Composable
private fun YunmuNavigationBar(
    current: AppDestination,
    accent: Color,
    onSelect: (AppDestination) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    val containerColor = if (isDark) Color.Black else Color.White
    val selectedColor = if (isDark) accent else Color.Black
    val indicatorColor = if (isDark) accent.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val unselectedColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.60f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)

    Column {
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
        NavigationBar(
            containerColor = containerColor,
            tonalElevation = 0.dp,
            windowInsets = NavigationBarDefaults.windowInsets,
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
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val containerColor = if (isDark) Color.Black else Color.White
    val selectedColor = if (isDark) accent else Color.Black
    val indicatorColor = if (isDark) accent.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val unselectedColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.60f)

    NavigationRail(
        containerColor = containerColor,
        modifier = modifier,
    ) {
        val colors = NavigationRailItemDefaults.colors(
            selectedIconColor = selectedColor,
            selectedTextColor = selectedColor,
            indicatorColor = indicatorColor,
            unselectedIconColor = unselectedColor,
            unselectedTextColor = unselectedColor,
        )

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
        )
    }
}

@Composable
private fun LyriconHubPreviewHost(
    document: com.example.model.TtmlDocument?,
    positionMsFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    styleConfig: com.example.model.LyricStyleConfig,
    lyriconStatus: com.example.model.LyriconStatus,
    onUpdateConfig: (com.example.model.LyricStyleConfig) -> Unit,
    onSendTestPing: () -> Unit,
    resolvedPalette: com.example.model.LyricThemePalette,
    themeMode: com.example.model.ThemeMode,
    onSelectThemeMode: (com.example.model.ThemeMode) -> Unit,
    audioDecoderMode: com.example.model.AudioDecoderMode,
    onSelectAudioDecoderMode: (com.example.model.AudioDecoderMode) -> Unit,
    replayGainEnabled: Boolean,
    onToggleReplayGain: (Boolean) -> Unit,
) {
    val positionMs by positionMsFlow.collectAsStateWithLifecycle()
    val adjustedPreviewPos = (positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L)
    val activeGap = remember(document, adjustedPreviewPos) {
        document?.findActiveGap(adjustedPreviewPos)
    }
    val activeLine = remember(document, adjustedPreviewPos, activeGap) {
        if (activeGap != null) return@remember null
        val doc = document ?: return@remember null
        val idx = doc.findActiveLineIndex(adjustedPreviewPos)
        if (idx >= 0) doc.lines.getOrNull(idx) else null
    }
    val previewLineText = when {
        activeGap != null -> com.example.lyricon.LyriconBridge.formatCountdownLabel(activeGap.remainingSeconds(adjustedPreviewPos))
        styleConfig.lyriconPushRuby && (activeLine?.rubyCount ?: 0) > 0 -> activeLine?.rubyAnnotatedText.orEmpty()
        else -> activeLine?.plainText.orEmpty()
    }
    val previewTranslation = if (activeGap != null) "" else activeLine?.distinctTranslation.orEmpty()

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
        audioDecoderMode = audioDecoderMode,
        onSelectAudioDecoderMode = onSelectAudioDecoderMode,
        replayGainEnabled = replayGainEnabled,
        onToggleReplayGain = onToggleReplayGain,
    )
}

