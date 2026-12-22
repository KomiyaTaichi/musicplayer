package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.ui.components.DynamicLyricsView
import com.example.ui.components.HeroCoverStage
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
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenStyleSheet: () -> Unit,
    onOpenTtmlInspector: () -> Unit,
    onPickCover: () -> Unit,
    onImportAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (track == null) {
        EmptyPlayerState(
            onImportAudio = onImportAudio,
            modifier = modifier,
        )
        return
    }

    val palette = LyricStylePresets.byId(styleConfig.preset)
    val accentColor = palette.activeStart
    val secondaryColor = palette.activeEnd
    val activeIdx = document?.findActiveLineIndex((positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L)) ?: -1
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
                        onPickCover = onPickCover,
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
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight(),
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 12.dp, bottom = 12.dp),
            ) {
                if (showingLyrics) {
                    CompactTrackHeader(
                        track = track,
                        rubyCount = document?.totalRubyAnnotations ?: 0,
                        accentColor = accentColor,
                        onCoverClick = onToggleView,
                        onInspectClick = onOpenTtmlInspector,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                AnimatedContent(
                    targetState = showingLyrics,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith
                            (fadeOut() + scaleOut(targetScale = 0.96f))
                    },
                    label = "stage_mode_switch",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) { inLyricsMode ->
                    if (inLyricsMode) {
                        DynamicLyricsView(
                            document = document,
                            positionMs = positionMs,
                            styleConfig = styleConfig,
                            onSeekToLine = onSeek,
                            onOpenImporter = onOpenTtmlInspector,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            HeroCoverStage(
                                track = track,
                                isPlaying = isPlaying,
                                onPickCover = onPickCover,
                                onTapCover = onToggleView,
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            TrackMetadataHeader(
                                track = track,
                                rubyCount = document?.totalRubyAnnotations ?: 0,
                                accentColor = accentColor,
                                onOpenTtmlInspector = onOpenTtmlInspector,
                            )

                            if (activeLine != null) {
                                Spacer(modifier = Modifier.height(16.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.05f))
                                        .clickable(onClick = onToggleView)
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    RubyLyricLineContent(
                                        line = activeLine,
                                        positionMs = (positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L),
                                        isActive = true,
                                        isPast = false,
                                        styleConfig = styleConfig.copy(
                                            fontSizeSp = styleConfig.fontSizeSp.coerceAtMost(21f),
                                        ),
                                        palette = palette,
                                    )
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
