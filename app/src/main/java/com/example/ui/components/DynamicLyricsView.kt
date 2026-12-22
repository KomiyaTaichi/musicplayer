package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.LyricAlignment
import com.example.model.LyricGap
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.TtmlDocument
import com.example.ui.theme.JetBrainsMono
import kotlin.math.abs

/**
 * Full-screen dynamic lyrics stage featuring:
 * - Soft vertical edge fade mask
 * - Smooth spring-animated auto-scrolling to center the active line
 * - Depth hierarchy (scale, opacity, optional blur on inactive lines on Android 12+)
 * - Animated countdown dots & timer for 5s+ lyric blanks (intro / interlude)
 * - Song section badges (`Verse`, `Chorus`)
 * - Tap any line to seek instantly
 */
@Composable
fun DynamicLyricsView(
    document: TtmlDocument?,
    positionMs: Long,
    styleConfig: LyricStyleConfig,
    onSeekToLine: (Long) -> Unit,
    onOpenImporter: () -> Unit,
    modifier: Modifier = Modifier,
    resolvedPalette: LyricThemePalette? = null,
) {
    if (document == null || document.lines.isEmpty()) {
        EmptyLyricsState(
            onOpenImporter = onOpenImporter,
            modifier = modifier,
        )
        return
    }

    val adjustedPositionMs = (positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L)
    val activeGap = document.findActiveGap(adjustedPositionMs)
    val activeIndex = if (activeGap != null) -1 else document.findActiveLineIndex(adjustedPositionMs)
    val scrollAnchorIndex = activeGap?.nextLineIndex ?: activeIndex
    val listState = rememberLazyListState()
    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)

    val fluidScrollEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    LaunchedEffect(scrollAnchorIndex) {
        if (scrollAnchorIndex >= 0) {
            val targetOffsetPx = -180
            val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == scrollAnchorIndex }
            if (visibleItem != null) {
                val delta = (visibleItem.offset - targetOffsetPx).toFloat()
                if (abs(delta) > 4f) {
                    listState.animateScrollBy(
                        value = delta,
                        animationSpec = tween(durationMillis = 640, easing = fluidScrollEasing),
                    )
                }
            } else {
                listState.animateScrollToItem(
                    index = scrollAnchorIndex,
                    scrollOffset = targetOffsetPx,
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 84.dp, bottom = 140.dp, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(styleConfig.lineSpacingDp.dp),
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.10f to Color.Black,
                        0.86f to Color.Black,
                        1.0f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .testTag("dynamic_lyrics_list"),
    ) {
        itemsIndexed(
            items = document.lines,
            key = { idx, line -> "${idx}_${line.startMs}" },
        ) { index, line ->
            val showGapCountdownHere = activeGap?.nextLineIndex == index
            val isActive = activeGap == null && index == activeIndex
            val isPast = if (activeGap != null) index < activeGap.nextLineIndex else (activeIndex >= 0 && index < activeIndex)
            val referenceIndex = activeGap?.nextLineIndex ?: activeIndex
            val distance = if (referenceIndex >= 0) abs(index - referenceIndex) else index

            val prevPart = if (index > 0) document.lines[index - 1].songPart else null
            val showSongPartHeader = !line.songPart.isNullOrBlank() && line.songPart != prevPart

            val targetScale = when {
                isActive -> 1.0f
                showGapCountdownHere -> 0.94f
                distance == 1 -> 0.92f
                else -> 0.87f
            }
            val scale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessLow),
                label = "line_scale",
            )

            val targetAlpha = when {
                isActive -> 1.0f
                showGapCountdownHere -> 0.72f
                distance == 1 -> 0.62f
                distance == 2 -> 0.42f
                else -> 0.28f
            }
            val alpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                label = "line_alpha",
            )

            val targetBlurRadius = if (styleConfig.blurInactiveLines && !isActive && !showGapCountdownHere && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (distance.coerceAtMost(3) * 1.15f).dp
            } else {
                0.dp
            }
            val blurRadius by animateDpAsState(
                targetValue = targetBlurRadius,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                label = "line_blur",
            )

            val pivotX = when {
                line.isRightAligned -> 1f
                styleConfig.alignment == LyricAlignment.CENTER -> 0.5f
                else -> 0f
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = showGapCountdownHere && activeGap != null,
                    enter = fadeIn(tween(340, easing = FastOutSlowInEasing)) + expandVertically(tween(380, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) + shrinkVertically(tween(260, easing = FastOutSlowInEasing)),
                ) {
                    activeGap?.let { gap ->
                        LyricGapCountdownRow(
                            gap = gap,
                            positionMs = adjustedPositionMs,
                            accentColor = palette.activeStart,
                            alignment = styleConfig.alignment,
                            onSkipToNextLine = { onSeekToLine(gap.endMs) },
                            modifier = Modifier.padding(bottom = 14.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            this.scaleX = scale
                            this.scaleY = scale
                            this.alpha = alpha
                            transformOrigin = TransformOrigin(pivotX, 0.5f)
                        }
                        .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSeekToLine(line.startMs) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("lyric_line_$index"),
                ) {
                    if (showSongPartHeader) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.activeStart.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = line.songPart.orEmpty().uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.activeStart,
                            )
                        }
                    }

                    RubyLyricLineContent(
                        line = line,
                        positionMs = adjustedPositionMs,
                        isActive = isActive,
                        isPast = isPast,
                        styleConfig = styleConfig,
                        palette = palette,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LyricGapCountdownRow(
    gap: LyricGap,
    positionMs: Long,
    accentColor: Color,
    alignment: LyricAlignment,
    onSkipToNextLine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = gap.progress(positionMs)
    val remainingSec = gap.remainingSeconds(positionMs)
    val arrangement = if (alignment == LyricAlignment.CENTER) Arrangement.Center else Arrangement.Start

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSkipToNextLine)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("lyric_gap_countdown"),
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(3) { dotIdx ->
                val segStart = dotIdx / 3f
                val segFill = ((progress - segStart) * 3f).coerceIn(0f, 1f)
                val dotAlpha = 0.25f + 0.75f * segFill
                Box(
                    modifier = Modifier
                        .size((9f + segFill * 2f).dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = dotAlpha)),
                )
            }
            Text(
                text = "${remainingSec}s",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                color = accentColor,
            )
        }
    }
}

@Composable
private fun EmptyLyricsState(
    onOpenImporter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Lyrics,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "尚未載入歌詞",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "匯入音訊時會自動讀取內嵌歌詞，或手動匯入 .ttml / .elrc / .lrc 檔案即可體驗逐字動態渲染。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onOpenImporter,
            modifier = Modifier.testTag("empty_import_ttml_button"),
        ) {
            Text("匯入歌詞")
        }
    }
}
