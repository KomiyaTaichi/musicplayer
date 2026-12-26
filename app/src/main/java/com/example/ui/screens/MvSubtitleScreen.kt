package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.StylePreferencesRepository
import com.example.model.LyricGap
import com.example.model.LyricLine
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
import com.example.model.MonetColorSource
import com.example.model.PlaybackMode
import com.example.model.RubyPosition
import com.example.model.ScreenOrientationMode
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.model.applyArtistAlternatingAlignment
import com.example.model.expandHarmonyLinesAsMain
import com.example.model.shouldShowAgentLabelAt
import com.example.parser.TtmlTimeParser
import com.example.ui.components.AmbientAuraBackground
import com.example.ui.components.KARAOKE_BORDER_PRESETS
import com.example.ui.components.KARAOKE_SOLID_PRESETS
import com.example.ui.components.KaraokeColorSource
import com.example.ui.components.KaraokeCountdownColorSource
import com.example.ui.components.KaraokeCountdownEmblem
import com.example.ui.components.KaraokeCountdownStyle
import com.example.ui.components.KaraokeOverflowMode
import com.example.ui.components.MV_COVER_MOTION_CYCLE_NANOS
import com.example.ui.components.MV_TWO_PI
import com.example.ui.components.MvBackgroundStyle
import com.example.ui.components.MvDoubleTapZone
import com.example.ui.components.MvDynamicStageOverlay
import com.example.ui.components.MvGestureActionFeedback
import com.example.ui.components.MvGestureFeedbackKind
import com.example.ui.components.MvGestureFeedbackOverlay
import com.example.ui.components.MvKaraokeClassicStage
import com.example.ui.components.MvKineticLyricLine
import com.example.ui.components.MvLyricEffectStyle
import com.example.ui.components.MvUpcomingLinePreview
import com.example.ui.components.PlaybackModeDropdownMenu
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.computeCoverDynamicViewportTransform
import com.example.ui.components.computeMvHorizontalSeekTarget
import com.example.ui.components.computeMvOverlapScale
import com.example.ui.components.formatFontWeightLabel
import com.example.ui.components.resolveMvDoubleTapZone
import com.example.ui.components.smoothOrientationTransition
import com.example.ui.components.softenMvTint
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.theme.CoverPaletteExtractor
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalIsDarkTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val MV_DOUBLE_BACK_EXIT_MS = 2_000L
private const val MV_CONTROLS_FADE_IN_MS = 320
private const val MV_CONTROLS_FADE_OUT_MS = 420
private const val MV_LINE_EXIT_MS = 460
private val MvStageEase = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)
private val MvExitEase = CubicBezierEasing(0.32f, 0f, 0.67f, 1f)
private val MvSlideSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 200f)
private val MvScaleSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 230f)

/**
 * Pure overlap check with hysteresis so the top-left track info badge collapses smoothly
 * when wrapped Karaoke lyrics (or the info card) reach into its bounds, without flickering.
 */
internal fun computeTrackInfoAvoidance(
    badgeBounds: Rect?,
    contentBoundsList: List<Rect>,
    currentlyAvoiding: Boolean,
    enterMarginPx: Float,
    exitMarginPx: Float,
): Boolean {
    if (badgeBounds == null || badgeBounds.isEmpty || contentBoundsList.isEmpty()) return false
    val margin = if (currentlyAvoiding) exitMarginPx else enterMarginPx
    val expandedBadge = Rect(
        left = badgeBounds.left - margin,
        top = badgeBounds.top - margin,
        right = badgeBounds.right + margin,
        bottom = badgeBounds.bottom + margin,
    )
    return contentBoundsList.any { bounds ->
        !bounds.isEmpty && bounds.overlaps(expandedBadge)
    }
}

