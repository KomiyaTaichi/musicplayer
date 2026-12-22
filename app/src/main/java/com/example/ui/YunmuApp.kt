package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.LyricStylePresets
import com.example.ui.components.AmbientAuraBackground
import com.example.ui.components.LyricStyleSheet
import com.example.ui.components.TtmlInspectorDialog
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyriconHubScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.theme.ObsidianSurface

@Composable
fun YunmuApp(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val document by viewModel.currentDocument.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val styleConfig by viewModel.styleConfig.collectAsStateWithLifecycle()
    val authorizedFolderUris by viewModel.authorizedFolderUris.collectAsStateWithLifecycle()
    val lyriconStatus by viewModel.lyriconStatus.collectAsStateWithLifecycle()

    var destination by rememberSaveable { mutableStateOf(AppDestination.PLAYER) }
    var showingLyrics by rememberSaveable { mutableStateOf(true) }
    var showStyleSheet by rememberSaveable { mutableStateOf(false) }
    var showTtmlInspector by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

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
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(enabled = destination != AppDestination.PLAYER) {
        destination = AppDestination.PLAYER
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importAudioFromUri(uri)
            destination = AppDestination.PLAYER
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
            viewModel.authorizeLyricsFolder(uri)
        }
    }

    val palette = LyricStylePresets.byId(styleConfig.preset)
    val trackPrimaryAccent = currentTrack?.let { Color(it.accentHex) } ?: palette.activeStart
    val trackSecondaryAccent = currentTrack?.let { Color(it.secondaryAccentHex) } ?: palette.activeEnd

    val activeLine = remember(document, positionMs, styleConfig.lyricOffsetMs) {
        val doc = document ?: return@remember null
        val idx = doc.findActiveLineIndex((positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L))
        if (idx >= 0) doc.lines.getOrNull(idx) else null
    }
    val previewLineText = activeLine?.plainText.orEmpty()
    val previewTranslation = activeLine?.translation.orEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientAuraBackground(
            primaryAccent = trackPrimaryAccent,
            secondaryAccent = trackSecondaryAccent,
            glowIntensity = styleConfig.glowIntensity,
            isPlaying = isPlaying,
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        YunmuNavigationBar(
                            current = destination,
                            accent = palette.activeStart,
                            onSelect = { destination = it },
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
                            onSelect = { destination = it },
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets(0)),
                        )
                    }

                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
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
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    styleConfig = styleConfig,
                                    showingLyrics = showingLyrics,
                                    onToggleView = { showingLyrics = !showingLyrics },
                                    onPlayPause = viewModel::togglePlayPause,
                                    onPrevious = viewModel::skipPrevious,
                                    onNext = viewModel::skipNext,
                                    onSeek = viewModel::seekTo,
                                    onOpenStyleSheet = { showStyleSheet = true },
                                    onOpenTtmlInspector = { showTtmlInspector = true },
                                    onPickCover = {
                                        coverPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onImportAudio = {
                                        audioPicker.launch(arrayOf("audio/*"))
                                    },
                                )
                            }
                            AppDestination.LIBRARY -> {
                                LibraryScreen(
                                    tracks = tracks,
                                    currentTrackId = currentTrack?.id,
                                    isPlaying = isPlaying,
                                    authorizedFolderUris = authorizedFolderUris,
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
                                    onRescanSameFolderTtml = viewModel::rescanSameFolderTtml,
                                    onClearAuthorizedFolders = viewModel::clearAuthorizedFolders,
                                    onDeleteTrack = viewModel::deleteTrack,
                                )
                            }
                            AppDestination.LYRICON -> {
                                LyriconHubScreen(
                                    styleConfig = styleConfig,
                                    lyriconStatus = lyriconStatus,
                                    currentLineText = previewLineText,
                                    currentTranslation = previewTranslation,
                                    onUpdateConfig = viewModel::updateStyleConfig,
                                    onSendTestPing = viewModel::sendLyriconTestPing,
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
                onDismiss = { showStyleSheet = false },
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
    }
}

@Composable
private fun YunmuNavigationBar(
    current: AppDestination,
    accent: Color,
    onSelect: (AppDestination) -> Unit,
) {
    NavigationBar(
        containerColor = ObsidianSurface.copy(alpha = 0.88f),
        tonalElevation = 0.dp,
    ) {
        val colors = NavigationBarItemDefaults.colors(
            selectedIconColor = accent,
            selectedTextColor = accent,
            indicatorColor = accent.copy(alpha = 0.16f),
            unselectedIconColor = Color.White.copy(alpha = 0.62f),
            unselectedTextColor = Color.White.copy(alpha = 0.62f),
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
                    imageVector = if (current == AppDestination.LYRICON) Icons.Rounded.Subtitles else Icons.Outlined.Subtitles,
                    contentDescription = stringResource(R.string.nav_lyricon),
                )
            },
            label = { Text(stringResource(R.string.nav_lyricon)) },
            colors = colors,
            modifier = Modifier.testTag("nav_lyricon_tab"),
        )
    }
}

@Composable
private fun YunmuNavigationRail(
    current: AppDestination,
    accent: Color,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(
        containerColor = ObsidianSurface.copy(alpha = 0.72f),
        modifier = modifier,
    ) {
        val colors = NavigationRailItemDefaults.colors(
            selectedIconColor = accent,
            selectedTextColor = accent,
            indicatorColor = accent.copy(alpha = 0.16f),
            unselectedIconColor = Color.White.copy(alpha = 0.62f),
            unselectedTextColor = Color.White.copy(alpha = 0.62f),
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
                    imageVector = if (current == AppDestination.LYRICON) Icons.Rounded.Subtitles else Icons.Outlined.Subtitles,
                    contentDescription = stringResource(R.string.nav_lyricon),
                )
            },
            label = { Text(stringResource(R.string.nav_lyricon)) },
            colors = colors,
        )
    }
}
