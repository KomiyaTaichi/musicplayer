package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.StylePreferencesRepository
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
import com.example.model.RubyPosition
import com.example.model.TtmlDocument
import com.example.model.shouldShowAgentLabelAt
import kotlinx.coroutines.flow.StateFlow

private const val KTV_PRELOAD_GAP_MS = 6_000L
private const val KTV_INTRO_PRELOAD_MS = 6_000L
private const val KTV_LONG_GAP_THRESHOLD_MS = 5_500L
private const val KTV_TAIL_HOLD_MS = 1_800L
private const val KTV_ENDING_HOLD_MS = 4_500L
private const val KTV_COUNTDOWN_WINDOW_MS = 3_200L
private const val KTV_COUNTDOWN_DOT_COUNT = 4

internal data class KaraokeClassicSlotState(
    val topLineIndex: Int = -1,
    val bottomLineIndex: Int = -1,
    val primaryLineIndex: Int = -1,
    val countdownTargetIndex: Int = -1,
    val countdownRemainingMs: Long = 0L,
    val isLineTimedMode: Boolean = false,
)

/**
 * Pure dual-buffer KTV slot scheduler that strictly alternates word-timed lines:
 * even indices -> Top-Left slot, odd indices -> Bottom-Right slot,
 * completely independent of TTML artist/chorus alignment metadata.
 */
