package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.LibraryCatalog
import com.example.model.LibraryDetailTarget
import com.example.model.LibraryNavRequest
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.parser.LyricFormatParser
import com.example.parser.SameFolderTtmlFinder
import com.example.parser.TtmlTimeParser
import com.example.ui.FolderScanProgress
import com.example.ui.components.AudioQualityBadge
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.rememberAudioQuality
import kotlinx.coroutines.launch

private const val LIBRARY_HEADER_ITEM_COUNT = 4

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    onRefreshLibrary: () -> Unit = {},
    onSelectTrack: (TrackItem) -> Unit,
    onImportAudio: () -> Unit,
    onImportTtmlForCurrent: () -> Unit,
    onPickCoverForCurrent: () -> Unit,
    onOpenTtmlEditor: () -> Unit,
    onAuthorizeLyricsFolder: () -> Unit,
    onRescanSameFolderTtml: () -> Unit,
    onClearAuthorizedFolders: () -> Unit,
    onDeleteTrack: (String) -> Unit,
    removedTracks: List<TrackItem> = emptyList(),
    onRestoreTrack: (String) -> Unit = {},
    onRestoreAllRemoved: () -> Unit = {},
    scrollToTopToken: Int = 0,
    navRequest: LibraryNavRequest? = null,
    onConsumeNavRequest: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showTrashScreen by remember { mutableStateOf(false) }
    var detailStack by remember { mutableStateOf<List<LibraryDetailTarget>>(emptyList()) }
    var handledNavToken by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val categoryPagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val listState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val albumsGridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val currentTrackIndex = remember(tracks, currentTrackId) {
        if (currentTrackId == null) -1 else tracks.indexOfFirst { it.id == currentTrackId }
    }
    val artists = remember(tracks) { LibraryCatalog.groupByArtist(tracks) }
    val albums = remember(tracks) { LibraryCatalog.groupByAlbum(tracks) }
    var didAutoLocateOnEntry by remember { mutableStateOf(false) }
    var handledScrollToTopToken by remember { mutableIntStateOf(scrollToTopToken) }

    val openArtistDetail: (String) -> Unit = { rawName ->
        val normalized = LibraryCatalog.normalizeArtistName(rawName)
        detailStack = detailStack + LibraryDetailTarget.Artist(normalized)
    }
    val openAlbumDetail: (String, String?) -> Unit = { rawAlbum, artistHint ->
        val normalized = LibraryCatalog.normalizeAlbumName(rawAlbum)
        detailStack = detailStack + LibraryDetailTarget.Album(normalized, artistHint)
    }

    LaunchedEffect(navRequest?.token) {
        val req = navRequest ?: return@LaunchedEffect
        if (req.token > handledNavToken) {
            handledNavToken = req.token
            showTrashScreen = false
            detailStack = listOf(req.target)
            didAutoLocateOnEntry = true
            onConsumeNavRequest()
        }
    }

    LaunchedEffect(currentTrackIndex, detailStack.isEmpty(), showTrashScreen) {
        if (!didAutoLocateOnEntry && currentTrackIndex >= 0 && !showTrashScreen && detailStack.isEmpty() && navRequest == null) {
            didAutoLocateOnEntry = true
            listState.scrollToItem(LIBRARY_HEADER_ITEM_COUNT + currentTrackIndex)
        }
    }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > handledScrollToTopToken) {
            handledScrollToTopToken = scrollToTopToken
            if (!showTrashScreen && detailStack.isEmpty()) {
                when (categoryPagerState.currentPage) {
                    0 -> listState.animateScrollToItem(0)
                    1 -> artistsListState.animateScrollToItem(0)
                    2 -> albumsGridState.animateScrollToItem(0)
                }
            }
        }
    }

    if (showTrashScreen) {
        RemovedTracksScreen(
            removedTracks = removedTracks,
            onBack = { showTrashScreen = false },
            onRestoreTrack = onRestoreTrack,
            onRestoreAll = onRestoreAllRemoved,
            modifier = modifier,
        )
        return
    }

    val topDetail = detailStack.lastOrNull()
    if (topDetail != null) {
        when (topDetail) {
            is LibraryDetailTarget.Artist -> {
                val artistGroup = remember(artists, topDetail.name) {
                    artists.firstOrNull { it.name == topDetail.name }
                        ?: artists.firstOrNull { it.name.equals(topDetail.name, ignoreCase = true) }
                }
                ArtistDetailScreen(
                    artistName = topDetail.name,
                    artist = artistGroup,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    scrollToTopToken = scrollToTopToken,
                    onBack = { detailStack = detailStack.dropLast(1) },
                    onSelectTrack = onSelectTrack,
                    onOpenAlbum = openAlbumDetail,
                    modifier = modifier,
                )
            }
            is LibraryDetailTarget.Album -> {
                val albumGroup = remember(albums, topDetail.name, topDetail.artistHint) {
                    albums.firstOrNull { it.name == topDetail.name }
                        ?: albums.firstOrNull { it.name.equals(topDetail.name, ignoreCase = true) }
                }
                AlbumDetailScreen(
                    albumName = topDetail.name,
                    album = albumGroup,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    scrollToTopToken = scrollToTopToken,
                    onBack = { detailStack = detailStack.dropLast(1) },
                    onSelectTrack = onSelectTrack,
                    onOpenArtist = openArtistDetail,
                    modifier = modifier,
                )
            }
        }
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pinned top header & category tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.library_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(contentAlignment = Alignment.TopEnd) {
                    IconButton(
                        onClick = { showTrashScreen = true },
                        modifier = Modifier.testTag("open_trash_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_open_trash),
                            tint = if (removedTracks.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                        )
                    }
                    if (removedTracks.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp, end = 6.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (removedTracks.size > 99) "99+" else removedTracks.size.toString(),
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 9.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            LibraryPillTabBar(
                tabs = listOf(
                    stringResource(R.string.library_tab_songs),
                    stringResource(R.string.library_tab_artists),
                    stringResource(R.string.library_tab_albums),
                ),
                selectedIndex = categoryPagerState.currentPage,
                onSelectTab = { index ->
                    scope.launch { categoryPagerState.animateScrollToPage(index) }
                },
                testTagPrefix = "library_category",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            Spacer(modifier = Modifier.height(6.dp))

            HorizontalPager(
                state = categoryPagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("library_category_pager"),
            ) { page ->
                when (page) {
                    0 -> {
                        PullToRefreshBox(
                            isRefreshing = scanProgress.isScanning,
                            onRefresh = onRefreshLibrary,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_pull_refresh"),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("library_list"),
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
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
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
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
                            color = MaterialTheme.colorScheme.onSurface,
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
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.70f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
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
                        color = MaterialTheme.colorScheme.onSurface,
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
            var showTrackMenu by remember(track.id) { mutableStateOf(false) }

            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (isSelected) accent.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isSelected) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                            shape = RoundedCornerShape(18.dp),
                        )
                        .combinedClickable(
                            onClick = { onSelectTrack(track) },
                            onLongClick = {
                                if (!track.isDemo) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showTrackMenu = true
                                }
                            },
                        )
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
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val displayArtist = remember(track.artist) { LibraryCatalog.normalizeArtistName(track.artist) }
                        val displayAlbum = remember(track.album) { LibraryCatalog.normalizeAlbumName(track.album) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = displayArtist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { openArtistDetail(displayArtist) }
                                    .padding(vertical = 1.dp)
                                    .testTag("track_artist_link_${track.id}"),
                            )
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = displayAlbum,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { openAlbumDetail(displayAlbum, displayArtist) }
                                    .padding(vertical = 1.dp)
                                    .testTag("track_album_link_${track.id}"),
                            )
                        }
                        val audioQuality = rememberAudioQuality(track)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val lyricBadge = remember(track.ttmlXml) {
                                if (track.ttmlXml.isNullOrBlank()) null
                                else LyricFormatParser.detectFormatLabel(track.ttmlXml)
                            }
                            if (lyricBadge != null) {
                                TagPill(lyricBadge, accent)
                            } else {
                                TagPill("無歌詞", MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (audioQuality != null) {
                                AudioQualityBadge(quality = audioQuality, compact = true)
                            }
                            Text(
                                text = TtmlTimeParser.formatTimestamp(track.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (!track.isDemo) {
                    DropdownMenu(
                        expanded = showTrackMenu,
                        onDismissRequest = { showTrackMenu = false },
                    ) {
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
                                showTrackMenu = false
                                onDeleteTrack(track.id)
                            },
                            modifier = Modifier.testTag("remove_track_menu_${track.id}"),
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
                            }
                        }
                    }
                    1 -> {
                        ArtistsCategoryList(
                            artists = artists,
                            listState = artistsListState,
                            onOpenArtist = openArtistDetail,
                        )
                    }
                    2 -> {
                        AlbumsCategoryGrid(
                            albums = albums,
                            gridState = albumsGridState,
                            onOpenAlbum = openAlbumDetail,
                            onOpenArtist = openArtistDetail,
                        )
                    }
                }
            }
        }

        if (categoryPagerState.currentPage == 0 && currentTrackIndex >= 0) {
            FloatingActionButton(
                onClick = {
                    scope.launch {
                        listState.animateScrollToItem(LIBRARY_HEADER_ITEM_COUNT + currentTrackIndex)
                    }
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .testTag("locate_current_track_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = stringResource(R.string.cd_locate_current_track),
                )
            }
        }
    }
}

@Composable
private fun RemovedTracksScreen(
    removedTracks: List<TrackItem>,
    onBack: () -> Unit,
    onRestoreTrack: (String) -> Unit,
    onRestoreAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("removed_tracks_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("trash_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.library_trash_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.library_trash_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (removedTracks.isNotEmpty()) {
                    TextButton(
                        onClick = onRestoreAll,
                        modifier = Modifier.testTag("restore_all_tracks_button"),
                    ) {
                        Text(stringResource(R.string.library_restore_all))
                    }
                }
            }
        }

        if (removedTracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.70f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        .padding(vertical = 40.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(38.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_trash_empty),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    )
                }
            }
        }

        items(items = removedTracks, key = { it.id }) { track ->
            val accent = Color(track.accentHex)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.70f))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                    .padding(10.dp)
                    .testTag("removed_track_row_${track.id}"),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(13.dp)),
                ) {
                    TrackCoverImage(track = track, contentDescription = "封面：${track.title}")
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} · ${track.album} · ${TtmlTimeParser.formatTimestamp(track.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { onRestoreTrack(track.id) },
                            modifier = Modifier.testTag("restore_track_${track.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.library_restore_track),
                                color = accent,
                            )
                        }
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
