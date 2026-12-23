package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.LyricGap
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.parser.TtmlTimeParser
import com.example.ui.components.AmbientAuraBackground
import com.example.ui.components.MvKineticLyricLine
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.computeMvOverlapScale
import com.example.ui.components.softenMvTint
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.JetBrainsMono
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private const val MV_DOUBLE_BACK_EXIT_MS = 2_000L
private const val MV_PARTICLE_CYCLE_NANOS = 24_000_000_000.0
private const val MV_CONTROLS_FADE_IN_MS = 320
private const val MV_CONTROLS_FADE_OUT_MS = 420
private val MvStageEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private data class MvBokehParticle(
    val baseX: Float,
    val baseY: Float,
    val radiusDp: Float,
    val driftX: Float,
    val driftY: Float,
    val speedMul: Float,
    val phaseOffset: Float,
    val alpha: Float,
    val useSecondary: Boolean,
)

private val MvStageParticles = List(14) { i ->
    val seed = (i * 73 + 19) % 100
    MvBokehParticle(
        baseX = ((i * 37 + 11) % 94 + 3) / 100f,
        baseY = ((i * 53 + 23) % 88 + 6) / 100f,
        radiusDp = 4f + (seed % 12),
        driftX = 0.025f + (seed % 5) * 0.006f,
        driftY = 0.03f + ((i * 17) % 6) * 0.007f,
        speedMul = 0.45f + (seed % 7) * 0.10f,
        phaseOffset = (i * 0.92f),
        alpha = 0.035f + (seed % 8) * 0.008f,
        useSecondary = i % 3 == 0,
    )
}

/**
 * Fullscreen landscape live-subtitle MV stage entered by long-pressing the queue button.
 * - Forces sensor landscape & immersive hidden system bars while keeping the screen on.
 * - Double-tap Back within 2 seconds exits back to the normal player.
 * - Displays only the currently active line(s) (original, optional ruby, optional translation);
 *   overlapping/duet lines shrink automatically and share the stage simultaneously.
 * - Houses frosted playback controls + MV-specific settings in the bottom-right corner.
 */
