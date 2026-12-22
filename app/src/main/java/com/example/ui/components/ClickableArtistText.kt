package com.example.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import com.example.model.LibraryCatalog

/**
 * Renders an artist/album-artist label where each artist split by `/`, `+`, `&`, or `、`
 * is individually clickable while preserving single-line ellipsis truncation or marquee scrolling.
 */
@Composable
fun ClickableArtistText(
    rawArtist: String?,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    separator: String = " / ",
    maxLines: Int = 1,
    marquee: Boolean = false,
) {
    val parts = remember(rawArtist) {
        LibraryCatalog.splitArtistLabelParts(rawArtist)
    }
    val linkStyles = remember(color) {
        TextLinkStyles(style = SpanStyle(color = color))
    }
    val annotated = remember(parts, linkStyles, separator, onArtistClick) {
        buildAnnotatedString {
            parts.forEachIndexed { index, artist ->
                if (index > 0) {
                    append(separator)
                }
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "artist_$index",
                        styles = linkStyles,
                        linkInteractionListener = { onArtistClick(artist) },
                    )
                ) {
                    append(artist)
                }
            }
        }
    }

    Text(
        text = annotated,
        style = style.copy(color = color),
        maxLines = if (marquee) 1 else maxLines,
        softWrap = !marquee,
        overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = if (marquee) {
            modifier.basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1200,
                repeatDelayMillis = 1500,
            )
        } else {
            modifier
        },
    )
}
