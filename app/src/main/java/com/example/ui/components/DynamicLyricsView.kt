package com.example.ui.components

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.TtmlDocument
import kotlin.math.abs

/**
 * Full-screen dynamic lyrics stage featuring:
 * - Soft vertical edge fade mask
 * - Smooth spring-animated auto-scrolling to center the active line
 * - Depth hierarchy (scale, opacity, optional blur on inactive lines on Android 12+)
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
) {
    if (document == null || document.lines.isEmpty()) {
        EmptyLyricsState(
            onOpenImporter = onOpenImporter,
            modifier = modifier,
        )
        return
    }

    val adjustedPositionMs = (positionMs + styleConfig.lyricOffsetMs).coerceAtLeast(0L)
    val activeIndex = document.findActiveLineIndex(adjustedPositionMs)
    val listState = rememberLazyListState()
    val palette = LyricStylePresets.byId(styleConfig.preset)

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(
                index = activeIndex,
                scrollOffset = -180,
            )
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
            val isActive = index == activeIndex
            val isPast = activeIndex >= 0 && index < activeIndex
            val distance = if (activeIndex >= 0) abs(index - activeIndex) else index

            val prevPart = if (index > 0) document.lines[index - 1].songPart else null
            val showSongPartHeader = !line.songPart.isNullOrBlank() && line.songPart != prevPart

            val targetScale = when {
                isActive -> 1.0f
                distance == 1 -> 0.92f
                else -> 0.87f
            }
            val scale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                label = "line_scale",
            )

            val targetAlpha = when {
                isActive -> 1.0f
                distance == 1 -> 0.62f
                distance == 2 -> 0.42f
                else -> 0.28f
            }
            val alpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                label = "line_alpha",
            )

            val blurRadius = if (styleConfig.blurInactiveLines && !isActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (distance.coerceAtMost(3) * 1.15f).dp
            } else {
                0.dp
            }

            val pivotX = when {
                line.isRightAligned -> 1f
                styleConfig.alignment == LyricAlignment.CENTER -> 0.5f
                else -> 0f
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
            text = "尚未載入 TTML 歌詞",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "匯入 .ttml 檔案或貼上含注音（Ruby）的 XML 歌詞，即可體驗逐字動態渲染。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onOpenImporter,
            modifier = Modifier.testTag("empty_import_ttml_button"),
        ) {
            Text("匯入 TTML 歌詞")
        }
    }
}
