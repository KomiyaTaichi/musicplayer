package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.LyricAlignment
import com.example.model.LyricGap
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.TtmlDocument
import com.example.model.applyArtistAlternatingAlignment
import com.example.model.shouldShowAgentLabelAt
import com.example.ui.theme.JetBrainsMono
import kotlin.math.abs
import kotlinx.coroutines.delay

private const val USER_SCROLL_RETURN_DELAY_MS = 5_000L
private const val LYRIC_TRANSITION_DURATION_MS = 420
private const val COUNTDOWN_ENTER_DURATION_MS = 650
private const val COUNTDOWN_EXIT_DURATION_MS = 540
private const val COUNTDOWN_DOT_CYCLE_MS = 2800
private const val COUNTDOWN_DOT_FADE_MS = 700
private val LyricTransitionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val GentleCountdownEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

/**
 * Full-screen or compact multi-line dynamic lyrics stage featuring:
 * - Soft vertical edge fade mask (transparent background inheriting player aura)
 * - Simultaneous multi-line highlighting for overlapping timestamps
 * - Topmost active line anchored ~2 lyric-line spacings below the track header
 * - Animated countdown dots & timer aligned with the upcoming line for 5s+ lyric blanks
 * - Tap any line to seek instantly (or toggle view in compact cover mode)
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
    compactMode: Boolean = false,
    showEmptyState: Boolean = true,
    showEmptyImportButton: Boolean = true,
    onTapLineOverride: ((Long) -> Unit)? = null,
) {
    if (document == null || document.lines.isEmpty()) {
        if (showEmptyState) {
            EmptyLyricsState(
                onOpenImporter = onOpenImporter,
                showImportAction = showEmptyImportButton,
                modifier = modifier,
            )
        } else {
            Spacer(modifier = modifier.fillMaxSize())
        }
        return
    }

    val effectiveConfig = styleConfig
    val alignedLines = remember(document.lines, document.metadata.primaryAgentId) {
        applyArtistAlternatingAlignment(document.lines, document.metadata.primaryAgentId)
    }
    val hasMultipleSoloArtists = remember(alignedLines) {
        var firstAgent: String? = null
        var multi = false
        for (l in alignedLines) {
            if (l.isCentered || l.isCredit) continue
            val agent = l.agentId?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (firstAgent == null) {
                firstAgent = agent
            } else if (agent != firstAgent) {
                multi = true
                break
            }
        }
        multi
    }

    val adjustedPositionMs = (positionMs + effectiveConfig.lyricOffsetMs).coerceAtLeast(0L)
    val docHasWordTiming = remember(document) { document.hasWordTiming }
    val activeGap = remember(document, adjustedPositionMs) {
        document.findActiveGap(adjustedPositionMs)
    }
    val activeIndices = remember(document, adjustedPositionMs, activeGap) {
        if (activeGap != null) emptyList() else document.findActiveLineIndices(adjustedPositionMs)
    }
    val activeIndexSet = remember(activeIndices) { activeIndices.toSet() }
    val fallbackIndex = remember(document, adjustedPositionMs, activeGap) {
        if (activeGap != null) -1 else document.findActiveLineIndex(adjustedPositionMs)
    }
    val topmostActiveIndex = activeIndices.minOrNull() ?: fallbackIndex
    val scrollAnchorIndex = activeGap?.nextLineIndex ?: topmostActiveIndex
    val readyAnchorIndex = scrollAnchorIndex.coerceAtLeast(0)

    val listState = rememberLazyListState()
    val palette = resolvedPalette ?: LyricStylePresets.byId(effectiveConfig.preset)
    val density = LocalDensity.current

    var lastPositionedDocument by remember { mutableStateOf<TtmlDocument?>(null) }
    var isUserScrolling by remember { mutableStateOf(false) }
    var isDraggingNow by remember { mutableStateOf(false) }
    var autoReturnToken by remember { mutableIntStateOf(0) }

        LaunchedEffect(listState.interactionSource) {
            listState.interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is DragInteraction.Start -> {
                        isDraggingNow = true
                        isUserScrolling = true
                    }
                    is DragInteraction.Stop, is DragInteraction.Cancel -> {
                        isDraggingNow = false
                        autoReturnToken++
                    }
                }
            }
        }

        LaunchedEffect(isUserScrolling, isDraggingNow, listState.isScrollInProgress, autoReturnToken) {
            if (isUserScrolling && !isDraggingNow && !listState.isScrollInProgress) {
                delay(USER_SCROLL_RETURN_DELAY_MS)
                isUserScrolling = false
            }
        }

        val estimatedLineHeightDp = effectiveConfig.fontSizeSp * 1.35f +
            (if (effectiveConfig.showRuby) {
                effectiveConfig.fontSizeSp * effectiveConfig.rubySizeRatio * 1.2f +
                    com.example.model.LyricVisualStyle.computeScaledRubySpacingDp(
                        rubySpacingDp = effectiveConfig.rubySpacingDp,
                        effectiveFontSizeSp = effectiveConfig.fontSizeSp,
                    )
            } else 0f) +
            (if (effectiveConfig.showTranslation) effectiveConfig.translationFontSizeSp * 1.38f else 0f) +
            effectiveConfig.lineSpacingDp

        val activeContentHeightDp = (estimatedLineHeightDp - effectiveConfig.lineSpacingDp)
            .coerceAtLeast(24f) +
            (if (alignedLines.getOrNull(readyAnchorIndex)?.backgroundSegments?.isNotEmpty() == true) {
                effectiveConfig.fontSizeSp * effectiveConfig.harmonyScale.coerceIn(0.35f, 1f) * 1.3f + 6f
            } else {
                0f
            })

        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            // Always pin the active line (or topmost simultaneous line) at the exact same vertical position
            // from the very first line (index 0) through the very last line of the song.
            val positionFraction = effectiveConfig.activeLinePositionFraction.coerceIn(
                com.example.model.LyricVisualStyle.MIN_ACTIVE_LINE_POS,
                com.example.model.LyricVisualStyle.MAX_ACTIVE_LINE_POS,
            )
            val targetOffsetDp = computeAnchorOffsetDp(
                viewportHeightDp = maxHeight.value,
                positionFraction = positionFraction,
                compactMode = compactMode,
                estimatedActiveLineHeightDp = activeContentHeightDp,
            ).dp
            val compactMaxLineHeightDp = if (compactMode) {
                ((maxHeight.value - targetOffsetDp.value) * 0.88f).coerceAtLeast(72f)
            } else {
                null
            }

            LaunchedEffect(document, readyAnchorIndex, targetOffsetDp, compactMode, isUserScrolling) {
                if (lastPositionedDocument != document) {
                    lastPositionedDocument = document
                    isUserScrolling = false
                    listState.scrollToItem(
                        index = readyAnchorIndex,
                        scrollOffset = 0,
                    )
                    return@LaunchedEffect
                }
                if (isUserScrolling) return@LaunchedEffect

                val initialItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == readyAnchorIndex }
                if (initialItem != null) {
                    val startOffset = initialItem.offset.toFloat()
                    if (abs(startOffset) > 2f) {
                        // Track live item offset each frame while converging so collapsing/expanding
                        // harmony sections above the anchor line never cause upward overshoot or clipping.
                        val startTimeNanos = withFrameNanos { it }
                        val durationNanos = 480_000_000L
                        while (true) {
                            val nowNanos = withFrameNanos { it }
                            val rawT = ((nowNanos - startTimeNanos).toFloat() / durationNanos.toFloat())
                                .coerceIn(0f, 1f)
                            val eased = LyricTransitionEasing.transform(rawT)
                            val liveItem = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == readyAnchorIndex } ?: break
                            val liveOffset = liveItem.offset.toFloat()
                            val targetRemaining = startOffset * (1f - eased)
                            val step = liveOffset - targetRemaining
                            if (abs(step) > 0.5f) {
                                listState.scrollBy(step)
                            }
                            if (rawT >= 1f) break
                        }
                    }
                } else {
                    listState.animateScrollToItem(
                        index = readyAnchorIndex,
                        scrollOffset = 0,
                    )
                }

                // Keep the active line pinned if any item above finishes resizing (e.g., harmony
                // exit collapse or live font-size changes) after the transition completes.
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == readyAnchorIndex }
                        ?.offset
                }.collect { liveOffset ->
                    if (liveOffset != null && abs(liveOffset) > 2 && !listState.isScrollInProgress) {
                        val canScrollInDir = (liveOffset > 0 && listState.canScrollForward) ||
                            (liveOffset < 0 && listState.canScrollBackward)
                        if (canScrollInDir) {
                            listState.scrollBy(liveOffset.toFloat())
                        }
                    }
                }
            }

        val topPadding = targetOffsetDp
        val bottomPadding = if (compactMode) {
            (maxHeight - targetOffsetDp).coerceAtLeast(48.dp)
        } else {
            (maxHeight - targetOffsetDp).coerceAtLeast(240.dp)
        }
        val sidePadding = if (compactMode) 24.dp else 20.dp

        val lineFloatSpec = remember {
            tween<Float>(
                durationMillis = LYRIC_TRANSITION_DURATION_MS,
                easing = LyricTransitionEasing,
            )
        }
        val blurAnimSpec = remember {
            tween<androidx.compose.ui.unit.Dp>(
                durationMillis = LYRIC_TRANSITION_DURATION_MS,
                easing = LyricTransitionEasing,
            )
        }
        val liftOffsetPx = remember(density) { with(density) { 8.dp.toPx() } }

        val lineGapDp = effectiveConfig.lineSpacingDp.dp

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding, start = sidePadding, end = sidePadding),
            verticalArrangement = Arrangement.spacedBy(lineGapDp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithCache {
                    val fadeBrush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        (if (compactMode) 0.04f else 0.06f) to Color.Black,
                        (if (compactMode) 0.96f else 0.86f) to Color.Black,
                        1.0f to Color.Transparent,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                    }
                }
                .testTag(if (compactMode) "cover_multiline_lyrics_list" else "dynamic_lyrics_list"),
        ) {
        itemsIndexed(
            items = alignedLines,
            key = { idx, line -> "${idx}_${line.startMs}" },
        ) { index, line ->
            val showGapCountdownHere = activeGap?.nextLineIndex == index
            val isBeforeGapCountdown = activeGap?.nextLineIndex == index + 1
            val isUpcomingReadyLine = showGapCountdownHere || (activeGap == null && topmostActiveIndex < 0 && index == 0)
            val isActive = activeGap == null && (index in activeIndexSet || (activeIndexSet.isEmpty() && index == fallbackIndex))
            val isPast = if (activeGap != null) {
                index < activeGap.nextLineIndex
            } else {
                topmostActiveIndex >= 0 && index < topmostActiveIndex && !isActive
            }
            val referenceIndex = activeGap?.nextLineIndex ?: topmostActiveIndex
            val distance = when {
                isActive -> 0
                referenceIndex >= 0 -> abs(index - referenceIndex)
                else -> index
            }

            val prevPart = if (index > 0) alignedLines[index - 1].songPart else null
            val showSongPartHeader = effectiveConfig.showSongPart &&
                !line.songPart.isNullOrBlank() &&
                line.songPart != prevPart

            val targetScale = when {
                isActive -> 1.0f
                isUpcomingReadyLine || isBeforeGapCountdown -> 0.94f
                distance == 1 -> if (compactMode) 0.94f else 0.92f
                else -> if (compactMode) 0.90f else 0.87f
            }
            val scale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = lineFloatSpec,
                label = "line_scale",
            )
            val targetTransformOriginY = when {
                isBeforeGapCountdown -> 1f
                showGapCountdownHere -> 0f
                else -> 0.5f
            }
            val transformOriginY by animateFloatAsState(
                targetValue = targetTransformOriginY,
                animationSpec = lineFloatSpec,
                label = "line_origin_y",
            )

            val targetAlpha = when {
                isActive -> 1.0f
                isUpcomingReadyLine -> 0.72f
                distance == 1 -> if (compactMode) 0.56f else 0.62f
                distance == 2 -> if (compactMode) 0.36f else 0.42f
                else -> 0.28f
            }
            val alpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = lineFloatSpec,
                label = "line_alpha",
            )

            val canBlur = effectiveConfig.blurInactiveLines && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val targetBlurRadius = if (canBlur && !isUserScrolling && !isActive && !isUpcomingReadyLine) {
                (distance.coerceAtMost(3) * 1.15f).dp
            } else {
                0.dp
            }
            val animatedBlurRadius by animateDpAsState(
                targetValue = targetBlurRadius,
                animationSpec = blurAnimSpec,
                label = "line_blur",
            )
            val blurRadius = if (canBlur && !isUserScrolling) animatedBlurRadius else 0.dp

            val targetTranslationY = if (isUpcomingReadyLine && !showGapCountdownHere) liftOffsetPx else 0f
            val lineTranslationY by animateFloatAsState(
                targetValue = targetTranslationY,
                animationSpec = lineFloatSpec,
                label = "line_translation_y",
            )

            val lineForceArtistAlign = hasMultipleSoloArtists && !line.isCredit
            val pivotX = when {
                line.isCentered -> 0.5f
                line.isRightAligned -> 1f
                lineForceArtistAlign -> 0f
                effectiveConfig.alignment == LyricAlignment.CENTER -> 0.5f
                else -> 0f
            }
            val lineColumnAlign = when {
                line.isCentered -> Alignment.CenterHorizontally
                line.isRightAligned -> Alignment.End
                lineForceArtistAlign -> Alignment.Start
                effectiveConfig.alignment == LyricAlignment.CENTER -> Alignment.CenterHorizontally
                else -> Alignment.Start
            }

            var rememberedGap by remember { mutableStateOf<LyricGap?>(null) }
            if (showGapCountdownHere && activeGap != null) {
                rememberedGap = activeGap
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = showGapCountdownHere && activeGap != null,
                    enter = fadeIn(tween(COUNTDOWN_ENTER_DURATION_MS, easing = GentleCountdownEasing)) +
                        expandVertically(
                            animationSpec = tween(COUNTDOWN_ENTER_DURATION_MS, easing = GentleCountdownEasing),
                            expandFrom = Alignment.Top,
                        ),
                    exit = fadeOut(tween(COUNTDOWN_EXIT_DURATION_MS, easing = GentleCountdownEasing)) +
                        shrinkVertically(
                            animationSpec = tween(COUNTDOWN_EXIT_DURATION_MS, easing = GentleCountdownEasing),
                            shrinkTowards = Alignment.Top,
                        ),
                ) {
                    val gapToRender = if (showGapCountdownHere && activeGap != null) activeGap else rememberedGap
                    gapToRender?.let { gap ->
                        LyricGapCountdownRow(
                            gap = gap,
                            positionMs = adjustedPositionMs,
                            accentColor = palette.activeStart,
                            alignment = when {
                                line.isCentered -> LyricAlignment.CENTER
                                lineForceArtistAlign -> LyricAlignment.START
                                else -> effectiveConfig.alignment
                            },
                            alignEnd = !line.isCentered && line.isRightAligned,
                            onSkipToNextLine = {
                                isUserScrolling = false
                                onSeekToLine(gap.endMs)
                            },
                            modifier = Modifier.padding(bottom = lineGapDp),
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
                            this.translationY = lineTranslationY
                            transformOrigin = TransformOrigin(pivotX, transformOriginY)
                        }
                        .then(
                            if (blurRadius >= 0.25.dp) {
                                Modifier.blur(blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                            } else {
                                Modifier
                            }
                        )
                        .clickable {
                            isUserScrolling = false
                            val handler = onTapLineOverride ?: onSeekToLine
                            handler(line.startMs)
                        }
                        .padding(horizontal = if (compactMode) 10.dp else 8.dp, vertical = if (compactMode) 10.dp else 8.dp)
                        .testTag(if (compactMode) "cover_lyric_line_$index" else "lyric_line_$index"),
                    horizontalAlignment = lineColumnAlign,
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
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = com.example.ui.theme.LocalLyricFontFamily.current ?: MaterialTheme.typography.labelSmall.fontFamily,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                ),
                                color = palette.activeStart,
                            )
                        }
                    }

                    val vocalistLabel = line.agentLabel?.takeIf { it.isNotBlank() }
                    if (effectiveConfig.showAgentLabel && vocalistLabel != null && shouldShowAgentLabelAt(alignedLines, index)) {
                        Text(
                            text = vocalistLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = com.example.ui.theme.LocalLyricFontFamily.current ?: MaterialTheme.typography.labelSmall.fontFamily,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            ),
                            color = palette.activeStart.copy(alpha = if (isActive) 0.82f else 0.56f),
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .testTag(if (compactMode) "cover_lyric_agent_label_$index" else "lyric_agent_label_$index"),
                        )
                    }

                    val linePositionMs = if (isActive) adjustedPositionMs else 0L
                    RubyLyricLineContent(
                        line = line,
                        positionMs = linePositionMs,
                        isActive = isActive,
                        isPast = isPast,
                        styleConfig = effectiveConfig,
                        palette = palette,
                        forceArtistAlternating = lineForceArtistAlign,
                        forceWordSweep = docHasWordTiming,
                        maxLineHeightDp = compactMaxLineHeightDp,
                    )
                }
            }
        }
    }
    }
}

/**
 * Computes the anchor top offset (in dp) for the active lyric line.
 * In compact Mini Lyrics mode, gently shifts the anchor upward when the viewport is short
 * relative to the active line height so big fonts, translations, and harmonies stay visible.
 */