@Composable
fun MvSubtitleScreen(
    track: TrackItem,
    document: TtmlDocument?,
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricOffsetMs: Long,
    rubyPosition: RubyPosition,
    palette: LyricThemePalette,
    glowIntensity: Float,
    showRuby: Boolean,
    showTranslation: Boolean,
    controlsAlwaysVisible: Boolean,
    controlsTimeoutSec: Int,
    onToggleShowRuby: (Boolean) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleControlsAlwaysVisible: (Boolean) -> Unit,
    onUpdateControlsTimeoutSec: (Int) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val exitHint = stringResource(R.string.mv_exit_double_back_hint)

    // Lock to sensor landscape, hide system bars, keep screen awake, and restore cleanly on exit
    DisposableEffect(context, view) {
        val activity = context as? Activity
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevKeepScreenOn = view.keepScreenOn

        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller?.let {
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsetsCompat.Type.systemBars())
        }
        view.keepScreenOn = true

        onDispose {
            view.keepScreenOn = prevKeepScreenOn
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = previousOrientation
        }
    }

    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var showSettingsPanel by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (showSettingsPanel) {
            showSettingsPanel = false
            return@BackHandler
        }
        val now = SystemClock.uptimeMillis()
        if (lastBackPressMs > 0L && now - lastBackPressMs <= MV_DOUBLE_BACK_EXIT_MS) {
            onExit()
        } else {
            lastBackPressMs = now
            onShowMessage(exitHint)
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var interactionToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(controlsAlwaysVisible, controlsTimeoutSec, showSettingsPanel, isSeeking, interactionToken) {
        if (controlsAlwaysVisible || showSettingsPanel || isSeeking) {
            controlsVisible = true
            return@LaunchedEffect
        }
        controlsVisible = true
        delay(controlsTimeoutSec.coerceIn(3, 10) * 1000L)
        controlsVisible = false
    }

    val auraPrimary = remember(palette.activeStart) {
        CoverPaletteExtractor.dimFallbackColor(palette.activeStart, maxValue = 0.40f)
    }
    val auraSecondary = remember(palette.activeEnd) {
        CoverPaletteExtractor.dimFallbackColor(palette.activeEnd, maxValue = 0.34f)
    }
    val auraTertiary = remember(palette.glowColor) {
        CoverPaletteExtractor.dimFallbackColor(palette.glowColor, maxValue = 0.30f)
    }
    val mvAccent = remember(palette.activeStart) {
        softenMvTint(palette.activeStart, whiteMix = 0.56f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF05060A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (showSettingsPanel) {
                    showSettingsPanel = false
                } else if (!controlsAlwaysVisible) {
                    if (controlsVisible) {
                        controlsVisible = false
                    } else {
                        controlsVisible = true
                        interactionToken++
                    }
                }
            }
            .testTag("mv_subtitle_fullscreen_root"),
    ) {
        // Subtle blurred album art backdrop for per-song MV mood (Android 12+)
        if (!track.coverUri.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            TrackCoverImage(
                track = track,
                contentDescription = "",
                contentScale = ContentScale.Crop,
                allowOriginalSize = false,
                thumbnailSizeDp = 256.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.22f }
                    .blur(48.dp),
            )
        }

        // Cinema-grade fluid ambient aura
        AmbientAuraBackground(
            primaryAccent = auraPrimary,
            secondaryAccent = auraSecondary,
            tertiaryAccent = auraTertiary,
            glowIntensity = (glowIntensity * 1.25f).coerceIn(0.65f, 1.85f),
            isPlaying = isPlaying,
            dimForDarkMode = true,
            modifier = Modifier.fillMaxSize(),
        )

        // Soft film-dust motes + calm stage vignette behind subtitles
        MvStageAtmosphereOverlay(
            primaryColor = mvAccent,
            secondaryColor = softenMvTint(palette.activeEnd, whiteMix = 0.62f),
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize(),
        )

        // Deep cinema edge vignette for crystal-clear subtitle legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.68f to Color(0x28030408),
                        1.0f to Color(0xAA030408),
                    )
                ),
        )

        // Live lyric stage (collects positionMs locally so parent stays untouched at 30fps)
        MvLiveLyricStage(
            document = document,
            positionMsFlow = positionMsFlow,
            lyricOffsetMs = lyricOffsetMs,
            rubyPosition = rubyPosition,
            showRuby = showRuby,
            showTranslation = showTranslation,
            palette = palette,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 28.dp, vertical = 10.dp),
        )

        // Minimal top-left track badge (fades in/out in sync with controls)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(MV_CONTROLS_FADE_IN_MS, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(MV_CONTROLS_FADE_OUT_MS, easing = FastOutSlowInEasing)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(start = 20.dp, top = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x660B0F1A))
                    .padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp)
                    .widthIn(max = 320.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape),
                ) {
                    TrackCoverImage(
                        track = track,
                        contentDescription = stringResource(R.string.cd_album_cover),
                        contentScale = ContentScale.Crop,
                        thumbnailSizeDp = 64.dp,
                    )
                }
                Column {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (track.artist.isNotBlank()) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Scrim to close the floating MV settings panel when tapping outside
        if (showSettingsPanel) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { showSettingsPanel = false },
            )
        }

        // Floating MV-mode settings card above bottom-right playback controls
        AnimatedVisibility(
            visible = showSettingsPanel,
            enter = fadeIn(tween(200)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = tween(220, easing = MvStageEase),
            ) + slideInVertically(tween(220, easing = MvStageEase)) { it / 6 },
            exit = fadeOut(tween(160)) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(160),
            ) + slideOutVertically(tween(160)) { it / 8 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(end = 20.dp, bottom = 82.dp),
        ) {
            MvSettingsCard(
                showRuby = showRuby,
                showTranslation = showTranslation,
                controlsAlwaysVisible = controlsAlwaysVisible,
                controlsTimeoutSec = controlsTimeoutSec,
                accentColor = mvAccent,
                onToggleShowRuby = onToggleShowRuby,
                onToggleShowTranslation = onToggleShowTranslation,
                onToggleControlsAlwaysVisible = {
                    onToggleControlsAlwaysVisible(it)
                    interactionToken++
                },
                onUpdateControlsTimeoutSec = {
                    onUpdateControlsTimeoutSec(it)
                    interactionToken++
                },
            )
        }

        // Bottom bar: interactive progress bar (left) + playback controls capsule (right) fading in/out together
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(MV_CONTROLS_FADE_IN_MS, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(MV_CONTROLS_FADE_OUT_MS, easing = FastOutSlowInEasing)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MvProgressBarCapsule(
                    positionMsFlow = positionMsFlow,
                    durationMs = durationMs,
                    accentColor = mvAccent,
                    onSeekStart = {
                        isSeeking = true
                        interactionToken++
                    },
                    onSeekFinished = { targetMs ->
                        isSeeking = false
                        interactionToken++
                        onSeek(targetMs)
                    },
                    modifier = Modifier.weight(1f),
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xA60E121D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.testTag("mv_playback_controls_capsule"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        IconButton(
                            onClick = {
                                interactionToken++
                                onPrevious()
                            },
                            modifier = Modifier.testTag("mv_prev_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous_track),
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(mvAccent.copy(alpha = 0.18f))
                                .clickable {
                                    interactionToken++
                                    onPlayPause()
                                }
                                .testTag("mv_play_pause_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
                                tint = mvAccent,
                                modifier = Modifier.size(28.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionToken++
                                onNext()
                            },
                            modifier = Modifier.testTag("mv_next_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_track),
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionToken++
                                showSettingsPanel = !showSettingsPanel
                            },
                            modifier = Modifier.testTag("mv_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_mv_settings),
                                tint = if (showSettingsPanel) mvAccent else Color.White.copy(alpha = 0.84f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MvProgressBarCapsule(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    accentColor: Color,
    onSeekStart: () -> Unit,
    onSeekFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val livePos by positionMsFlow.collectAsStateWithLifecycle()
    val safeDuration = durationMs.coerceAtLeast(1000L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val sliderValue = if (isDragging) {
        dragFraction
    } else {
        (livePos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val displayMs = if (isDragging) (dragFraction * safeDuration).toLong() else livePos

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0x9E0E121D),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shadowElevation = 8.dp,
        modifier = modifier.testTag("mv_progress_bar_capsule"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = TtmlTimeParser.formatTimestamp(displayMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
            )

            Slider(
                value = sliderValue,
                onValueChange = { fraction ->
                    if (!isDragging) {
                        isDragging = true
                        onSeekStart()
                    }
                    dragFraction = fraction
                },
                onValueChangeFinished = {
                    val targetMs = (dragFraction * safeDuration).toLong()
                    isDragging = false
                    onSeekFinished(targetMs)
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("mv_seek_slider"),
            )

            Text(
                text = TtmlTimeParser.formatTimestamp(safeDuration),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MvLiveLyricStage(
    document: TtmlDocument?,
    positionMsFlow: StateFlow<Long>,
    lyricOffsetMs: Long,
    rubyPosition: RubyPosition,
    showRuby: Boolean,
    showTranslation: Boolean,
    palette: LyricThemePalette,
    modifier: Modifier = Modifier,
) {
    if (document == null || document.lines.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = null,
                    tint = palette.activeStart.copy(alpha = 0.65f),
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = stringResource(R.string.mv_no_lyrics),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }
        return
    }

    val rawPos by positionMsFlow.collectAsStateWithLifecycle()
    val adjustedPos = (rawPos + lyricOffsetMs).coerceAtLeast(0L)

    val activeGap = remember(document, adjustedPos) {
        document.findActiveGap(adjustedPos)
    }
    val activeIndices = remember(document, adjustedPos, activeGap) {
        if (activeGap != null) emptyList() else document.findActiveLineIndices(adjustedPos)
    }
    val fallbackIndex = remember(document, adjustedPos, activeGap, activeIndices) {
        if (activeGap == null && activeIndices.isEmpty()) {
            document.findActiveLineIndex(adjustedPos)
        } else {
            -1
        }
    }

    val isHoldingLastLine = activeGap == null && activeIndices.isEmpty() && fallbackIndex >= 0
    val displayLines: List<LyricLine> = remember(document, activeIndices, fallbackIndex) {
        when {
            activeIndices.isNotEmpty() -> activeIndices.mapNotNull { document.lines.getOrNull(it) }
            fallbackIndex >= 0 -> listOfNotNull(document.lines.getOrNull(fallbackIndex))
            else -> emptyList()
        }
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val heroFontSp = remember(maxHeight, maxWidth) {
            minOf(maxHeight.value * 0.135f, maxWidth.value * 0.068f).coerceIn(30f, 52f)
        }

        if (activeGap != null) {
            MvInterludeCountdown(
                gap = activeGap,
                positionMs = adjustedPos,
                palette = palette,
            )
        } else if (displayLines.isNotEmpty()) {
            val overlapScale = computeMvOverlapScale(displayLines.size)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(durationMillis = 340, easing = MvStageEase))
                    .padding(horizontal = 8.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (displayLines.size > 1) 18.dp else 0.dp),
            ) {
                displayLines.forEachIndexed { idx, line ->
                    key("${line.index}_${line.startMs}") {
                        val enterState = remember {
                            MutableTransitionState(false).apply { targetState = true }
                        }
                        AnimatedVisibility(
                            visibleState = enterState,
                            enter = fadeIn(tween(420, easing = MvStageEase)) +
                                slideInVertically(tween(460, easing = MvStageEase)) { it / 7 },
                            exit = fadeOut(tween(300, easing = MvStageEase)) +
                                slideOutVertically(tween(320, easing = MvStageEase)) { -it / 9 },
                        ) {
                            MvKineticLyricLine(
                                line = line,
                                positionMs = adjustedPos,
                                baseFontSizeSp = heroFontSp,
                                overlapScale = overlapScale,
                                showRuby = showRuby,
                                showTranslation = showTranslation,
                                palette = palette,
                                isFadingBetweenLines = isHoldingLastLine,
                                isSecondaryOverlap = displayLines.size > 1 && (idx > 0 || line.isBackground),
                                rubyPosition = rubyPosition,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MvInterludeCountdown(
    gap: LyricGap,
    positionMs: Long,
    palette: LyricThemePalette,
) {
    val remainingSec = gap.remainingSeconds(positionMs)
    val infiniteTransition = rememberInfiniteTransition(label = "mv_countdown_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mv_countdown_phase",
    )

    val dotColor = remember(palette.activeStart) {
        softenMvTint(palette.activeStart, whiteMix = 0.65f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x400C101A))
            .padding(horizontal = 22.dp, vertical = 11.dp),
    ) {
        repeat(3) { i ->
            val wave = (cos(((pulse + i * 0.22f) % 1f) * 2.0 * PI).toFloat() + 1f) * 0.5f
            val dotAlpha = if (remainingSec > i + 1) 0.42f + 0.52f * wave else 0.14f
            val dotScale = if (remainingSec > i + 1) 0.86f + 0.26f * wave else 0.72f
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        alpha = dotAlpha
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        AnimatedContent(
            targetState = remainingSec,
            transitionSpec = {
                (fadeIn(tween(280)) togetherWith fadeOut(tween(200)))
                    .using(SizeTransform(clip = false))
            },
            label = "mv_countdown_sec",
        ) { sec ->
            Text(
                text = "${sec}s",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                ),
                color = dotColor.copy(alpha = 0.90f),
            )
        }
    }
}

@Composable
private fun MvStageAtmosphereOverlay(
    primaryColor: Color,
    secondaryColor: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - lastNanos).coerceIn(0L, 100_000_000L)
            lastNanos = now
            phase = (phase + ((dt / MV_PARTICLE_CYCLE_NANOS) * 2.0 * PI).toFloat()) % (2.0 * PI).toFloat()
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = phase

        // Soft wide cinema key light gently breathing behind active subtitles
        val spotRadius = maxOf(w, h) * 0.52f
        val spotAlpha = 0.07f + 0.025f * sin(p * 1.5f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = spotAlpha),
                    Color.Transparent,
                ),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = spotRadius,
            ),
            radius = spotRadius,
            center = Offset(w * 0.5f, h * 0.5f),
        )

        // Drifting soft bokeh particles
        MvStageParticles.forEach { pt ->
            val t = p * pt.speedMul + pt.phaseOffset
            val cx = w * (pt.baseX + pt.driftX * sin(t))
            val cy = h * (pt.baseY + pt.driftY * cos(t * 0.85f))
            val r = pt.radiusDp.dp.toPx()
            val c = if (pt.useSecondary) secondaryColor else primaryColor
            val twinkle = 0.65f + 0.35f * sin(t * 1.6f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c.copy(alpha = pt.alpha * twinkle),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
    }
}

@Composable
private fun MvSettingsCard(
    showRuby: Boolean,
    showTranslation: Boolean,
    controlsAlwaysVisible: Boolean,
    controlsTimeoutSec: Int,
    accentColor: Color,
    onToggleShowRuby: (Boolean) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleControlsAlwaysVisible: (Boolean) -> Unit,
    onUpdateControlsTimeoutSec: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xE0111623),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shadowElevation = 12.dp,
        modifier = Modifier
            .width(310.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {}
            .testTag("mv_settings_card"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.mv_settings_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_ruby),
                subtitle = stringResource(R.string.mv_setting_ruby_desc),
                checked = showRuby,
                accentColor = accentColor,
                onCheckedChange = onToggleShowRuby,
                testTag = "mv_setting_ruby_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_translation),
                subtitle = stringResource(R.string.mv_setting_translation_desc),
                checked = showTranslation,
                accentColor = accentColor,
                onCheckedChange = onToggleShowTranslation,
                testTag = "mv_setting_translation_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_controls_always),
                subtitle = stringResource(R.string.mv_setting_controls_always_desc),
                checked = controlsAlwaysVisible,
                accentColor = accentColor,
                onCheckedChange = onToggleControlsAlwaysVisible,
                testTag = "mv_setting_controls_always_switch",
            )
            AnimatedVisibility(
                visible = !controlsAlwaysVisible,
                enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    expandVertically(tween(260, easing = MvStageEase)),
                exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                    shrinkVertically(tween(220, easing = MvStageEase)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.mv_setting_controls_timeout),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.86f),
                        )
                        Text(
                            text = stringResource(R.string.mv_setting_controls_timeout_value, controlsTimeoutSec),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accentColor,
                        )
                    }
                    Slider(
                        value = controlsTimeoutSec.coerceIn(3, 10).toFloat(),
                        onValueChange = { onUpdateControlsTimeoutSec(kotlin.math.round(it).toInt().coerceIn(3, 10)) },
                        valueRange = 3f..10f,
                        steps = 6,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mv_setting_controls_timeout_slider"),
                    )
                }
            }
        }
    }
}

@Composable
private fun MvSettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.94f),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
                color = Color.White.copy(alpha = 0.58f),
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accentColor,
                uncheckedThumbColor = Color.White.copy(alpha = 0.72f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.24f),
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}
