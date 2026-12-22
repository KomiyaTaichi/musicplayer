package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.TrackItem

@Composable
fun TrackCoverImage(
    track: TrackItem,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    when {
        !track.coverUri.isNullOrBlank() -> {
            AsyncImage(
                model = track.coverUri,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        }
        track.coverDrawableKey == "img_cover_midnight_tokyo" -> {
            Image(
                painter = painterResource(id = R.drawable.img_cover_midnight_tokyo),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        }
        track.coverDrawableKey == "img_cover_paper_lanterns" -> {
            Image(
                painter = painterResource(id = R.drawable.img_cover_paper_lanterns),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        }
        track.coverDrawableKey == "img_cover_aurora_prism" -> {
            Image(
                painter = painterResource(id = R.drawable.img_cover_aurora_prism),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        }
        else -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(track.accentHex).copy(alpha = 0.55f),
                                Color(track.secondaryAccentHex).copy(alpha = 0.45f),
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
 * Hero album cover display with breathing play scale, glowing ambient shadow, and cover picker overlay.
 */
@Composable
fun HeroCoverStage(
    track: TrackItem,
    isPlaying: Boolean,
    onPickCover: () -> Unit,
    onTapCover: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.90f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessLow),
        label = "cover_breath_scale",
    )
    val accent = Color(track.accentHex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 360.dp)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isPlaying) 28.dp else 10.dp,
                shape = RoundedCornerShape(cornerRadius),
                ambientColor = accent.copy(alpha = 0.55f),
                spotColor = accent.copy(alpha = 0.65f),
            )
            .clip(RoundedCornerShape(cornerRadius))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(cornerRadius))
            .clickable(onClick = onTapCover)
            .testTag("hero_album_cover"),
    ) {
        TrackCoverImage(
            track = track,
            contentDescription = "專輯封面：${track.title}",
        )

        // Subtle glass sheen across top edge
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.08f),
                        0.28f to Color.Transparent,
                        0.80f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.28f),
                    )
                ),
        )

        // Zero-permission cover photo picker pill (48dp touch target)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onPickCover)
                .testTag("change_cover_button"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.Black.copy(alpha = 0.52f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "更換專輯封面圖片",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
