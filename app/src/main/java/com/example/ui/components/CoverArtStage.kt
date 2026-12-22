package com.example.ui.components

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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.TrackItem

private data class CoverRenderKey(
    val trackId: String,
    val coverUri: String?,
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
) {
    val context = LocalContext.current
    val coverKey = CoverRenderKey(
        trackId = track.id,
        coverUri = track.coverUri,
        accentHex = track.accentHex,
        secondaryAccentHex = track.secondaryAccentHex,
        title = track.title,
    )

    Crossfade(
        targetState = coverKey,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "cover_crossfade",
        modifier = modifier.fillMaxSize(),
    ) { target ->
        if (!target.coverUri.isNullOrBlank()) {
            val imageRequest = remember(context, target.coverUri) {
                ImageRequest.Builder(context)
                    .data(target.coverUri)
                    .crossfade(420)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(target.accentHex).copy(alpha = 0.55f),
                                Color(target.secondaryAccentHex).copy(alpha = 0.45f),
                            )
                        )
                    ),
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
}

/**
 * Hero album cover display with breathing play scale, gentle floating motion, and crossfade art switching.
 */
@Composable
fun HeroCoverStage(
    track: TrackItem,
    isPlaying: Boolean,
    onTapCover: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
) {
    val density = LocalDensity.current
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
    val infiniteTransition = rememberInfiniteTransition(label = "cover_float_transition")
    val floatPhaseY by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cover_float_y",
    )
    val floatPhaseRot by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cover_float_rot",
    )
    val accent = Color(track.accentHex)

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
            .clickable(onClick = onTapCover)
            .testTag("hero_album_cover"),
        contentAlignment = Alignment.Center,
    ) {
        TrackCoverImage(
            track = track,
            contentDescription = "專輯封面：${track.title}",
            contentScale = ContentScale.Fit,
            modifier = if (track.coverUri.isNullOrBlank()) {
                Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isPlaying) 24.dp else 10.dp,
                        shape = RoundedCornerShape(cornerRadius),
                        ambientColor = accent.copy(alpha = 0.55f),
                        spotColor = accent.copy(alpha = 0.65f),
                    )
                    .clip(RoundedCornerShape(cornerRadius))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(cornerRadius))
            } else {
                Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (isPlaying) 20.dp else 8.dp,
                        shape = RoundedCornerShape(cornerRadius),
                        ambientColor = accent.copy(alpha = 0.42f),
                        spotColor = accent.copy(alpha = 0.50f),
                    )
                    .clip(RoundedCornerShape(cornerRadius))
            },
        )
    }
}