internal fun computeAnchorOffsetDp(
    viewportHeightDp: Float,
    positionFraction: Float,
    compactMode: Boolean,
    estimatedActiveLineHeightDp: Float,
    minTopDp: Float = 12f,
): Float {
    val safeViewport = viewportHeightDp.coerceAtLeast(minTopDp)
    val requestedOffset = (safeViewport * positionFraction).coerceAtLeast(minTopDp)
    if (!compactMode) return requestedOffset
    val minCompactTop = (safeViewport * 0.05f).coerceAtLeast(10f)
    val maxFitTop = (safeViewport * 0.90f - estimatedActiveLineHeightDp).coerceAtLeast(minCompactTop)
    return minOf(requestedOffset, maxFitTop).coerceAtLeast(minCompactTop)
}

@Composable
internal fun LyricGapCountdownRow(
    gap: LyricGap,
    positionMs: Long,
    accentColor: Color,
    alignment: LyricAlignment,
    onSkipToNextLine: () -> Unit,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
) {
    val remainingSec = gap.remainingSeconds(positionMs)
    val arrangement = when {
        alignEnd -> Arrangement.End
        alignment == LyricAlignment.CENTER -> Arrangement.Center
        else -> Arrangement.Start
    }
    val infiniteTransition = rememberInfiniteTransition(label = "countdown_dots")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = COUNTDOWN_DOT_CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "countdown_dot_phase",
    )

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
                val isDotVisible = remainingSec > (dotIdx + 1)
                val dotPresence by animateFloatAsState(
                    targetValue = if (isDotVisible) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = COUNTDOWN_DOT_FADE_MS,
                        easing = FastOutSlowInEasing,
                    ),
                    label = "countdown_dot_presence_$dotIdx",
                )
                val dotPhase = (phase + dotIdx * 0.14f) % 1f
                val wave = (kotlin.math.cos(dotPhase * 2.0 * Math.PI).toFloat() + 1f) * 0.5f
                val pulseScale = 0.86f + 0.14f * wave
                val pulseAlpha = 0.62f + 0.34f * wave
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .graphicsLayer {
                            val combinedScale = pulseScale * (0.6f + 0.4f * dotPresence)
                            scaleX = combinedScale
                            scaleY = combinedScale
                            alpha = pulseAlpha * dotPresence
                        }
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
            AnimatedContent(
                targetState = remainingSec,
                transitionSpec = {
                    (fadeIn(tween(340, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(260, easing = FastOutSlowInEasing)))
                        .using(SizeTransform(clip = false))
                },
                label = "countdown_seconds_fade",
            ) { seconds ->
                Text(
                    text = "${seconds}s",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                    color = accentColor,
                )
            }
        }
    }
}

@Composable
private fun EmptyLyricsState(
    onOpenImporter: () -> Unit,
    showImportAction: Boolean = true,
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
            text = stringResource(R.string.lyrics_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (showImportAction) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.lyrics_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onOpenImporter,
                modifier = Modifier.testTag("empty_import_ttml_button"),
            ) {
                Text(stringResource(R.string.action_import_ttml))
            }
        }
    }
}
