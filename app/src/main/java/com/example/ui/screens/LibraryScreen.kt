package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.parser.LyricFormatParser
import com.example.parser.SameFolderTtmlFinder
import com.example.parser.TtmlTimeParser
import com.example.ui.FolderScanProgress
import com.example.ui.components.TrackCoverImage

@Composable
fun LibraryScreen(
    tracks: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    authorizedFolderUris: Set<String>,
    scanProgress: FolderScanProgress = FolderScanProgress(),
    sortOption: LibrarySortOption = LibrarySortOption(),
    onUpdateSortOption: (LibrarySortOption) -> Unit = {},
    onScanSystemMediaStore: () -> Unit = {},
    onSelectTrack: (TrackItem) -> Unit,
    onImportAudio: () -> Unit,
    onImportTtmlForCurrent: () -> Unit,
    onPickCoverForCurrent: () -> Unit,
    onOpenTtmlEditor: () -> Unit,
    onAuthorizeLyricsFolder: () -> Unit,
    onRescanSameFolderTtml: () -> Unit,
    onClearAuthorizedFolders: () -> Unit,
    onDeleteTrack: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSortMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                Text(
                    text = stringResource(R.string.library_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Primary System MediaStore library scan card
        item {
            Button(
                onClick = onScanSystemMediaStore,
                enabled = !scanProgress.isScanning,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_mediastore_button"),
            ) {
                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(stringResource(R.string.library_scan_mediastore), maxLines = 1)
            }
        }

        // Action grid for zero-permission SAF & Photo Picker imports
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onImportAudio,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_audio_button"),
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("匯入音訊", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onImportTtmlForCurrent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_ttml_button"),
                    ) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("匯入歌詞", maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenTtmlEditor,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_ttml_editor_button"),
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("貼上 / 檢視歌詞", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPickCoverForCurrent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_cover_library_button"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("更換封面", maxLines = 1)
                    }
                }
            }
        }

        // Zero-permission SAF folder scanning & automatic same-folder lyric pairing card
        item {
            val folderLabels = remember(authorizedFolderUris) {
                authorizedFolderUris.map { SameFolderTtmlFinder.extractFolderDisplayLabel(it) }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "資料夾掃描與自動配對",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                        Text(
                            text = if (folderLabels.isEmpty()) {
                                "直接添加音樂資料夾，自動掃描匯入音訊並配對同資料夾的 .ttml / .lrc 歌詞"
                            } else {
                                "已加入 ${folderLabels.size} 個資料夾：${folderLabels.joinToString("、")}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (folderLabels.isNotEmpty() && !scanProgress.isScanning) {
                        TextButton(
                            onClick = onClearAuthorizedFolders,
                            modifier = Modifier.testTag("clear_lyrics_folders_button"),
                        ) {
                            Text("清除")
                        }
                    }
                }
                if (scanProgress.isScanning) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                        Text(
                            text = "正在掃描「${scanProgress.folderLabel}」… 已找到 ${scanProgress.foundAudio} 首，新增 ${scanProgress.addedTracks} 首",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onAuthorizeLyricsFolder,
                        enabled = !scanProgress.isScanning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("authorize_lyrics_folder_button"),
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(if (folderLabels.isEmpty()) "添加並掃描資料夾" else "新增資料夾", maxLines = 1)
                    }
                    if (folderLabels.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onRescanSameFolderTtml,
                            enabled = !scanProgress.isScanning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rescan_same_folder_ttml_button"),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("重新掃描", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            val fieldLabel = when (sortOption.field) {
                LibrarySortField.NAME -> stringResource(R.string.sort_name)
                LibrarySortField.CREATED_TIME -> stringResource(R.string.sort_created)
                LibrarySortField.MODIFIED_TIME -> stringResource(R.string.sort_modified)
                LibrarySortField.IMPORTED_TIME -> stringResource(R.string.sort_imported)
                LibrarySortField.FILE_SIZE -> stringResource(R.string.sort_size)
            }
            val dirLabel = if (sortOption.direction == SortDirection.ASC) {
                stringResource(R.string.sort_asc)
            } else {
                stringResource(R.string.sort_desc)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_playlist_header, tracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box {
                        TextButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("library_sort_field_button"),
                        ) {
                            Text("${stringResource(R.string.sort_label)}: $fieldLabel")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                        ) {
                            val items = listOf(
                                LibrarySortField.NAME to R.string.sort_name,
                                LibrarySortField.CREATED_TIME to R.string.sort_created,
                                LibrarySortField.MODIFIED_TIME to R.string.sort_modified,
                                LibrarySortField.IMPORTED_TIME to R.string.sort_imported,
                                LibrarySortField.FILE_SIZE to R.string.sort_size,
                            )
                            items.forEach { (field, resId) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(resId)) },
                                    onClick = {
                                        showSortMenu = false
                                        onUpdateSortOption(sortOption.copy(field = field))
                                    },
                                    modifier = Modifier.testTag("sort_field_${field.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            val nextDir = if (sortOption.direction == SortDirection.ASC) {
                                SortDirection.DESC
                            } else {
                                SortDirection.ASC
                            }
                            onUpdateSortOption(sortOption.copy(direction = nextDir))
                        },
                        modifier = Modifier.testTag("library_sort_direction_button"),
                    ) {
                        Icon(
                            imageVector = if (sortOption.direction == SortDirection.ASC) {
                                Icons.Rounded.ArrowUpward
                            } else {
                                Icons.Rounded.ArrowDownward
                            },
                            contentDescription = dirLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        .padding(vertical = 32.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.library_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(items = tracks, key = { it.id }) { track ->
            val isSelected = track.id == currentTrackId
            val accent = Color(track.accentHex)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (isSelected) accent.copy(alpha = 0.14f)
                        else Color.White.copy(alpha = 0.05f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f),
                        shape = RoundedCornerShape(18.dp),
                    )
                    .clickable { onSelectTrack(track) }
                    .padding(10.dp)
                    .testTag("track_row_${track.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(13.dp)),
                ) {
                    TrackCoverImage(track = track, contentDescription = "封面：${track.title}")
                    if (isSelected && isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "播放中",
                                tint = accent,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} · ${TtmlTimeParser.formatTimestamp(track.durationMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val lyricBadge = remember(track.ttmlXml) {
                            if (track.ttmlXml.isNullOrBlank()) null
                            else LyricFormatParser.detectFormatLabel(track.ttmlXml)
                        }
                        if (lyricBadge != null) {
                            TagPill(lyricBadge, accent)
                        } else {
                            TagPill("無歌詞", MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (!track.isDemo) {
                    IconButton(
                        onClick = { onDeleteTrack(track.id) },
                        modifier = Modifier.testTag("delete_track_${track.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "移除曲目",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun TagPill(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