/**
 * Fullscreen landscape live-subtitle MV stage entered by long-pressing the queue button.
 * - Forces sensor landscape & immersive hidden system bars while keeping the screen on.
 * - Double-tap Back within 2 seconds exits back to the normal player.
 * - Displays only the currently active line(s) (original, optional ruby, optional translation);
 *   overlapping/duet lines shrink automatically and share the stage simultaneously.
 * - Houses frosted playback controls + MV-specific settings in the bottom-right corner.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MvSubtitleScreen(
    track: TrackItem?,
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
    showAgentLabel: Boolean = true,
    mvOrientationMode: ScreenOrientationMode = ScreenOrientationMode.LANDSCAPE,
    globalOrientationMode: ScreenOrientationMode = ScreenOrientationMode.SYSTEM,
    dynamicBackgroundEnabled: Boolean,
    backgroundStyle: MvBackgroundStyle,
    useCoverAsBg: Boolean,
    mvBgDimPercent: Int = StylePreferencesRepository.DEFAULT_MV_BG_DIM_PERCENT,
    mvCoverMotionEnabled: Boolean = true,
    mvFontSizeSp: Float,
    mvTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_TRANSLATION_FONT_SIZE_SP,
    mvFontWeight: Int,
    mvRubySpacingDp: Float,
    mvHarmonyAsMainLine: Boolean = false,
    mvHarmonyFollowMainStyle: Boolean = true,
    mvHarmonyScale: Float = LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    mvHarmonyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_SIZE_SP,
    mvHarmonyTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
    mvHarmonyFontWeight: Int = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_WEIGHT,
    mvHarmonyRubySizeRatio: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO,
    mvHarmonyRubySpacingDp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SPACING_DP,
    trackInfoScale: Float,
    lyricEffectStyle: MvLyricEffectStyle,
    followCoverColor: Boolean,
    pureBlackBg: Boolean = false,
    globalMonetEnabled: Boolean = false,
    globalMonetSource: MonetColorSource = MonetColorSource.WALLPAPER,
    coverColors: com.example.ui.theme.ExtractedCoverColors? = null,
    karaokeFontSizeSp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_FONT_SIZE_SP,
    karaokeTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_TRANSLATION_FONT_SIZE_SP,
    karaokeRubyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_RUBY_FONT_SIZE_SP,
    karaokeFontWeight: Int = StylePreferencesRepository.DEFAULT_KARAOKE_FONT_WEIGHT,
    karaokeBorderWidthDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_BORDER_WIDTH_DP,
    karaokeSungBorderColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_SUNG_BORDER_COLOR_ARGB,
    karaokeUnsungBorderColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_UNSUNG_BORDER_COLOR_ARGB,
    karaokeRubySpacingDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_RUBY_SPACING_DP,
    karaokeRubyPosition: RubyPosition = RubyPosition.OVER,
    karaokeColorSource: KaraokeColorSource = KaraokeColorSource.FOLLOW_GLOBAL,
    karaokeEnhancedColorContrast: Boolean = false,
    karaokeCustomColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB,
    karaokeOverflowMode: KaraokeOverflowMode = KaraokeOverflowMode.WRAP,
    karaokeCountdownStyle: KaraokeCountdownStyle = KaraokeCountdownStyle.STAR,
    karaokeCountdownScale: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_SCALE,
    karaokeCountdownBorderWidthDp: Float = StylePreferencesRepository.DEFAULT_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
    karaokeCountdownColorSource: KaraokeCountdownColorSource = KaraokeCountdownColorSource.FOLLOW_KARAOKE,
    karaokeCountdownCustomColorArgb: Int = StylePreferencesRepository.DEFAULT_KARAOKE_CUSTOM_COLOR_ARGB,
    mvSweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    mvSweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    controlsAlwaysVisible: Boolean,
    trackInfoAlwaysVisible: Boolean = true,
    controlsTimeoutSec: Int,
    showGestureHint: Boolean = true,
    gestureHintOpacityPercent: Int = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT,
    gestureHintScale: Float = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_SCALE,
    isQueueOpen: Boolean = false,
    onToggleShowRuby: (Boolean) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleShowAgentLabel: (Boolean) -> Unit = {},
    onSelectMvOrientationMode: (ScreenOrientationMode) -> Unit = {},
    onToggleDynamicBackground: (Boolean) -> Unit,
    onSelectBackgroundStyle: (MvBackgroundStyle) -> Unit,
    onToggleUseCoverAsBg: (Boolean) -> Unit,
    onUpdateMvBgDimPercent: (Int) -> Unit = {},
    onToggleMvCoverMotion: (Boolean) -> Unit = {},
    onUpdateMvFontSizeSp: (Float) -> Unit,
    onUpdateMvTranslationFontSizeSp: (Float) -> Unit = {},
    onUpdateMvFontWeight: (Int) -> Unit,
    onUpdateMvRubySpacingDp: (Float) -> Unit,
    onToggleMvHarmonyAsMainLine: (Boolean) -> Unit = {},
    onToggleMvHarmonyFollowMainStyle: (Boolean) -> Unit = {},
    onUpdateMvHarmonyScale: (Float) -> Unit = {},
    onUpdateMvHarmonyFontSizeSp: (Float) -> Unit = {},
    onUpdateMvHarmonyTranslationFontSizeSp: (Float) -> Unit = {},
    onUpdateMvHarmonyFontWeight: (Int) -> Unit = {},
    onUpdateMvHarmonyRubySizeRatio: (Float) -> Unit = {},
    onUpdateMvHarmonyRubySpacingDp: (Float) -> Unit = {},
    onUpdateTrackInfoScale: (Float) -> Unit,
    onSelectLyricEffectStyle: (MvLyricEffectStyle) -> Unit,
    onToggleFollowCoverColor: (Boolean) -> Unit,
    onUpdateKaraokeFontSizeSp: (Float) -> Unit = {},
    onUpdateKaraokeTranslationFontSizeSp: (Float) -> Unit = {},
    onUpdateKaraokeRubyFontSizeSp: (Float) -> Unit = {},
    onUpdateKaraokeFontWeight: (Int) -> Unit = {},
    onUpdateKaraokeBorderWidthDp: (Float) -> Unit = {},
    onUpdateKaraokeSungBorderColorArgb: (Int) -> Unit = {},
    onUpdateKaraokeUnsungBorderColorArgb: (Int) -> Unit = {},
    onUpdateKaraokeRubySpacingDp: (Float) -> Unit = {},
    onSelectKaraokeRubyPosition: (RubyPosition) -> Unit = {},
    onSelectKaraokeColorSource: (KaraokeColorSource) -> Unit = {},
    onToggleKaraokeEnhancedColorContrast: (Boolean) -> Unit = {},
    onUpdateKaraokeCustomColorArgb: (Int) -> Unit = {},
    onSelectKaraokeOverflowMode: (KaraokeOverflowMode) -> Unit = {},
    onSelectKaraokeCountdownStyle: (KaraokeCountdownStyle) -> Unit = {},
    onUpdateKaraokeCountdownScale: (Float) -> Unit = {},
    onUpdateKaraokeCountdownBorderWidthDp: (Float) -> Unit = {},
    onSelectKaraokeCountdownColorSource: (KaraokeCountdownColorSource) -> Unit = {},
    onUpdateKaraokeCountdownCustomColorArgb: (Int) -> Unit = {},
    onUpdateMvSweepBlurDp: (Float) -> Unit = {},
    onUpdateMvSweepFeatherDp: (Float) -> Unit = {},
    onToggleControlsAlwaysVisible: (Boolean) -> Unit,
    onToggleTrackInfoAlwaysVisible: (Boolean) -> Unit = {},
    onUpdateControlsTimeoutSec: (Int) -> Unit,
    onToggleShowGestureHint: (Boolean) -> Unit = {},
    onUpdateGestureHintOpacityPercent: (Int) -> Unit = {},
    onUpdateGestureHintScale: (Float) -> Unit = {},
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit = {},
    playbackMode: PlaybackMode = PlaybackMode.LIST_LOOP,
    onSelectPlaybackMode: ((PlaybackMode) -> Unit)? = null,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val exitHint = stringResource(R.string.mv_exit_double_back_hint)

    // Hide system bars, extend into display cutout, and keep screen awake while MV is visible.
    // Activity.requestedOrientation is managed centrally by MainActivity via PlayerViewModel.resolvedOrientationMode.
    DisposableEffect(context, view) {
        val activity = context.findActivity()
        val window = activity?.window
        val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window?.attributes?.layoutInDisplayCutoutMode ?: WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        } else {
            0
        }
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevKeepScreenOn = view.keepScreenOn

        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = attrs
        }
        controller?.let {
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsetsCompat.Type.systemBars())
        }
        view.keepScreenOn = true

        onDispose {
            view.keepScreenOn = prevKeepScreenOn
            if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode = previousCutoutMode
                window.attributes = attrs
            }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var showSettingsPanel by remember { mutableStateOf(false) }
    var showModeMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (showModeMenu) {
            showModeMenu = false
            return@BackHandler
        }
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
    var trackInfoVisible by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var interactionToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(controlsAlwaysVisible, controlsTimeoutSec, showSettingsPanel, showModeMenu, isSeeking, isQueueOpen, interactionToken) {
        if (controlsAlwaysVisible || showSettingsPanel || showModeMenu || isSeeking || isQueueOpen) {
            controlsVisible = true
            return@LaunchedEffect
        }
        controlsVisible = true
        delay(controlsTimeoutSec.coerceIn(3, 10) * 1000L)
        controlsVisible = false
    }

    LaunchedEffect(trackInfoAlwaysVisible, controlsTimeoutSec, showSettingsPanel, showModeMenu, isSeeking, isQueueOpen, interactionToken) {
        if (trackInfoAlwaysVisible || showSettingsPanel || showModeMenu || isSeeking || isQueueOpen) {
            trackInfoVisible = true
            return@LaunchedEffect
        }
        trackInfoVisible = true
        delay(controlsTimeoutSec.coerceIn(3, 10) * 1000L)
        trackInfoVisible = false
    }

    val isDarkTheme = LocalIsDarkTheme.current
    val effectivePalette = remember(palette, followCoverColor, isDarkTheme) {
        if (followCoverColor) {
            palette
        } else if (isDarkTheme) {
            palette.copy(
                activeStart = Color(0xFFDCE4F2),
                activeEnd = Color(0xFF9AA8C4),
                rubyColor = Color(0xFFC2CEE4),
                translationColor = Color(0xFFAAB7CE),
                inactiveColor = Color(0xFF6B7487),
                glowColor = Color(0xFF8FA2C7),
            )
        } else {
            palette.copy(
                activeStart = Color(0xFF28344E),
                activeEnd = Color(0xFF4A597A),
                rubyColor = Color(0xFF41506E),
                translationColor = Color(0xFF53607D),
                inactiveColor = Color(0xFF8B95AA),
                glowColor = Color(0xFF5B6D91),
            )
        }
    }
    val isPureBlack = isDarkTheme && pureBlackBg
    val stageBgColor = remember(effectivePalette.activeStart, isDarkTheme, isPureBlack) {
        when {
            isPureBlack -> Color.Black
            isDarkTheme -> Color(0xFF05060A)
            else -> lerp(Color(0xFFF5F7FC), effectivePalette.activeStart, 0.06f)
        }
    }
    val auraPrimary = remember(effectivePalette.activeStart, isDarkTheme) {
        if (isDarkTheme) {
            CoverPaletteExtractor.dimFallbackColor(effectivePalette.activeStart, maxValue = 0.40f)
        } else {
            CoverPaletteExtractor.softenForLightAura(effectivePalette.activeStart, maxSaturation = 0.42f, minValue = 0.82f)
        }
    }
    val auraSecondary = remember(effectivePalette.activeEnd, isDarkTheme) {
        if (isDarkTheme) {
            CoverPaletteExtractor.dimFallbackColor(effectivePalette.activeEnd, maxValue = 0.34f)
        } else {
            CoverPaletteExtractor.softenForLightAura(effectivePalette.activeEnd, maxSaturation = 0.36f, minValue = 0.85f)
        }
    }
    val auraTertiary = remember(effectivePalette.glowColor, isDarkTheme) {
        if (isDarkTheme) {
            CoverPaletteExtractor.dimFallbackColor(effectivePalette.glowColor, maxValue = 0.30f)
        } else {
            CoverPaletteExtractor.softenForLightAura(effectivePalette.glowColor, maxSaturation = 0.32f, minValue = 0.87f)
        }
    }
    val mvCoverPalette = remember(coverColors, isDarkTheme) {
        if (coverColors != null) {
            com.example.model.LyricStylePresets.resolve(
                com.example.model.LyricPresetId.COVER_DYNAMIC,
                coverColors,
                isDark = isDarkTheme,
            )
        } else {
            null
        }
    }
    val mvAccent = remember(effectivePalette.activeStart, mvCoverPalette, followCoverColor, isDarkTheme) {
        val base = if (followCoverColor && mvCoverPalette != null) mvCoverPalette.activeStart else effectivePalette.activeStart
        if (isDarkTheme) {
            CoverPaletteExtractor.ensureReadableOnDarkColor(base, minContrast = 5.4)
        } else {
            CoverPaletteExtractor.ensureReadableOnLightColor(base, minContrast = 4.8)
        }
    }
    val overlaySecondary = remember(effectivePalette.activeEnd, mvCoverPalette, followCoverColor, isDarkTheme) {
        val base = if (followCoverColor && mvCoverPalette != null) mvCoverPalette.activeEnd else effectivePalette.activeEnd
        if (isDarkTheme) {
            CoverPaletteExtractor.ensureReadableOnDarkColor(base, minContrast = 4.8)
        } else {
            CoverPaletteExtractor.ensureReadableOnLightColor(base, minContrast = 4.4)
        }
    }
    val overlayGlow = remember(effectivePalette.glowColor, mvCoverPalette, followCoverColor, isDarkTheme) {
        val base = if (followCoverColor && mvCoverPalette != null) mvCoverPalette.glowColor else effectivePalette.glowColor
        if (isDarkTheme) {
            CoverPaletteExtractor.ensureReadableOnDarkColor(base, minContrast = 4.4)
        } else {
            CoverPaletteExtractor.ensureReadableOnLightColor(base, minContrast = 3.8)
        }
    }
    val chromeBg = if (isDarkTheme) Color(0xA60E121D) else Color(0xD8F8FAFF)
    val chromeBorder = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color(0xFF18223A).copy(alpha = 0.10f)
    val chromeInk = if (isDarkTheme) Color.White else Color(0xFF151C2E)
    val isCoverGlowStyle = backgroundStyle == MvBackgroundStyle.COVER_GLOW
    val isCoverClearGlowStyle = backgroundStyle == MvBackgroundStyle.COVER_CLEAR_GLOW
    val hasCoverArt = !track?.coverUri.isNullOrBlank()
    val showFullscreenCover = (isCoverGlowStyle || isCoverClearGlowStyle) && hasCoverArt

    val bgMotionActive = dynamicBackgroundEnabled && isPlaying
    val coverMotionActive = dynamicBackgroundEnabled && mvCoverMotionEnabled
    val coverMotionPhaseState = remember { mutableFloatStateOf(0f) }
    var coverAspectRatio by remember(track?.coverUri) { mutableStateOf<Float?>(null) }
    LaunchedEffect(showFullscreenCover, coverMotionActive, isPlaying) {
        if (!coverMotionActive) {
            coverMotionPhaseState.floatValue = 0f
            return@LaunchedEffect
        }
        if (!showFullscreenCover || !isPlaying) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - lastNanos).coerceIn(0L, 100_000_000L)
            lastNanos = now
            coverMotionPhaseState.floatValue = (
                coverMotionPhaseState.floatValue +
                    ((dt / MV_COVER_MOTION_CYCLE_NANOS) * MV_TWO_PI.toDouble()).toFloat()
                ) % MV_TWO_PI
        }
    }
    val coverDensity = LocalDensity.current
    var gestureFeedback by remember { mutableStateOf<MvGestureActionFeedback?>(null) }
    var gestureFeedbackToken by remember { mutableIntStateOf(0) }
    var isHorizontalSeeking by remember { mutableStateOf(false) }
    var horizontalSeekStartMs by remember { mutableLongStateOf(0L) }
    var horizontalSeekDragPx by remember { mutableFloatStateOf(0f) }
    var horizontalSeekTargetMs by remember { mutableLongStateOf(0L) }
    var horizontalSeekDeltaMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(gestureFeedbackToken) {
        if (gestureFeedbackToken == 0) return@LaunchedEffect
        val tokenSnapshot = gestureFeedbackToken
        delay(750L)
        if (gestureFeedbackToken == tokenSnapshot) {
            gestureFeedback = null
        }
    }

    val latestShowSettingsPanel by rememberUpdatedState(showSettingsPanel)
    val latestShowModeMenu by rememberUpdatedState(showModeMenu)
    val latestIsQueueOpen by rememberUpdatedState(isQueueOpen)
    val latestControlsAlwaysVisible by rememberUpdatedState(controlsAlwaysVisible)
    val latestTrackInfoAlwaysVisible by rememberUpdatedState(trackInfoAlwaysVisible)
    val latestControlsVisible by rememberUpdatedState(controlsVisible)
    val latestTrackInfoVisible by rememberUpdatedState(trackInfoVisible)
    val latestTrack by rememberUpdatedState(track)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestPositionMsFlow by rememberUpdatedState(positionMsFlow)
    val latestOnPlayPause by rememberUpdatedState(onPlayPause)
    val latestOnPrevious by rememberUpdatedState(onPrevious)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestDensity by rememberUpdatedState(coverDensity.density)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(stageBgColor)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (latestShowSettingsPanel) {
                            showSettingsPanel = false
                        } else if (!latestControlsAlwaysVisible || !latestTrackInfoAlwaysVisible) {
                            val anyAutoVisible = (!latestControlsAlwaysVisible && latestControlsVisible) ||
                                (!latestTrackInfoAlwaysVisible && latestTrackInfoVisible)
                            if (anyAutoVisible) {
                                if (!latestControlsAlwaysVisible) controlsVisible = false
                                if (!latestTrackInfoAlwaysVisible) trackInfoVisible = false
                            } else {
                                if (!latestControlsAlwaysVisible) controlsVisible = true
                                if (!latestTrackInfoAlwaysVisible) trackInfoVisible = true
                                interactionToken++
                            }
                        }
                    },
                    onDoubleTap = { offset ->
                        if (latestShowSettingsPanel || latestShowModeMenu || latestIsQueueOpen || latestTrack == null) {
                            return@detectTapGestures
                        }
                        when (resolveMvDoubleTapZone(offset.x, size.width.toFloat())) {
                            MvDoubleTapZone.LEFT_PREVIOUS -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnPrevious()
                                val nextToken = gestureFeedbackToken + 1
                                gestureFeedbackToken = nextToken
                                gestureFeedback = MvGestureActionFeedback(nextToken, MvGestureFeedbackKind.PREVIOUS)
                            }
                            MvDoubleTapZone.RIGHT_NEXT -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnNext()
                                val nextToken = gestureFeedbackToken + 1
                                gestureFeedbackToken = nextToken
                                gestureFeedback = MvGestureActionFeedback(nextToken, MvGestureFeedbackKind.NEXT)
                            }
                            MvDoubleTapZone.CENTER_PLAY_PAUSE -> {
                                val nextKind = if (latestIsPlaying) {
                                    MvGestureFeedbackKind.PAUSE
                                } else {
                                    MvGestureFeedbackKind.PLAY
                                }
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnPlayPause()
                                val nextToken = gestureFeedbackToken + 1
                                gestureFeedbackToken = nextToken
                                gestureFeedback = MvGestureActionFeedback(nextToken, nextKind)
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                var dragActive = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        if (latestShowSettingsPanel ||
                            latestShowModeMenu ||
                            latestIsQueueOpen ||
                            latestTrack == null ||
                            latestDurationMs <= 0L
                        ) {
                            dragActive = false
                            return@detectHorizontalDragGestures
                        }
                        val currentPos = latestPositionMsFlow.value.coerceIn(0L, latestDurationMs)
                        dragActive = true
                        horizontalSeekStartMs = currentPos
                        horizontalSeekDragPx = 0f
                        horizontalSeekTargetMs = currentPos
                        horizontalSeekDeltaMs = 0L
                        isHorizontalSeeking = true
                        isSeeking = true
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!dragActive) return@detectHorizontalDragGestures
                        change.consume()
                        horizontalSeekDragPx += dragAmount
                        val (target, delta) = computeMvHorizontalSeekTarget(
                            startMs = horizontalSeekStartMs,
                            totalDragPx = horizontalSeekDragPx,
                            density = latestDensity,
                            durationMs = latestDurationMs,
                        )
                        horizontalSeekTargetMs = target
                        horizontalSeekDeltaMs = delta
                    },
                    onDragEnd = {
                        if (!dragActive) return@detectHorizontalDragGestures
                        dragActive = false
                        val finalTarget = horizontalSeekTargetMs
                        val hadMovement = kotlin.math.abs(horizontalSeekDeltaMs) >= 250L
                        isHorizontalSeeking = false
                        isSeeking = false
                        if (hadMovement) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSeek(finalTarget)
                            interactionToken++
                        }
                    },
                    onDragCancel = {
                        if (!dragActive) return@detectHorizontalDragGestures
                        dragActive = false
                        isHorizontalSeeking = false
                        isSeeking = false
                    },
                )
            }
            .testTag("mv_subtitle_fullscreen_root"),
    ) {
        val maxSettingsHeight = (maxHeight - 108.dp).coerceAtLeast(180.dp)
        val isLandscapeStage = maxWidth >= maxHeight
        val stackProgressAboveControls = !isLandscapeStage || maxWidth < 520.dp
        val effectiveLyricEffectStyle = if (lyricEffectStyle.landscapeOnly && !isLandscapeStage) {
            MvLyricEffectStyle.LUMINOUS_UNFOLD
        } else {
            lyricEffectStyle
        }

        // Fullscreen cover backdrop: when dynamic effects are on, drifts freely without forcing center
        // while keeping every visible pixel strictly inside the cover artwork content.
        if (showFullscreenCover) {
            val viewportW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val viewportH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val baseCoverTransform = remember(viewportW, viewportH, coverAspectRatio) {
                computeCoverDynamicViewportTransform(
                    viewportWidthPx = viewportW,
                    viewportHeightPx = viewportH,
                    imageAspectRatio = coverAspectRatio,
                    motionEnabled = false,
                    phase = 0f,
                )
            }
            val baseCoverWDp = with(coverDensity) { baseCoverTransform.baseWidthPx.toDp() }
            val baseCoverHDp = with(coverDensity) { baseCoverTransform.baseHeightPx.toDp() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .then(
                        if (isCoverGlowStyle && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        } else {
                            Modifier
                        }
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(width = baseCoverWDp, height = baseCoverHDp)
                        .graphicsLayer {
                            val transform = computeCoverDynamicViewportTransform(
                                viewportWidthPx = viewportW,
                                viewportHeightPx = viewportH,
                                imageAspectRatio = coverAspectRatio,
                                motionEnabled = coverMotionActive,
                                phase = coverMotionPhaseState.floatValue,
                            )
                            scaleX = transform.scale
                            scaleY = transform.scale
                            translationX = transform.translationX
                            translationY = transform.translationY
                        },
                ) {
                    track?.let { activeTrack ->
                        TrackCoverImage(
                            track = activeTrack,
                            contentDescription = "",
                            contentScale = ContentScale.Crop,
                            allowOriginalSize = true,
                            thumbnailSizeDp = 512.dp,
                            onIntrinsicAspectRatio = { ratio ->
                                if (ratio.isFinite() && ratio > 0.05f && ratio < 20f) {
                                    coverAspectRatio = ratio
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            // Adaptive frost veil: subtle on balanced covers, stronger on very bright/dark covers so lyrics stay readable
            val coverLum = coverColors?.averageLuminance ?: if (isDarkTheme) 0.22f else 0.72f
            val veilAlpha = if (isDarkTheme) {
                (0.16f + ((coverLum - 0.30f).coerceAtLeast(0f) / 0.55f) * 0.38f).coerceIn(0.16f, 0.54f)
            } else {
                (0.14f + ((0.55f - coverLum).coerceAtLeast(0f) / 0.50f) * 0.38f).coerceIn(0.14f, 0.52f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isDarkTheme) {
                            Color(0xFF06080F).copy(alpha = veilAlpha)
                        } else {
                            Color(0xFFF5F7FC).copy(alpha = veilAlpha)
                        }
                    ),
            )
        } else {
            // Fluid ambient aura for non-cover styles or tracks without cover art
            AmbientAuraBackground(
                primaryAccent = auraPrimary,
                secondaryAccent = auraSecondary,
                tertiaryAccent = auraTertiary,
                glowIntensity = (glowIntensity * (if (isDarkTheme) 1.25f else 0.92f)).coerceIn(0.55f, 1.85f),
                isPlaying = bgMotionActive,
                dimForDarkMode = isDarkTheme,
                showVignette = false,
                pureBlack = isPureBlack,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Selectable animated stage theme (Cover Blur Glow, Cover Glow, Geometric, Aurora, etc.)
        MvDynamicStageOverlay(
            style = backgroundStyle,
            primaryColor = mvAccent,
            secondaryColor = overlaySecondary,
            glowColor = overlayGlow,
            isPlaying = isPlaying,
            enabled = dynamicBackgroundEnabled,
            isDarkTheme = isDarkTheme,
            modifier = Modifier.fillMaxSize(),
        )

        // Background dimming veil across all MV backgrounds in both dark and light mode (0%-100%)
        if (mvBgDimPercent > 0) {
            val dimAlpha = mvBgDimPercent.coerceIn(
                StylePreferencesRepository.MIN_MV_BG_DIM_PERCENT,
                StylePreferencesRepository.MAX_MV_BG_DIM_PERCENT,
            ) / 100f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha))
                    .testTag("mv_bg_dim_overlay"),
            )
        }

        // Full-bleed clean stage with zero edge darkening/vignette across all 18 MV backgrounds

        // Live lyric stage (collects positionMs locally so parent stays untouched at 30fps)
        val liveLyricLiftDp by animateDpAsState(
            targetValue = if (controlsVisible) {
                if (stackProgressAboveControls) 64.dp else 24.dp
            } else {
                0.dp
            },
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 260f),
            label = "mv_live_lyric_lift",
        )
        val isKaraokeSelected = effectiveLyricEffectStyle == MvLyricEffectStyle.KARAOKE_CLASSIC
        val defaultStageContent: @Composable (Boolean, TtmlDocument?) -> Unit = { forceCenter, overrideDoc ->
            MvLiveLyricStage(
                document = overrideDoc ?: document,
                positionMsFlow = positionMsFlow,
                lyricOffsetMs = lyricOffsetMs,
                rubyPosition = rubyPosition,
                showRuby = showRuby,
                showTranslation = showTranslation,
                showAgentLabel = showAgentLabel,
                mvFontSizeSp = mvFontSizeSp,
                mvTranslationFontSizeSp = mvTranslationFontSizeSp,
                mvFontWeight = mvFontWeight,
                mvRubySpacingDp = mvRubySpacingDp,
                mvHarmonyAsMainLine = mvHarmonyAsMainLine,
                mvHarmonyFollowMainStyle = mvHarmonyFollowMainStyle,
                mvHarmonyScale = mvHarmonyScale,
                mvHarmonyFontSizeSp = mvHarmonyFontSizeSp,
                mvHarmonyTranslationFontSizeSp = mvHarmonyTranslationFontSizeSp,
                mvHarmonyFontWeight = mvHarmonyFontWeight,
                mvHarmonyRubySizeRatio = mvHarmonyRubySizeRatio,
                mvHarmonyRubySpacingDp = mvHarmonyRubySpacingDp,
                mvSweepBlurDp = mvSweepBlurDp,
                mvSweepFeatherDp = mvSweepFeatherDp,
                effectStyle = if (isKaraokeSelected) MvLyricEffectStyle.LUMINOUS_UNFOLD else effectiveLyricEffectStyle,
                followCoverColor = followCoverColor,
                palette = effectivePalette,
                isDarkTheme = isDarkTheme,
                forceCenterAlignment = forceCenter,
                stackOverlapVertically = !isLandscapeStage,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 28.dp, vertical = 10.dp)
                    .smoothOrientationTransition(isLandscape = isLandscapeStage, slideOffset = 10.dp)
                    .graphicsLayer {
                        translationY = -liveLyricLiftDp.toPx()
                    },
            )
        }
        var karaokeOccupiedBounds by remember(track?.id) { mutableStateOf<List<Rect>>(emptyList()) }
        val isKaraokeActive = track != null && isKaraokeSelected && document != null && document.lines.isNotEmpty()
        LaunchedEffect(isKaraokeActive) {
            if (!isKaraokeActive) {
                karaokeOccupiedBounds = emptyList()
            }
        }
        if (track == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 32.dp)
                    .graphicsLayer {
                        translationY = -liveLyricLiftDp.toPx()
                    }
                    .testTag("mv_empty_state"),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = chromeInk.copy(alpha = 0.45f),
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(R.string.player_no_track_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = chromeInk.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.player_no_track_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = chromeInk.copy(alpha = 0.60f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else if (isKaraokeActive) {
            key(track.id) {
                MvKaraokeClassicStage(
                    document = document,
                    positionMsFlow = positionMsFlow,
                    lyricOffsetMs = lyricOffsetMs,
                    showRuby = showRuby,
                    showTranslation = showTranslation,
                    showAgentLabel = showAgentLabel,
                    karaokeFontSizeSp = karaokeFontSizeSp,
                    karaokeTranslationFontSizeSp = karaokeTranslationFontSizeSp,
                    karaokeRubyFontSizeSp = karaokeRubyFontSizeSp,
                    karaokeFontWeight = karaokeFontWeight,
                    karaokeBorderWidthDp = karaokeBorderWidthDp,
                    karaokeSungBorderColorArgb = karaokeSungBorderColorArgb,
                    karaokeUnsungBorderColorArgb = karaokeUnsungBorderColorArgb,
                    karaokeRubySpacingDp = karaokeRubySpacingDp,
                    karaokeRubyPosition = karaokeRubyPosition,
                    karaokeColorSource = karaokeColorSource,
                    karaokeEnhancedColorContrast = karaokeEnhancedColorContrast,
                    karaokeCustomColorArgb = karaokeCustomColorArgb,
                    karaokeOverflowMode = karaokeOverflowMode,
                    karaokeCountdownStyle = karaokeCountdownStyle,
                    karaokeCountdownScale = karaokeCountdownScale,
                    karaokeCountdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                    karaokeCountdownColorSource = karaokeCountdownColorSource,
                    karaokeCountdownCustomColorArgb = karaokeCountdownCustomColorArgb,
                    sweepBlurDp = mvSweepBlurDp,
                    sweepFeatherDp = mvSweepFeatherDp,
                    globalMonetEnabled = globalMonetEnabled,
                    globalMonetSource = globalMonetSource,
                    coverColors = coverColors,
                    palette = palette,
                    controlsVisible = controlsVisible,
                    controlsStacked = stackProgressAboveControls,
                    isPlaying = isPlaying,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    lineTimedFallbackWithDocument = { filteredDoc -> defaultStageContent(true, filteredDoc) },
                    onOccupiedBoundsChanged = { rects -> karaokeOccupiedBounds = rects },
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .smoothOrientationTransition(isLandscape = isLandscapeStage, slideOffset = 10.dp),
                )
            }
        } else {
            defaultStageContent(isKaraokeSelected, null)
        }

        val infoScale = trackInfoScale.coerceIn(
            StylePreferencesRepository.MIN_MV_TRACK_INFO_SCALE,
            StylePreferencesRepository.MAX_MV_TRACK_INFO_SCALE,
        )
        val maxBadgeWidth = (maxWidth * 0.62f).coerceAtMost((320f * infoScale).dp)

        // Continuously track the badge's resting bounds (unaffected by graphicsLayer enter/exit animations)
        var badgeAnchorInRoot by remember { mutableStateOf<Offset?>(null) }
        var badgeSizePx by remember { mutableStateOf(IntSize.Zero) }
        val badgeRestBounds = remember(badgeAnchorInRoot, badgeSizePx) {
            val anchor = badgeAnchorInRoot
            if (anchor != null && badgeSizePx.width > 0 && badgeSizePx.height > 0) {
                Rect(offset = anchor, size = badgeSizePx.toSize())
            } else {
                null
            }
        }
        val avoidEnterMarginPx = with(coverDensity) { 10.dp.toPx() }
        val avoidExitMarginPx = with(coverDensity) { 22.dp.toPx() }
        var isTrackInfoAvoiding by remember { mutableStateOf(false) }
        LaunchedEffect(badgeRestBounds, karaokeOccupiedBounds, isKaraokeActive, avoidEnterMarginPx, avoidExitMarginPx) {
            isTrackInfoAvoiding = if (isKaraokeActive) {
                computeTrackInfoAvoidance(
                    badgeBounds = badgeRestBounds,
                    contentBoundsList = karaokeOccupiedBounds,
                    currentlyAvoiding = isTrackInfoAvoiding,
                    enterMarginPx = avoidEnterMarginPx,
                    exitMarginPx = avoidExitMarginPx,
                )
            } else {
                false
            }
        }
        val shouldShowTrackInfoBadge = trackInfoVisible && !isTrackInfoAvoiding
        val badgeAlpha by animateFloatAsState(
            targetValue = if (shouldShowTrackInfoBadge) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (shouldShowTrackInfoBadge) MV_CONTROLS_FADE_IN_MS else 260,
                easing = if (shouldShowTrackInfoBadge) MvStageEase else FastOutSlowInEasing,
            ),
            label = "mv_track_info_alpha",
        )
        val badgeSlideFactor by animateFloatAsState(
            targetValue = if (shouldShowTrackInfoBadge) 0f else -1f,
            animationSpec = tween(
                durationMillis = if (shouldShowTrackInfoBadge) 360 else 280,
                easing = if (shouldShowTrackInfoBadge) MvStageEase else MvExitEase,
            ),
            label = "mv_track_info_slide",
        )
        val badgeScale by animateFloatAsState(
            targetValue = if (shouldShowTrackInfoBadge) 1f else 0.90f,
            animationSpec = tween(
                durationMillis = if (shouldShowTrackInfoBadge) 360 else 280,
                easing = if (shouldShowTrackInfoBadge) MvStageEase else MvExitEase,
            ),
            label = "mv_track_info_scale",
        )
        val coverSpinTransition = rememberInfiniteTransition(label = "mv_badge_cover_spin")
        val coverRotationDeg by coverSpinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "mv_badge_cover_rotation",
        )

        // Minimal top-left track badge (persistent anchor avoids flicker when auto-retreating under wrapped Karaoke lines)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(start = 20.dp, top = 16.dp)
                .onGloballyPositioned { coords ->
                    badgeAnchorInRoot = coords.positionInRoot()
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((10f * infoScale).dp),
                modifier = Modifier
                    .onSizeChanged { badgeSizePx = it }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        alpha = badgeAlpha
                        scaleX = badgeScale
                        scaleY = badgeScale
                        translationY = badgeSlideFactor * (size.height * 0.45f)
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isDarkTheme) Color(0x660B0F1A) else Color(0xCCF7F9FE))
                    .padding(
                        start = (6f * infoScale).dp,
                        end = (14f * infoScale).dp,
                        top = (5f * infoScale).dp,
                        bottom = (5f * infoScale).dp,
                    )
                    .widthIn(max = maxBadgeWidth)
                    .testTag("mv_track_info_badge"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((28f * infoScale).dp)
                        .clip(CircleShape)
                        .background(chromeInk.copy(alpha = 0.08f)),
                ) {
                    if (track != null) {
                        TrackCoverImage(
                            track = track,
                            contentDescription = stringResource(R.string.cd_album_cover),
                            contentScale = ContentScale.Crop,
                            thumbnailSizeDp = if (infoScale > 1.8f) 256.dp else 128.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationZ = coverRotationDeg
                                },
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = stringResource(R.string.cd_album_cover),
                            tint = chromeInk.copy(alpha = 0.55f),
                            modifier = Modifier.size((16f * infoScale).dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = track?.title ?: stringResource(R.string.player_no_track_title),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = (14f * infoScale).sp,
                            lineHeight = (19f * infoScale).sp,
                        ),
                        color = chromeInk.copy(alpha = 0.92f),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 1200,
                                repeatDelayMillis = 1500,
                            )
                            .testTag("mv_track_info_title"),
                    )
                    val subtitleText = if (track != null) {
                        track.artist.takeIf { it.isNotBlank() }
                    } else {
                        stringResource(R.string.player_no_track_subtitle)
                    }
                    if (!subtitleText.isNullOrBlank()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = (11f * infoScale).sp,
                                lineHeight = (15f * infoScale).sp,
                            ),
                            color = chromeInk.copy(alpha = 0.62f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 1200,
                                    repeatDelayMillis = 1500,
                                )
                                .testTag("mv_track_info_artist"),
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

        // Gesture feedback HUD (play/pause, prev/next, horizontal seek preview)
        MvGestureFeedbackOverlay(
            actionFeedback = gestureFeedback,
            isHorizontalSeeking = isHorizontalSeeking,
            seekTargetMs = horizontalSeekTargetMs,
            seekDeltaMs = horizontalSeekDeltaMs,
            durationMs = durationMs,
            accentColor = mvAccent,
            isDarkTheme = isDarkTheme,
            showHint = showGestureHint,
            hintOpacityPercent = gestureHintOpacityPercent,
            hintScale = gestureHintScale,
            isLandscape = isLandscapeStage,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout),
        )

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
                .padding(end = 20.dp, bottom = if (stackProgressAboveControls) 148.dp else 82.dp),
        ) {
            MvSettingsCard(
                showRuby = showRuby,
                showTranslation = showTranslation,
                showAgentLabel = showAgentLabel,
                mvOrientationMode = mvOrientationMode,
                useCoverAsBg = useCoverAsBg,
                mvBgDimPercent = mvBgDimPercent,
                mvCoverMotionEnabled = mvCoverMotionEnabled,
                dynamicBackgroundEnabled = dynamicBackgroundEnabled,
                backgroundStyle = backgroundStyle,
                mvFontSizeSp = mvFontSizeSp,
                mvTranslationFontSizeSp = mvTranslationFontSizeSp,
                mvFontWeight = mvFontWeight,
                mvRubySpacingDp = mvRubySpacingDp,
                mvHarmonyAsMainLine = mvHarmonyAsMainLine,
                mvHarmonyFollowMainStyle = mvHarmonyFollowMainStyle,
                mvHarmonyScale = mvHarmonyScale,
                mvHarmonyFontSizeSp = mvHarmonyFontSizeSp,
                mvHarmonyTranslationFontSizeSp = mvHarmonyTranslationFontSizeSp,
                mvHarmonyFontWeight = mvHarmonyFontWeight,
                mvHarmonyRubySizeRatio = mvHarmonyRubySizeRatio,
                mvHarmonyRubySpacingDp = mvHarmonyRubySpacingDp,
                trackInfoScale = trackInfoScale,
                lyricEffectStyle = lyricEffectStyle,
                isLandscapeStage = isLandscapeStage,
                followCoverColor = followCoverColor,
                karaokeFontSizeSp = karaokeFontSizeSp,
                karaokeTranslationFontSizeSp = karaokeTranslationFontSizeSp,
                karaokeRubyFontSizeSp = karaokeRubyFontSizeSp,
                karaokeFontWeight = karaokeFontWeight,
                karaokeBorderWidthDp = karaokeBorderWidthDp,
                karaokeSungBorderColorArgb = karaokeSungBorderColorArgb,
                karaokeUnsungBorderColorArgb = karaokeUnsungBorderColorArgb,
                karaokeRubySpacingDp = karaokeRubySpacingDp,
                karaokeRubyPosition = karaokeRubyPosition,
                karaokeColorSource = karaokeColorSource,
                karaokeEnhancedColorContrast = karaokeEnhancedColorContrast,
                karaokeCustomColorArgb = karaokeCustomColorArgb,
                karaokeOverflowMode = karaokeOverflowMode,
                karaokeCountdownStyle = karaokeCountdownStyle,
                karaokeCountdownScale = karaokeCountdownScale,
                karaokeCountdownBorderWidthDp = karaokeCountdownBorderWidthDp,
                karaokeCountdownColorSource = karaokeCountdownColorSource,
                karaokeCountdownCustomColorArgb = karaokeCountdownCustomColorArgb,
                mvSweepBlurDp = mvSweepBlurDp,
                mvSweepFeatherDp = mvSweepFeatherDp,
                controlsAlwaysVisible = controlsAlwaysVisible,
                trackInfoAlwaysVisible = trackInfoAlwaysVisible,
                controlsTimeoutSec = controlsTimeoutSec,
                showGestureHint = showGestureHint,
                gestureHintOpacityPercent = gestureHintOpacityPercent,
                gestureHintScale = gestureHintScale,
                maxHeight = maxSettingsHeight,
                accentColor = mvAccent,
                isDarkTheme = isDarkTheme,
                onToggleShowRuby = {
                    onToggleShowRuby(it)
                    interactionToken++
                },
                onToggleShowTranslation = {
                    onToggleShowTranslation(it)
                    interactionToken++
                },
                onToggleShowAgentLabel = {
                    onToggleShowAgentLabel(it)
                    interactionToken++
                },
                onSelectMvOrientationMode = {
                    onSelectMvOrientationMode(it)
                    interactionToken++
                },
                onToggleUseCoverAsBg = {
                    onToggleUseCoverAsBg(it)
                    interactionToken++
                },
                onUpdateMvBgDimPercent = {
                    onUpdateMvBgDimPercent(it)
                    interactionToken++
                },
                onToggleMvCoverMotion = {
                    onToggleMvCoverMotion(it)
                    interactionToken++
                },
                onToggleDynamicBackground = {
                    onToggleDynamicBackground(it)
                    interactionToken++
                },
                onSelectBackgroundStyle = {
                    onSelectBackgroundStyle(it)
                    interactionToken++
                },
                onUpdateMvFontSizeSp = {
                    onUpdateMvFontSizeSp(it)
                    interactionToken++
                },
                onUpdateMvTranslationFontSizeSp = {
                    onUpdateMvTranslationFontSizeSp(it)
                    interactionToken++
                },
                onUpdateMvFontWeight = {
                    onUpdateMvFontWeight(it)
                    interactionToken++
                },
                onUpdateMvRubySpacingDp = {
                    onUpdateMvRubySpacingDp(it)
                    interactionToken++
                },
                onToggleMvHarmonyAsMainLine = {
                    onToggleMvHarmonyAsMainLine(it)
                    interactionToken++
                },
                onToggleMvHarmonyFollowMainStyle = {
                    onToggleMvHarmonyFollowMainStyle(it)
                    interactionToken++
                },
                onUpdateMvHarmonyScale = {
                    onUpdateMvHarmonyScale(it)
                    interactionToken++
                },
                onUpdateMvHarmonyFontSizeSp = {
                    onUpdateMvHarmonyFontSizeSp(it)
                    interactionToken++
                },
                onUpdateMvHarmonyTranslationFontSizeSp = {
                    onUpdateMvHarmonyTranslationFontSizeSp(it)
                    interactionToken++
                },
                onUpdateMvHarmonyFontWeight = {
                    onUpdateMvHarmonyFontWeight(it)
                    interactionToken++
                },
                onUpdateMvHarmonyRubySizeRatio = {
                    onUpdateMvHarmonyRubySizeRatio(it)
                    interactionToken++
                },
                onUpdateMvHarmonyRubySpacingDp = {
                    onUpdateMvHarmonyRubySpacingDp(it)
                    interactionToken++
                },
                onUpdateTrackInfoScale = {
                    onUpdateTrackInfoScale(it)
                    interactionToken++
                },
                onSelectLyricEffectStyle = {
                    onSelectLyricEffectStyle(it)
                    interactionToken++
                },
                onToggleFollowCoverColor = {
                    onToggleFollowCoverColor(it)
                    interactionToken++
                },
                onUpdateKaraokeFontSizeSp = {
                    onUpdateKaraokeFontSizeSp(it)
                    interactionToken++
                },
                onUpdateKaraokeTranslationFontSizeSp = {
                    onUpdateKaraokeTranslationFontSizeSp(it)
                    interactionToken++
                },
                onUpdateKaraokeRubyFontSizeSp = {
                    onUpdateKaraokeRubyFontSizeSp(it)
                    interactionToken++
                },
                onUpdateKaraokeFontWeight = {
                    onUpdateKaraokeFontWeight(it)
                    interactionToken++
                },
                onUpdateKaraokeBorderWidthDp = {
                    onUpdateKaraokeBorderWidthDp(it)
                    interactionToken++
                },
                onUpdateKaraokeSungBorderColorArgb = {
                    onUpdateKaraokeSungBorderColorArgb(it)
                    interactionToken++
                },
                onUpdateKaraokeUnsungBorderColorArgb = {
                    onUpdateKaraokeUnsungBorderColorArgb(it)
                    interactionToken++
                },
                onUpdateKaraokeRubySpacingDp = {
                    onUpdateKaraokeRubySpacingDp(it)
                    interactionToken++
                },
                onSelectKaraokeRubyPosition = {
                    onSelectKaraokeRubyPosition(it)
                    interactionToken++
                },
                onSelectKaraokeColorSource = {
                    onSelectKaraokeColorSource(it)
                    interactionToken++
                },
                onToggleKaraokeEnhancedColorContrast = {
                    onToggleKaraokeEnhancedColorContrast(it)
                    interactionToken++
                },
                onUpdateKaraokeCustomColorArgb = {
                    onUpdateKaraokeCustomColorArgb(it)
                    interactionToken++
                },
                onSelectKaraokeOverflowMode = {
                    onSelectKaraokeOverflowMode(it)
                    interactionToken++
                },
                onSelectKaraokeCountdownStyle = {
                    onSelectKaraokeCountdownStyle(it)
                    interactionToken++
                },
                onUpdateKaraokeCountdownScale = {
                    onUpdateKaraokeCountdownScale(it)
                    interactionToken++
                },
                onUpdateKaraokeCountdownBorderWidthDp = {
                    onUpdateKaraokeCountdownBorderWidthDp(it)
                    interactionToken++
                },
                onSelectKaraokeCountdownColorSource = {
                    onSelectKaraokeCountdownColorSource(it)
                    interactionToken++
                },
                onUpdateKaraokeCountdownCustomColorArgb = {
                    onUpdateKaraokeCountdownCustomColorArgb(it)
                    interactionToken++
                },
                onUpdateMvSweepBlurDp = {
                    onUpdateMvSweepBlurDp(it)
                    interactionToken++
                },
                onUpdateMvSweepFeatherDp = {
                    onUpdateMvSweepFeatherDp(it)
                    interactionToken++
                },
                onToggleControlsAlwaysVisible = {
                    onToggleControlsAlwaysVisible(it)
                    interactionToken++
                },
                onToggleTrackInfoAlwaysVisible = {
                    onToggleTrackInfoAlwaysVisible(it)
                    interactionToken++
                },
                onUpdateControlsTimeoutSec = {
                    onUpdateControlsTimeoutSec(it)
                    interactionToken++
                },
                onToggleShowGestureHint = {
                    onToggleShowGestureHint(it)
                    interactionToken++
                },
                onUpdateGestureHintOpacityPercent = {
                    onUpdateGestureHintOpacityPercent(it)
                    interactionToken++
                },
                onUpdateGestureHintScale = {
                    onUpdateGestureHintScale(it)
                    interactionToken++
                },
            )
        }

        // Bottom bar: interactive progress bar (left) + playback controls capsule (right) with silky lift/drop
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(MV_CONTROLS_FADE_IN_MS, easing = MvStageEase)) +
                slideInVertically(tween(380, easing = MvStageEase)) { it / 2 },
            exit = fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(300, easing = MvExitEase)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .smoothOrientationTransition(isLandscape = isLandscapeStage, slideOffset = 8.dp)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val controlsCapsule: @Composable (Boolean) -> Unit = { fillWidth ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = chromeBg,
                        border = BorderStroke(1.dp, chromeBorder),
                        shadowElevation = 8.dp,
                        modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                            .testTag("mv_playback_controls_capsule"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (fillWidth) Arrangement.Center else Arrangement.spacedBy(2.dp),
                            modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                                .padding(horizontal = if (fillWidth) 8.dp else 6.dp, vertical = 4.dp),
                        ) {
                            val slotModifier: Modifier = if (fillWidth) Modifier.weight(1f) else Modifier
                            val queueContentDesc = stringResource(R.string.cd_open_queue)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = slotModifier,
                            ) {
                                if (onSelectPlaybackMode != null) {
                                    Box {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .combinedClickable(
                                                    role = Role.Button,
                                                    onClick = {
                                                        interactionToken++
                                                        onOpenQueue()
                                                    },
                                                    onLongClick = {
                                                        interactionToken++
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        showModeMenu = true
                                                    },
                                                )
                                                .semantics { contentDescription = queueContentDesc }
                                                .testTag("mv_queue_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                                contentDescription = null,
                                                tint = chromeInk.copy(alpha = 0.88f),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        PlaybackModeDropdownMenu(
                                            expanded = showModeMenu,
                                            playbackMode = playbackMode,
                                            accentColor = mvAccent,
                                            testTagPrefix = "mv_playback_mode",
                                            onSelectMode = { mode ->
                                                showModeMenu = false
                                                interactionToken++
                                                onSelectPlaybackMode(mode)
                                            },
                                            onDismissRequest = {
                                                showModeMenu = false
                                                interactionToken++
                                            },
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            interactionToken++
                                            onOpenQueue()
                                        },
                                        modifier = Modifier.testTag("mv_queue_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                            contentDescription = queueContentDesc,
                                            tint = chromeInk.copy(alpha = 0.88f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .padding(horizontal = if (fillWidth) 0.dp else 2.dp)
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(chromeInk.copy(alpha = 0.16f)),
                            )

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = slotModifier,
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
                                        tint = chromeInk.copy(alpha = 0.92f),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = slotModifier,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(mvAccent.copy(alpha = if (isDarkTheme) 0.18f else 0.14f))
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
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = slotModifier,
                            ) {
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
                                        tint = chromeInk.copy(alpha = 0.92f),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = slotModifier,
                            ) {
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
                                        tint = if (showSettingsPanel) mvAccent else chromeInk.copy(alpha = 0.84f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (stackProgressAboveControls) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MvProgressBarCapsule(
                            positionMsFlow = positionMsFlow,
                            durationMs = durationMs,
                            accentColor = mvAccent,
                            isDarkTheme = isDarkTheme,
                            onSeekStart = {
                                isSeeking = true
                                interactionToken++
                            },
                            onSeekFinished = { targetMs ->
                                isSeeking = false
                                interactionToken++
                                onSeek(targetMs)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        controlsCapsule(true)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MvProgressBarCapsule(
                            positionMsFlow = positionMsFlow,
                            durationMs = durationMs,
                            accentColor = mvAccent,
                            isDarkTheme = isDarkTheme,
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
                        controlsCapsule(false)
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
    isDarkTheme: Boolean,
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
    val chromeBg = if (isDarkTheme) Color(0x9E0E121D) else Color(0xD6F8FAFF)
    val chromeBorder = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color(0xFF18223A).copy(alpha = 0.10f)
    val chromeInk = if (isDarkTheme) Color.White else Color(0xFF151C2E)

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = chromeBg,
        border = BorderStroke(1.dp, chromeBorder),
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
                color = chromeInk.copy(alpha = 0.88f),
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
                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = chromeInk.copy(alpha = if (isDarkTheme) 0.22f else 0.16f),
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
                color = chromeInk.copy(alpha = 0.68f),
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
    showAgentLabel: Boolean,
    mvFontSizeSp: Float,
    mvTranslationFontSizeSp: Float,
    mvFontWeight: Int,
    mvRubySpacingDp: Float,
    mvHarmonyAsMainLine: Boolean = false,
    mvHarmonyFollowMainStyle: Boolean = true,
    mvHarmonyScale: Float = LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    mvHarmonyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_SIZE_SP,
    mvHarmonyTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
    mvHarmonyFontWeight: Int = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_WEIGHT,
    mvHarmonyRubySizeRatio: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO,
    mvHarmonyRubySpacingDp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SPACING_DP,
    mvSweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    mvSweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    effectStyle: MvLyricEffectStyle,
    followCoverColor: Boolean,
    palette: LyricThemePalette,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    forceCenterAlignment: Boolean = false,
    stackOverlapVertically: Boolean = false,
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
                    tint = palette.activeStart.copy(alpha = 0.75f),
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = stringResource(R.string.mv_no_lyrics),
                    style = MaterialTheme.typography.titleMedium,
                    color = (if (isDarkTheme) Color.White else Color(0xFF151C2E)).copy(alpha = 0.72f),
                )
            }
        }
        return
    }

    val alignedDocument = remember(document, mvHarmonyAsMainLine) {
        val sourceLines = if (mvHarmonyAsMainLine) {
            expandHarmonyLinesAsMain(document.lines)
        } else {
            document.lines
        }
        document.copy(lines = applyArtistAlternatingAlignment(sourceLines, document.metadata.primaryAgentId))
    }
    val hasMultipleSoloArtists = remember(alignedDocument) {
        alignedDocument.hasMultipleSoloArtists
    }
    val docHasWordTiming = remember(alignedDocument) {
        alignedDocument.hasWordTiming
    }

    fun horizontalAlignmentFor(line: LyricLine): Alignment.Horizontal = when {
        forceCenterAlignment -> Alignment.CenterHorizontally
        line.isCentered -> Alignment.CenterHorizontally
        line.isRightAligned -> Alignment.End
        hasMultipleSoloArtists -> Alignment.Start
        else -> Alignment.CenterHorizontally
    }

    val rawPos by positionMsFlow.collectAsStateWithLifecycle()
    val adjustedPos = (rawPos + lyricOffsetMs).coerceAtLeast(0L)

    val activeGap = remember(alignedDocument, adjustedPos) {
        alignedDocument.findActiveGap(adjustedPos)
    }
    val activeIndices = remember(alignedDocument, adjustedPos, activeGap) {
        if (activeGap != null) emptyList() else alignedDocument.findActiveLineIndices(adjustedPos)
    }
    val fallbackIndex = remember(alignedDocument, adjustedPos, activeGap, activeIndices) {
        if (activeGap == null && activeIndices.isEmpty()) {
            alignedDocument.findActiveLineIndex(adjustedPos)
        } else {
            -1
        }
    }

    val isHoldingLastLine = activeGap == null && activeIndices.isEmpty() && fallbackIndex >= 0
    val displayLines: List<LyricLine> = remember(alignedDocument, activeIndices, fallbackIndex) {
        when {
            activeIndices.isNotEmpty() -> activeIndices.mapNotNull { alignedDocument.lines.getOrNull(it) }
            fallbackIndex >= 0 -> listOfNotNull(alignedDocument.lines.getOrNull(fallbackIndex))
            else -> emptyList()
        }
    }

    val activeLineKeys = remember(activeGap, displayLines) {
        if (activeGap != null) emptyList() else displayLines.map { "${it.index}_${it.startMs}" }
    }
    val stageSlots = remember(alignedDocument) { mutableStateMapOf<String, MvStageLineSlot>() }

    LaunchedEffect(activeGap, displayLines, isHoldingLastLine) {
        val now = SystemClock.uptimeMillis()
        if (activeGap != null || displayLines.isEmpty()) {
            stageSlots.entries.toList().forEach { (k, slot) ->
                if (slot.isActive) {
                    stageSlots[k] = slot.copy(isActive = false, exitingSinceMs = now)
                }
            }
        } else {
            val count = displayLines.size
            val incomingKeys = HashSet<String>(count)
            displayLines.forEachIndexed { idx, line ->
                val k = "${line.index}_${line.startMs}"
                incomingKeys.add(k)
                val existing = stageSlots[k]
                val isSec = idx > 0 || (!mvHarmonyAsMainLine && line.isBackground)
                if (existing != null) {
                    // Keep the exact same Composable alive so continuing lines glide smoothly!
                    stageSlots[k] = existing.copy(
                        line = line,
                        isActive = true,
                        isHolding = isHoldingLastLine,
                        slotIndex = idx,
                        slotCount = count,
                        isSecondary = isSec,
                        exitingSinceMs = null,
                    )
                } else {
                    stageSlots[k] = MvStageLineSlot(
                        key = k,
                        line = line,
                        isActive = true,
                        isHolding = isHoldingLastLine,
                        slotIndex = idx,
                        slotCount = count,
                        isSecondary = isSec,
                        exitingSinceMs = null,
                    )
                }
            }
            stageSlots.entries.toList().forEach { (k, slot) ->
                if (k !in incomingKeys && slot.isActive) {
                    stageSlots[k] = slot.copy(isActive = false, isHolding = false, exitingSinceMs = now)
                }
            }
        }
    }

    val livePos by rememberUpdatedState(adjustedPos)
    val density = LocalDensity.current
    val enterDriftPx = remember(density) { with(density) { 40.dp.toPx() } }
    val exitDriftPx = remember(density) { with(density) { 42.dp.toPx() } }
    val splitDividerColor = remember(palette.activeStart, isDarkTheme) {
        if (isDarkTheme) {
            softenMvTint(palette.activeStart, whiteMix = 0.58f).copy(alpha = 0.36f)
        } else {
            lerp(palette.activeStart, Color(0xFF1D2842), 0.28f).copy(alpha = 0.30f)
        }
    }
    val heroFontSp = mvFontSizeSp.coerceIn(
        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
    )

    // Keep track of last non-null gap so the interlude card fades out gracefully instead of disappearing instantly
    var lastGap by remember { mutableStateOf<LyricGap?>(null) }
    LaunchedEffect(activeGap) {
        if (activeGap != null) lastGap = activeGap
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val stageWidthDp = if (constraints.hasBoundedWidth) maxWidth.value else 800f
        val stageMaxHeightDp = if (constraints.hasBoundedHeight) maxHeight.value else 360f
        val stageWidthPx = with(density) { maxWidth.toPx() }
        val singleLineHeightBudgetDp = (stageMaxHeightDp - 80f).coerceAtLeast(120f)
        val previewHeightBudgetDp = (stageMaxHeightDp - 140f).coerceAtLeast(88f)
        val activeCount = if (activeGap != null) 0 else displayLines.size
        val dividerHeightDp = (stageMaxHeightDp * 0.38f).coerceIn(58f, 132f).dp
        val dividerWidthDp = (stageWidthDp * 0.56f).coerceIn(110f, 260f).dp

        fun verticalSlotStrideDp(count: Int): Float {
            if (count <= 1) return 0f
            val maxBandDp = (stageMaxHeightDp - 96f).coerceAtLeast(160f)
            val targetBandDp = (stageMaxHeightDp * if (count == 2) 0.60f else 0.72f)
                .coerceAtMost(maxBandDp)
            return (targetBandDp / count.toFloat()).coerceIn(
                minimumValue = (maxBandDp / count.toFloat()).coerceAtMost(88f),
                maximumValue = 236f,
            )
        }

        // Smooth interlude countdown overlay
        AnimatedVisibility(
            visible = activeGap != null,
            enter = fadeIn(tween(460, easing = MvStageEase)) +
                scaleIn(initialScale = 0.92f, animationSpec = tween(520, easing = MvStageEase)) +
                slideInVertically(tween(520, easing = MvStageEase)) { (enterDriftPx * 0.65f).roundToInt() },
            exit = fadeOut(tween(340, easing = MvExitEase)) +
                scaleOut(targetScale = 0.94f, animationSpec = tween(360, easing = MvExitEase)) +
                slideOutVertically(tween(360, easing = MvExitEase)) { -(exitDriftPx * 0.55f).roundToInt() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            val gap = activeGap ?: lastGap
            if (gap != null) {
                val nextLine = remember(alignedDocument, gap.nextLineIndex) {
                    alignedDocument.lines.getOrNull(gap.nextLineIndex)
                }
                val interludeAlign = nextLine?.let(::horizontalAlignmentFor) ?: Alignment.CenterHorizontally
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = interludeAlign,
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    MvInterludeCountdown(
                        gap = gap,
                        positionMs = livePos,
                        palette = palette,
                        isDarkTheme = isDarkTheme,
                    )
                    if (nextLine != null) {
                        MvUpcomingLinePreview(
                            line = nextLine,
                            baseFontSizeSp = (heroFontSp * 0.62f).coerceIn(18f, 120f),
                            fontWeight = mvFontWeight,
                            showRuby = showRuby,
                            showTranslation = showTranslation,
                            showAgentLabel = showAgentLabel && shouldShowAgentLabelAt(alignedDocument.lines, gap.nextLineIndex),
                            translationFontSizeSp = mvTranslationFontSizeSp,
                            remainingSec = gap.remainingSeconds(livePos),
                            isDarkTheme = isDarkTheme,
                            rubyPosition = rubyPosition,
                            rubySpacingDp = mvRubySpacingDp,
                            horizontalAlignment = interludeAlign,
                            availableHeightDp = previewHeightBudgetDp,
                        )
                    }
                }
            }
        }

        // Smooth fading dividers between overlapping duet/trio slots (horizontal in portrait, vertical in landscape)
        if (activeCount >= 2 || stageSlots.values.any { it.slotCount >= 2 }) {
            val dividerCount = (activeCount - 1).coerceAtLeast(0)
            val activeStridePx = with(density) { verticalSlotStrideDp(activeCount).dp.toPx() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (activeCount >= 2) Modifier.testTag("mv_overlap_lyrics_row") else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                for (d in 0 until 2) {
                    val showDiv = d < dividerCount
                    val targetDivX = if (!stackOverlapVertically && activeCount >= 2) {
                        (((d + 1) - activeCount * 0.5f) * (stageWidthPx / activeCount.toFloat()))
                    } else {
                        0f
                    }
                    val targetDivY = if (stackOverlapVertically && activeCount >= 2) {
                        (((d + 1) - activeCount * 0.5f) * activeStridePx)
                    } else {
                        0f
                    }
                    val animDivOffsetX by animateFloatAsState(
                        targetValue = targetDivX,
                        animationSpec = MvSlideSpring,
                        label = "mv_divider_x_$d",
                    )
                    val animDivOffsetY by animateFloatAsState(
                        targetValue = targetDivY,
                        animationSpec = MvSlideSpring,
                        label = "mv_divider_y_$d",
                    )
                    AnimatedVisibility(
                        visible = showDiv,
                        enter = fadeIn(tween(420, delayMillis = 60, easing = MvStageEase)) +
                            scaleIn(initialScale = 0.4f, animationSpec = tween(460, easing = MvStageEase)),
                        exit = fadeOut(tween(260, easing = MvExitEase)) +
                            scaleOut(targetScale = 0.4f, animationSpec = tween(260, easing = MvExitEase)),
                        modifier = Modifier.graphicsLayer {
                            translationX = animDivOffsetX
                            translationY = animDivOffsetY
                        },
                    ) {
                        if (stackOverlapVertically) {
                            Box(
                                modifier = Modifier
                                    .width(dividerWidthDp)
                                    .height(1.2.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                splitDividerColor,
                                                Color.Transparent,
                                            ),
                                        ),
                                    ),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .width(1.2.dp)
                                    .height(dividerHeightDp)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                splitDividerColor,
                                                Color.Transparent,
                                            ),
                                        ),
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Persistent keyed line slots: continuing lines glide & rescale smoothly without tearing down
        val renderedSlots = stageSlots.values.toList()
        renderedSlots.forEach { slot ->
            key(slot.key) {
                val useVerticalStack = stackOverlapVertically && slot.slotCount >= 2
                val slotStrideDp = if (useVerticalStack) verticalSlotStrideDp(slot.slotCount) else 0f
                val slotStridePx = with(density) { slotStrideDp.dp.toPx() }
                val baseSlotCenterX = if (slot.slotCount <= 1 || useVerticalStack) {
                    0f
                } else {
                    (slot.slotIndex - (slot.slotCount - 1) * 0.5f) * (stageWidthPx / slot.slotCount.toFloat())
                }
                val baseSlotCenterY = if (useVerticalStack) {
                    (slot.slotIndex - (slot.slotCount - 1) * 0.5f) * slotStridePx
                } else {
                    0f
                }
                val slotHorizontalAlignment = if (slot.slotCount <= 1 || useVerticalStack) {
                    horizontalAlignmentFor(slot.line)
                } else {
                    Alignment.CenterHorizontally
                }
                val baseOverlapScale = computeMvOverlapScale(slot.slotCount)
                val targetSlotScale = if (useVerticalStack) {
                    baseOverlapScale
                } else {
                    computeSafeMvSlotScale(
                        line = slot.line,
                        heroFontSp = heroFontSp,
                        stageWidthDp = stageWidthDp,
                        slotCount = slot.slotCount,
                        baseOverlapScale = baseOverlapScale,
                    )
                }
                val slotAvailableHeightDp = if (useVerticalStack) {
                    (slotStrideDp - 28f).coerceAtLeast(64f)
                } else {
                    singleLineHeightBudgetDp
                }

                val slotLineIndex = alignedDocument.lines.indexOfFirst {
                    it.index == slot.line.index && it.startMs == slot.line.startMs
                }
                MvStageAnimatedLineSlot(
                    slot = slot,
                    targetOffsetX = baseSlotCenterX,
                    targetOffsetY = baseSlotCenterY,
                    targetSlotScale = targetSlotScale,
                    enterDriftPx = enterDriftPx,
                    exitDriftPx = exitDriftPx,
                    positionMs = livePos,
                    heroFontSp = heroFontSp,
                    showRuby = showRuby,
                    showTranslation = showTranslation,
                    showAgentLabel = showAgentLabel && shouldShowAgentLabelAt(alignedDocument.lines, slotLineIndex),
                    translationFontSizeSp = mvTranslationFontSizeSp,
                    palette = palette,
                    fontWeight = mvFontWeight,
                    isDarkTheme = isDarkTheme,
                    effectStyle = effectStyle,
                    followCoverColor = followCoverColor,
                    rubyPosition = rubyPosition,
                    rubySpacingDp = mvRubySpacingDp,
                    sweepBlurDp = mvSweepBlurDp,
                    sweepFeatherDp = mvSweepFeatherDp,
                    harmonyFollowMainStyle = mvHarmonyFollowMainStyle,
                    harmonyScale = mvHarmonyScale,
                    harmonyFontSizeSp = mvHarmonyFontSizeSp,
                    harmonyTranslationFontSizeSp = mvHarmonyTranslationFontSizeSp,
                    harmonyFontWeight = mvHarmonyFontWeight,
                    harmonyRubySizeRatio = mvHarmonyRubySizeRatio,
                    harmonyRubySpacingDp = mvHarmonyRubySpacingDp,
                    horizontalAlignment = slotHorizontalAlignment,
                    availableHeightDp = slotAvailableHeightDp,
                    forceWordTiming = docHasWordTiming,
                    onExitFinished = { finishedKey ->
                        val current = stageSlots[finishedKey]
                        if (current != null && !current.isActive) {
                            stageSlots.remove(finishedKey)
                        }
                    },
                )
            }
        }

        // Keep testTag visible cleanly if activeCount >= 2 with zero height impact
        if (activeLineKeys.size >= 2 && stageSlots.values.none { it.slotCount >= 2 }) {
            Spacer(modifier = Modifier.testTag("mv_overlap_lyrics_row"))
        }
    }
}

private data class MvStageLineSlot(
    val key: String,
    val line: LyricLine,
    val isActive: Boolean,
    val isHolding: Boolean,
    val slotIndex: Int,
    val slotCount: Int,
    val isSecondary: Boolean,
    val exitingSinceMs: Long?,
)

private fun computeSafeMvSlotScale(
    line: LyricLine,
    heroFontSp: Float,
    stageWidthDp: Float,
    slotCount: Int,
    baseOverlapScale: Float,
): Float {
    if (slotCount <= 1) return 1.0f
    val layoutWidthDp = (stageWidthDp - 32f).coerceAtLeast(180f)
    val slotTargetWidthDp = ((stageWidthDp - 24f * (slotCount - 1) - 24f) / slotCount.toFloat())
        .coerceAtLeast(120f)
    val visualUnits = line.plainText.sumOf { ch -> if (ch.code > 0x7F) 2 else 1 }.coerceAtLeast(1)
    val estimatedWidthDp = (visualUnits * heroFontSp * 0.62f).coerceIn(80f, layoutWidthDp)
    val fitScale = (slotTargetWidthDp / estimatedWidthDp).coerceIn(0.34f, 1.0f)
    return minOf(baseOverlapScale, fitScale).coerceIn(0.34f, 1.0f)
}

@Composable
private fun MvStageAnimatedLineSlot(
    slot: MvStageLineSlot,
    targetOffsetX: Float,
    targetOffsetY: Float = 0f,
    targetSlotScale: Float,
    enterDriftPx: Float,
    exitDriftPx: Float,
    positionMs: Long,
    heroFontSp: Float,
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    translationFontSizeSp: Float,
    palette: LyricThemePalette,
    fontWeight: Int,
    isDarkTheme: Boolean,
    effectStyle: MvLyricEffectStyle,
    followCoverColor: Boolean,
    rubyPosition: RubyPosition,
    rubySpacingDp: Float,
    sweepBlurDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_BLUR_DP,
    sweepFeatherDp: Float = StylePreferencesRepository.DEFAULT_MV_SWEEP_FEATHER_DP,
    harmonyFollowMainStyle: Boolean = true,
    harmonyScale: Float = LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    harmonyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_SIZE_SP,
    harmonyTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
    harmonyFontWeight: Int = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_WEIGHT,
    harmonyRubySizeRatio: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO,
    harmonyRubySpacingDp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SPACING_DP,
    horizontalAlignment: Alignment.Horizontal,
    availableHeightDp: Float,
    forceWordTiming: Boolean = false,
    onExitFinished: (String) -> Unit,
) {
    // Initialize position & scale directly at target so new duet lines float in at their own slot
    val offsetX = remember { Animatable(targetOffsetX) }
    val offsetY = remember { Animatable(targetOffsetY) }
    val slotScale = remember { Animatable(targetSlotScale) }
    val visibility = remember { Animatable(0f) }
    val driftY = remember { Animatable(enterDriftPx) }
    val depthScale = remember { Animatable(0.90f) }
    val latestOnExitFinished by rememberUpdatedState(onExitFinished)

    LaunchedEffect(targetOffsetX) {
        if (slot.isActive) {
            offsetX.animateTo(targetOffsetX, animationSpec = MvSlideSpring)
        }
    }
    LaunchedEffect(targetOffsetY) {
        if (slot.isActive) {
            offsetY.animateTo(targetOffsetY, animationSpec = MvSlideSpring)
        }
    }
    LaunchedEffect(targetSlotScale) {
        if (slot.isActive) {
            slotScale.animateTo(targetSlotScale, animationSpec = MvScaleSpring)
        }
    }
    LaunchedEffect(slot.isActive) {
        if (slot.isActive) {
            launch { visibility.animateTo(1f, tween(durationMillis = 440, easing = MvStageEase)) }
            launch { driftY.animateTo(0f, tween(durationMillis = 540, easing = MvStageEase)) }
            launch { depthScale.animateTo(1f, animationSpec = MvScaleSpring) }
        } else {
            coroutineScope {
                launch { visibility.animateTo(0f, tween(durationMillis = MV_LINE_EXIT_MS - 40, easing = MvExitEase)) }
                launch { driftY.animateTo(-exitDriftPx, tween(durationMillis = MV_LINE_EXIT_MS, easing = MvExitEase)) }
                launch { depthScale.animateTo(0.89f, tween(durationMillis = MV_LINE_EXIT_MS, easing = MvExitEase)) }
            }
            latestOnExitFinished(slot.key)
        }
    }

    val slotTransformOrigin = when (horizontalAlignment) {
        Alignment.Start -> TransformOrigin(0f, 0.5f)
        Alignment.End -> TransformOrigin(1f, 0.5f)
        else -> TransformOrigin.Center
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp)
            .graphicsLayer {
                clip = false
                transformOrigin = slotTransformOrigin
                translationX = offsetX.value
                translationY = offsetY.value + driftY.value
                val s = slotScale.value * depthScale.value
                scaleX = s
                scaleY = s
                alpha = visibility.value.coerceIn(0f, 1f)
            },
        contentAlignment = when (horizontalAlignment) {
            Alignment.Start -> Alignment.CenterStart
            Alignment.End -> Alignment.CenterEnd
            else -> Alignment.Center
        },
    ) {
        MvKineticLyricLine(
            line = slot.line,
            positionMs = positionMs,
            baseFontSizeSp = heroFontSp,
            overlapScale = 1.0f,
            showRuby = showRuby,
            showTranslation = showTranslation,
            showAgentLabel = showAgentLabel,
            translationFontSizeSp = translationFontSizeSp,
            palette = palette,
            fontWeight = fontWeight,
            isDarkTheme = isDarkTheme,
            isFadingBetweenLines = slot.isHolding || !slot.isActive,
            isSecondaryOverlap = slot.isSecondary,
            rubyPosition = rubyPosition,
            rubySpacingDp = rubySpacingDp,
            sweepBlurDp = sweepBlurDp,
            sweepFeatherDp = sweepFeatherDp,
            harmonyFollowMainStyle = harmonyFollowMainStyle,
            harmonyScale = harmonyScale,
            harmonyFontSizeSp = harmonyFontSizeSp,
            harmonyTranslationFontSizeSp = harmonyTranslationFontSizeSp,
            harmonyFontWeight = harmonyFontWeight,
            harmonyRubySizeRatio = harmonyRubySizeRatio,
            harmonyRubySpacingDp = harmonyRubySpacingDp,
            horizontalAlignment = horizontalAlignment,
            availableHeightDp = availableHeightDp,
            forceWordTiming = forceWordTiming,
            effectStyle = effectStyle,
            followCoverColor = followCoverColor,
        )
    }
}

@Composable
private fun MvInterludeCountdown(
    gap: LyricGap,
    positionMs: Long,
    palette: LyricThemePalette,
    isDarkTheme: Boolean,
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

    val dotColor = remember(palette.activeStart, isDarkTheme) {
        if (isDarkTheme) {
            softenMvTint(palette.activeStart, whiteMix = 0.65f)
        } else {
            lerp(palette.activeStart, Color(0xFF1A243C), 0.32f)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (isDarkTheme) Color(0x400C101A) else Color(0x88F5F7FD))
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
private fun MvSettingsCard(
    showRuby: Boolean,
    showTranslation: Boolean,
    showAgentLabel: Boolean,
    mvOrientationMode: ScreenOrientationMode,
    useCoverAsBg: Boolean,
    mvBgDimPercent: Int,
    mvCoverMotionEnabled: Boolean = true,
    dynamicBackgroundEnabled: Boolean,
    backgroundStyle: MvBackgroundStyle,
    mvFontSizeSp: Float,
    mvTranslationFontSizeSp: Float,
    mvFontWeight: Int,
    mvRubySpacingDp: Float,
    mvHarmonyAsMainLine: Boolean = false,
    mvHarmonyFollowMainStyle: Boolean = true,
    mvHarmonyScale: Float = LyricVisualStyle.DEFAULT_MV_HARMONY_SCALE,
    mvHarmonyFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_SIZE_SP,
    mvHarmonyTranslationFontSizeSp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
    mvHarmonyFontWeight: Int = StylePreferencesRepository.DEFAULT_MV_HARMONY_FONT_WEIGHT,
    mvHarmonyRubySizeRatio: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SIZE_RATIO,
    mvHarmonyRubySpacingDp: Float = StylePreferencesRepository.DEFAULT_MV_HARMONY_RUBY_SPACING_DP,
    trackInfoScale: Float,
    lyricEffectStyle: MvLyricEffectStyle,
    isLandscapeStage: Boolean = true,
    followCoverColor: Boolean,
    karaokeFontSizeSp: Float,
    karaokeTranslationFontSizeSp: Float,
    karaokeRubyFontSizeSp: Float,
    karaokeFontWeight: Int,
    karaokeBorderWidthDp: Float,
    karaokeSungBorderColorArgb: Int,
    karaokeUnsungBorderColorArgb: Int,
    karaokeRubySpacingDp: Float,
    karaokeRubyPosition: RubyPosition,
    karaokeColorSource: KaraokeColorSource,
    karaokeEnhancedColorContrast: Boolean,
    karaokeCustomColorArgb: Int,
    karaokeOverflowMode: KaraokeOverflowMode,
    karaokeCountdownStyle: KaraokeCountdownStyle,
    karaokeCountdownScale: Float,
    karaokeCountdownBorderWidthDp: Float,
    karaokeCountdownColorSource: KaraokeCountdownColorSource,
    karaokeCountdownCustomColorArgb: Int,
    mvSweepBlurDp: Float,
    mvSweepFeatherDp: Float,
    controlsAlwaysVisible: Boolean,
    trackInfoAlwaysVisible: Boolean = true,
    controlsTimeoutSec: Int,
    showGestureHint: Boolean = true,
    gestureHintOpacityPercent: Int = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_OPACITY_PERCENT,
    gestureHintScale: Float = StylePreferencesRepository.DEFAULT_MV_GESTURE_HINT_SCALE,
    maxHeight: Dp,
    accentColor: Color,
    isDarkTheme: Boolean,
    onToggleShowRuby: (Boolean) -> Unit,
    onToggleShowTranslation: (Boolean) -> Unit,
    onToggleShowAgentLabel: (Boolean) -> Unit,
    onSelectMvOrientationMode: (ScreenOrientationMode) -> Unit,
    onToggleUseCoverAsBg: (Boolean) -> Unit,
    onUpdateMvBgDimPercent: (Int) -> Unit,
    onToggleMvCoverMotion: (Boolean) -> Unit = {},
    onToggleDynamicBackground: (Boolean) -> Unit,
    onSelectBackgroundStyle: (MvBackgroundStyle) -> Unit,
    onUpdateMvFontSizeSp: (Float) -> Unit,
    onUpdateMvTranslationFontSizeSp: (Float) -> Unit,
    onUpdateMvFontWeight: (Int) -> Unit,
    onUpdateMvRubySpacingDp: (Float) -> Unit,
    onToggleMvHarmonyAsMainLine: (Boolean) -> Unit = {},
    onToggleMvHarmonyFollowMainStyle: (Boolean) -> Unit = {},
    onUpdateMvHarmonyScale: (Float) -> Unit = {},
    onUpdateMvHarmonyFontSizeSp: (Float) -> Unit = {},
    onUpdateMvHarmonyTranslationFontSizeSp: (Float) -> Unit = {},
    onUpdateMvHarmonyFontWeight: (Int) -> Unit = {},
    onUpdateMvHarmonyRubySizeRatio: (Float) -> Unit = {},
    onUpdateMvHarmonyRubySpacingDp: (Float) -> Unit = {},
    onUpdateTrackInfoScale: (Float) -> Unit,
    onSelectLyricEffectStyle: (MvLyricEffectStyle) -> Unit,
    onToggleFollowCoverColor: (Boolean) -> Unit,
    onUpdateKaraokeFontSizeSp: (Float) -> Unit,
    onUpdateKaraokeTranslationFontSizeSp: (Float) -> Unit,
    onUpdateKaraokeRubyFontSizeSp: (Float) -> Unit,
    onUpdateKaraokeFontWeight: (Int) -> Unit,
    onUpdateKaraokeBorderWidthDp: (Float) -> Unit,
    onUpdateKaraokeSungBorderColorArgb: (Int) -> Unit,
    onUpdateKaraokeUnsungBorderColorArgb: (Int) -> Unit,
    onUpdateKaraokeRubySpacingDp: (Float) -> Unit,
    onSelectKaraokeRubyPosition: (RubyPosition) -> Unit,
    onSelectKaraokeColorSource: (KaraokeColorSource) -> Unit,
    onToggleKaraokeEnhancedColorContrast: (Boolean) -> Unit,
    onUpdateKaraokeCustomColorArgb: (Int) -> Unit,
    onSelectKaraokeOverflowMode: (KaraokeOverflowMode) -> Unit,
    onSelectKaraokeCountdownStyle: (KaraokeCountdownStyle) -> Unit,
    onUpdateKaraokeCountdownScale: (Float) -> Unit,
    onUpdateKaraokeCountdownBorderWidthDp: (Float) -> Unit,
    onSelectKaraokeCountdownColorSource: (KaraokeCountdownColorSource) -> Unit,
    onUpdateKaraokeCountdownCustomColorArgb: (Int) -> Unit,
    onUpdateMvSweepBlurDp: (Float) -> Unit,
    onUpdateMvSweepFeatherDp: (Float) -> Unit,
    onToggleControlsAlwaysVisible: (Boolean) -> Unit,
    onToggleTrackInfoAlwaysVisible: (Boolean) -> Unit = {},
    onUpdateControlsTimeoutSec: (Int) -> Unit,
    onToggleShowGestureHint: (Boolean) -> Unit = {},
    onUpdateGestureHintOpacityPercent: (Int) -> Unit = {},
    onUpdateGestureHintScale: (Float) -> Unit = {},
) {
    val isKaraokeOverriding = lyricEffectStyle == MvLyricEffectStyle.KARAOKE_CLASSIC
    val weightLabel = remember(mvFontWeight) { formatFontWeightLabel(mvFontWeight) }
    val harmonyWeightLabel = remember(mvHarmonyFontWeight) { formatFontWeightLabel(mvHarmonyFontWeight) }
    val karaokeWeightLabel = remember(karaokeFontWeight) { formatFontWeightLabel(karaokeFontWeight) }
    val cardBg = if (isDarkTheme) Color(0xE6111623) else Color(0xF0F7F9FE)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color(0xFF18223A).copy(alpha = 0.10f)
    val ink = if (isDarkTheme) Color.White else Color(0xFF141B2D)
    val dividerColor = ink.copy(alpha = 0.08f)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = 12.dp,
        modifier = Modifier
            .width(332.dp)
            .heightIn(max = maxHeight)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {}
            .testTag("mv_settings_card"),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.mv_settings_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ink,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_ruby),
                subtitle = stringResource(R.string.mv_setting_ruby_desc),
                checked = showRuby,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleShowRuby,
                testTag = "mv_setting_ruby_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_translation),
                subtitle = stringResource(R.string.mv_setting_translation_desc),
                checked = showTranslation,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleShowTranslation,
                testTag = "mv_setting_translation_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_agent_label),
                subtitle = stringResource(R.string.mv_setting_agent_label_desc),
                checked = showAgentLabel,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleShowAgentLabel,
                testTag = "mv_setting_agent_label_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.mv_setting_orientation_title),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ink.copy(alpha = 0.88f),
                )
                val mvOrientRows = listOf(
                    listOf(
                        ScreenOrientationMode.SYSTEM to R.string.mv_setting_orientation_follow_global,
                        ScreenOrientationMode.FULL_SENSOR to R.string.mv_setting_orientation_full_sensor,
                    ),
                    listOf(
                        ScreenOrientationMode.LANDSCAPE to R.string.mv_setting_orientation_landscape,
                        ScreenOrientationMode.PORTRAIT to R.string.mv_setting_orientation_portrait,
                    ),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    mvOrientRows.forEach { rowOptions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowOptions.forEach { (mode, labelRes) ->
                                val selected = mvOrientationMode == mode
                                Surface(
                                    onClick = { onSelectMvOrientationMode(mode) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) {
                                        accentColor.copy(alpha = if (isDarkTheme) 0.24f else 0.16f)
                                    } else {
                                        ink.copy(alpha = 0.055f)
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.dp else 0.5.dp,
                                        color = if (selected) {
                                            accentColor.copy(alpha = 0.85f)
                                        } else {
                                            ink.copy(alpha = 0.14f)
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("mv_orientation_${mode.name.lowercase()}"),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            ),
                                            color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            // Background style gallery
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.mv_setting_bg_style),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ink.copy(alpha = 0.88f),
                )
                val rows = remember { MvBackgroundStyle.entries.chunked(2) }
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { style ->
                            val selected = style == backgroundStyle
                            Surface(
                                onClick = { onSelectBackgroundStyle(style) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    accentColor.copy(alpha = if (isDarkTheme) 0.24f else 0.16f)
                                } else {
                                    ink.copy(alpha = 0.055f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) {
                                        accentColor.copy(alpha = 0.85f)
                                    } else {
                                        ink.copy(alpha = 0.14f)
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mv_bg_style_${style.name.lowercase()}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = stringResource(style.labelRes),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) ink else ink.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            val clampedDim = mvBgDimPercent.coerceIn(
                StylePreferencesRepository.MIN_MV_BG_DIM_PERCENT,
                StylePreferencesRepository.MAX_MV_BG_DIM_PERCENT,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_bg_dim),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_bg_dim_value, clampedDim),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = clampedDim.toFloat(),
                    onValueChange = { raw ->
                        onUpdateMvBgDimPercent(
                            raw.roundToInt().coerceIn(
                                StylePreferencesRepository.MIN_MV_BG_DIM_PERCENT,
                                StylePreferencesRepository.MAX_MV_BG_DIM_PERCENT,
                            ),
                        )
                    },
                    valueRange = StylePreferencesRepository.MIN_MV_BG_DIM_PERCENT.toFloat()..StylePreferencesRepository.MAX_MV_BG_DIM_PERCENT.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_bg_dim_slider"),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_dynamic_bg),
                subtitle = stringResource(R.string.mv_setting_dynamic_bg_desc),
                checked = dynamicBackgroundEnabled,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleDynamicBackground,
                testTag = "mv_setting_dynamic_bg_switch",
            )
            if (backgroundStyle == MvBackgroundStyle.COVER_GLOW || backgroundStyle == MvBackgroundStyle.COVER_CLEAR_GLOW) {
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                MvSettingToggleRow(
                    title = stringResource(R.string.mv_setting_cover_motion),
                    subtitle = stringResource(R.string.mv_setting_cover_motion_desc),
                    checked = mvCoverMotionEnabled,
                    enabled = dynamicBackgroundEnabled,
                    accentColor = accentColor,
                    isDarkTheme = isDarkTheme,
                    onCheckedChange = onToggleMvCoverMotion,
                    testTag = "mv_setting_cover_motion_switch",
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_follow_cover_color),
                subtitle = if (isKaraokeOverriding) {
                    stringResource(R.string.mv_karaoke_override_hint)
                } else {
                    stringResource(R.string.mv_setting_follow_cover_color_desc)
                },
                checked = followCoverColor,
                enabled = !isKaraokeOverriding,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleFollowCoverColor,
                testTag = "mv_setting_follow_cover_color_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            // Lyric kinetic effect style gallery (18 styles)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.mv_setting_lyric_effect),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ink.copy(alpha = 0.88f),
                )
                val karaokeStyle = MvLyricEffectStyle.KARAOKE_CLASSIC
                val karaokeSelected = lyricEffectStyle == karaokeStyle
                val karaokeEnabled = !karaokeStyle.landscapeOnly || isLandscapeStage
                Surface(
                    onClick = {
                        if (karaokeEnabled) {
                            onSelectLyricEffectStyle(karaokeStyle)
                        }
                    },
                    enabled = karaokeEnabled,
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        karaokeSelected && karaokeEnabled -> accentColor.copy(alpha = if (isDarkTheme) 0.26f else 0.18f)
                        !karaokeEnabled -> ink.copy(alpha = 0.03f)
                        else -> ink.copy(alpha = 0.07f)
                    },
                    border = BorderStroke(
                        width = if (karaokeSelected && karaokeEnabled) 1.2.dp else 0.6.dp,
                        color = when {
                            karaokeSelected && karaokeEnabled -> accentColor.copy(alpha = 0.90f)
                            !karaokeEnabled -> ink.copy(alpha = 0.09f)
                            else -> ink.copy(alpha = 0.18f)
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mv_effect_${karaokeStyle.name.lowercase()}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(karaokeStyle.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (karaokeSelected && karaokeEnabled) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = when {
                                !karaokeEnabled -> ink.copy(alpha = 0.36f)
                                karaokeSelected -> ink
                                else -> ink.copy(alpha = 0.88f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Dedicated Karaoke Classic customization panel (does NOT affect other lyric effect styles)
                AnimatedVisibility(
                    visible = isKaraokeOverriding,
                    enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        expandVertically(tween(280, easing = MvStageEase)),
                    exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                        shrinkVertically(tween(220, easing = MvExitEase)),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accentColor.copy(alpha = if (isDarkTheme) 0.09f else 0.07f),
                        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.34f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .testTag("mv_karaoke_dedicated_settings_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.mv_karaoke_settings_title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = accentColor,
                            )

                            // Dynamic solid color source selector (Follow global / Cover / System)
                            Text(
                                text = stringResource(R.string.mv_karaoke_color_source),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = ink.copy(alpha = 0.88f),
                            )
                            val dynamicSources = remember {
                                KaraokeColorSource.entries.filterNot { it == KaraokeColorSource.CUSTOM }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                dynamicSources.forEach { source ->
                                    val selected = karaokeColorSource == source
                                    Surface(
                                        onClick = { onSelectKaraokeColorSource(source) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            accentColor.copy(alpha = if (isDarkTheme) 0.28f else 0.20f)
                                        } else {
                                            ink.copy(alpha = 0.055f)
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.dp else 0.5.dp,
                                            color = if (selected) accentColor.copy(alpha = 0.90f) else ink.copy(alpha = 0.14f),
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("mv_karaoke_color_${source.name.lowercase()}"),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(source.labelRes),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                ),
                                                color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                }
                            }

                            MvSettingToggleRow(
                                title = stringResource(R.string.style_enhanced_sweep_contrast),
                                subtitle = stringResource(R.string.mv_karaoke_enhanced_color_contrast_desc),
                                checked = karaokeEnhancedColorContrast,
                                accentColor = accentColor,
                                isDarkTheme = isDarkTheme,
                                onCheckedChange = onToggleKaraokeEnhancedColorContrast,
                                testTag = "mv_karaoke_switch_enhanced_color_contrast",
                            )

                            // 12 curated solid KTV color presets (2 x 6 grid)
                            val opaqueCustomArgb = karaokeCustomColorArgb or 0xFF000000.toInt()
                            val customHex = remember(opaqueCustomArgb) {
                                String.format(Locale.US, "#%06X", opaqueCustomArgb and 0x00FFFFFF)
                            }
                            Text(
                                text = stringResource(R.string.mv_karaoke_solid_presets),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = ink.copy(alpha = 0.88f),
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                KARAOKE_SOLID_PRESETS.chunked(6).forEach { rowColors ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        rowColors.forEach { presetArgb ->
                                            val opaquePreset = presetArgb or 0xFF000000.toInt()
                                            val swatchColor = Color(opaquePreset)
                                            val hexCode = String.format(Locale.US, "#%06X", opaquePreset and 0x00FFFFFF)
                                            val hexTag = String.format(Locale.US, "%06x", opaquePreset and 0x00FFFFFF)
                                            val swatchSelected = karaokeColorSource == KaraokeColorSource.CUSTOM &&
                                                opaqueCustomArgb == opaquePreset
                                            val swatchCd = stringResource(R.string.mv_karaoke_color_swatch_cd, hexCode)
                                            val checkTint = if (swatchColor.luminance() > 0.55f) {
                                                Color(0xFF101828)
                                            } else {
                                                Color.White
                                            }
                                            Surface(
                                                onClick = {
                                                    onSelectKaraokeColorSource(KaraokeColorSource.CUSTOM)
                                                    onUpdateKaraokeCustomColorArgb(opaquePreset)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color.Transparent,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .semantics { contentDescription = swatchCd }
                                                    .testTag("mv_karaoke_swatch_$hexTag"),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = swatchColor,
                                                        border = BorderStroke(
                                                            width = if (swatchSelected) 2.5.dp else 1.dp,
                                                            color = if (swatchSelected) {
                                                                ink
                                                            } else {
                                                                ink.copy(alpha = 0.22f)
                                                            },
                                                        ),
                                                        modifier = Modifier.size(30.dp),
                                                    ) {
                                                        if (swatchSelected) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Check,
                                                                    contentDescription = null,
                                                                    tint = checkTint,
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Expandable RGB fine-tuning when a custom solid color is active
                            AnimatedVisibility(
                                visible = karaokeColorSource == KaraokeColorSource.CUSTOM,
                                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
                            ) {
                                val r = (opaqueCustomArgb shr 16) and 0xFF
                                val g = (opaqueCustomArgb shr 8) and 0xFF
                                val b = opaqueCustomArgb and 0xFF
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.mv_karaoke_rgb_custom),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                            color = ink.copy(alpha = 0.84f),
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(opaqueCustomArgb),
                                                border = BorderStroke(1.dp, ink.copy(alpha = 0.28f)),
                                                modifier = Modifier.size(14.dp),
                                            ) {}
                                            Text(
                                                text = customHex,
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                                color = ink.copy(alpha = 0.90f),
                                            )
                                        }
                                    }
                                    val channels = listOf(
                                        Triple("R", r, Color(0xFFFF5252)),
                                        Triple("G", g, Color(0xFF4CAF50)),
                                        Triple("B", b, Color(0xFF448AFF)),
                                    )
                                    channels.forEach { (label, value, channelColor) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMono,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = channelColor,
                                                modifier = Modifier.width(14.dp),
                                            )
                                            Slider(
                                                value = value.toFloat(),
                                                onValueChange = { raw ->
                                                    val next = raw.roundToInt().coerceIn(0, 255)
                                                    val nextArgb = when (label) {
                                                        "R" -> (0xFF shl 24) or (next shl 16) or (g shl 8) or b
                                                        "G" -> (0xFF shl 24) or (r shl 16) or (next shl 8) or b
                                                        else -> (0xFF shl 24) or (r shl 16) or (g shl 8) or next
                                                    }
                                                    onUpdateKaraokeCustomColorArgb(nextArgb)
                                                },
                                                valueRange = 0f..255f,
                                                colors = SliderDefaults.colors(
                                                    thumbColor = channelColor,
                                                    activeTrackColor = channelColor,
                                                    inactiveTrackColor = ink.copy(alpha = 0.16f),
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("mv_karaoke_rgb_${label.lowercase()}_slider"),
                                            )
                                            Text(
                                                text = value.toString(),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                color = ink.copy(alpha = 0.78f),
                                                textAlign = TextAlign.End,
                                                modifier = Modifier.width(28.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Karaoke font size slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size_value, karaokeFontSizeSp.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = karaokeFontSizeSp.coerceIn(
                                    StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
                                    StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                ),
                                onValueChange = { onUpdateKaraokeFontSizeSp(it.roundToInt().toFloat()) },
                                valueRange = StylePreferencesRepository.MIN_MV_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_font_size_slider"),
                            )

                            // Karaoke translation font size slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_setting_translation_font_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size_value, karaokeTranslationFontSizeSp.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = karaokeTranslationFontSizeSp.coerceIn(
                                    StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
                                    StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                ),
                                onValueChange = { onUpdateKaraokeTranslationFontSizeSp(it.roundToInt().toFloat()) },
                                valueRange = StylePreferencesRepository.MIN_MV_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_translation_font_size_slider"),
                            )

                            // Karaoke ruby font size slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_karaoke_ruby_font_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size_value, karaokeRubyFontSizeSp.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = karaokeRubyFontSizeSp.coerceIn(
                                    StylePreferencesRepository.MIN_KARAOKE_RUBY_FONT_SIZE_SP,
                                    StylePreferencesRepository.MAX_KARAOKE_RUBY_FONT_SIZE_SP,
                                ),
                                onValueChange = { onUpdateKaraokeRubyFontSizeSp(it.roundToInt().toFloat()) },
                                valueRange = StylePreferencesRepository.MIN_KARAOKE_RUBY_FONT_SIZE_SP..StylePreferencesRepository.MAX_KARAOKE_RUBY_FONT_SIZE_SP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_ruby_font_size_slider"),
                            )

                            // Karaoke font weight slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_setting_font_weight),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = karaokeWeightLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = karaokeFontWeight.coerceIn(100, 900).toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(100, 900)
                                    onUpdateKaraokeFontWeight(snapped)
                                },
                                valueRange = 100f..900f,
                                steps = 7,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_font_weight_slider"),
                            )

                            // Karaoke text border width slider (0.0..14.0 dp)
                            val clampedBorder = karaokeBorderWidthDp.coerceIn(
                                StylePreferencesRepository.MIN_KARAOKE_BORDER_WIDTH_DP,
                                StylePreferencesRepository.MAX_KARAOKE_BORDER_WIDTH_DP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_karaoke_border_width),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_karaoke_border_width_value, clampedBorder),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedBorder,
                                onValueChange = { raw ->
                                    val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(
                                        StylePreferencesRepository.MIN_KARAOKE_BORDER_WIDTH_DP,
                                        StylePreferencesRepository.MAX_KARAOKE_BORDER_WIDTH_DP,
                                    )
                                    onUpdateKaraokeBorderWidthDp(snapped)
                                },
                                valueRange = StylePreferencesRepository.MIN_KARAOKE_BORDER_WIDTH_DP..StylePreferencesRepository.MAX_KARAOKE_BORDER_WIDTH_DP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_border_width_slider"),
                            )

                            // Split sung / unsung Karaoke border color pickers
                            KaraokeBorderColorPickerSection(
                                title = stringResource(R.string.mv_karaoke_sung_border_color),
                                colorArgb = karaokeSungBorderColorArgb,
                                ink = ink,
                                accentColor = accentColor,
                                tagPrefix = "mv_karaoke_sung_border",
                                onUpdateColorArgb = onUpdateKaraokeSungBorderColorArgb,
                            )
                            KaraokeBorderColorPickerSection(
                                title = stringResource(R.string.mv_karaoke_unsung_border_color),
                                colorArgb = karaokeUnsungBorderColorArgb,
                                ink = ink,
                                accentColor = accentColor,
                                tagPrefix = "mv_karaoke_unsung_border",
                                onUpdateColorArgb = onUpdateKaraokeUnsungBorderColorArgb,
                            )

                            // Karaoke ruby position selector (Above / Below)
                            Text(
                                text = stringResource(R.string.mv_karaoke_ruby_position),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = ink.copy(alpha = 0.88f),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    RubyPosition.OVER to R.string.mv_karaoke_ruby_over,
                                    RubyPosition.UNDER to R.string.mv_karaoke_ruby_under,
                                ).forEach { (pos, labelRes) ->
                                    val selected = karaokeRubyPosition == pos
                                    Surface(
                                        onClick = { onSelectKaraokeRubyPosition(pos) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            accentColor.copy(alpha = if (isDarkTheme) 0.28f else 0.20f)
                                        } else {
                                            ink.copy(alpha = 0.055f)
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.dp else 0.5.dp,
                                            color = if (selected) accentColor.copy(alpha = 0.90f) else ink.copy(alpha = 0.14f),
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("mv_karaoke_ruby_pos_${pos.name.lowercase()}"),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(labelRes),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                ),
                                                color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            // Karaoke long lyric handling selector (Wrap / Shrink)
                            Text(
                                text = stringResource(R.string.mv_karaoke_overflow_mode),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = ink.copy(alpha = 0.88f),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                KaraokeOverflowMode.entries.forEach { mode ->
                                    val selected = karaokeOverflowMode == mode
                                    Surface(
                                        onClick = { onSelectKaraokeOverflowMode(mode) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            accentColor.copy(alpha = if (isDarkTheme) 0.28f else 0.20f)
                                        } else {
                                            ink.copy(alpha = 0.055f)
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.dp else 0.5.dp,
                                            color = if (selected) accentColor.copy(alpha = 0.90f) else ink.copy(alpha = 0.14f),
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("mv_karaoke_overflow_${mode.name.lowercase()}"),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(mode.labelRes),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                ),
                                                color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            // Karaoke countdown emblem style selector (★, ♥, ♣, ♠, ♪, ◆, circular App Icon)
                            Text(
                                text = stringResource(R.string.mv_karaoke_countdown_style),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = ink.copy(alpha = 0.88f),
                            )
                            val countdownRows = remember {
                                listOf(
                                    listOf(
                                        KaraokeCountdownStyle.STAR,
                                        KaraokeCountdownStyle.HEART,
                                        KaraokeCountdownStyle.CLUB,
                                        KaraokeCountdownStyle.SPADE,
                                    ),
                                    listOf(
                                        KaraokeCountdownStyle.NOTE,
                                        KaraokeCountdownStyle.DIAMOND,
                                        KaraokeCountdownStyle.APP_ICON,
                                    ),
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                countdownRows.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        rowItems.forEach { style ->
                                            val selected = karaokeCountdownStyle == style
                                            val isAppIcon = style == KaraokeCountdownStyle.APP_ICON
                                            Surface(
                                                onClick = { onSelectKaraokeCountdownStyle(style) },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (selected) {
                                                    accentColor.copy(alpha = if (isDarkTheme) 0.28f else 0.20f)
                                                } else {
                                                    ink.copy(alpha = 0.055f)
                                                },
                                                border = BorderStroke(
                                                    width = if (selected) 1.dp else 0.5.dp,
                                                    color = if (selected) accentColor.copy(alpha = 0.90f) else ink.copy(alpha = 0.14f),
                                                ),
                                                modifier = Modifier
                                                    .weight(if (isAppIcon) 2f else 1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("mv_karaoke_countdown_${style.name.lowercase()}"),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                ) {
                                                    KaraokeCountdownEmblem(
                                                        style = style,
                                                        fillColor = if (selected) accentColor else ink.copy(alpha = 0.80f),
                                                        hasBorder = isAppIcon,
                                                        size = if (isAppIcon) 24.dp else 20.dp,
                                                        strokeScale = 0.7f,
                                                    )
                                                    if (isAppIcon) {
                                                        Text(
                                                            text = stringResource(style.labelRes),
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                            ),
                                                            color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Karaoke countdown size slider (1.0x–5.0x)
                            val clampedCountdownScale = karaokeCountdownScale.coerceIn(
                                StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_SCALE,
                                StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_SCALE,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_karaoke_countdown_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_karaoke_countdown_size_value, clampedCountdownScale),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        color = accentColor,
                                    ),
                                )
                            }
                            Slider(
                                value = clampedCountdownScale,
                                onValueChange = { raw ->
                                    val snapped = (raw * 10f).roundToInt() / 10f
                                    onUpdateKaraokeCountdownScale(snapped)
                                },
                                valueRange = StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_SCALE..StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_SCALE,
                                colors = SliderDefaults.colors(
                                    thumbColor = accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.16f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_countdown_size_slider"),
                            )

                            // Karaoke countdown border width slider (0.0–10.0 dp)
                            val clampedCountdownBorder = karaokeCountdownBorderWidthDp.coerceIn(
                                StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
                                StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_karaoke_countdown_border_width),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_karaoke_countdown_border_width_value, clampedCountdownBorder),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        color = accentColor,
                                    ),
                                )
                            }
                            Slider(
                                value = clampedCountdownBorder,
                                onValueChange = { raw ->
                                    val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(
                                        StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
                                        StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
                                    )
                                    onUpdateKaraokeCountdownBorderWidthDp(snapped)
                                },
                                valueRange = StylePreferencesRepository.MIN_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP..StylePreferencesRepository.MAX_KARAOKE_COUNTDOWN_BORDER_WIDTH_DP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_countdown_border_slider"),
                            )

                            // Countdown fill color selector (hidden when App icon style is active)
                            AnimatedVisibility(
                                visible = karaokeCountdownStyle != KaraokeCountdownStyle.APP_ICON,
                                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
                            ) {
                                val opaqueCountdownArgb = karaokeCountdownCustomColorArgb or 0xFF000000.toInt()
                                val countdownHex = remember(opaqueCountdownArgb) {
                                    String.format(Locale.US, "#%06X", opaqueCountdownArgb and 0x00FFFFFF)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.mv_karaoke_countdown_fill_color),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = ink.copy(alpha = 0.88f),
                                    )
                                    val dynamicCountdownSources = remember {
                                        KaraokeCountdownColorSource.entries.filterNot {
                                            it == KaraokeCountdownColorSource.CUSTOM
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        dynamicCountdownSources.forEach { source ->
                                            val selected = karaokeCountdownColorSource == source
                                            Surface(
                                                onClick = { onSelectKaraokeCountdownColorSource(source) },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (selected) {
                                                    accentColor.copy(alpha = if (isDarkTheme) 0.28f else 0.20f)
                                                } else {
                                                    ink.copy(alpha = 0.055f)
                                                },
                                                border = BorderStroke(
                                                    width = if (selected) 1.dp else 0.5.dp,
                                                    color = if (selected) {
                                                        accentColor.copy(alpha = 0.90f)
                                                    } else {
                                                        ink.copy(alpha = 0.14f)
                                                    },
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("mv_karaoke_countdown_color_${source.name.lowercase()}"),
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(source.labelRes),
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        ),
                                                        color = if (selected) accentColor else ink.copy(alpha = 0.82f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        textAlign = TextAlign.Center,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // 12 curated solid swatches (2 x 6 grid)
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        KARAOKE_SOLID_PRESETS.chunked(6).forEach { rowColors ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                rowColors.forEach { presetArgb ->
                                                    val opaquePreset = presetArgb or 0xFF000000.toInt()
                                                    val swatchColor = Color(opaquePreset)
                                                    val hexCode = String.format(Locale.US, "#%06X", opaquePreset and 0x00FFFFFF)
                                                    val hexTag = String.format(Locale.US, "%06x", opaquePreset and 0x00FFFFFF)
                                                    val swatchSelected = karaokeCountdownColorSource == KaraokeCountdownColorSource.CUSTOM &&
                                                        opaqueCountdownArgb == opaquePreset
                                                    val swatchCd = stringResource(R.string.mv_karaoke_countdown_color_swatch_cd, hexCode)
                                                    val checkTint = if (swatchColor.luminance() > 0.55f) {
                                                        Color(0xFF101828)
                                                    } else {
                                                        Color.White
                                                    }
                                                    Surface(
                                                        onClick = {
                                                            onSelectKaraokeCountdownColorSource(KaraokeCountdownColorSource.CUSTOM)
                                                            onUpdateKaraokeCountdownCustomColorArgb(opaquePreset)
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = Color.Transparent,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .semantics { contentDescription = swatchCd }
                                                            .testTag("mv_karaoke_countdown_swatch_$hexTag"),
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = swatchColor,
                                                                border = BorderStroke(
                                                                    width = if (swatchSelected) 2.5.dp else 1.dp,
                                                                    color = if (swatchSelected) ink else ink.copy(alpha = 0.22f),
                                                                ),
                                                                modifier = Modifier.size(30.dp),
                                                            ) {
                                                                if (swatchSelected) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Icon(
                                                                            imageVector = Icons.Rounded.Check,
                                                                            contentDescription = null,
                                                                            tint = checkTint,
                                                                            modifier = Modifier.size(16.dp),
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Expandable RGB fine-tuning when custom countdown fill color is active
                                    AnimatedVisibility(
                                        visible = karaokeCountdownColorSource == KaraokeCountdownColorSource.CUSTOM,
                                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
                                    ) {
                                        val r = (opaqueCountdownArgb shr 16) and 0xFF
                                        val g = (opaqueCountdownArgb shr 8) and 0xFF
                                        val b = opaqueCountdownArgb and 0xFF
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.mv_karaoke_rgb_custom),
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = ink.copy(alpha = 0.84f),
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = Color(opaqueCountdownArgb),
                                                        border = BorderStroke(1.dp, ink.copy(alpha = 0.28f)),
                                                        modifier = Modifier.size(14.dp),
                                                    ) {}
                                                    Text(
                                                        text = countdownHex,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                                        color = ink.copy(alpha = 0.90f),
                                                    )
                                                }
                                            }
                                            val channels = listOf(
                                                Triple("R", r, Color(0xFFFF5252)),
                                                Triple("G", g, Color(0xFF4CAF50)),
                                                Triple("B", b, Color(0xFF448AFF)),
                                            )
                                            channels.forEach { (label, value, channelColor) ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = JetBrainsMono,
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                        color = channelColor,
                                                        modifier = Modifier.width(14.dp),
                                                    )
                                                    Slider(
                                                        value = value.toFloat(),
                                                        onValueChange = { raw ->
                                                            val next = raw.roundToInt().coerceIn(0, 255)
                                                            val nextArgb = when (label) {
                                                                "R" -> (0xFF shl 24) or (next shl 16) or (g shl 8) or b
                                                                "G" -> (0xFF shl 24) or (r shl 16) or (next shl 8) or b
                                                                else -> (0xFF shl 24) or (r shl 16) or (g shl 8) or next
                                                            }
                                                            onUpdateKaraokeCountdownCustomColorArgb(nextArgb)
                                                        },
                                                        valueRange = 0f..255f,
                                                        colors = SliderDefaults.colors(
                                                            thumbColor = channelColor,
                                                            activeTrackColor = channelColor,
                                                            inactiveTrackColor = ink.copy(alpha = 0.16f),
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("mv_karaoke_countdown_rgb_${label.lowercase()}_slider"),
                                                    )
                                                    Text(
                                                        text = value.toString(),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                        color = ink.copy(alpha = 0.78f),
                                                        textAlign = TextAlign.End,
                                                        modifier = Modifier.width(28.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Karaoke ruby-to-base spacing slider (-20..20 dp)
                            val clampedKaraokeRubySpacing = karaokeRubySpacingDp.coerceIn(
                                LyricVisualStyle.MIN_RUBY_SPACING_DP,
                                LyricVisualStyle.MAX_RUBY_SPACING_DP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.mv_setting_ruby_spacing),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_ruby_spacing_value, clampedKaraokeRubySpacing.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedKaraokeRubySpacing,
                                onValueChange = { onUpdateKaraokeRubySpacingDp(it.roundToInt().toFloat()) },
                                valueRange = LyricVisualStyle.MIN_RUBY_SPACING_DP..LyricVisualStyle.MAX_RUBY_SPACING_DP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_karaoke_ruby_spacing_slider"),
                            )
                        }
                    }
                }

                val otherEffectRows = remember {
                    MvLyricEffectStyle.entries
                        .filterNot { it == MvLyricEffectStyle.KARAOKE_CLASSIC }
                        .chunked(2)
                }
                otherEffectRows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { effect ->
                            val selected = effect == lyricEffectStyle
                            Surface(
                                onClick = { onSelectLyricEffectStyle(effect) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    accentColor.copy(alpha = if (isDarkTheme) 0.24f else 0.16f)
                                } else {
                                    ink.copy(alpha = 0.055f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) {
                                        accentColor.copy(alpha = 0.85f)
                                    } else {
                                        ink.copy(alpha = 0.14f)
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mv_effect_${effect.name.lowercase()}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = stringResource(effect.labelRes),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) ink else ink.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            // Top-left track info badge scale slider (1.0x..3.0x decimal)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
            ) {
                val clampedScale = trackInfoScale.coerceIn(
                    StylePreferencesRepository.MIN_MV_TRACK_INFO_SCALE,
                    StylePreferencesRepository.MAX_MV_TRACK_INFO_SCALE,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_track_info_scale),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_track_info_scale_value, clampedScale),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = clampedScale,
                    onValueChange = { raw ->
                        val snapped = ((raw * 10f).roundToInt() / 10f).coerceIn(
                            StylePreferencesRepository.MIN_MV_TRACK_INFO_SCALE,
                            StylePreferencesRepository.MAX_MV_TRACK_INFO_SCALE,
                        )
                        onUpdateTrackInfoScale(snapped)
                    },
                    valueRange = StylePreferencesRepository.MIN_MV_TRACK_INFO_SCALE..StylePreferencesRepository.MAX_MV_TRACK_INFO_SCALE,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_track_info_scale_slider"),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

            // Standard MV typography controls (disabled while Classic Karaoke uses its dedicated settings)
            val stdEnabled = !isKaraokeOverriding
            val stdAlpha = if (stdEnabled) 1f else 0.42f
            if (isKaraokeOverriding) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.mv_karaoke_override_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        text = stringResource(R.string.mv_karaoke_override_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = ink.copy(alpha = 0.56f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Font size slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp)
                    .graphicsLayer { alpha = stdAlpha },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_font_size),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_font_size_value, mvFontSizeSp.roundToInt()),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = mvFontSizeSp.coerceIn(
                        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
                        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                    ),
                    onValueChange = { onUpdateMvFontSizeSp(it.roundToInt().toFloat()) },
                    enabled = stdEnabled,
                    valueRange = StylePreferencesRepository.MIN_MV_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_font_size_slider"),
                )
            }

            // Translation font size slider (same range as MV main font size)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp)
                    .graphicsLayer { alpha = stdAlpha },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_translation_font_size),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_font_size_value, mvTranslationFontSizeSp.roundToInt()),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = mvTranslationFontSizeSp.coerceIn(
                        StylePreferencesRepository.MIN_MV_FONT_SIZE_SP,
                        StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                    ),
                    onValueChange = { onUpdateMvTranslationFontSizeSp(it.roundToInt().toFloat()) },
                    enabled = stdEnabled,
                    valueRange = StylePreferencesRepository.MIN_MV_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_translation_font_size_slider"),
                )
            }

            // Font weight slider (100..900 step 100)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp)
                    .graphicsLayer { alpha = stdAlpha },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_font_weight),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = weightLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = mvFontWeight.coerceIn(100, 900).toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(100, 900)
                        onUpdateMvFontWeight(snapped)
                    },
                    enabled = stdEnabled,
                    valueRange = 100f..900f,
                    steps = 7,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_font_weight_slider"),
                )
            }

            // Ruby-to-base spacing slider (-20..20 dp, matching playback page)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp)
                    .graphicsLayer { alpha = stdAlpha },
            ) {
                val clampedRubySpacing = mvRubySpacingDp.coerceIn(
                    LyricVisualStyle.MIN_RUBY_SPACING_DP,
                    LyricVisualStyle.MAX_RUBY_SPACING_DP,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_ruby_spacing),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_ruby_spacing_value, clampedRubySpacing.roundToInt()),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = clampedRubySpacing,
                    onValueChange = { onUpdateMvRubySpacingDp(it.roundToInt().toFloat()) },
                    enabled = stdEnabled,
                    valueRange = LyricVisualStyle.MIN_RUBY_SPACING_DP..LyricVisualStyle.MAX_RUBY_SPACING_DP,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_ruby_spacing_slider"),
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

            // Non-Karaoke MV harmony lyric settings
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
                    .graphicsLayer { alpha = stdAlpha },
            ) {
                Text(
                    text = stringResource(R.string.style_harmony_section_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                MvSettingToggleRow(
                    title = stringResource(R.string.mv_setting_harmony_as_main),
                    subtitle = stringResource(R.string.mv_setting_harmony_as_main_desc),
                    checked = mvHarmonyAsMainLine,
                    accentColor = accentColor,
                    isDarkTheme = isDarkTheme,
                    enabled = stdEnabled,
                    onCheckedChange = onToggleMvHarmonyAsMainLine,
                    testTag = "mv_setting_harmony_as_main_switch",
                )

                val harmonyStyleEnabled = stdEnabled && !mvHarmonyAsMainLine
                val harmonyStyleAlpha = if (harmonyStyleEnabled) 1f else 0.42f
                if (mvHarmonyAsMainLine && stdEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.mv_harmony_as_main_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accentColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Text(
                            text = stringResource(R.string.mv_harmony_as_main_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = ink.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = harmonyStyleAlpha },
                ) {
                    MvSettingToggleRow(
                        title = stringResource(R.string.style_harmony_follow_main),
                        subtitle = if (mvHarmonyFollowMainStyle) {
                            stringResource(R.string.style_harmony_follow_main_on_desc)
                        } else {
                            stringResource(R.string.style_harmony_follow_main_off_desc)
                        },
                        checked = mvHarmonyFollowMainStyle,
                        accentColor = accentColor,
                        isDarkTheme = isDarkTheme,
                        enabled = harmonyStyleEnabled,
                        onCheckedChange = onToggleMvHarmonyFollowMainStyle,
                        testTag = "mv_setting_harmony_follow_main_switch",
                    )

                    AnimatedVisibility(
                        visible = mvHarmonyFollowMainStyle,
                        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            expandVertically(tween(240, easing = MvStageEase)),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            shrinkVertically(tween(200, easing = MvStageEase)),
                    ) {
                        val clampedScale = mvHarmonyScale.coerceIn(
                            LyricVisualStyle.MIN_HARMONY_SCALE,
                            LyricVisualStyle.MAX_HARMONY_SCALE,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp, bottom = 2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_scale),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_harmony_scale_value, clampedScale),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedScale,
                                onValueChange = { raw ->
                                    val snapped = ((raw * 100f).roundToInt() / 100f).coerceIn(
                                        LyricVisualStyle.MIN_HARMONY_SCALE,
                                        LyricVisualStyle.MAX_HARMONY_SCALE,
                                    )
                                    onUpdateMvHarmonyScale(snapped)
                                },
                                enabled = harmonyStyleEnabled,
                                valueRange = LyricVisualStyle.MIN_HARMONY_SCALE..LyricVisualStyle.MAX_HARMONY_SCALE,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_scale_slider"),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !mvHarmonyFollowMainStyle,
                        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            expandVertically(tween(240, easing = MvStageEase)),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            shrinkVertically(tween(200, easing = MvStageEase)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Harmony font size slider
                            val clampedHFont = mvHarmonyFontSizeSp.coerceIn(
                                StylePreferencesRepository.MIN_MV_HARMONY_FONT_SIZE_SP,
                                StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_font_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size_value, clampedHFont.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedHFont,
                                onValueChange = { onUpdateMvHarmonyFontSizeSp(it.roundToInt().toFloat()) },
                                enabled = harmonyStyleEnabled,
                                valueRange = StylePreferencesRepository.MIN_MV_HARMONY_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_font_size_slider"),
                            )

                            // Harmony translation font size slider
                            val clampedHTrans = mvHarmonyTranslationFontSizeSp.coerceIn(
                                StylePreferencesRepository.MIN_MV_HARMONY_TRANSLATION_FONT_SIZE_SP,
                                StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_translation_font_size),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_font_size_value, clampedHTrans.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedHTrans,
                                onValueChange = { onUpdateMvHarmonyTranslationFontSizeSp(it.roundToInt().toFloat()) },
                                enabled = harmonyStyleEnabled,
                                valueRange = StylePreferencesRepository.MIN_MV_HARMONY_TRANSLATION_FONT_SIZE_SP..StylePreferencesRepository.MAX_MV_FONT_SIZE_SP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_translation_font_size_slider"),
                            )

                            // Harmony font weight slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_font_weight),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = harmonyWeightLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = mvHarmonyFontWeight.coerceIn(100, 900).toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(100, 900)
                                    onUpdateMvHarmonyFontWeight(snapped)
                                },
                                enabled = harmonyStyleEnabled,
                                valueRange = 100f..900f,
                                steps = 7,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_font_weight_slider"),
                            )

                            // Harmony ruby ratio slider
                            val clampedHRubyRatio = mvHarmonyRubySizeRatio.coerceIn(
                                LyricVisualStyle.MIN_RUBY_RATIO,
                                LyricVisualStyle.MAX_RUBY_RATIO,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_ruby_ratio),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_harmony_ratio_value, (clampedHRubyRatio * 100f).roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedHRubyRatio,
                                onValueChange = onUpdateMvHarmonyRubySizeRatio,
                                enabled = harmonyStyleEnabled,
                                valueRange = LyricVisualStyle.MIN_RUBY_RATIO..LyricVisualStyle.MAX_RUBY_RATIO,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_ruby_ratio_slider"),
                            )

                            // Harmony ruby spacing slider
                            val clampedHRubySpacing = mvHarmonyRubySpacingDp.coerceIn(
                                LyricVisualStyle.MIN_RUBY_SPACING_DP,
                                LyricVisualStyle.MAX_RUBY_SPACING_DP,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.style_harmony_ruby_spacing),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = ink.copy(alpha = 0.88f),
                                )
                                Text(
                                    text = stringResource(R.string.mv_setting_ruby_spacing_value, clampedHRubySpacing.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = clampedHRubySpacing,
                                onValueChange = { onUpdateMvHarmonyRubySpacingDp(it.roundToInt().toFloat()) },
                                enabled = harmonyStyleEnabled,
                                valueRange = LyricVisualStyle.MIN_RUBY_SPACING_DP..LyricVisualStyle.MAX_RUBY_SPACING_DP,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (isDarkTheme) Color.White else accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = ink.copy(alpha = 0.20f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mv_setting_harmony_ruby_spacing_slider"),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

            // Shared MV sweep blur & feather sliders (0.0 minimum, 0.0 default = zero-overhead fast path)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            ) {
                val clampedSweepBlur = mvSweepBlurDp.coerceIn(
                    StylePreferencesRepository.MIN_MV_SWEEP_BLUR_DP,
                    StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_sweep_blur),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_sweep_blur_value, clampedSweepBlur),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = clampedSweepBlur,
                    onValueChange = { raw ->
                        val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(
                            StylePreferencesRepository.MIN_MV_SWEEP_BLUR_DP,
                            StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP,
                        )
                        onUpdateMvSweepBlurDp(snapped)
                    },
                    valueRange = StylePreferencesRepository.MIN_MV_SWEEP_BLUR_DP..StylePreferencesRepository.MAX_MV_SWEEP_BLUR_DP,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_sweep_blur_slider"),
                )

                val clampedSweepFeather = mvSweepFeatherDp.coerceIn(
                    StylePreferencesRepository.MIN_MV_SWEEP_FEATHER_DP,
                    StylePreferencesRepository.MAX_MV_SWEEP_FEATHER_DP,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mv_setting_sweep_feather),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = ink.copy(alpha = 0.88f),
                    )
                    Text(
                        text = stringResource(R.string.mv_setting_sweep_feather_value, clampedSweepFeather),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentColor,
                    )
                }
                Slider(
                    value = clampedSweepFeather,
                    onValueChange = { raw ->
                        val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(
                            StylePreferencesRepository.MIN_MV_SWEEP_FEATHER_DP,
                            StylePreferencesRepository.MAX_MV_SWEEP_FEATHER_DP,
                        )
                        onUpdateMvSweepFeatherDp(snapped)
                    },
                    valueRange = StylePreferencesRepository.MIN_MV_SWEEP_FEATHER_DP..StylePreferencesRepository.MAX_MV_SWEEP_FEATHER_DP,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isDarkTheme) Color.White else accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = ink.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mv_setting_sweep_feather_slider"),
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_controls_always),
                subtitle = stringResource(R.string.mv_setting_controls_always_desc),
                checked = controlsAlwaysVisible,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleControlsAlwaysVisible,
                testTag = "mv_setting_controls_always_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_track_info_always),
                subtitle = stringResource(R.string.mv_setting_track_info_always_desc),
                checked = trackInfoAlwaysVisible,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleTrackInfoAlwaysVisible,
                testTag = "mv_setting_track_info_always_switch",
            )
            AnimatedVisibility(
                visible = !controlsAlwaysVisible || !trackInfoAlwaysVisible,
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
                            color = ink.copy(alpha = 0.88f),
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
                        onValueChange = { onUpdateControlsTimeoutSec(it.roundToInt().coerceIn(3, 10)) },
                        valueRange = 3f..10f,
                        steps = 6,
                        colors = SliderDefaults.colors(
                            thumbColor = if (isDarkTheme) Color.White else accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = ink.copy(alpha = 0.20f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mv_setting_controls_timeout_slider"),
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            MvSettingToggleRow(
                title = stringResource(R.string.mv_setting_gesture_hint),
                subtitle = stringResource(R.string.mv_setting_gesture_hint_desc),
                checked = showGestureHint,
                accentColor = accentColor,
                isDarkTheme = isDarkTheme,
                onCheckedChange = onToggleShowGestureHint,
                testTag = "mv_setting_gesture_hint_switch",
            )
            AnimatedVisibility(
                visible = showGestureHint,
                enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    expandVertically(tween(260, easing = MvStageEase)),
                exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                    shrinkVertically(tween(220, easing = MvStageEase)),
            ) {
                val safeOpacity = gestureHintOpacityPercent.coerceIn(
                    StylePreferencesRepository.MIN_MV_GESTURE_HINT_OPACITY_PERCENT,
                    StylePreferencesRepository.MAX_MV_GESTURE_HINT_OPACITY_PERCENT,
                )
                val safeScale = gestureHintScale.coerceIn(
                    StylePreferencesRepository.MIN_MV_GESTURE_HINT_SCALE,
                    StylePreferencesRepository.MAX_MV_GESTURE_HINT_SCALE,
                )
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
                            text = stringResource(R.string.mv_setting_gesture_hint_opacity),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = ink.copy(alpha = 0.88f),
                        )
                        Text(
                            text = stringResource(R.string.mv_setting_gesture_hint_opacity_value, safeOpacity),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accentColor,
                        )
                    }
                    Slider(
                        value = safeOpacity.toFloat(),
                        onValueChange = {
                            val snapped = ((it / 5f).roundToInt() * 5).coerceIn(
                                StylePreferencesRepository.MIN_MV_GESTURE_HINT_OPACITY_PERCENT,
                                StylePreferencesRepository.MAX_MV_GESTURE_HINT_OPACITY_PERCENT,
                            )
                            onUpdateGestureHintOpacityPercent(snapped)
                        },
                        valueRange = StylePreferencesRepository.MIN_MV_GESTURE_HINT_OPACITY_PERCENT.toFloat()..
                            StylePreferencesRepository.MAX_MV_GESTURE_HINT_OPACITY_PERCENT.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = if (isDarkTheme) Color.White else accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = ink.copy(alpha = 0.20f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mv_setting_gesture_hint_opacity_slider"),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.mv_setting_gesture_hint_scale),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = ink.copy(alpha = 0.88f),
                        )
                        Text(
                            text = stringResource(R.string.mv_setting_gesture_hint_scale_value, safeScale),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accentColor,
                        )
                    }
                    Slider(
                        value = safeScale,
                        onValueChange = {
                            val snapped = ((it * 10f).roundToInt() / 10f).coerceIn(
                                StylePreferencesRepository.MIN_MV_GESTURE_HINT_SCALE,
                                StylePreferencesRepository.MAX_MV_GESTURE_HINT_SCALE,
                            )
                            onUpdateGestureHintScale(snapped)
                        },
                        valueRange = StylePreferencesRepository.MIN_MV_GESTURE_HINT_SCALE..
                            StylePreferencesRepository.MAX_MV_GESTURE_HINT_SCALE,
                        colors = SliderDefaults.colors(
                            thumbColor = if (isDarkTheme) Color.White else accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = ink.copy(alpha = 0.20f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mv_setting_gesture_hint_scale_slider"),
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
    isDarkTheme: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    val ink = if (isDarkTheme) Color.White else Color(0xFF141B2D)
    val rowAlpha = if (enabled) 1f else 0.42f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp)
            .graphicsLayer { alpha = rowAlpha },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = ink.copy(alpha = 0.94f),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
                color = ink.copy(alpha = 0.58f),
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accentColor,
                uncheckedThumbColor = ink.copy(alpha = 0.72f),
                uncheckedTrackColor = ink.copy(alpha = 0.14f),
                uncheckedBorderColor = ink.copy(alpha = 0.22f),
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun KaraokeBorderColorPickerSection(
    title: String,
    colorArgb: Int,
    ink: Color,
    accentColor: Color,
    tagPrefix: String,
    onUpdateColorArgb: (Int) -> Unit,
) {
    val opaqueArgb = colorArgb or 0xFF000000.toInt()
    val hexText = remember(opaqueArgb) {
        String.format(Locale.US, "#%06X", opaqueArgb and 0x00FFFFFF)
    }
    var rgbExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { rgbExpanded = !rgbExpanded }
                .padding(horizontal = 4.dp)
                .testTag("${tagPrefix}_header"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = ink.copy(alpha = 0.88f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(opaqueArgb),
                    border = BorderStroke(1.dp, ink.copy(alpha = 0.28f)),
                    modifier = Modifier.size(14.dp),
                ) {}
                Text(
                    text = hexText,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    color = accentColor,
                )
                Icon(
                    imageVector = if (rgbExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(R.string.mv_karaoke_rgb_toggle_cd),
                    tint = ink.copy(alpha = 0.70f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            KARAOKE_BORDER_PRESETS.chunked(6).forEach { rowColors ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    rowColors.forEach { presetArgb ->
                        val opaquePreset = presetArgb or 0xFF000000.toInt()
                        val swatchColor = Color(opaquePreset)
                        val hexCode = String.format(Locale.US, "#%06X", opaquePreset and 0x00FFFFFF)
                        val hexTag = String.format(Locale.US, "%06x", opaquePreset and 0x00FFFFFF)
                        val swatchSelected = opaqueArgb == opaquePreset
                        val swatchCd = stringResource(R.string.mv_karaoke_border_color_swatch_cd, hexCode)
                        val checkTint = if (swatchColor.luminance() > 0.55f) {
                            Color(0xFF101828)
                        } else {
                            Color.White
                        }
                        Surface(
                            onClick = { onUpdateColorArgb(opaquePreset) },
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = swatchCd }
                                .testTag("${tagPrefix}_swatch_$hexTag"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Surface(
                                    shape = CircleShape,
                                    color = swatchColor,
                                    border = BorderStroke(
                                        width = if (swatchSelected) 2.5.dp else 1.dp,
                                        color = if (swatchSelected) {
                                            accentColor
                                        } else {
                                            ink.copy(alpha = 0.24f)
                                        },
                                    ),
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    if (swatchSelected) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = checkTint,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = rgbExpanded,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
        ) {
            val r = (opaqueArgb shr 16) and 0xFF
            val g = (opaqueArgb shr 8) and 0xFF
            val b = opaqueArgb and 0xFF
            val channels = listOf(
                Triple("R", r, Color(0xFFFF5252)),
                Triple("G", g, Color(0xFF4CAF50)),
                Triple("B", b, Color(0xFF448AFF)),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.mv_karaoke_rgb_custom),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = ink.copy(alpha = 0.80f),
                )
                channels.forEach { (label, value, channelColor) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = channelColor,
                            modifier = Modifier.width(14.dp),
                        )
                        Slider(
                            value = value.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(0, 255)
                                val nextArgb = when (label) {
                                    "R" -> (0xFF shl 24) or (next shl 16) or (g shl 8) or b
                                    "G" -> (0xFF shl 24) or (r shl 16) or (next shl 8) or b
                                    else -> (0xFF shl 24) or (r shl 16) or (g shl 8) or next
                                }
                                onUpdateColorArgb(nextArgb)
                            },
                            valueRange = 0f..255f,
                            colors = SliderDefaults.colors(
                                thumbColor = channelColor,
                                activeTrackColor = channelColor,
                                inactiveTrackColor = ink.copy(alpha = 0.16f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("${tagPrefix}_rgb_${label.lowercase()}_slider"),
                        )
                        Text(
                            text = value.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = ink.copy(alpha = 0.78f),
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(28.dp),
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
