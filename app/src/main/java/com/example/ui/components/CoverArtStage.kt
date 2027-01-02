package com.example.ui.components

import android.net.Uri
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.CoverCacheStorageManager
import com.example.model.TrackItem
import com.example.parser.EmbeddedMediaMetadataExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

val LocalLoadOriginalCover = compositionLocalOf { false }
val LocalCoverRefreshVersion = compositionLocalOf { 0 }

private data class CoverRenderKey(
    val trackId: String,
    val coverUri: String?,
    val loadOriginal: Boolean,
    val accentHex: Long,
    val secondaryAccentHex: Long,
    val title: String,
    val refreshVersion: Int = 0,
)

@Composable
fun TrackCoverImage(
    track: TrackItem,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    allowOriginalSize: Boolean = false,
    thumbnailSizeDp: Dp = 128.dp,
    onIntrinsicAspectRatio: ((Float) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val loadOriginal = LocalLoadOriginalCover.current && allowOriginalSize
    val refreshVersion = LocalCoverRefreshVersion.current
    val maxDecodePx = if (allowOriginalSize) 1024 else 512
    val decodeSizePx = remember(density, thumbnailSizeDp, maxDecodePx) {
        with(density) { thumbnailSizeDp.roundToPx() }.coerceIn(64, maxDecodePx)
    }

    val stableTrackKey = if (track.coverUri.isNullOrBlank()) track.id else track.coverUri
    var resolvedCoverUri by remember(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        mutableStateOf(track.coverUri)
    }
    var failedOrigUri by remember(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        if (loadOriginal &&
            !track.audioUri.isNullOrBlank() &&
            CoverCacheStorageManager.shouldExtractOriginalCover(context, track.coverUri)
        ) {
            val extracted = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractOriginalCover(
                    context = context,
                    uri = Uri.parse(track.audioUri),
                    trackId = track.id,
                    sourceModifiedMs = track.modifiedAtMs,
                )
            }
            if (!extracted.isNullOrBlank() && extracted != failedOrigUri) {
                resolvedCoverUri = extracted
            }
        } else {
            resolvedCoverUri = track.coverUri
        }
    }

    val effectiveCoverUri = if (resolvedCoverUri == failedOrigUri) track.coverUri else resolvedCoverUri
    val renderTrackKey = if (effectiveCoverUri.isNullOrBlank()) track.id else ""
    val coverKey = remember(
        renderTrackKey,
        effectiveCoverUri,
        loadOriginal,
        track.accentHex,
        track.secondaryAccentHex,
        track.title,
        refreshVersion,
    ) {
        CoverRenderKey(
            trackId = renderTrackKey,
            coverUri = effectiveCoverUri,
            loadOriginal = loadOriginal,
            accentHex = track.accentHex,
            secondaryAccentHex = track.secondaryAccentHex,
            title = track.title,
            refreshVersion = refreshVersion,
        )
    }

    val handleErrorFallback: (() -> Unit)? = if (effectiveCoverUri != null && effectiveCoverUri != track.coverUri) {
        {
            failedOrigUri = effectiveCoverUri
            resolvedCoverUri = track.coverUri
        }
    } else {
        null
    }

    // Only run Crossfade on hero/detail views; disable Coil crossfade inside Compose Crossfade to avoid double fading
    if (allowOriginalSize) {
        Crossfade(
            targetState = coverKey,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            label = "cover_crossfade",
            modifier = modifier.fillMaxSize(),
        ) { target ->
            CoverImageContent(
                target = target,
                contentDescription = contentDescription,
                contentScale = contentScale,
                decodeSizePx = decodeSizePx,
                crossfadeMs = 0,
                onIntrinsicAspectRatio = onIntrinsicAspectRatio,
                onErrorFallback = if (target.coverUri != track.coverUri) handleErrorFallback else null,
            )
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            CoverImageContent(
                target = coverKey,
                contentDescription = contentDescription,
                contentScale = contentScale,
                decodeSizePx = decodeSizePx,
                crossfadeMs = 150,
                onIntrinsicAspectRatio = onIntrinsicAspectRatio,
                onErrorFallback = handleErrorFallback,
            )
        }
    }
}