internal fun computeKaraokeClassicSlots(
    lines: List<LyricLine>,
    adjustedPosMs: Long,
): KaraokeClassicSlotState {
    if (lines.isEmpty()) return KaraokeClassicSlotState()

    val activeIdx = lines.indexOfFirst { adjustedPosMs in it.startMs..it.endMs }
        .takeIf { it >= 0 }
        ?: -1

    val prevIdx = lines.indexOfLast { it.endMs < adjustedPosMs }
    val nextIdx = lines.indexOfFirst { it.startMs > adjustedPosMs }

    val relevantLine = when {
        activeIdx >= 0 -> lines[activeIdx]
        nextIdx >= 0 && (prevIdx < 0 || adjustedPosMs - lines[prevIdx].endMs > KTV_TAIL_HOLD_MS) -> lines[nextIdx]
        prevIdx >= 0 -> lines[prevIdx]
        else -> lines.first()
    }
    val lineTimedMode = !relevantLine.hasWordTiming

    // Line-timed lyrics render strictly centered
    if (lineTimedMode) {
        val currentIdx = when {
            activeIdx >= 0 -> activeIdx
            prevIdx >= 0 -> {
                val gapToNext = if (nextIdx >= 0) lines[nextIdx].startMs - lines[prevIdx].endMs else Long.MAX_VALUE
                if (gapToNext >= KTV_LONG_GAP_THRESHOLD_MS && adjustedPosMs - lines[prevIdx].endMs > KTV_TAIL_HOLD_MS) {
                    if (nextIdx >= 0 && lines[nextIdx].startMs - adjustedPosMs <= KTV_INTRO_PRELOAD_MS) nextIdx else -1
                } else {
                    prevIdx
                }
            }
            nextIdx == 0 && lines[0].startMs - adjustedPosMs <= KTV_INTRO_PRELOAD_MS -> 0
            else -> -1
        }
        val nextPreviewIdx = if (currentIdx >= 0 && currentIdx + 1 < lines.size &&
            lines[currentIdx + 1].startMs - lines[currentIdx].endMs < KTV_PRELOAD_GAP_MS
        ) {
            currentIdx + 1
        } else {
            -1
        }
        return KaraokeClassicSlotState(
            topLineIndex = currentIdx,
            bottomLineIndex = nextPreviewIdx,
            primaryLineIndex = activeIdx,
            isLineTimedMode = true,
        )
    }

    // Word-timed classic KTV dual-line alternating stage
    if (activeIdx >= 0) {
        val currentLine = lines[activeIdx]
        val nextCand = activeIdx + 1
        val preloadNext = nextCand < lines.size &&
            lines[nextCand].startMs - currentLine.endMs < KTV_PRELOAD_GAP_MS
        val topIdx: Int
        val bottomIdx: Int
        if (activeIdx % 2 == 0) {
            topIdx = activeIdx
            bottomIdx = if (preloadNext) nextCand else -1
        } else {
            bottomIdx = activeIdx
            topIdx = if (preloadNext) nextCand else -1
        }
        return KaraokeClassicSlotState(
            topLineIndex = topIdx,
            bottomLineIndex = bottomIdx,
            primaryLineIndex = activeIdx,
            isLineTimedMode = false,
        )
    }

    // Intro before first line
    if (prevIdx < 0 && nextIdx == 0) {
        val firstLine = lines[0]
        val timeToStart = firstLine.startMs - adjustedPosMs
        if (timeToStart > KTV_INTRO_PRELOAD_MS) {
            return KaraokeClassicSlotState(isLineTimedMode = false)
        }
        val preloadSecond = lines.size > 1 && lines[1].startMs - firstLine.endMs < KTV_PRELOAD_GAP_MS
        return KaraokeClassicSlotState(
            topLineIndex = 0,
            bottomLineIndex = if (preloadSecond) 1 else -1,
            primaryLineIndex = -1,
            countdownTargetIndex = if (timeToStart in 1L..KTV_COUNTDOWN_WINDOW_MS) 0 else -1,
            countdownRemainingMs = timeToStart.coerceAtLeast(0L),
            isLineTimedMode = false,
        )
    }

    // After last line
    if (nextIdx < 0 && prevIdx >= 0) {
        val lastLine = lines[prevIdx]
        if (adjustedPosMs - lastLine.endMs > KTV_ENDING_HOLD_MS) {
            return KaraokeClassicSlotState(isLineTimedMode = false)
        }
        return KaraokeClassicSlotState(
            topLineIndex = if (prevIdx % 2 == 0) prevIdx else -1,
            bottomLineIndex = if (prevIdx % 2 == 1) prevIdx else -1,
            primaryLineIndex = prevIdx,
            isLineTimedMode = false,
        )
    }

    // Between lines (short breath or long instrumental break)
    if (prevIdx >= 0 && nextIdx >= 0) {
        val prevLine = lines[prevIdx]
        val nextLine = lines[nextIdx]
        val gapMs = nextLine.startMs - prevLine.endMs
        val timeToNext = nextLine.startMs - adjustedPosMs

        if (gapMs >= KTV_LONG_GAP_THRESHOLD_MS) {
            if (adjustedPosMs - prevLine.endMs <= KTV_TAIL_HOLD_MS) {
                return KaraokeClassicSlotState(
                    topLineIndex = if (prevIdx % 2 == 0) prevIdx else -1,
                    bottomLineIndex = if (prevIdx % 2 == 1) prevIdx else -1,
                    primaryLineIndex = prevIdx,
                    isLineTimedMode = false,
                )
            }
            if (timeToNext <= KTV_INTRO_PRELOAD_MS) {
                val preloadFollowing = nextIdx + 1 < lines.size &&
                    lines[nextIdx + 1].startMs - nextLine.endMs < KTV_PRELOAD_GAP_MS
                val topIdx = when {
                    nextIdx % 2 == 0 -> nextIdx
                    preloadFollowing -> nextIdx + 1
                    else -> -1
                }
                val bottomIdx = when {
                    nextIdx % 2 == 1 -> nextIdx
                    preloadFollowing -> nextIdx + 1
                    else -> -1
                }
                return KaraokeClassicSlotState(
                    topLineIndex = topIdx,
                    bottomLineIndex = bottomIdx,
                    primaryLineIndex = -1,
                    countdownTargetIndex = if (timeToNext in 1L..KTV_COUNTDOWN_WINDOW_MS) nextIdx else -1,
                    countdownRemainingMs = timeToNext.coerceAtLeast(0L),
                    isLineTimedMode = false,
                )
            }
            return KaraokeClassicSlotState(isLineTimedMode = false)
        }

        // Normal short gap: keep just-sung line + next line in opposite parity slots
        val topIdx = if (prevIdx % 2 == 0) prevIdx else nextIdx
        val bottomIdx = if (prevIdx % 2 == 1) prevIdx else nextIdx
        return KaraokeClassicSlotState(
            topLineIndex = topIdx,
            bottomLineIndex = bottomIdx,
            primaryLineIndex = prevIdx,
            countdownTargetIndex = if (gapMs >= 2_800L && timeToNext in 1L..KTV_COUNTDOWN_WINDOW_MS) nextIdx else -1,
            countdownRemainingMs = timeToNext.coerceAtLeast(0L),
            isLineTimedMode = false,
        )
    }

    return KaraokeClassicSlotState(isLineTimedMode = false)
}

