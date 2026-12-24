package com.example.ui.components

import android.net.Uri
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.example.R
import com.example.model.TrackItem
import com.example.parser.EmbeddedMediaMetadataExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalLoadOriginalCover = compositionLocalOf { false }

private data class CoverRenderKey(
    val trackId: String,
    val coverUri: String?,
    val loadOriginal: Boolean,
    val accentHex: Long,
    val secondaryAccentHex: Long,
    val title: String,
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
    val maxDecodePx = if (allowOriginalSize) 1024 else 512
    val decodeSizePx = remember(density, thumbnailSizeDp, maxDecodePx) {
        with(density) { thumbnailSizeDp.roundToPx() }.coerceIn(64, maxDecodePx)
    }

    val stableTrackKey = if (track.coverUri.isNullOrBlank()) track.id else track.coverUri
    var resolvedCoverUri by remember(stableTrackKey, track.audioUri, loadOriginal) {
        mutableStateOf(track.coverUri)
    }

    LaunchedEffect(stableTrackKey, track.audioUri, loadOriginal) {
        if (loadOriginal &&
            !track.audioUri.isNullOrBlank() &&
            track.coverUri?.startsWith("content://media/external/audio/albumart") == true
        ) {
            val extracted = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractOriginalCover(
                    context = context,
                    uri = Uri.parse(track.audioUri),
                    trackId = track.id,
                )
            }
            if (!extracted.isNullOrBlank()) {
                resolvedCoverUri = extracted
            }
        } else {
            resolvedCoverUri = track.coverUri
        }
    }

    val renderTrackKey = if (resolvedCoverUri.isNullOrBlank()) track.id else ""
    val coverKey = remember(
        renderTrackKey,
        resolvedCoverUri,
        loadOriginal,
        track.accentHex,
        track.secondaryAccentHex,
        track.title,
    ) {
        CoverRenderKey(
            trackId = renderTrackKey,
            coverUri = resolvedCoverUri,
            loadOriginal = loadOriginal,
            accentHex = track.accentHex,
            secondaryAccentHex = track.secondaryAccentHex,
            title = track.title,
        )
    }

    // Only run Crossfade on hero/detail views; list thumbnails render directly to eliminate scroll jank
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
                crossfadeMs = 420,
                onIntrinsicAspectRatio = onIntrinsicAspectRatio,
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
            )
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
) {
    val context = LocalContext.current
    if (!target.coverUri.isNullOrBlank()) {
        val imageRequest = remember(context, target.coverUri, target.loadOriginal, decodeSizePx, crossfadeMs) {
            ImageRequest.Builder(context)
                .data(target.coverUri)
                .crossfade(crossfadeMs)
                .apply {
                    if (target.loadOriginal) {
                        size(Size.ORIGINAL)
                        precision(Precision.EXACT)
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
                    val size = state.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f && size.width.isFinite() && size.height.isFinite()) {
                        onIntrinsicAspectRatio((size.width / size.height).coerceIn(0.35f, 2.8f))
                    } else {
                        onIntrinsicAspectRatio(1f)
                    }
                }
            } else {
                null
            },
            onError = if (onIntrinsicAspectRatio != null) {
                { onIntrinsicAspectRatio(1f) }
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