/**
 * Fullscreen MV cover backdrop rendered inside a strictly viewport-bounded Canvas so
 * RenderEffect blur (API 31+) never clips oversized transformed child layers.
 */
@Composable
fun MvFullscreenCoverBackdrop(
    track: TrackItem,
    blurEnabled: Boolean,
    coverMotionActive: Boolean,
    coverMotionPhaseState: FloatState,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val loadOriginal = LocalLoadOriginalCover.current
    val refreshVersion = LocalCoverRefreshVersion.current
    val stableTrackKey = if (track.coverUri.isNullOrBlank()) track.id else track.coverUri
    var resolvedCoverUri by remember(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        mutableStateOf(track.coverUri)
    }
    var failedOrigUri by remember(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(stableTrackKey, track.audioUri, track.modifiedAtMs, loadOriginal, refreshVersion) {
        if (loadOriginal &&
            !track.audioUri.isNullOrBlank() &&
            CoverCacheStorageManager.shouldExtractOriginalCover(context, track.coverUri)
        ) {
            val extracted = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractOriginalCover(
                    context = context,
                    uri = Uri.parse(track.audioUri),
                    trackId = track.id,
                    sourceModifiedMs = track.modifiedAtMs,
                )
            }
            if (!extracted.isNullOrBlank() && extracted != failedOrigUri) {
                resolvedCoverUri = extracted
            }
        } else {
            resolvedCoverUri = track.coverUri
        }
    }

    val activeCoverUri = if (resolvedCoverUri == failedOrigUri) track.coverUri else resolvedCoverUri
    val maxDecodeCap = if (loadOriginal || !blurEnabled) 2048 else 1280
    val decodeDimPx = remember(viewportWidthPx, viewportHeightPx, maxDecodeCap) {
        maxOf(viewportWidthPx, viewportHeightPx).roundToInt().coerceIn(512, maxDecodeCap)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .then(
                if (blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                } else {
                    Modifier
                }
            ),
    ) {
        Crossfade(
            targetState = activeCoverUri to refreshVersion,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            label = "mv_cover_backdrop_crossfade",
            modifier = Modifier.fillMaxSize(),
        ) { (uri, targetRefreshVersion) ->
            if (!uri.isNullOrBlank()) {
                val imageRequest = remember(context, uri, decodeDimPx, targetRefreshVersion) {
                    val isLocalFile = uri.startsWith("file://", ignoreCase = true) || uri.startsWith("/")
                    val cacheKey = "$uri|v=$targetRefreshVersion|s=mv_$decodeDimPx"
                    ImageRequest.Builder(context)
                        .data(uri)
                        .memoryCacheKey(cacheKey)
                        .diskCacheKey(cacheKey)
                        .apply {
                            if (isLocalFile) {
                                diskCachePolicy(CachePolicy.DISABLED)
                            }
                        }
                        .crossfade(false)
                        .allowRgb565(false)
                        .size(decodeDimPx, decodeDimPx)
                        .scale(coil.size.Scale.FIT)
                        .precision(Precision.INEXACT)
                        .build()
                }
                val painter = rememberAsyncImagePainter(
                    model = imageRequest,
                    contentScale = ContentScale.Fit,
                    onError = {
                        if (uri != track.coverUri) {
                            failedOrigUri = uri
                            resolvedCoverUri = track.coverUri
                        }
                    },
                )
                val painterState = painter.state
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                ) {
                    if (painterState !is AsyncImagePainter.State.Success) return@Canvas
                    val intrinsic = painter.intrinsicSize
                    val drawable = painterState.result.drawable
                    val imgW = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.toFloat() else intrinsic.width
                    val imgH = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.toFloat() else intrinsic.height
                    if (!imgW.isFinite() || !imgH.isFinite() || imgW <= 0f || imgH <= 0f) return@Canvas

                    val transform = computeCoverDynamicViewportTransform(
                        viewportWidthPx = size.width,
                        viewportHeightPx = size.height,
                        imageAspectRatio = imgW / imgH,
                        motionEnabled = coverMotionActive,
                        phase = coverMotionPhaseState.floatValue,
                    )
                    val drawW = transform.baseWidthPx * transform.scale
                    val drawH = transform.baseHeightPx * transform.scale
                    val left = (size.width - drawW) * 0.5f + transform.translationX
                    val top = (size.height - drawH) * 0.5f + transform.translationY

                    clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                        with(painter) {
                            translate(left = left, top = top) {
                                draw(size = Size(drawW, drawH))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverImageContent(
    target: CoverRenderKey,
    contentDescription: String,
    contentScale: ContentScale,
    decodeSizePx: Int,
    crossfadeMs: Int,
    onIntrinsicAspectRatio: ((Float) -> Unit)?,
    onErrorFallback: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    if (!target.coverUri.isNullOrBlank()) {
        val imageRequest = remember(context, target.coverUri, target.loadOriginal, decodeSizePx, crossfadeMs, target.refreshVersion) {
            val isLocalFile = target.coverUri.startsWith("file://", ignoreCase = true) || target.coverUri.startsWith("/")
            val sizeTag = if (target.loadOriginal) "orig" else decodeSizePx.toString()
            val cacheKey = "${target.coverUri}|v=${target.refreshVersion}|s=$sizeTag"
            ImageRequest.Builder(context)
                .data(target.coverUri)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .apply {
                    if (isLocalFile) {
                        diskCachePolicy(CachePolicy.DISABLED)
                    }
                    if (crossfadeMs > 0) {
                        crossfade(crossfadeMs)
                    } else {
                        crossfade(false)
                    }
                    if (target.loadOriginal) {
                        allowRgb565(false)
                        size(2048, 2048)
                        scale(coil.size.Scale.FIT)
                        precision(Precision.INEXACT)
                    } else {
                        size(decodeSizePx, decodeSizePx)
                        scale(coil.size.Scale.FIT)
                        precision(Precision.INEXACT)
                    }
                }
                .build()
        }
        AsyncImage(
            model = imageRequest,
            contentDescription = contentDescription,
            alignment = Alignment.Center,
            contentScale = contentScale,
            onSuccess = if (onIntrinsicAspectRatio != null) {
                { state ->
                    val drawable = state.result.drawable
                    val dw = drawable.intrinsicWidth.toFloat()
                    val dh = drawable.intrinsicHeight.toFloat()
                    if (dw > 0f && dh > 0f && dw.isFinite() && dh.isFinite()) {
                        onIntrinsicAspectRatio((dw / dh).coerceIn(0.35f, 2.8f))
                    } else {
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f && size.width.isFinite() && size.height.isFinite()) {
                            onIntrinsicAspectRatio((size.width / size.height).coerceIn(0.35f, 2.8f))
                        } else {
                            onIntrinsicAspectRatio(1f)
                        }
                    }
                }
            } else {
                null
            },
            onError = if (onIntrinsicAspectRatio != null || onErrorFallback != null) {
                {
                    if (onErrorFallback != null) {
                        onErrorFallback()
                    } else {
                        onIntrinsicAspectRatio?.invoke(1f)
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        val placeholderBrush = remember(target.accentHex, target.secondaryAccentHex) {
            Brush.linearGradient(
                colors = listOf(
                    Color(target.accentHex).copy(alpha = 0.55f),
                    Color(target.secondaryAccentHex).copy(alpha = 0.45f),
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(placeholderBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

/**
 * Hero album cover display with breathing play scale, gentle floating motion, and crossfade art switching.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroCoverStage(
    track: TrackItem,
    isPlaying: Boolean,
    onTapCover: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onLongPressCover: (() -> Unit)? = null,
    cornerRadius: Dp = 28.dp,
    fillAvailableBounds: Boolean = false,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val maxFloatOffsetPx = remember(density) { with(density) { 8.dp.toPx() } }

    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.92f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessLow),
        label = "cover_breath_scale",
    )
    val floatAmplitude by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "cover_float_amplitude",
    )

    // Only run infinite floating transitions while playing so idle screens wake zero frames
    val floatPhaseY: Float
    val floatPhaseRot: Float
    if (isPlaying || floatAmplitude > 0.01f) {
        val infiniteTransition = rememberInfiniteTransition(label = "cover_float_transition")
        floatPhaseY = infiniteTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cover_float_y",
        ).value
        floatPhaseRot = infiniteTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cover_float_rot",
        ).value
    } else {
        floatPhaseY = 0f
        floatPhaseRot = 0f
    }

    val accent = remember(track.accentHex) { Color(track.accentHex) }
    var coverAspectRatio by remember(track.coverUri) { mutableFloatStateOf(1f) }
    val animatedAspectRatio by animateFloatAsState(
        targetValue = if (track.coverUri.isNullOrBlank()) 1f else coverAspectRatio,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "cover_aspect_ratio",
    )

    val clickModifier = if (onTapCover != null) {
        Modifier.combinedClickable(
            onClick = onTapCover,
            onLongClick = if (onLongPressCover != null) {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressCover()
                }
            } else null,
        )
    } else if (onLongPressCover != null) {
        Modifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPressCover()
            },
        )
    } else {
        Modifier
    }

    if (fillAvailableBounds) {
        BoxWithConstraints(
            modifier = modifier.testTag("hero_album_cover"),
            contentAlignment = Alignment.Center,
        ) {
            val safeFloatOffsetDp = minOf(8.dp, (maxHeight * 0.03f).coerceAtLeast(2.dp))
            val safeFloatOffsetPx = with(density) { safeFloatOffsetDp.toPx() }
            val verticalMargin = safeFloatOffsetDp * 1.15f
            val horizontalMargin = 4.dp
            val availW = (maxWidth - horizontalMargin * 2).coerceAtLeast(48.dp)
            val availH = (maxHeight - verticalMargin * 2).coerceAtLeast(48.dp)

            val safeRatio = animatedAspectRatio.coerceIn(0.35f, 2.8f)
            val availRatio = availW.value / availH.value
            val coverW: Dp
            val coverH: Dp
            if (availRatio > safeRatio) {
                coverH = availH
                coverW = (coverH * safeRatio).coerceAtMost(availW)
            } else {
                coverW = availW
                coverH = (coverW / safeRatio).coerceAtMost(availH)
            }

            val dynamicCornerRadius = (minOf(coverW, coverH) * 0.10f).coerceIn(12.dp, 28.dp)
            val coverShape = remember(dynamicCornerRadius) { RoundedCornerShape(dynamicCornerRadius) }
            val decodeTargetDp = maxOf(coverW, coverH).coerceAtLeast(360.dp)

            Box(
                modifier = Modifier
                    .size(width = coverW, height = coverH)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationY = floatPhaseY * safeFloatOffsetPx * floatAmplitude
                        rotationZ = floatPhaseRot * 0.7f * floatAmplitude
                    }
                    .then(clickModifier)
                    .shadow(
                        elevation = if (isPlaying) 24.dp else 10.dp,
                        shape = coverShape,
                        ambientColor = accent.copy(alpha = 0.55f),
                        spotColor = accent.copy(alpha = 0.65f),
                    )
                    .clip(coverShape)
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = if (track.coverUri.isNullOrBlank()) 0.14f else 0.10f),
                        shape = coverShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                TrackCoverImage(
                    track = track,
                    contentDescription = stringResource(R.string.common_album_cover_of, track.title),
                    contentScale = ContentScale.Crop,
                    allowOriginalSize = true,
                    thumbnailSizeDp = decodeTargetDp,
                    onIntrinsicAspectRatio = { ratio ->
                        coverAspectRatio = ratio
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        return
    }

    val coverShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 320.dp)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = floatPhaseY * maxFloatOffsetPx * floatAmplitude
                rotationZ = floatPhaseRot * 0.7f * floatAmplitude
            }
            .then(clickModifier)
            .testTag("hero_album_cover"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(animatedAspectRatio)
                .shadow(
                    elevation = if (isPlaying) 24.dp else 10.dp,
                    shape = coverShape,
                    ambientColor = accent.copy(alpha = 0.55f),
                    spotColor = accent.copy(alpha = 0.65f),
                )
                .clip(coverShape)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (track.coverUri.isNullOrBlank()) 0.14f else 0.10f),
                    shape = coverShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            TrackCoverImage(
                track = track,
                contentDescription = stringResource(R.string.common_album_cover_of, track.title),
                contentScale = ContentScale.Crop,
                allowOriginalSize = true,
                thumbnailSizeDp = 360.dp,
                onIntrinsicAspectRatio = { ratio ->
                    coverAspectRatio = ratio
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
