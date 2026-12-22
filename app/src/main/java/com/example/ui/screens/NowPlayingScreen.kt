package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.ui.components.DynamicLyricsView
import com.example.ui.components.HeroCoverStage
import com.example.ui.components.LyricGapCountdownRow
import com.example.ui.components.PlaybackControlsBar
import com.example.ui.components.RubyLyricLineContent
import com.example.ui.components.TrackCoverImage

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
    onImportAudio: () -> Unit,
    modifier: Modifier = Modifier,
    resolvedPalette: LyricThemePalette? = null,
) {
    if (track == null) {
        EmptyPlayerState(
            onImportAudio = onImportAudio,
            modifier = modifier,
        )
        return
    }

    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)
    val accentColor = palette.activeStart
    val secondaryColor = palette.activeEnd
    val adjustedPosMs = (positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L)
    val activeGap = document?.findActiveGap(adjustedPosMs)
    val activeIdx = if (activeGap != null) -1 else (document?.findActiveLineIndex(adjustedPosMs) ?: -1)
    val activeLine = if (activeIdx >= 0) document?.lines?.getOrNull(activeIdx) else null

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 700.dp

        if (isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(modifier = Modifier.height(8.dp))

                    HeroCoverStage(
                        track = track,
                        isPlaying = isPlaying,
                        onTapCover = onPlayPause,
                        modifier = Modifier.weight(1f, fill = false),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    TrackMetadataHeader(
                        track = track,
                        rubyCount = document?.totalRubyAnnotations ?: 0,
                        accentColor = accentColor,
                        onOpenTtmlInspector = onOpenTtmlInspector,
                    )

                    PlaybackControlsBar(
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        accentColor = accentColor,
                        secondaryAccent = secondaryColor,
                        showingLyrics = true,
                        showViewToggle = false,
                        onSeek = onSeek,
                        onPlayPause = onPlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onToggleView = onToggleView,
                        onOpenStyleSheet = onOpenStyleSheet,
                    )
                }

                DynamicLyricsView(
                    document = document,
                    positionMs = positionMs,
                    styleConfig = styleConfig,
                    onSeekToLine = onSeek,
                    onOpenImporter = onOpenTtmlInspector,
                    resolvedPalette = palette,
                    modifier = Modifier
                        .weight(0.56f)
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
                    .padding(top = 12.dp, bottom = 12.dp),
            ) {
                AnimatedVisibility(
                    visible = showingLyrics,
                    enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                ) {
                    CompactTrackHeader(
                        track = track,
                        rubyCount = document?.totalRubyAnnotations ?: 0,
                        accentColor = accentColor,
                        onCoverClick = onToggleView,
                        onInspectClick = onOpenTtmlInspector,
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
                        DynamicLyricsView(
                            document = document,
                            positionMs = positionMs,
                            styleConfig = styleConfig,
                            onSeekToLine = onSeek,
                            onOpenImporter = onOpenTtmlInspector,
                            resolvedPalette = palette,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp)
                                .padding(top = 20.dp, bottom = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Top,
                        ) {
                            HeroCoverStage(
                                track = track,
                                isPlaying = isPlaying,
                                onTapCover = onToggleView,
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            TrackMetadataHeader(
                                track = track,
                                rubyCount = document?.totalRubyAnnotations ?: 0,
                                accentColor = accentColor,
                                onOpenTtmlInspector = onOpenTtmlInspector,
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            // Top-anchored lyrics area with smooth line-change glide so cover/title/top never shift
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                val coverLyricState: Any? = activeGap ?: activeLine
                                val lineEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                AnimatedContent(
                                    targetState = coverLyricState,
                                    contentKey = { state ->
                                        when (state) {
                                            is com.example.model.LyricGap -> "gap_${state.nextLineIndex}_${state.startMs}"
                                            is com.example.model.LyricLine -> "line_${state.index}_${state.startMs}"
                                            else -> "none"
                                        }
                                    },
                                    transitionSpec = {
                                        (fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                                            slideInVertically(tween(420, easing = lineEase)) { it / 4 }) togetherWith
                                            (fadeOut(tween(220, easing = FastOutSlowInEasing)) +
                                                slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { -it / 5 })
                                    },
                                    label = "cover_active_lyric_switch",
                                    modifier = Modifier.fillMaxWidth(),
                                ) { state ->
                                    when (state) {
                                        is com.example.model.LyricGap -> {
                                            LyricGapCountdownRow(
                                                gap = state,
                                                positionMs = adjustedPosMs,
                                                accentColor = accentColor,
                                                alignment = com.example.model.LyricAlignment.CENTER,
                                                onSkipToNextLine = { onSeek(state.endMs) },
                                            )
                                        }
                                        is com.example.model.LyricLine -> {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .animateContentSize(
                                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                                    )
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.White.copy(alpha = 0.05f))
                                                    .clickable(onClick = onToggleView)
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                            ) {
                                                RubyLyricLineContent(
                                                    line = state,
                                                    positionMs = adjustedPosMs,
                                                    isActive = true,
                                                    isPast = false,
                                                    styleConfig = styleConfig.copy(
                                                        fontSizeSp = styleConfig.fontSizeSp.coerceAtMost(21f),
                                                    ),
                                                    palette = palette,
                                                )
                                            }
                                        }
                                        else -> {
                                            Spacer(modifier = Modifier.height(1.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                PlaybackControlsBar(
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    accentColor = accentColor,
                    secondaryAccent = secondaryColor,
                    showingLyrics = showingLyrics,
                    showViewToggle = true,
                    onSeek = onSeek,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onToggleView = onToggleView,
                    onOpenStyleSheet = onOpenStyleSheet,
                )
            }
        }
    }
}

@Composable
private fun EmptyPlayerState(
    onImportAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "匯入你的音樂開始播放",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "選取本機音訊後，可再搭配 .ttml 歌詞檔案顯示逐字動態掃光、注音（Ruby）與翻譯。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onImportAudio,
            modifier = Modifier.testTag("empty_player_import_audio_button"),
        ) {
            Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("匯入本機音訊")
        }
    }
}

@Composable
private fun CompactTrackHeader(
    track: TrackItem,
    rubyCount: Int,
    accentColor: Color,
    onCoverClick: () -> Unit,
    onInspectClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onCoverClick)
                .testTag("compact_cover_thumbnail"),
        ) {
            TrackCoverImage(track = track, contentDescription = "切換至封面視圖")
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (rubyCount > 0) {
                    Text(
                        text = "RUBY $rubyCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        IconButton(
            onClick = onInspectClick,
            modifier = Modifier.testTag("inspect_ttml_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = "檢視或編輯 TTML 歌詞",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun TrackMetadataHeader(
    track: TrackItem,
    rubyCount: Int,
    accentColor: Color,
    onOpenTtmlInspector: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (rubyCount > 0) {
                    Text(
                        text = "$rubyCount 注音",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        IconButton(
            onClick = onOpenTtmlInspector,
            modifier = Modifier.testTag("cover_inspect_ttml_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = "檢視或貼上 TTML 歌詞",
                tint = accentColor,
            )
        }
    }
}
