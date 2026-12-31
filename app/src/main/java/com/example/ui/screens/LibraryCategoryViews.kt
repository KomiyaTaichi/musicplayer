package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AlbumGroup
import com.example.model.AlbumSortField
import com.example.model.AlbumSortOption
import com.example.model.ArtistGroup
import com.example.model.ArtistSortField
import com.example.model.ArtistSortOption
import com.example.model.FolderGroup
import com.example.model.LibraryCatalog
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.LyricStyleConfig
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.parser.LyricFormatParser
import com.example.parser.TtmlTimeParser
import com.example.ui.components.AudioQualityBadge
import com.example.ui.components.ClickableArtistText
import com.example.ui.components.LazyGridFastScrollbar
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.TrackActionDropdownMenu
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.TrackDetailsDialog
import com.example.ui.components.rememberAudioQuality
import com.example.util.TrackActionHelper
import kotlinx.coroutines.launch

@Composable
internal fun LibraryPillTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val bgColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                animationSpec = tween(200),
                label = "library_tab_bg",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(200),
                label = "library_tab_text",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = 6.dp, vertical = 10.dp)
                    .testTag("${testTagPrefix}_tab_$index"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ArtistsCategoryList(
    artists: List<ArtistGroup>,
    listState: LazyListState,
    onOpenArtist: (String) -> Unit,
    sortOption: ArtistSortOption = ArtistSortOption(),
    onUpdateSortOption: (ArtistSortOption) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) {
        CategoryEmptyState(
            icon = Icons.Rounded.Person,
            message = stringResource(R.string.library_artists_empty),
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_artists_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "artists_sort_header") {
            val fieldLabel = when (sortOption.field) {
                ArtistSortField.NAME -> stringResource(R.string.sort_name)
                ArtistSortField.TRACK_COUNT -> stringResource(R.string.sort_track_count)
                ArtistSortField.ALBUM_COUNT -> stringResource(R.string.sort_album_count)
                ArtistSortField.TOTAL_DURATION -> stringResource(R.string.sort_duration)
                ArtistSortField.LATEST_IMPORTED -> stringResource(R.string.sort_imported)
            }
            CategorySortBar(
                countLabel = stringResource(R.string.library_artists_header, artists.size),
                fieldLabel = fieldLabel,
                direction = sortOption.direction,
                options = listOf(
                    ArtistSortField.NAME to R.string.sort_name,
                    ArtistSortField.TRACK_COUNT to R.string.sort_track_count,
                    ArtistSortField.ALBUM_COUNT to R.string.sort_album_count,
                    ArtistSortField.TOTAL_DURATION to R.string.sort_duration,
                    ArtistSortField.LATEST_IMPORTED to R.string.sort_imported,
                ),
                onSelectField = { field -> onUpdateSortOption(sortOption.copy(field = field)) },
                onToggleDirection = {
                    val nextDir = if (sortOption.direction == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC
                    onUpdateSortOption(sortOption.copy(direction = nextDir))
                },
                fieldButtonTag = "artists_sort_field_button",
                directionButtonTag = "artists_sort_direction_button",
                optionTagPrefix = "artists_sort_field_",
            )
        }
        items(items = artists, key = { it.name }) { artist ->
            val accent = artist.coverTrack?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.68f))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
                    .clickable { onOpenArtist(artist.name) }
                    .padding(12.dp)
                    .testTag("artist_row_${artist.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artist.coverTrack != null) {
                        TrackCoverImage(
                            track = artist.coverTrack,
                            contentDescription = artist.name,
                            thumbnailSizeDp = 64.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.library_artist_summary, artist.tracks.size, artist.albums.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
    LazyListFastScrollbar(
        listState = listState,
        accentColor = MaterialTheme.colorScheme.primary,
        topPadding = 8.dp,
        bottomPadding = 128.dp,
        endPadding = 3.dp,
        testTag = "artists_fast_scrollbar",
        labelProvider = { idx, _ ->
            val total = artists.size
            if (total <= 0) return@LazyListFastScrollbar null
            val artistIdx = (idx - 1).coerceIn(0, total - 1)
            if (sortOption.field == ArtistSortField.NAME) {
                artists[artistIdx].name.trim().firstOrNull()?.uppercase()
            } else {
                "${artistIdx + 1} / $total"
            }
        },
    )
    }
}

@Composable
internal fun AlbumsCategoryGrid(
    albums: List<AlbumGroup>,
    gridState: LazyGridState,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenArtist: (String) -> Unit,
    sortOption: AlbumSortOption = AlbumSortOption(),
    onUpdateSortOption: (AlbumSortOption) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) {
        CategoryEmptyState(
            icon = Icons.Rounded.Album,
            message = stringResource(R.string.library_albums_empty),
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 152.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_albums_grid"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 148.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "albums_sort_header", span = { GridItemSpan(maxLineSpan) }) {
            val fieldLabel = when (sortOption.field) {
                AlbumSortField.NAME -> stringResource(R.string.sort_name)
                AlbumSortField.ARTIST -> stringResource(R.string.sort_artist)
                AlbumSortField.TRACK_COUNT -> stringResource(R.string.sort_track_count)
                AlbumSortField.TOTAL_DURATION -> stringResource(R.string.sort_duration)
                AlbumSortField.LATEST_IMPORTED -> stringResource(R.string.sort_imported)
            }
            CategorySortBar(
                countLabel = stringResource(R.string.library_albums_header, albums.size),
                fieldLabel = fieldLabel,
                direction = sortOption.direction,
                options = listOf(
                    AlbumSortField.NAME to R.string.sort_name,
                    AlbumSortField.ARTIST to R.string.sort_artist,
                    AlbumSortField.TRACK_COUNT to R.string.sort_track_count,
                    AlbumSortField.TOTAL_DURATION to R.string.sort_duration,
                    AlbumSortField.LATEST_IMPORTED to R.string.sort_imported,
                ),
                onSelectField = { field -> onUpdateSortOption(sortOption.copy(field = field)) },
                onToggleDirection = {
                    val nextDir = if (sortOption.direction == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC
                    onUpdateSortOption(sortOption.copy(direction = nextDir))
                },
                fieldButtonTag = "albums_sort_field_button",
                directionButtonTag = "albums_sort_direction_button",
                optionTagPrefix = "albums_sort_field_",
            )
        }
        items(items = albums, key = { it.key }) { album ->
            AlbumCard(
                album = album,
                onClick = { onOpenAlbum(album.name, album.albumArtist) },
                onArtistClick = if (!album.isVariousArtists) {
                    { onOpenArtist(album.albumArtist) }
                } else null,
            )
        }
    }
    LazyGridFastScrollbar(
        gridState = gridState,
        accentColor = MaterialTheme.colorScheme.primary,
        topPadding = 8.dp,
        bottomPadding = 128.dp,
        endPadding = 3.dp,
        testTag = "albums_fast_scrollbar",
        labelProvider = { idx, _ ->
            val total = albums.size
            if (total <= 0) return@LazyGridFastScrollbar null
            val albumIdx = (idx - 1).coerceIn(0, total - 1)
            when (sortOption.field) {
                AlbumSortField.NAME -> albums[albumIdx].name.trim().firstOrNull()?.uppercase()
                AlbumSortField.ARTIST -> albums[albumIdx].albumArtist.trim().firstOrNull()?.uppercase()
                else -> "${albumIdx + 1} / $total"
            }
        },
    )
    }
}

@Composable
private fun <T : Enum<T>> CategorySortBar(
    countLabel: String,
    fieldLabel: String,
    direction: SortDirection,
    options: List<Pair<T, Int>>,
    onSelectField: (T) -> Unit,
    onToggleDirection: () -> Unit,
    fieldButtonTag: String,
    directionButtonTag: String,
    optionTagPrefix: String,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val dirLabel = if (direction == SortDirection.ASC) {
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
            text = countLabel,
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
                    modifier = Modifier.testTag(fieldButtonTag),
                ) {
                    Text("${stringResource(R.string.sort_label)}: $fieldLabel")
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                ) {
                    options.forEach { (field, resId) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(resId)) },
                            onClick = {
                                showSortMenu = false
                                onSelectField(field)
                            },
                            modifier = Modifier.testTag("$optionTagPrefix${field.name.lowercase()}"),
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleDirection,
                modifier = Modifier.testTag(directionButtonTag),
            ) {
                Icon(
                    imageVector = if (direction == SortDirection.ASC) {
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

@Composable
private fun AlbumCard(
    album: AlbumGroup,
    onClick: () -> Unit,
    onArtistClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val accent = album.coverTrack?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.68f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag("album_card_${album.name}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            if (album.coverTrack != null) {
                TrackCoverImage(
                    track = album.coverTrack,
                    contentDescription = album.name,
                    thumbnailSizeDp = 180.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(36.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_track_count, album.tracks.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artistText = if (album.isVariousArtists) {
                stringResource(R.string.library_various_artists)
            } else {
                album.albumArtist
            }
            Text(
                text = artistText,
                style = MaterialTheme.typography.bodySmall,
                color = if (onArtistClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onArtistClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onArtistClick)
                        .padding(vertical = 2.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                },
            )
        }
    }
}

@Composable
internal fun FoldersCategoryList(
    folders: List<FolderGroup>,
    listState: LazyListState,
    onOpenFolder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (folders.isEmpty()) {
        CategoryEmptyState(
            icon = Icons.Rounded.FolderOpen,
            message = stringResource(R.string.library_folders_empty),
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_folders_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = folders, key = { it.path }) { folder ->
            val accent = folder.coverTrack?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary
            val displayTitle = if (folder.name == LibraryCatalog.UNKNOWN_FOLDER) {
                stringResource(R.string.library_unknown_folder)
            } else {
                folder.name
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.68f))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
                    .clickable { onOpenFolder(folder.path) }
                    .padding(12.dp)
                    .testTag("folder_row_${folder.path}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (folder.displayPath != folder.name && folder.path != LibraryCatalog.UNKNOWN_FOLDER) {
                        Text(
                            text = folder.displayPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.library_folder_summary,
                            folder.tracks.size,
                            formatDuration(folder.totalDurationMs),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
    LazyListFastScrollbar(
        listState = listState,
        accentColor = MaterialTheme.colorScheme.primary,
        topPadding = 8.dp,
        bottomPadding = 128.dp,
        endPadding = 3.dp,
        testTag = "folders_fast_scrollbar",
        labelProvider = { idx, _ ->
            folders.getOrNull(idx)?.name?.trim()?.firstOrNull()?.uppercase()
        },
    )
    }
}

internal data class DetailListScrollState(
    val index: Int = 0,
    val offset: Int = 0,
)

internal data class ArtistDetailScrollState(
    val page: Int = 0,
    val songsIndex: Int = 0,
    val songsOffset: Int = 0,
    val albumsIndex: Int = 0,
    val albumsOffset: Int = 0,
)

@Composable
internal fun ArtistDetailScreen(
    artistName: String,
    artist: ArtistGroup?,
    currentTrackId: String?,
    isPlaying: Boolean,
    scrollToTopToken: Int,
    onBack: () -> Unit,
    onSelectTrack: (TrackItem) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    styleConfig: LyricStyleConfig = LyricStyleConfig(),
    onPlayNext: (TrackItem) -> Unit = {},
    onLinkInstrumental: (TrackItem) -> Unit = {},
    onDeleteTrack: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    initialScrollState: ArtistDetailScrollState = ArtistDetailScrollState(),
    onSaveScrollState: (ArtistDetailScrollState) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val pagerState = rememberPagerState(initialPage = initialScrollState.page.coerceIn(0, 1), pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val songsListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollState.songsIndex,
        initialFirstVisibleItemScrollOffset = initialScrollState.songsOffset,
    )
    val albumsGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScrollState.albumsIndex,
        initialFirstVisibleItemScrollOffset = initialScrollState.albumsOffset,
    )
    val currentOnSaveScrollState by rememberUpdatedState(onSaveScrollState)
    DisposableEffect(Unit) {
        onDispose {
            currentOnSaveScrollState(
                ArtistDetailScrollState(
                    page = pagerState.currentPage,
                    songsIndex = songsListState.firstVisibleItemIndex,
                    songsOffset = songsListState.firstVisibleItemScrollOffset,
                    albumsIndex = albumsGridState.firstVisibleItemIndex,
                    albumsOffset = albumsGridState.firstVisibleItemScrollOffset,
                )
            )
        }
    }
    var handledScrollToTopToken by remember { mutableIntStateOf(scrollToTopToken) }
    var detailTrackForDialog by remember { mutableStateOf<TrackItem?>(null) }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > handledScrollToTopToken) {
            handledScrollToTopToken = scrollToTopToken
            if (pagerState.currentPage == 0) {
                songsListState.animateScrollToItem(0)
            } else {
                albumsGridState.animateScrollToItem(0)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("artist_detail_screen"),
    ) {
        DetailTopBar(
            title = artist?.name ?: artistName,
            onBack = onBack,
            backTag = "artist_detail_back_button",
        )

        if (artist == null) {
            CategoryEmptyState(
                icon = Icons.Rounded.Person,
                message = stringResource(R.string.library_not_found_artist),
            )
            return@Column
        }

        val accent = artist.coverTrack?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                if (artist.coverTrack != null) {
                    TrackCoverImage(
                        track = artist.coverTrack,
                        contentDescription = artist.name,
                        allowOriginalSize = true,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.library_artist_summary, artist.tracks.size, artist.albums.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LibraryPillTabBar(
            tabs = listOf(
                stringResource(R.string.library_tab_songs),
                stringResource(R.string.library_tab_albums),
            ),
            selectedIndex = pagerState.currentPage,
            onSelectTab = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            },
            testTagPrefix = "artist_detail",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("artist_detail_pager"),
        ) { page ->
            if (page == 0) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = songsListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("artist_detail_songs_list"),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(items = artist.tracks, key = { it.id }) { track ->
                            val albumName = LibraryCatalog.normalizeAlbumName(track.album)
                            DetailTrackRow(
                                track = track,
                                indexNumber = null,
                                isSelected = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                subtitleText = albumName,
                                onSubtitleClick = {
                                    onOpenAlbum(albumName, LibraryCatalog.resolveTrackAlbumArtist(track))
                                },
                                onClick = { onSelectTrack(track) },
                                styleConfig = styleConfig,
                                onViewDetails = { detailTrackForDialog = track },
                                onPlayNext = { onPlayNext(track) },
                                onLinkInstrumental = { onLinkInstrumental(track) },
                                onDeleteTrack = { onDeleteTrack(track.id) },
                                onShowMessage = onShowMessage,
                            )
                        }
                    }
                    LazyListFastScrollbar(
                        listState = songsListState,
                        accentColor = accent,
                        topPadding = 8.dp,
                        bottomPadding = 24.dp,
                        endPadding = 3.dp,
                        testTag = "artist_detail_songs_fast_scrollbar",
                        labelProvider = { idx, _ ->
                            val total = artist.tracks.size
                            if (total <= 0) null else "${idx.coerceIn(0, total - 1) + 1} / $total"
                        },
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = albumsGridState,
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("artist_detail_albums_grid"),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(items = artist.albums, key = { it.key }) { album ->
                            AlbumCard(
                                album = album,
                                onClick = { onOpenAlbum(album.name, album.albumArtist) },
                                onArtistClick = null,
                            )
                        }
                    }
                    LazyGridFastScrollbar(
                        gridState = albumsGridState,
                        accentColor = accent,
                        topPadding = 8.dp,
                        bottomPadding = 24.dp,
                        endPadding = 3.dp,
                        testTag = "artist_detail_albums_fast_scrollbar",
                        labelProvider = { idx, _ ->
                            artist.albums.getOrNull(idx)?.name?.trim()?.firstOrNull()?.uppercase()
                        },
                    )
                }
            }
        }
    }

    detailTrackForDialog?.let { target ->
        TrackDetailsDialog(
            track = target,
            onDismiss = { detailTrackForDialog = null },
            onCopied = onShowMessage,
        )
    }
}

@Composable
internal fun AlbumDetailScreen(
    albumName: String,
    album: AlbumGroup?,
    currentTrackId: String?,
    isPlaying: Boolean,
    scrollToTopToken: Int,
    onBack: () -> Unit,
    onSelectTrack: (TrackItem) -> Unit,
    onPlayAlbum: (AlbumGroup) -> Unit = {},
    onOpenArtist: (String) -> Unit,
    styleConfig: LyricStyleConfig = LyricStyleConfig(),
    onPlayNext: (TrackItem) -> Unit = {},
    onLinkInstrumental: (TrackItem) -> Unit = {},
    onDeleteTrack: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    initialScrollState: DetailListScrollState = DetailListScrollState(),
    onSaveScrollState: (DetailListScrollState) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollState.index,
        initialFirstVisibleItemScrollOffset = initialScrollState.offset,
    )
    val currentOnSaveScrollState by rememberUpdatedState(onSaveScrollState)
    DisposableEffect(Unit) {
        onDispose {
            currentOnSaveScrollState(
                DetailListScrollState(
                    index = listState.firstVisibleItemIndex,
                    offset = listState.firstVisibleItemScrollOffset,
                )
            )
        }
    }
    var handledScrollToTopToken by remember { mutableIntStateOf(scrollToTopToken) }
    var detailTrackForDialog by remember { mutableStateOf<TrackItem?>(null) }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > handledScrollToTopToken) {
            handledScrollToTopToken = scrollToTopToken
            listState.animateScrollToItem(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("album_detail_screen"),
    ) {
        DetailTopBar(
            title = album?.name ?: albumName,
            onBack = onBack,
            backTag = "album_detail_back_button",
        )

        if (album == null) {
            CategoryEmptyState(
                icon = Icons.Rounded.Album,
                message = stringResource(R.string.library_not_found_album),
            )
            return@Column
        }

        val accent = album.coverTrack?.let { Color(it.accentHex) } ?: MaterialTheme.colorScheme.primary
        val playAllContentColor = if (accent.luminance() > 0.45f) Color(0xFF0B1215) else Color.White
        val isMultiDisc = remember(album.tracks) {
            album.tracks.map { it.discNumber }.filter { it > 0 }.distinct().size > 1
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("album_detail_tracks_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (album.coverTrack != null) {
                            TrackCoverImage(
                                track = album.coverTrack,
                                contentDescription = album.name,
                                allowOriginalSize = true,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = album.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (album.isVariousArtists) {
                            Text(
                                text = album.albumArtist.ifBlank { stringResource(R.string.library_various_artists) },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("album_detail_artist_label"),
                            )
                        } else {
                            val albumArtistParts = remember(album.albumArtist) {
                                LibraryCatalog.splitArtistLabelParts(album.albumArtist)
                            }
                            if (albumArtistParts.size > 1) {
                                ClickableArtistText(
                                    rawArtist = album.albumArtist,
                                    onArtistClick = onOpenArtist,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = accent,
                                    maxLines = 2,
                                    modifier = Modifier
                                        .padding(vertical = 4.dp, horizontal = 2.dp)
                                        .testTag("album_detail_artist_link"),
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenArtist(albumArtistParts.first()) }
                                        .padding(vertical = 4.dp, horizontal = 2.dp)
                                        .testTag("album_detail_artist_link"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = album.albumArtist,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(
                                R.string.library_album_summary,
                                album.tracks.size,
                                formatDuration(album.totalDurationMs),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    onClick = { onPlayAlbum(album) },
                    enabled = album.tracks.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = playAllContentColor,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("album_play_all_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.library_album_play_all),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
                }
            }

            itemsIndexed(items = album.tracks, key = { _, track -> track.id }) { index, track ->
                val showArtist = LibraryCatalog.shouldShowTrackArtistInAlbum(
                    trackArtist = track.artist,
                    albumArtist = album.albumArtist,
                )
                val normalizedTrackArtist = LibraryCatalog.normalizeArtistName(track.artist)
                val displayTrackNumber = if (!isMultiDisc && track.trackNumber > 0) track.trackNumber else index + 1
                DetailTrackRow(
                    track = track,
                    indexNumber = displayTrackNumber,
                    isSelected = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    subtitleText = if (showArtist) normalizedTrackArtist else null,
                    onSubtitleClick = null,
                    onArtistLinkClick = if (showArtist) onOpenArtist else null,
                    onClick = { onSelectTrack(track) },
                    styleConfig = styleConfig,
                    onViewDetails = { detailTrackForDialog = track },
                    onPlayNext = { onPlayNext(track) },
                    onLinkInstrumental = { onLinkInstrumental(track) },
                    onDeleteTrack = { onDeleteTrack(track.id) },
                    onShowMessage = onShowMessage,
                )
            }
        }
        LazyListFastScrollbar(
            listState = listState,
            accentColor = accent,
            topPadding = 8.dp,
            bottomPadding = 24.dp,
            endPadding = 3.dp,
            testTag = "album_detail_fast_scrollbar",
            labelProvider = { idx, _ ->
                val total = album.tracks.size
                if (total <= 0) null else "${(idx - 1).coerceIn(0, total - 1) + 1} / $total"
            },
        )
        }
    }

    detailTrackForDialog?.let { target ->
        TrackDetailsDialog(
            track = target,
            onDismiss = { detailTrackForDialog = null },
            onCopied = onShowMessage,
        )
    }
}

@Composable
internal fun FolderDetailScreen(
    folderPath: String,
    folder: FolderGroup?,
    currentTrackId: String?,
    isPlaying: Boolean,
    scrollToTopToken: Int,
    onBack: () -> Unit,
    onSelectTrack: (TrackItem) -> Unit,
    onPlayFolder: (FolderGroup) -> Unit = {},
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    styleConfig: LyricStyleConfig = LyricStyleConfig(),
    sortOption: LibrarySortOption = LibrarySortOption(),
    onUpdateSortOption: (LibrarySortOption) -> Unit = {},
    onPlayNext: (TrackItem) -> Unit = {},
    onLinkInstrumental: (TrackItem) -> Unit = {},
    onDeleteTrack: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    initialScrollState: DetailListScrollState = DetailListScrollState(),
    onSaveScrollState: (DetailListScrollState) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollState.index,
        initialFirstVisibleItemScrollOffset = initialScrollState.offset,
    )
    val currentOnSaveScrollState by rememberUpdatedState(onSaveScrollState)
    DisposableEffect(Unit) {
        onDispose {
            currentOnSaveScrollState(
                DetailListScrollState(
                    index = listState.firstVisibleItemIndex,
                    offset = listState.firstVisibleItemScrollOffset,
                )
            )
        }
    }
    var handledScrollToTopToken by remember { mutableIntStateOf(scrollToTopToken) }
    var detailTrackForDialog by remember { mutableStateOf<TrackItem?>(null) }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > handledScrollToTopToken) {
            handledScrollToTopToken = scrollToTopToken
            listState.animateScrollToItem(0)
        }
    }

    val rawFolderTitle = folder?.name ?: LibraryCatalog.folderDisplayName(folderPath)
    val folderTitle = if (rawFolderTitle == LibraryCatalog.UNKNOWN_FOLDER) {
        stringResource(R.string.library_unknown_folder)
    } else {
        rawFolderTitle
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("folder_detail_screen"),
    ) {
        DetailTopBar(
            title = folderTitle,
            onBack = onBack,
            backTag = "folder_detail_back_button",
        )

        if (folder == null) {
            CategoryEmptyState(
                icon = Icons.Rounded.FolderOpen,
                message = stringResource(R.string.library_not_found_folder),
            )
            return@Column
        }

        val sortedTracks = remember(folder.tracks, sortOption) {
            TrackSorter.sortTracks(folder.tracks, sortOption)
        }
        val accent = remember(folder.coverTrack?.accentHex) {
            folder.coverTrack?.let { Color(it.accentHex) }
        } ?: MaterialTheme.colorScheme.primary
        val playAllContentColor = if (accent.luminance() > 0.45f) Color(0xFF0B1215) else Color.White
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("folder_detail_tracks_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "folder_header", contentType = "folder_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(38.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = folderTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (folder.path != LibraryCatalog.UNKNOWN_FOLDER) {
                                Text(
                                    text = folder.displayPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.library_folder_summary,
                                    sortedTracks.size,
                                    formatDuration(folder.totalDurationMs),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = { onPlayFolder(folder.copy(tracks = sortedTracks)) },
                        enabled = sortedTracks.isNotEmpty(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = playAllContentColor,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("folder_play_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.library_album_play_all),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }

                    if (sortedTracks.size > 1) {
                        FolderSortBar(
                            sortOption = sortOption,
                            accent = accent,
                            onUpdateSortOption = onUpdateSortOption,
                        )
                    }
                }
            }

            itemsIndexed(
                items = sortedTracks,
                key = { _, track -> track.id },
                contentType = { _, _ -> "folder_track_row" },
            ) { _, track ->
                val normalizedArtist = remember(track.artist) { LibraryCatalog.normalizeArtistName(track.artist) }
                val normalizedAlbum = remember(track.album) { LibraryCatalog.normalizeAlbumName(track.album) }
                DetailTrackRow(
                    track = track,
                    indexNumber = null,
                    isSelected = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    subtitleText = normalizedArtist,
                    onSubtitleClick = null,
                    onArtistLinkClick = onOpenArtist,
                    secondarySubtitleText = normalizedAlbum,
                    onSecondarySubtitleClick = {
                        onOpenAlbum(normalizedAlbum, LibraryCatalog.resolveTrackAlbumArtist(track))
                    },
                    onClick = { onSelectTrack(track) },
                    styleConfig = styleConfig,
                    onViewDetails = { detailTrackForDialog = track },
                    onPlayNext = { onPlayNext(track) },
                    onLinkInstrumental = { onLinkInstrumental(track) },
                    onDeleteTrack = { onDeleteTrack(track.id) },
                    onShowMessage = onShowMessage,
                )
            }
        }
        LazyListFastScrollbar(
            listState = listState,
            accentColor = accent,
            topPadding = 8.dp,
            bottomPadding = 24.dp,
            endPadding = 3.dp,
            testTag = "folder_detail_fast_scrollbar",
            labelProvider = { idx, _ ->
                val total = sortedTracks.size
                if (total <= 0) null else "${(idx - 1).coerceIn(0, total - 1) + 1} / $total"
            },
        )
        }
    }

    detailTrackForDialog?.let { target ->
        TrackDetailsDialog(
            track = target,
            onDismiss = { detailTrackForDialog = null },
            onCopied = onShowMessage,
        )
    }
}

@Composable
private fun FolderSortBar(
    sortOption: LibrarySortOption,
    accent: Color,
    onUpdateSortOption: (LibrarySortOption) -> Unit,
) {
    var showSortMenu by remember { mutableStateOf(false) }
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
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(
                onClick = { showSortMenu = true },
                modifier = Modifier.testTag("folder_sort_field_button"),
            ) {
                Text(
                    text = "${stringResource(R.string.sort_label)}: $fieldLabel",
                    color = accent,
                )
            }
            DropdownMenu(
                expanded = showSortMenu,
                onDismissRequest = { showSortMenu = false },
            ) {
                val options = listOf(
                    LibrarySortField.NAME to R.string.sort_name,
                    LibrarySortField.CREATED_TIME to R.string.sort_created,
                    LibrarySortField.MODIFIED_TIME to R.string.sort_modified,
                    LibrarySortField.IMPORTED_TIME to R.string.sort_imported,
                    LibrarySortField.FILE_SIZE to R.string.sort_size,
                )
                options.forEach { (field, resId) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(resId)) },
                        onClick = {
                            showSortMenu = false
                            onUpdateSortOption(sortOption.copy(field = field))
                        },
                        modifier = Modifier.testTag("folder_sort_field_${field.name.lowercase()}"),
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
            modifier = Modifier.testTag("folder_sort_direction_button"),
        ) {
            Icon(
                imageVector = if (sortOption.direction == SortDirection.ASC) {
                    Icons.Rounded.ArrowUpward
                } else {
                    Icons.Rounded.ArrowDownward
                },
                contentDescription = dirLabel,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    backTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag(backTag),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailTrackRow(
    track: TrackItem,
    indexNumber: Int?,
    isSelected: Boolean,
    isPlaying: Boolean,
    subtitleText: String?,
    onSubtitleClick: (() -> Unit)?,
    onArtistLinkClick: ((String) -> Unit)? = null,
    secondarySubtitleText: String? = null,
    onSecondarySubtitleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    styleConfig: LyricStyleConfig = LyricStyleConfig(),
    onViewDetails: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onLinkInstrumental: (() -> Unit)? = null,
    onDeleteTrack: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showTrackMenu by remember(track.id) { mutableStateOf(false) }
    val accent = remember(track.accentHex) { Color(track.accentHex) }
    val lyricBadge = remember(track.id, track.lyricsSource, track.ttmlXml?.length, track.ttmlXml?.hashCode(), context) {
        if (!LyricFormatParser.isTtmlContent(track.ttmlXml)) {
            ""
        } else if (track.lyricsSource.equals(TrackItem.LYRICS_SOURCE_EXTERNAL, ignoreCase = true)) {
            context.getString(R.string.lyric_badge_external_ttml)
        } else {
            "TTML"
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isSelected) accent.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)
            )
            .border(
                width = 1.dp,
                color = if (isSelected) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                shape = RoundedCornerShape(16.dp),
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showTrackMenu = true
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("detail_track_row_${track.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (indexNumber != null) {
            Box(
                modifier = Modifier.width(26.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected && isPlaying) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.common_playing),
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        text = indexNumber.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val hasThreeLines = !secondarySubtitleText.isNullOrBlank()
            val coverSize = if (hasThreeLines) 66.dp else 54.dp
            val coverCorner = if (hasThreeLines) 13.dp else 11.dp
            Box(
                modifier = Modifier
                    .size(coverSize)
                    .clip(RoundedCornerShape(coverCorner)),
            ) {
                TrackCoverImage(
                    track = track,
                    contentDescription = stringResource(R.string.common_cover_of, track.title),
                    thumbnailSizeDp = if (hasThreeLines) 68.dp else 56.dp,
                )
                if (isSelected && isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.common_playing),
                            tint = accent,
                            modifier = Modifier.size(if (hasThreeLines) 26.dp else 22.dp),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.basicMarquee(
                    iterations = Int.MAX_VALUE,
                    initialDelayMillis = 1200,
                    repeatDelayMillis = 1500,
                ),
            )
            if (!subtitleText.isNullOrBlank()) {
                if (onArtistLinkClick != null) {
                    ClickableArtistText(
                        rawArtist = subtitleText,
                        onArtistClick = onArtistLinkClick,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        marquee = true,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                } else {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .then(
                                if (onSubtitleClick != null) {
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onSubtitleClick)
                                        .padding(vertical = 1.dp)
                                } else {
                                    Modifier
                                }
                            )
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 1200,
                                repeatDelayMillis = 1500,
                            ),
                    )
                }
            }
            if (!secondarySubtitleText.isNullOrBlank()) {
                Text(
                    text = secondarySubtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .then(
                            if (onSecondarySubtitleClick != null) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onSecondarySubtitleClick)
                                    .padding(vertical = 1.dp)
                            } else {
                                Modifier
                            }
                        )
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 1200,
                            repeatDelayMillis = 1500,
                        ),
                )
            }
            val audioQuality = rememberAudioQuality(track)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                if (lyricBadge.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = lyricBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                }
                if (audioQuality != null) {
                    AudioQualityBadge(quality = audioQuality, compact = false, track = track)
                }
                Text(
                    text = TtmlTimeParser.formatTimestamp(track.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showTrackMenu) {
        TrackActionDropdownMenu(
            expanded = showTrackMenu,
            track = track,
            styleConfig = styleConfig,
            onDismiss = { showTrackMenu = false },
            onViewDetails = onViewDetails,
            onPlayNext = onPlayNext,
            onLinkInstrumental = onLinkInstrumental,
            onShare = { TrackActionHelper.shareTrack(context, track)?.let(onShowMessage) },
            onOpenExternal = { app -> TrackActionHelper.openInExternalApp(context, track, app)?.let(onShowMessage) },
            onRemove = onDeleteTrack,
        )
    }
    }
}

@Composable
private fun CategoryEmptyState(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.70f))
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .padding(vertical = 36.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(38.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
