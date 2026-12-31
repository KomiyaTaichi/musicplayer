package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LibraryCatalog
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.PlaybackMode
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.R
import com.example.ui.components.AudioQualityBadge
import com.example.ui.components.ClickableArtistText
import com.example.ui.components.CoverPaneBounds
import com.example.ui.components.CoverPreviewDialog
import com.example.ui.components.DynamicLyricsView
import com.example.ui.components.HeroCoverStage
import com.example.ui.components.PlaybackControlsBar
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.rememberAudioQuality
import androidx.compose.ui.res.stringResource

@Composable
fun NowPlayingScreen(
    track: TrackItem?,
    document: TtmlDocument?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    styleConfig: LyricStyleConfig,
    showingLyrics: Boolean,
    onToggleView: () -> Unit,
    onShowingLyricsChanged: (Boolean) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenStyleSheet: () -> Unit,
    onOpenTtmlInspector: () -> Unit,
    onImportAudio: () -> Unit = {},
    modifier: Modifier = Modifier,
    resolvedPalette: LyricThemePalette? = null,
    miniResolvedPalette: LyricThemePalette? = null,
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: (PlaybackMode) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenAlbum: (String, String?) -> Unit = { _, _ -> },
    onOpenQueue: () -> Unit = {},
    onCoverPaneBoundsChanged: (CoverPaneBounds?) -> Unit = {},
    onEnterMvMode: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    positionMsFlow: StateFlow<Long>? = null,
    replayGainEnabled: Boolean = false,
    isInstrumentalMode: Boolean = false,
    onToggleInstrumental: () -> Unit = {},
    onOpenInstrumentalDialog: () -> Unit = {},
    onLongPressPlaybackSettings: () -> Unit = onOpenInstrumentalDialog,
) {
    val activeDocument = if (track != null) document else null
    val effectiveIsPlaying = track != null && isPlaying
    val effectiveDurationMs = if (track != null) durationMs else 0L
    var showCoverPreview by remember(track?.id) { mutableStateOf(false) }

    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)
    val accentColor = palette.activeStart
    val secondaryColor = palette.activeEnd

    val view = LocalView.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 700.dp
        val shouldKeepScreenOn = styleConfig.keepScreenOnOnLyrics && (isExpanded || showingLyrics)

        DisposableEffect(view, shouldKeepScreenOn) {
            if (shouldKeepScreenOn) {
                view.keepScreenOn = true
            }
            onDispose {
                if (shouldKeepScreenOn) {
                    view.keepScreenOn = false
                }
            }
        }

        LaunchedEffect(isExpanded) {
            if (!isExpanded) {
                onCoverPaneBoundsChanged(null)
            }
        }

        if (isExpanded) {
            val isCompactHeight = maxHeight < 500.dp
            val leftColumnWeight = when {
                maxWidth >= 1000.dp -> 0.25f
                isCompactHeight -> 0.22f
                else -> 0.23f
            }
            val rightColumnWeight = 1f - leftColumnWeight
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isCompactHeight) 12.dp else 24.dp,
                        end = if (isCompactHeight) 12.dp else 24.dp,
                        top = if (isCompactHeight) 2.dp else 6.dp,
                        bottom = if (isCompactHeight) 6.dp else 12.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (isCompactHeight) 14.dp else 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(leftColumnWeight)
                        .fillMaxHeight()
                        .onGloballyPositioned { coords ->
                            val startX = coords.positionInRoot().x
                            val width = coords.size.width.toFloat()
                            if (width > 0f) {
                                onCoverPaneBoundsChanged(CoverPaneBounds(startPx = startX, widthPx = width))
                            }
                        },
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (track != null) {
                        HeroCoverStage(
                            track = track,
                            isPlaying = effectiveIsPlaying,
                            onLongPressCover = { showCoverPreview = true },
                            fillAvailableBounds = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    } else {
                        EmptyCoverArtStage(
                            accentColor = accentColor,
                            secondaryColor = secondaryColor,
                            fillAvailableBounds = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 4.dp else 6.dp))

                    // Reclaim the empty top margin above the flattened 4dp slider track so
                    // metadata sits snug against the progress bar and the cover gains height.
                    Layout(
                        modifier = Modifier.fillMaxWidth(),
                        content = {
                            LivePlaybackControlsBar(
                                positionMsFlow = positionMsFlow,
                                fallbackPositionMs = if (track != null) positionMs else 0L,
                                isPlaying = effectiveIsPlaying,
                                durationMs = effectiveDurationMs,
                                accentColor = accentColor,
                                secondaryAccent = secondaryColor,
                                showingLyrics = true,
                                showViewToggle = false,
                                useSolidPlayButton = styleConfig.playButtonSolidColor,
                                onOpenQueue = onOpenQueue,
                                playbackMode = playbackMode,
                                onSelectPlaybackMode = onSelectPlaybackMode,
                                onSeek = onSeek,
                                onPlayPause = onPlayPause,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onToggleView = onToggleView,
                                onOpenStyleSheet = onOpenStyleSheet,
                                onLongPressStyleSheet = onLongPressPlaybackSettings,
                                replayGainEnabled = replayGainEnabled,
                                replayGainDb = track?.replayGainDb,
                                replayGainPeak = track?.replayGainPeak,
                                horizontalPaddingOverride = 0.dp,
                            )
                            TrackMetadataHeader(
                                track = track,
                                rubyCount = activeDocument?.totalRubyAnnotations ?: 0,
                                accentColor = accentColor,
                                isInstrumentalMode = isInstrumentalMode,
                                onToggleInstrumental = onToggleInstrumental,
                                onOpenInstrumentalDialog = onOpenInstrumentalDialog,
                                onEnterMvMode = onEnterMvMode,
                                onOpenArtist = onOpenArtist,
                                onOpenAlbum = onOpenAlbum,
                            )
                        },
                    ) { measurables, constraints ->
                        val loose = constraints.copy(minHeight = 0)
                        val controlsPlaceable = measurables[0].measure(loose)
                        val metadataPlaceable = measurables[1].measure(loose)
                        val tuckPx = 8.dp.roundToPx().coerceAtMost(controlsPlaceable.height / 4)
                        val totalHeight = (metadataPlaceable.height + controlsPlaceable.height - tuckPx)
                            .coerceAtLeast(controlsPlaceable.height)
                        layout(constraints.maxWidth, totalHeight) {
                            controlsPlaceable.placeRelative(
                                x = 0,
                                y = (metadataPlaceable.height - tuckPx).coerceAtLeast(0),
                            )
                            metadataPlaceable.placeRelative(x = 0, y = 0)
                        }
                    }
                }

                LiveDynamicLyricsView(
                    positionMsFlow = positionMsFlow,
                    fallbackPositionMs = if (track != null) positionMs else 0L,
                    document = activeDocument,
                    styleConfig = styleConfig,
                    onSeekToLine = onSeek,
                    onOpenImporter = onOpenTtmlInspector,
                    resolvedPalette = palette,
                    showEmptyImportButton = track != null,
                    modifier = Modifier
                        .weight(rightColumnWeight)
                        .fillMaxHeight(),
                )
            }
        } else {
            val pagerState = rememberPagerState(
                initialPage = if (showingLyrics) 1 else 0,
                pageCount = { 2 },
            )
            val currentOnShowingLyricsChanged by rememberUpdatedState(onShowingLyricsChanged)

            LaunchedEffect(showingLyrics) {
                val targetPage = if (showingLyrics) 1 else 0
                if (pagerState.currentPage != targetPage && pagerState.targetPage != targetPage) {
                    pagerState.animateScrollToPage(targetPage)
                }
            }

            LaunchedEffect(pagerState.settledPage) {
                currentOnShowingLyricsChanged(pagerState.settledPage == 1)
            }

            val coroutineScope = rememberCoroutineScope()
            BackHandler(enabled = showingLyrics || pagerState.currentPage == 1) {
                currentOnShowingLyricsChanged(false)
                coroutineScope.launch {
                    pagerState.animateScrollToPage(0)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 8.dp, bottom = 8.dp),
            ) {
                AnimatedVisibility(
                    visible = showingLyrics,
                    enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                ) {
                    CompactTrackHeader(
                        track = track,
                        rubyCount = activeDocument?.totalRubyAnnotations ?: 0,
                        accentColor = accentColor,
                        isInstrumentalMode = isInstrumentalMode,
                        onToggleInstrumental = onToggleInstrumental,
                        onOpenInstrumentalDialog = onOpenInstrumentalDialog,
                        onCoverClick = onToggleView,
                        onEnterMvMode = onEnterMvMode,
                        onOpenArtist = onOpenArtist,
                        onOpenAlbum = onOpenAlbum,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("player_cover_lyrics_pager"),
                ) { page ->
                    if (page == 1) {
                        LiveDynamicLyricsView(
                            positionMsFlow = positionMsFlow,
                            fallbackPositionMs = if (track != null) positionMs else 0L,
                            document = activeDocument,
                            styleConfig = styleConfig,
                            onSeekToLine = onSeek,
                            onOpenImporter = onOpenTtmlInspector,
                            resolvedPalette = palette,
                            showEmptyImportButton = track != null,
                        )
                    } else {
                        val hasLyrics = activeDocument != null && activeDocument.lines.isNotEmpty()
                        var renderedDocument by remember { mutableStateOf(activeDocument) }
                        if (hasLyrics) {
                            renderedDocument = activeDocument
                        }
                        val animDuration = 440
                        val topFraction by animateFloatAsState(
                            targetValue = if (hasLyrics) 0f else 0.5f,
                            animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
                            label = "cover_center_top_fraction",
                        )
                        val coverTopPadding by animateDpAsState(
                            targetValue = if (hasLyrics) 4.dp else 2.dp,
                            animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
                            label = "cover_top_padding",
                        )
                        val lyricsGapHeight by animateDpAsState(
                            targetValue = if (hasLyrics) 8.dp else 0.dp,
                            animationSpec = tween(durationMillis = animDuration, easing = FastOutSlowInEasing),
                            label = "cover_lyrics_gap",
                        )
                        val bottomWeight = (1f - topFraction).coerceAtLeast(0.001f)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = coverTopPadding, bottom = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Top,
                        ) {
                            if (topFraction > 0.001f) {
                                Spacer(modifier = Modifier.weight(topFraction))
                            }

                            if (track != null) {
                                HeroCoverStage(
                                    track = track,
                                    isPlaying = effectiveIsPlaying,
                                    onLongPressCover = { showCoverPreview = true },
                                    modifier = Modifier.padding(horizontal = 24.dp),
                                )
                            } else {
                                EmptyCoverArtStage(
                                    accentColor = accentColor,
                                    secondaryColor = secondaryColor,
                                    modifier = Modifier.padding(horizontal = 24.dp),
                                )
                            }

                            Spacer(modifier = Modifier.height(22.dp))

                            TrackMetadataHeader(
                                track = track,
                                rubyCount = activeDocument?.totalRubyAnnotations ?: 0,
                                accentColor = accentColor,
                                isInstrumentalMode = isInstrumentalMode,
                                onToggleInstrumental = onToggleInstrumental,
                                onOpenInstrumentalDialog = onOpenInstrumentalDialog,
                                onEnterMvMode = onEnterMvMode,
                                onOpenArtist = onOpenArtist,
                                onOpenAlbum = onOpenAlbum,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )

                            Spacer(modifier = Modifier.height(lyricsGapHeight))

                            // Fixed transparent multi-line lyrics area spanning metadata header down to playback bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(bottomWeight)
                                    .background(Color.Transparent),
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = hasLyrics,
                                    enter = fadeIn(tween(durationMillis = animDuration, easing = FastOutSlowInEasing)) +
                                        slideInVertically(tween(durationMillis = animDuration, easing = FastOutSlowInEasing)) { it / 4 },
                                    exit = fadeOut(tween(durationMillis = 320, easing = FastOutSlowInEasing)) +
                                        slideOutVertically(tween(durationMillis = 320, easing = FastOutSlowInEasing)) { it / 4 },
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    val miniConfig = styleConfig.effectiveMiniStyleConfig()
                                    val miniPalette = if (styleConfig.miniFollowFullStyle) {
                                        palette
                                    } else {
                                        miniResolvedPalette ?: LyricStylePresets.byId(miniConfig.preset)
                                    }
                                    LiveDynamicLyricsView(
                                        positionMsFlow = positionMsFlow,
                                        fallbackPositionMs = positionMs,
                                        document = renderedDocument,
                                        styleConfig = miniConfig,
                                        onSeekToLine = onSeek,
                                        onOpenImporter = onOpenTtmlInspector,
                                        resolvedPalette = miniPalette,
                                        compactMode = true,
                                        showEmptyState = false,
                                        onTapLineOverride = { onToggleView() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                LivePlaybackControlsBar(
                    positionMsFlow = positionMsFlow,
                    fallbackPositionMs = if (track != null) positionMs else 0L,
                    isPlaying = effectiveIsPlaying,
                    durationMs = effectiveDurationMs,
                    accentColor = accentColor,
                    secondaryAccent = secondaryColor,
                    showingLyrics = showingLyrics,
                    showViewToggle = true,
                    useSolidPlayButton = styleConfig.playButtonSolidColor,
                    onOpenQueue = onOpenQueue,
                    playbackMode = playbackMode,
                    onSelectPlaybackMode = onSelectPlaybackMode,
                    onSeek = onSeek,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onToggleView = onToggleView,
                    onOpenStyleSheet = onOpenStyleSheet,
                    onLongPressStyleSheet = onLongPressPlaybackSettings,
                    replayGainEnabled = replayGainEnabled,
                    replayGainDb = track?.replayGainDb,
                    replayGainPeak = track?.replayGainPeak,
                )
            }
        }
    }

    if (showCoverPreview && track != null) {
        CoverPreviewDialog(
            track = track,
            onDismiss = { showCoverPreview = false },
            onFeedback = onShowMessage,
        )
    }
}

@Composable
private fun EmptyCoverArtStage(
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    fillAvailableBounds: Boolean = false,
) {
    val coverBrush = remember(accentColor, secondaryColor) {
        androidx.compose.ui.graphics.Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.20f),
                secondaryColor.copy(alpha = 0.14f),
            ),
        )
    }

    val cardContent: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(
            modifier = boxModifier
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.42f))
                .background(coverBrush)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(28.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = stringResource(R.string.cd_album_cover),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f),
                modifier = Modifier.size(64.dp),
            )
        }
    }

    if (fillAvailableBounds) {
        BoxWithConstraints(
            modifier = modifier.testTag("hero_album_cover"),
            contentAlignment = Alignment.Center,
        ) {
            val side = (minOf(maxWidth, maxHeight) - 16.dp).coerceAtLeast(48.dp)
            cardContent(Modifier.size(side))
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .widthIn(max = 320.dp)
                .aspectRatio(1f)
                .testTag("hero_album_cover"),
            contentAlignment = Alignment.Center,
        ) {
            cardContent(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CompactTrackHeader(
    track: TrackItem?,
    rubyCount: Int,
    accentColor: Color,
    isInstrumentalMode: Boolean = false,
    onToggleInstrumental: () -> Unit = {},
    onOpenInstrumentalDialog: () -> Unit = {},
    onCoverClick: () -> Unit,
    onEnterMvMode: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (track == null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onCoverClick)
                    .testTag("compact_cover_thumbnail"),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 56.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = stringResource(R.string.player_switch_to_cover_cd),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_no_track_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.player_no_track_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onEnterMvMode,
                modifier = Modifier.testTag("compact_enter_mv_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicVideo,
                    contentDescription = stringResource(R.string.cd_enter_mv_mode),
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        return
    }

    val displayArtist = track.artist.trim().ifEmpty { stringResource(R.string.common_unknown_artist) }
    val displayAlbum = track.album.trim().ifEmpty { stringResource(R.string.common_unknown_album) }
    var coverAspectRatio by remember(track.coverUri) { mutableFloatStateOf(1f) }
    val animatedAspectRatio by animateFloatAsState(
        targetValue = coverAspectRatio.coerceIn(0.45f, 2.2f),
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "compact_cover_aspect_ratio",
    )
    val safeRatio = animatedAspectRatio.coerceIn(0.45f, 2.2f)
    val maxW = 112f
    val maxH = 68f
    val boxW: Float
    val boxH: Float
    if (safeRatio >= 1f) {
        boxW = (maxH * safeRatio).coerceAtMost(maxW)
        boxH = (boxW / safeRatio).coerceAtMost(maxH)
    } else {
        boxH = maxH
        boxW = (boxH * safeRatio).coerceIn(36f, maxW)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onCoverClick)
                .testTag("compact_cover_thumbnail"),
        ) {
            Box(
                modifier = Modifier
                    .size(width = boxW.dp, height = boxH.dp)
                    .clip(RoundedCornerShape(12.dp)),
            ) {
                TrackCoverImage(
                    track = track,
                    contentDescription = stringResource(R.string.player_switch_to_cover_cd),
                    contentScale = ContentScale.Crop,
                    allowOriginalSize = true,
                    onIntrinsicAspectRatio = { ratio ->
                        coverAspectRatio = ratio
                    },
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.basicMarquee(
                    iterations = Int.MAX_VALUE,
                    initialDelayMillis = 1200,
                    repeatDelayMillis = 1500,
                ),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ClickableArtistText(
                    rawArtist = displayArtist,
                    onArtistClick = onOpenArtist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    marquee = true,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 2.dp, vertical = 1.dp)
                        .testTag("compact_artist_link"),
                )
                if (rubyCount > 0) {
                    Text(
                        text = stringResource(R.string.player_ruby_badge, rubyCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = displayAlbum,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        onOpenAlbum(displayAlbum, LibraryCatalog.resolveTrackAlbumArtist(track))
                    }
                    .padding(horizontal = 2.dp, vertical = 1.dp)
                    .basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 1200,
                        repeatDelayMillis = 1500,
                    )
                    .testTag("compact_album_link"),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (!track.instrumentalUri.isNullOrBlank()) {
                InstrumentalTogglePill(
                    isInstrumentalMode = isInstrumentalMode,
                    accentColor = accentColor,
                    compact = false,
                    visualHeight = 22.dp,
                    reserveMinTouchTarget = true,
                    onToggle = onToggleInstrumental,
                    onOpenSettings = onOpenInstrumentalDialog,
                    testTag = "compact_instrumental_toggle_pill",
                )
            }
            IconButton(
                onClick = onEnterMvMode,
                modifier = Modifier.testTag("compact_enter_mv_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicVideo,
                    contentDescription = stringResource(R.string.cd_enter_mv_mode),
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackMetadataHeader(
    track: TrackItem?,
    rubyCount: Int,
    accentColor: Color,
    isInstrumentalMode: Boolean = false,
    onToggleInstrumental: () -> Unit = {},
    onOpenInstrumentalDialog: () -> Unit = {},
    onEnterMvMode: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (track == null) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.player_no_track_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.player_no_track_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onEnterMvMode)
                    .testTag("cover_enter_mv_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicVideo,
                    contentDescription = stringResource(R.string.cd_enter_mv_mode),
                    tint = accentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        return
    }

    val displayArtist = track.artist.trim().ifEmpty { stringResource(R.string.common_unknown_artist) }
    val displayAlbum = track.album.trim().ifEmpty { stringResource(R.string.common_unknown_album) }
    val audioQuality = rememberAudioQuality(track)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.basicMarquee(
                    iterations = Int.MAX_VALUE,
                    initialDelayMillis = 1200,
                    repeatDelayMillis = 1500,
                ),
            )
            Spacer(modifier = Modifier.height(2.dp))
            ArtistAlbumInlineRow(
                displayArtist = displayArtist,
                displayAlbum = displayAlbum,
                albumArtistHint = LibraryCatalog.resolveTrackAlbumArtist(track),
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                modifier = Modifier.fillMaxWidth(),
            )
            val hasInstrumental = !track.instrumentalUri.isNullOrBlank()
            if (audioQuality != null || rubyCount > 0 || hasInstrumental) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (audioQuality != null) {
                        AudioQualityBadge(quality = audioQuality, compact = false, track = track)
                    }
                    if (rubyCount > 0) {
                        Text(
                            text = stringResource(R.string.player_ruby_badge, rubyCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accentColor.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (hasInstrumental) {
                        InstrumentalTogglePill(
                            isInstrumentalMode = isInstrumentalMode,
                            accentColor = accentColor,
                            compact = false,
                            onToggle = onToggleInstrumental,
                            onOpenSettings = onOpenInstrumentalDialog,
                            testTag = "cover_instrumental_toggle_pill",
                        )
                    }
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onEnterMvMode)
                .testTag("cover_enter_mv_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicVideo,
                contentDescription = stringResource(R.string.cd_enter_mv_mode),
                tint = accentColor,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * Dynamically allocates horizontal space between artist and album links so whichever side
 * is shorter yields unused width to the longer side, extending smoothly up to the end gap.
 */
@Composable
private fun ArtistAlbumInlineRow(
    displayArtist: String,
    displayAlbum: String,
    albumArtistHint: String,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        content = {
            ClickableArtistText(
                rawArtist = displayArtist,
                onArtistClick = onOpenArtist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                marquee = true,
                modifier = Modifier
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .testTag("player_artist_link"),
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = displayAlbum,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onOpenAlbum(displayAlbum, albumArtistHint) }
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 1200,
                        repeatDelayMillis = 1500,
                    )
                    .testTag("player_album_link"),
            )
        },
    ) { measurables, constraints ->
        val gapPx = 4.dp.roundToPx()
        val artistMeasurable = measurables[0]
        val dotMeasurable = measurables[1]
        val albumMeasurable = measurables[2]

        val dotPlaceable = dotMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val textBudget = (constraints.maxWidth - dotPlaceable.width - gapPx * 2).coerceAtLeast(0)

        val artistIdeal = artistMeasurable.maxIntrinsicWidth(constraints.maxHeight).coerceAtLeast(0)
        val albumIdeal = albumMeasurable.maxIntrinsicWidth(constraints.maxHeight).coerceAtLeast(0)

        val (artistMaxW, albumMaxW) = when {
            artistIdeal + albumIdeal <= textBudget -> artistIdeal to albumIdeal
            artistIdeal <= textBudget / 2 -> artistIdeal to (textBudget - artistIdeal)
            albumIdeal <= textBudget / 2 -> (textBudget - albumIdeal) to albumIdeal
            else -> {
                val half = textBudget / 2
                half to (textBudget - half)
            }
        }

        val artistPlaceable = artistMeasurable.measure(
            constraints.copy(minWidth = 0, maxWidth = artistMaxW.coerceAtLeast(0), minHeight = 0),
        )
        val albumPlaceable = albumMeasurable.measure(
            constraints.copy(minWidth = 0, maxWidth = albumMaxW.coerceAtLeast(0), minHeight = 0),
        )

        val height = maxOf(artistPlaceable.height, dotPlaceable.height, albumPlaceable.height)
        val totalWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            artistPlaceable.width + gapPx + dotPlaceable.width + gapPx + albumPlaceable.width
        }

        layout(totalWidth, height) {
            var x = 0
            artistPlaceable.placeRelative(x, (height - artistPlaceable.height) / 2)
            x += artistPlaceable.width + gapPx
            dotPlaceable.placeRelative(x, (height - dotPlaceable.height) / 2)
            x += dotPlaceable.width + gapPx
            albumPlaceable.placeRelative(x, (height - albumPlaceable.height) / 2)
        }
    }
}

@Composable
private fun LivePlaybackControlsBar(
    positionMsFlow: StateFlow<Long>?,
    fallbackPositionMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    accentColor: Color,
    secondaryAccent: Color,
    showingLyrics: Boolean,
    showViewToggle: Boolean,
    useSolidPlayButton: Boolean,
    onOpenQueue: () -> Unit,
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: ((PlaybackMode) -> Unit)? = null,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleView: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    onLongPressStyleSheet: (() -> Unit)? = null,
    replayGainEnabled: Boolean = false,
    replayGainDb: Float? = null,
    replayGainPeak: Float? = null,
    horizontalPaddingOverride: androidx.compose.ui.unit.Dp? = null,
) {
    val livePos = if (positionMsFlow != null) {
        val collected by positionMsFlow.collectAsStateWithLifecycle()
        collected
    } else {
        fallbackPositionMs
    }
    PlaybackControlsBar(
        isPlaying = isPlaying,
        positionMs = livePos,
        durationMs = durationMs,
        accentColor = accentColor,
        secondaryAccent = secondaryAccent,
        showingLyrics = showingLyrics,
        showViewToggle = showViewToggle,
        useSolidPlayButton = useSolidPlayButton,
        onOpenQueue = onOpenQueue,
        playbackMode = playbackMode,
        onSelectPlaybackMode = onSelectPlaybackMode,
        onSeek = onSeek,
        onPlayPause = onPlayPause,
        onPrevious = onPrevious,
        onNext = onNext,
        onToggleView = onToggleView,
        onOpenStyleSheet = onOpenStyleSheet,
        onLongPressStyleSheet = onLongPressStyleSheet,
        replayGainEnabled = replayGainEnabled,
        replayGainDb = replayGainDb,
        replayGainPeak = replayGainPeak,
        horizontalPaddingOverride = horizontalPaddingOverride,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InstrumentalTogglePill(
    isInstrumentalMode: Boolean,
    accentColor: Color,
    compact: Boolean,
    visualHeight: Dp? = null,
    reserveMinTouchTarget: Boolean = false,
    onToggle: () -> Unit,
    onOpenSettings: () -> Unit,
    testTag: String,
) {
    val haptics = LocalHapticFeedback.current
    val pillCd = stringResource(R.string.inst_cd_toggle_pill)
    val pillShape = RoundedCornerShape(999.dp)
    val pillLabel = stringResource(
        if (isInstrumentalMode) R.string.inst_label_instrumental else R.string.inst_label_original
    )
    val pillBackground = if (isInstrumentalMode) {
        accentColor.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    }
    val pillBorderColor = if (isInstrumentalMode) {
        accentColor.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    }
    val pillTextColor = if (isInstrumentalMode) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val pillTextStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = when {
            visualHeight != null -> 11.sp
            compact -> 9.5.sp
            else -> 10.5.sp
        },
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
    )
    val hPad = when {
        visualHeight != null -> 8.dp
        compact -> 6.dp
        else -> 7.dp
    }
    val vPad = when {
        visualHeight != null -> 0.dp
        compact -> 1.5.dp
        else -> 2.5.dp
    }
    val heightMod = if (visualHeight != null) Modifier.height(visualHeight) else Modifier

    if (reserveMinTouchTarget) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(pillShape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onToggle,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenSettings()
                    },
                )
                .semantics { contentDescription = pillCd }
                .testTag(testTag),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = heightMod
                    .clip(pillShape)
                    .background(pillBackground)
                    .border(width = 0.75.dp, color = pillBorderColor, shape = pillShape)
                    .padding(horizontal = hPad, vertical = vPad),
            ) {
                Text(
                    text = pillLabel,
                    style = pillTextStyle,
                    color = pillTextColor,
                    maxLines = 1,
                )
            }
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = heightMod
                .clip(pillShape)
                .background(pillBackground)
                .border(width = 0.75.dp, color = pillBorderColor, shape = pillShape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onToggle,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenSettings()
                    },
                )
                .padding(horizontal = hPad, vertical = vPad)
                .semantics { contentDescription = pillCd }
                .testTag(testTag),
        ) {
            Text(
                text = pillLabel,
                style = pillTextStyle,
                color = pillTextColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LiveDynamicLyricsView(
    positionMsFlow: StateFlow<Long>?,
    fallbackPositionMs: Long,
    document: TtmlDocument?,
    styleConfig: LyricStyleConfig,
    onSeekToLine: (Long) -> Unit,
    onOpenImporter: () -> Unit,
    modifier: Modifier = Modifier,
    resolvedPalette: LyricThemePalette? = null,
    compactMode: Boolean = false,
    showEmptyState: Boolean = true,
    showEmptyImportButton: Boolean = true,
    onTapLineOverride: ((Long) -> Unit)? = null,
) {
    val livePos = if (positionMsFlow != null) {
        val collected by positionMsFlow.collectAsStateWithLifecycle()
        collected
    } else {
        fallbackPositionMs
    }
    DynamicLyricsView(
        document = document,
        positionMs = livePos,
        styleConfig = styleConfig,
        onSeekToLine = onSeekToLine,
        onOpenImporter = onOpenImporter,
        modifier = modifier,
        resolvedPalette = resolvedPalette,
        compactMode = compactMode,
        showEmptyState = showEmptyState,
        showEmptyImportButton = showEmptyImportButton,
        onTapLineOverride = onTapLineOverride,
    )
}