@Composable
fun MvKaraokeClassicStage(
    document: TtmlDocument,
    positionMsFlow: StateFlow<Long>,
    lyricOffsetMs: Long,
    rubyPosition: RubyPosition,
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    mvFontSizeSp: Float,
    mvTranslationFontSizeSp: Float,
    mvFontWeight: Int,
    mvRubySpacingDp: Float,
    followCoverColor: Boolean,
    palette: LyricThemePalette,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val rawPos by positionMsFlow.collectAsStateWithLifecycle()
    val adjustedPos = (rawPos + lyricOffsetMs).coerceAtLeast(0L)

    val lines = document.lines
    val slotState = remember(lines, adjustedPos) {
        computeKaraokeClassicSlots(lines, adjustedPos)
    }

    val heroFontSp = mvFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
    )
    val clampedTranslationSp = mvTranslationFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
    )
    val baseWeight = remember(mvFontWeight) { FontWeight(mvFontWeight.coerceIn(400, 900)) }
    val rubyWeight = remember(mvFontWeight) {
        FontWeight((mvFontWeight.coerceIn(400, 900) - 100).coerceIn(400, 800))
    }

    // Authentic DAM/JOYSOUND glossy blue wipe by default; cover-derived sheen when toggled on
    val fillBrush = remember(followCoverColor, palette.activeStart, palette.activeEnd) {
        if (followCoverColor) {
            val top = lerp(palette.activeStart, Color.White, 0.28f)
            val mid = palette.activeStart
            val bottom = lerp(palette.activeEnd, Color.Black, 0.14f)
            Brush.verticalGradient(listOf(top, mid, bottom))
        } else {
            Brush.verticalGradient(
                listOf(
                    Color(0xFF7BE8FF),
                    Color(0xFF1A8CFF),
                    Color(0xFF005BD4),
                )
            )
        }
    }
    val cueDotColor = remember(followCoverColor, palette.activeStart) {
        if (followCoverColor) lerp(palette.activeStart, Color.White, 0.22f) else Color(0xFF42C4FF)
    }

    val bottomClearance = if (controlsVisible) 84.dp else 30.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = bottomClearance)
            .testTag("mv_karaoke_classic_stage"),
    ) {
        val stageMaxHeight = maxHeight
        val isCompactStage = stageMaxHeight < 300.dp

        if (slotState.isLineTimedMode) {
            // Line-timed lyrics: centered classic karaoke display
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isCompactStage) 6.dp else 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactStage) 10.dp else 16.dp),
            ) {
                val activeLineIdx = slotState.topLineIndex
                AnimatedContent(
                    targetState = activeLineIdx,
                    transitionSpec = {
                        fadeIn(tween(240, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(180, easing = FastOutSlowInEasing))
                    },
                    label = "ktv_centered_active_line",
                ) { idx ->
                    val line = lines.getOrNull(idx)
                    if (line != null) {
                        KaraokeClassicLineBlock(
                            line = line,
                            lineIndex = idx,
                            allLines = lines,
                            adjustedPosMs = adjustedPos,
                            isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                            isLineTimedCentered = true,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            showRuby = showRuby,
                            showTranslation = showTranslation,
                            showAgentLabel = showAgentLabel,
                            rubyPosition = rubyPosition,
                            heroFontSp = heroFontSp,
                            translationFontSp = clampedTranslationSp,
                            rubySpacingDp = mvRubySpacingDp,
                            baseWeight = baseWeight,
                            rubyWeight = rubyWeight,
                            fillBrush = fillBrush,
                            showCountdownDots = false,
                            countdownRemainingMs = 0L,
                            cueDotColor = cueDotColor,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }

                val nextIdx = slotState.bottomLineIndex
                AnimatedVisibility(
                    visible = nextIdx in lines.indices,
                    enter = fadeIn(tween(260)),
                    exit = fadeOut(tween(180)),
                ) {
                    val nextLine = lines.getOrNull(nextIdx)
                    if (nextLine != null) {
                        KaraokeClassicLineBlock(
                            line = nextLine,
                            lineIndex = nextIdx,
                            allLines = lines,
                            adjustedPosMs = adjustedPos,
                            isActiveSlot = false,
                            isLineTimedCentered = true,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            showRuby = showRuby,
                            showTranslation = showTranslation,
                            showAgentLabel = showAgentLabel,
                            rubyPosition = rubyPosition,
                            heroFontSp = heroFontSp * 0.72f,
                            translationFontSp = clampedTranslationSp * 0.78f,
                            rubySpacingDp = mvRubySpacingDp,
                            baseWeight = baseWeight,
                            rubyWeight = rubyWeight,
                            fillBrush = fillBrush,
                            showCountdownDots = false,
                            countdownRemainingMs = 0L,
                            cueDotColor = cueDotColor,
                            previewAlpha = 0.76f,
                        )
                    }
                }
            }
        } else {
            // Word-timed lyrics: authentic KTV two-slot alternating Top-Left / Bottom-Right layout
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isCompactStage) 4.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (isCompactStage) 12.dp else 22.dp),
            ) {
                // Slot 0: ALWAYS Left-aligned (even indices)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    AnimatedContent(
                        targetState = slotState.topLineIndex,
                        transitionSpec = {
                            fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(180, easing = FastOutSlowInEasing))
                        },
                        label = "ktv_top_left_slot",
                    ) { idx ->
                        val line = lines.getOrNull(idx)
                        if (line != null) {
                            KaraokeClassicLineBlock(
                                line = line,
                                lineIndex = idx,
                                allLines = lines,
                                adjustedPosMs = adjustedPos,
                                isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                                isLineTimedCentered = false,
                                horizontalAlignment = Alignment.Start,
                                showRuby = showRuby,
                                showTranslation = showTranslation,
                                showAgentLabel = showAgentLabel,
                                rubyPosition = rubyPosition,
                                heroFontSp = heroFontSp,
                                translationFontSp = clampedTranslationSp,
                                rubySpacingDp = mvRubySpacingDp,
                                baseWeight = baseWeight,
                                rubyWeight = rubyWeight,
                                fillBrush = fillBrush,
                                showCountdownDots = slotState.countdownTargetIndex == idx,
                                countdownRemainingMs = if (slotState.countdownTargetIndex == idx) slotState.countdownRemainingMs else 0L,
                                cueDotColor = cueDotColor,
                            )
                        } else {
                            Spacer(modifier = Modifier.height(1.dp))
                        }
                    }
                }

                // Slot 1: ALWAYS Right-aligned (odd indices)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    AnimatedContent(
                        targetState = slotState.bottomLineIndex,
                        transitionSpec = {
                            fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(180, easing = FastOutSlowInEasing))
                        },
                        label = "ktv_bottom_right_slot",
                    ) { idx ->
                        val line = lines.getOrNull(idx)
                        if (line != null) {
                            KaraokeClassicLineBlock(
                                line = line,
                                lineIndex = idx,
                                allLines = lines,
                                adjustedPosMs = adjustedPos,
                                isActiveSlot = idx == slotState.primaryLineIndex || adjustedPos >= line.startMs,
                                isLineTimedCentered = false,
                                horizontalAlignment = Alignment.End,
                                showRuby = showRuby,
                                showTranslation = showTranslation,
                                showAgentLabel = showAgentLabel,
                                rubyPosition = rubyPosition,
                                heroFontSp = heroFontSp,
                                translationFontSp = clampedTranslationSp,
                                rubySpacingDp = mvRubySpacingDp,
                                baseWeight = baseWeight,
                                rubyWeight = rubyWeight,
                                fillBrush = fillBrush,
                                showCountdownDots = slotState.countdownTargetIndex == idx,
                                countdownRemainingMs = if (slotState.countdownTargetIndex == idx) slotState.countdownRemainingMs else 0L,
                                cueDotColor = cueDotColor,
                            )
                        } else {
                            Spacer(modifier = Modifier.height(1.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KaraokeClassicLineBlock(
    line: LyricLine,
    lineIndex: Int,
    allLines: List<LyricLine>,
    adjustedPosMs: Long,
    isActiveSlot: Boolean,
    isLineTimedCentered: Boolean,
    horizontalAlignment: Alignment.Horizontal,
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    rubyPosition: RubyPosition,
    heroFontSp: Float,
    translationFontSp: Float,
    rubySpacingDp: Float,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    fillBrush: Brush,
    showCountdownDots: Boolean,
    countdownRemainingMs: Long,
    cueDotColor: Color,
    previewAlpha: Float = 1f,
) {
    val density = LocalDensity.current
    val lengthScale = remember(line.plainText) {
        computeMvLineLengthScale(line.plainText)
    }
    val effectiveBaseSp = (heroFontSp * 0.90f * lengthScale).coerceIn(18f, 128f)
    val baseFontSize = effectiveBaseSp.sp
    val rubyFontSize = (effectiveBaseSp * 0.38f).coerceIn(10f, 44f).sp
    val baseStrokeWidthPx = remember(density, effectiveBaseSp) {
        with(density) { (effectiveBaseSp * 0.145f).dp.toPx() }.coerceIn(4.5f, 16f)
    }
    val rubyStrokeWidthPx = remember(baseStrokeWidthPx) {
        (baseStrokeWidthPx * 0.56f).coerceIn(2.6f, 9f)
    }
    val scaledRubySpacing = remember(rubySpacingDp, effectiveBaseSp) {
        LyricVisualStyle.computeScaledRubySpacingDp(
            rubySpacingDp = rubySpacingDp,
            effectiveFontSizeSp = effectiveBaseSp,
        ).dp
    }
    val lineHasRuby = showRuby && line.segments.any { it.hasRuby }

    val lineProgress = remember(line.startMs, line.endMs, adjustedPosMs) {
        val dur = (line.endMs - line.startMs).coerceAtLeast(1L)
        ((adjustedPosMs - line.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }

    val agentLabel = line.agentLabel?.takeIf {
        showAgentLabel && shouldShowAgentLabelAt(allLines, lineIndex)
    }
    val translation = line.distinctTranslation?.takeIf { showTranslation && it.isNotBlank() }

    Column(
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (showCountdownDots && countdownRemainingMs > 0L) {
            KaraokeCountdownDots(
                remainingMs = countdownRemainingMs,
                dotColor = cueDotColor,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }

        if (agentLabel != null) {
            Text(
                text = agentLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (effectiveBaseSp * 0.30f).coerceIn(11f, 20f).sp,
                ),
                color = Color.White.copy(alpha = 0.92f * previewAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x990A0E18))
                    .border(0.75.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        if (isLineTimedCentered) {
            val activeTintProgress = if (isActiveSlot) 1f else 0f
            KaraokeCenteredLineContent(
                line = line,
                showRuby = showRuby,
                lineHasRuby = lineHasRuby,
                rubyPosition = rubyPosition,
                rubySpacingDp = scaledRubySpacing,
                baseFontSize = baseFontSize,
                rubyFontSize = rubyFontSize,
                baseWeight = baseWeight,
                rubyWeight = rubyWeight,
                baseStrokeWidthPx = baseStrokeWidthPx,
                rubyStrokeWidthPx = rubyStrokeWidthPx,
                fillBrush = fillBrush,
                wipeProgress = if (isActiveSlot && previewAlpha >= 0.99f) lineProgress.coerceAtLeast(activeTintProgress * 0.0f) else 0f,
                previewAlpha = previewAlpha,
            )
        } else {
            SpacePreferredWrapLayout(
                horizontalAlignment = horizontalAlignment,
                rowSpacing = 4.dp,
                alignTop = lineHasRuby && rubyPosition == RubyPosition.UNDER,
                modifier = Modifier.fillMaxWidth(),
            ) {
                line.segments.forEach { segment ->
                    if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                        Text(
                            text = segment.text,
                            fontSize = baseFontSize,
                            color = Color.Transparent,
                            modifier = Modifier.breakSpace(true),
                        )
                    } else {
                        val segDur = (segment.endMs - segment.startMs).coerceAtLeast(1L)
                        val segProgress = when {
                            adjustedPosMs <= segment.startMs -> 0f
                            adjustedPosMs >= segment.endMs -> 1f
                            else -> ((adjustedPosMs - segment.startMs).toFloat() / segDur.toFloat()).coerceIn(0f, 1f)
                        }
                        KaraokeWordAtom(
                            text = segment.text,
                            ruby = segment.ruby,
                            rubyPosition = rubyPosition,
                            rubySpacing = scaledRubySpacing,
                            showRubySlot = lineHasRuby,
                            showRubyText = showRuby,
                            progress = segProgress,
                            baseFontSize = baseFontSize,
                            rubyFontSize = rubyFontSize,
                            baseWeight = baseWeight,
                            rubyWeight = rubyWeight,
                            baseStrokeWidthPx = baseStrokeWidthPx,
                            rubyStrokeWidthPx = rubyStrokeWidthPx,
                            fillBrush = fillBrush,
                            previewAlpha = previewAlpha,
                        )
                    }
                }
            }
        }

        if (translation != null) {
            val transSp = (translationFontSp * 0.62f * lengthScale.coerceAtLeast(0.82f)).coerceIn(13f, 84f)
            val transStrokePx = remember(density, transSp) {
                with(density) { (transSp * 0.16f).dp.toPx() }.coerceIn(3f, 10f)
            }
            KaraokeTranslationText(
                text = translation,
                fontSize = transSp.sp,
                strokeWidthPx = transStrokePx,
                textAlign = when (horizontalAlignment) {
                    Alignment.Start -> TextAlign.Start
                    Alignment.End -> TextAlign.End
                    else -> TextAlign.Center
                },
                alpha = previewAlpha,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun KaraokeCenteredLineContent(
    line: LyricLine,
    showRuby: Boolean,
    lineHasRuby: Boolean,
    rubyPosition: RubyPosition,
    rubySpacingDp: androidx.compose.ui.unit.Dp,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    baseStrokeWidthPx: Float,
    rubyStrokeWidthPx: Float,
    fillBrush: Brush,
    wipeProgress: Float,
    previewAlpha: Float,
) {
    val activeFillProgress = wipeProgress.coerceIn(0f, 1f)
    if (lineHasRuby) {
        SpacePreferredWrapLayout(
            horizontalAlignment = Alignment.CenterHorizontally,
            rowSpacing = 4.dp,
            alignTop = rubyPosition == RubyPosition.UNDER,
            modifier = Modifier.fillMaxWidth(),
        ) {
            line.segments.forEach { segment ->
                if (segment.isWhitespace || isBreakSpaceText(segment.text)) {
                    Text(
                        text = segment.text,
                        fontSize = baseFontSize,
                        color = Color.Transparent,
                        modifier = Modifier.breakSpace(true),
                    )
                } else {
                    KaraokeWordAtom(
                        text = segment.text,
                        ruby = segment.ruby,
                        rubyPosition = rubyPosition,
                        rubySpacing = rubySpacingDp,
                        showRubySlot = true,
                        showRubyText = showRuby,
                        progress = if (activeFillProgress > 0.001f) 1f else 0f,
                        baseFontSize = baseFontSize,
                        rubyFontSize = rubyFontSize,
                        baseWeight = baseWeight,
                        rubyWeight = rubyWeight,
                        baseStrokeWidthPx = baseStrokeWidthPx,
                        rubyStrokeWidthPx = rubyStrokeWidthPx,
                        fillBrush = fillBrush,
                        previewAlpha = previewAlpha,
                    )
                }
            }
        }
    } else {
        KaraokeStrokedWipeText(
            text = line.plainText,
            progress = if (activeFillProgress > 0.001f) 1f else 0f,
            fontSize = baseFontSize,
            lineHeight = (baseFontSize.value * 1.24f).sp,
            fontWeight = baseWeight,
            strokeWidthPx = baseStrokeWidthPx,
            fillBrush = fillBrush,
            textAlign = TextAlign.Center,
            maxLines = 2,
            softWrap = true,
            letterSpacing = 0.2.sp,
            alpha = previewAlpha,
        )
    }
}

@Composable
private fun KaraokeWordAtom(
    text: String,
    ruby: String?,
    rubyPosition: RubyPosition,
    rubySpacing: androidx.compose.ui.unit.Dp,
    showRubySlot: Boolean,
    showRubyText: Boolean,
    progress: Float,
    baseFontSize: TextUnit,
    rubyFontSize: TextUnit,
    baseWeight: FontWeight,
    rubyWeight: FontWeight,
    baseStrokeWidthPx: Float,
    rubyStrokeWidthPx: Float,
    fillBrush: Brush,
    previewAlpha: Float,
) {
    val safeRuby = ruby
    val hasVisibleRuby = showRubyText && !safeRuby.isNullOrBlank()
    val baseLineHeight = (baseFontSize.value * 1.18f).sp
    val rubyLineHeight = (rubyFontSize.value * 1.32f).sp

    val baseComposable: @Composable () -> Unit = {
        KaraokeStrokedWipeText(
            text = text,
            progress = progress,
            fontSize = baseFontSize,
            lineHeight = baseLineHeight,
            fontWeight = baseWeight,
            strokeWidthPx = baseStrokeWidthPx,
            fillBrush = fillBrush,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            letterSpacing = if (hasVisibleRuby) 0.sp else 0.2.sp,
            alpha = previewAlpha,
            modifier = Modifier.padding(horizontal = 1.dp),
        )
    }

    val rubyComposable: @Composable () -> Unit = {
        if (showRubySlot) {
            if (!hasVisibleRuby || safeRuby == null) {
                Text(
                    text = " ",
                    style = TextStyle(
                        fontFamily = FontFamily.Default,
                        color = Color.Transparent,
                        fontSize = rubyFontSize,
                        lineHeight = rubyLineHeight,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 1.dp),
                )
            } else {
                val keepSingle = safeRuby.length <= 10
                KaraokeStrokedWipeText(
                    text = safeRuby,
                    progress = progress,
                    fontSize = rubyFontSize,
                    lineHeight = rubyLineHeight,
                    fontWeight = rubyWeight,
                    strokeWidthPx = rubyStrokeWidthPx,
                    fillBrush = fillBrush,
                    textAlign = TextAlign.Center,
                    maxLines = if (keepSingle) 1 else 2,
                    softWrap = !keepSingle,
                    letterSpacing = 0.sp,
                    alpha = previewAlpha,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showRubySlot) Arrangement.spacedBy(rubySpacing) else Arrangement.Top,
        modifier = Modifier.padding(horizontal = if (hasVisibleRuby) 2.dp else 0.dp),
    ) {
        if (rubyPosition == RubyPosition.UNDER) {
            baseComposable()
            rubyComposable()
        } else {
            rubyComposable()
            baseComposable()
        }
    }
}

@Composable
private fun KaraokeStrokedWipeText(
    text: String,
    progress: Float,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    strokeWidthPx: Float,
    fillBrush: Brush,
    textAlign: TextAlign,
    maxLines: Int,
    softWrap: Boolean,
    letterSpacing: TextUnit,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val lineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    }
    val unsungOuterColor = Color(0xFF0A0F1B).copy(alpha = 0.96f * alpha)
    val unsungFillColor = Color.White.copy(alpha = alpha)
    val sungOuterColor = Color(0xFF071226).copy(alpha = 0.92f * alpha)
    val sungWhiteStrokeColor = Color.White.copy(alpha = alpha)
    val dropShadow = remember(alpha) {
        Shadow(
            color = Color.Black.copy(alpha = 0.62f * alpha),
            offset = Offset(0f, 3f),
            blurRadius = 6f,
        )
    }
    val unsungStrokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    val sungOuterStrokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx * 1.24f,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    val sungWhiteStrokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx * 0.88f,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }

    val clampedProgress = progress.coerceIn(0f, 1f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Base unsung layer: thick dark contour stroke + crisp white fill
        Text(
            text = text,
            style = TextStyle(
                fontFamily = FontFamily.Default,
                color = unsungOuterColor,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                letterSpacing = letterSpacing,
                drawStyle = unsungStrokeStyle,
                shadow = dropShadow,
                platformStyle = platformStyle,
                lineHeightStyle = lineHeightStyle,
            ),
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = TextOverflow.Visible,
        )
        Text(
            text = text,
            style = TextStyle(
                fontFamily = FontFamily.Default,
                color = unsungFillColor,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                letterSpacing = letterSpacing,
                platformStyle = platformStyle,
                lineHeightStyle = lineHeightStyle,
            ),
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = TextOverflow.Visible,
        )

        // Sung wipe layer: clipped strictly left-to-right at exact syllable progress
        if (clampedProgress > 0.001f) {
            val clipModifier = if (clampedProgress >= 0.999f) {
                Modifier
            } else {
                Modifier.drawWithContent {
                    clipRect(right = size.width * clampedProgress) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
            Box(modifier = clipModifier, contentAlignment = Alignment.Center) {
                Text(
                    text = text,
                    style = TextStyle(
                        fontFamily = FontFamily.Default,
                        color = sungOuterColor,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = fontWeight,
                        letterSpacing = letterSpacing,
                        drawStyle = sungOuterStrokeStyle,
                        platformStyle = platformStyle,
                        lineHeightStyle = lineHeightStyle,
                    ),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
                Text(
                    text = text,
                    style = TextStyle(
                        fontFamily = FontFamily.Default,
                        color = sungWhiteStrokeColor,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = fontWeight,
                        letterSpacing = letterSpacing,
                        drawStyle = sungWhiteStrokeStyle,
                        platformStyle = platformStyle,
                        lineHeightStyle = lineHeightStyle,
                    ),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
                Text(
                    text = text,
                    style = TextStyle(
                        fontFamily = FontFamily.Default,
                        brush = fillBrush,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = fontWeight,
                        letterSpacing = letterSpacing,
                        alpha = alpha,
                        platformStyle = platformStyle,
                        lineHeightStyle = lineHeightStyle,
                    ),
                    textAlign = textAlign,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = TextOverflow.Visible,
                )
            }
        }
    }
}

@Composable
private fun KaraokeTranslationText(
    text: String,
    fontSize: TextUnit,
    strokeWidthPx: Float,
    textAlign: TextAlign,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val strokeStyle = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx,
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    }
    Box(modifier = modifier) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = FontFamily.Default,
                color = Color(0xFF0A0F1B).copy(alpha = 0.90f * alpha),
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.28f).sp,
                fontWeight = FontWeight.SemiBold,
                drawStyle = strokeStyle,
                platformStyle = platformStyle,
            ),
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = text,
            style = TextStyle(
                fontFamily = FontFamily.Default,
                color = Color(0xFFF3F6FF).copy(alpha = 0.96f * alpha),
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.28f).sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = platformStyle,
            ),
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KaraokeCountdownDots(
    remainingMs: Long,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    val activeDots = ((remainingMs.toFloat() / KTV_COUNTDOWN_WINDOW_MS.toFloat()) * KTV_COUNTDOWN_DOT_COUNT)
        .let { kotlin.math.ceil(it).toInt() }
        .coerceIn(0, KTV_COUNTDOWN_DOT_COUNT)

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.testTag("mv_karaoke_countdown_dots"),
    ) {
        for (i in 0 until KTV_COUNTDOWN_DOT_COUNT) {
            val isLit = i < activeDots
            Canvas(modifier = Modifier.size(12.dp)) {
                val radius = size.minDimension / 2f
                drawCircle(
                    color = Color(0xFF071022).copy(alpha = if (isLit) 0.95f else 0.35f),
                    radius = radius,
                )
                drawCircle(
                    color = Color.White.copy(alpha = if (isLit) 0.96f else 0.28f),
                    radius = radius * 0.80f,
                )
                if (isLit) {
                    drawCircle(
                        color = dotColor,
                        radius = radius * 0.56f,
                    )
                }
            }
        }
    }
}
