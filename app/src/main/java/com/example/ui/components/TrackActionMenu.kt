package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.model.LyricStyleConfig
import com.example.model.TrackItem
import com.example.util.ExternalAudioApp

@Composable
fun TrackActionDropdownMenu(
    expanded: Boolean,
    track: TrackItem,
    styleConfig: LyricStyleConfig,
    onDismiss: () -> Unit,
    onViewDetails: () -> Unit,
    onPlayNext: () -> Unit = {},
    onLinkInstrumental: (() -> Unit)? = null,
    onShare: () -> Unit,
    onOpenExternal: (ExternalAudioApp) -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_view_track_details)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            onClick = {
                onDismiss()
                onViewDetails()
            },
            modifier = Modifier.testTag("menu_track_details_${track.id}"),
        )

        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_play_next)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            onClick = {
                onDismiss()
                onPlayNext()
            },
            modifier = Modifier.testTag("menu_track_play_next_${track.id}"),
        )

        if (onLinkInstrumental != null && !track.audioUri.isNullOrBlank()) {
            val hasLink = !track.instrumentalUri.isNullOrBlank()
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (hasLink) R.string.inst_menu_manage_link else R.string.inst_menu_link_track
                        )
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = {
                    onDismiss()
                    onLinkInstrumental()
                },
                modifier = Modifier.testTag("menu_track_link_inst_${track.id}"),
            )
        }

        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_share_to)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            onClick = {
                onDismiss()
                onShare()
            },
            modifier = Modifier.testTag("menu_track_share_${track.id}"),
        )

        ExternalAudioApp.entries.forEach { app ->
            if (app.isEnabled(styleConfig)) {
                val icon = when (app) {
                    ExternalAudioApp.LYRICO -> Icons.Rounded.EditNote
                    ExternalAudioApp.MUSIC_TAG -> Icons.AutoMirrored.Rounded.Label
                    ExternalAudioApp.SALT_ANALYZER -> Icons.Rounded.Analytics
                    ExternalAudioApp.HEARUSY_SPECTRUM -> Icons.Rounded.GraphicEq
                }
                DropdownMenuItem(
                    text = { Text(stringResource(app.menuLabelRes)) },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        onDismiss()
                        onOpenExternal(app)
                    },
                    modifier = Modifier.testTag("menu_external_${app.name.lowercase()}_${track.id}"),
                )
            }
        }

        if (!track.isDemo) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_remove_from_library)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    onDismiss()
                    onRemove()
                },
                modifier = Modifier.testTag("remove_track_menu_${track.id}"),
            )
        }
    }
}
