package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AlbumGroup
import com.example.model.AlbumSortOption
import com.example.model.ArtistSortOption
import com.example.model.FolderGroup
import com.example.model.LibraryCatalog
import com.example.model.LibraryDetailTarget
import com.example.model.LibraryGroups
import com.example.model.LibraryNavRequest
import com.example.model.LibrarySortField
import com.example.model.LibrarySortOption
import com.example.model.LyricStyleConfig
import com.example.model.SortDirection
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.parser.LyricFormatParser
import com.example.parser.SameFolderTtmlFinder
import com.example.parser.TtmlTimeParser
import com.example.ui.FolderScanProgress
import com.example.ui.components.AudioQualityBadge
import com.example.ui.components.ClickableArtistText
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.TrackActionDropdownMenu
import com.example.ui.components.TrackCoverImage
import com.example.ui.components.TrackDetailsDialog
import com.example.ui.components.rememberAudioQuality
import com.example.util.TrackActionHelper
import kotlinx.coroutines.launch

private const val LIBRARY_HEADER_ITEM_COUNT = 1

private sealed interface LibraryScreenRoute {
    val depth: Int

    data object Home : LibraryScreenRoute {
        override val depth: Int = 0
    }

    data object Trash : LibraryScreenRoute {
        override val depth: Int = 1
    }

    data class Detail(
        val target: LibraryDetailTarget,
        override val depth: Int,
    ) : LibraryScreenRoute
}

class LibraryDetailScrollSnapshots {
    internal val artist = mutableMapOf<String, ArtistDetailScrollState>()
    internal val album = mutableMapOf<LibraryDetailTarget.Album, DetailListScrollState>()
    internal val folder = mutableMapOf<String, DetailListScrollState>()

    internal fun retainOnly(stack: List<LibraryDetailTarget>) {
        artist.keys.retainAll { key ->
            stack.any { it is LibraryDetailTarget.Artist && it.name == key }
        }
        album.keys.retainAll { key ->
            stack.any { it == key }
        }
        folder.keys.retainAll { key ->
            stack.any { it is LibraryDetailTarget.Folder && it.path == key }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    tracks: List<TrackItem>,
    precomputedGroups: LibraryGroups? = null,
    currentTrackId: String?,
    isPlaying: Boolean,
    authorizedFolderUris: Set<String>,
    scanProgress: FolderScanProgress = FolderScanProgress(),
    sortOption: LibrarySortOption = LibrarySortOption(),
    onUpdateSortOption: (LibrarySortOption) -> Unit = {},
    artistSortOption: ArtistSortOption = ArtistSortOption(),
    onUpdateArtistSortOption: (ArtistSortOption) -> Unit = {},
    albumSortOption: AlbumSortOption = AlbumSortOption(),
    onUpdateAlbumSortOption: (AlbumSortOption) -> Unit = {},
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
    onPlayNext: (TrackItem) -> Unit = {},
    onLinkInstrumental: (TrackItem) -> Unit = {},
    onPlayAlbum: (AlbumGroup) -> Unit = {},
    onPlayFolder: (FolderGroup) -> Unit = {},
    onDeleteTrack: (String) -> Unit,
    removedTracks: List<TrackItem> = emptyList(),
    hasUnseenTrash: Boolean = false,
    onOpenTrash: () -> Unit = {},
    onRestoreTrack: (String) -> Unit = {},
    onRestoreAllRemoved: () -> Unit = {},
    scrollToTopToken: Int = 0,
    navRequest: LibraryNavRequest? = null,
    onConsumeNavRequest: () -> Unit = {},
    persistedSearchVisible: Boolean? = null,
    onPersistedSearchVisibleChange: ((Boolean) -> Unit)? = null,
    persistedSearchQuery: String? = null,
    onPersistedSearchQueryChange: ((String) -> Unit)? = null,
    persistedCategoryPage: Int? = null,
    onPersistedCategoryPageChange: ((Int) -> Unit)? = null,
    persistedSongsListState: LazyListState? = null,
    persistedArtistsListState: LazyListState? = null,
    persistedAlbumsGridState: LazyGridState? = null,
    persistedFoldersListState: LazyListState? = null,
    persistedDidAutoLocate: Boolean? = null,
    onPersistedDidAutoLocateChange: ((Boolean) -> Unit)? = null,
    persistedDetailStack: List<LibraryDetailTarget>? = null,
    onPersistedDetailStackChange: ((List<LibraryDetailTarget>) -> Unit)? = null,
    persistedHandledNavToken: Int? = null,
    onPersistedHandledNavTokenChange: ((Int) -> Unit)? = null,
    persistedDetailScrollSnapshots: LibraryDetailScrollSnapshots? = null,
    styleConfig: LyricStyleConfig = LyricStyleConfig(),
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showSortMenu by remember { mutableStateOf(false) }
    var showTrashScreen by remember { mutableStateOf(false) }
    var localSearchVisible by remember { mutableStateOf(false) }
    var localSearchQuery by remember { mutableStateOf("") }
    val isSearchVisible = persistedSearchVisible ?: localSearchVisible
    val searchQuery = persistedSearchQuery ?: localSearchQuery
    val updateSearchVisible: (Boolean) -> Unit = { visible ->
        if (onPersistedSearchVisibleChange != null) {
            onPersistedSearchVisibleChange(visible)
        } else {
            localSearchVisible = visible
        }
    }
    val updateSearchQuery: (String) -> Unit = { query ->
        if (onPersistedSearchQueryChange != null) {
            onPersistedSearchQueryChange(query)
        } else {
            localSearchQuery = query
        }
    }
    var searchFocusToken by remember { mutableIntStateOf(0) }
    var detailTrackForDialog by remember { mutableStateOf<TrackItem?>(null) }
    var artistPickerChoices by remember { mutableStateOf<List<String>?>(null) }
    var localDetailStack by remember {
        mutableStateOf(navRequest?.let { listOf(it.target) } ?: emptyList())
    }
    val detailStack = persistedDetailStack ?: localDetailStack
    val updateDetailStack: (List<LibraryDetailTarget>) -> Unit = { next ->
        if (onPersistedDetailStackChange != null) {
            onPersistedDetailStackChange(next)
        } else {
            localDetailStack = next
        }
    }
    var localHandledNavToken by remember {
        mutableIntStateOf(navRequest?.token ?: 0)
    }
    val handledNavToken = persistedHandledNavToken ?: localHandledNavToken
    val updateHandledNavToken: (Int) -> Unit = { token ->
        if (onPersistedHandledNavTokenChange != null) {
            onPersistedHandledNavTokenChange(token)
        } else {
            localHandledNavToken = token
        }
    }
    val haptics = LocalHapticFeedback.current
    val searchFocusRequester = remember { FocusRequester() }
    val initialCategoryPage = (persistedCategoryPage ?: 0).coerceIn(0, 3)
    val categoryPagerState = rememberPagerState(initialPage = initialCategoryPage, pageCount = { 4 })
    val listState = persistedSongsListState ?: rememberLazyListState()
    val artistsListState = persistedArtistsListState ?: rememberLazyListState()
    val albumsGridState = persistedAlbumsGridState ?: rememberLazyGridState()
    val foldersListState = persistedFoldersListState ?: rememberLazyListState()
    val detailScrollSnapshots = persistedDetailScrollSnapshots ?: remember { LibraryDetailScrollSnapshots() }
    val scope = rememberCoroutineScope()
    val currentTrackIndex = remember(tracks, currentTrackId) {
        if (currentTrackId == null) -1 else tracks.indexOfFirst { it.id == currentTrackId }
    }
    val currentTrack = if (currentTrackIndex >= 0 && currentTrackIndex < tracks.size) tracks[currentTrackIndex] else null
    val fallbackGroups = remember(tracks, precomputedGroups != null) {
        if (precomputedGroups != null) null else LibraryCatalog.buildGroups(tracks)
    }
    val artists = precomputedGroups?.artists ?: fallbackGroups?.artists.orEmpty()
    val albums = precomputedGroups?.albums ?: fallbackGroups?.albums.orEmpty()
    val folders = precomputedGroups?.folders ?: fallbackGroups?.folders.orEmpty()
    val trimmedQuery = searchQuery.trim()
    val filteredTracks = remember(tracks, trimmedQuery) {
        if (trimmedQuery.isEmpty()) tracks
        else tracks.filter {
            it.title.contains(trimmedQuery, ignoreCase = true) ||
                it.artist.contains(trimmedQuery, ignoreCase = true) ||
                it.album.contains(trimmedQuery, ignoreCase = true) ||
                it.filePath.contains(trimmedQuery, ignoreCase = true)
        }
    }
    val filteredArtists = remember(artists, trimmedQuery, artistSortOption) {
        val base = if (trimmedQuery.isEmpty()) artists
        else artists.filter { it.name.contains(trimmedQuery, ignoreCase = true) }
        TrackSorter.sortArtists(base, artistSortOption)
    }
    val filteredAlbums = remember(albums, trimmedQuery, albumSortOption) {
        val base = if (trimmedQuery.isEmpty()) albums
        else albums.filter {
            it.name.contains(trimmedQuery, ignoreCase = true) ||
                it.albumArtist.contains(trimmedQuery, ignoreCase = true)
        }
        TrackSorter.sortAlbums(base, albumSortOption)
    }
    val filteredFolders = remember(folders, trimmedQuery) {
        if (trimmedQuery.isEmpty()) folders
        else folders.filter {
            it.name.contains(trimmedQuery, ignoreCase = true) ||
                it.displayPath.contains(trimmedQuery, ignoreCase = true) ||
                it.path.contains(trimmedQuery, ignoreCase = true)
        }
    }
    var localDidAutoLocateOnEntry by remember { mutableStateOf(false) }
    val didAutoLocateOnEntry = persistedDidAutoLocate ?: localDidAutoLocateOnEntry
    val markAutoLocated: () -> Unit = {
        if (onPersistedDidAutoLocateChange != null) {
            onPersistedDidAutoLocateChange(true)
        } else {
            localDidAutoLocateOnEntry = true
        }
    }
    var handledScrollToTopToken by remember { mutableIntStateOf(scrollToTopToken) }

    LaunchedEffect(detailStack) {
        detailScrollSnapshots.retainOnly(detailStack)
    }

    LaunchedEffect(categoryPagerState.settledPage) {
        onPersistedCategoryPageChange?.invoke(categoryPagerState.settledPage)
    }

    val locateArtistInList: (String) -> Unit = { targetArtist ->
        val idx = filteredArtists.indexOfFirst { it.name.equals(targetArtist, ignoreCase = true) }
        if (idx >= 0) {
            scope.launch { artistsListState.animateScrollToItem(idx + 1) }
        } else {
            onShowMessage(context.getString(R.string.library_artist_not_in_search, targetArtist))
        }
    }

    LaunchedEffect(searchFocusToken) {
        if (searchFocusToken > 0 && isSearchVisible) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val openArtistDetail: (String) -> Unit = { rawName ->
        val normalized = LibraryCatalog.normalizeArtistName(rawName)
        updateDetailStack(detailStack + LibraryDetailTarget.Artist(normalized))
    }
    val openAlbumDetail: (String, String?) -> Unit = { rawAlbum, artistHint ->
        val normalized = LibraryCatalog.normalizeAlbumName(rawAlbum)
        updateDetailStack(detailStack + LibraryDetailTarget.Album(normalized, artistHint))
    }
    val openFolderDetail: (String) -> Unit = { folderPath ->
        updateDetailStack(detailStack + LibraryDetailTarget.Folder(folderPath))
    }

    LaunchedEffect(navRequest?.token) {
        val req = navRequest ?: return@LaunchedEffect
        if (req.token > handledNavToken) {
            updateHandledNavToken(req.token)
            showTrashScreen = false
            updateDetailStack(listOf(req.target))
            markAutoLocated()
            onConsumeNavRequest()
        } else if (req.token == handledNavToken) {
            markAutoLocated()
            onConsumeNavRequest()
        }
    }

    LaunchedEffect(Unit) {
        if (!didAutoLocateOnEntry &&
            currentTrackIndex >= 0 &&
            trimmedQuery.isEmpty() &&
            !showTrashScreen &&
            detailStack.isEmpty() &&
            navRequest == null &&
            categoryPagerState.currentPage == 0 &&
            listState.firstVisibleItemIndex == 0 &&
            listState.firstVisibleItemScrollOffset == 0
        ) {
            markAutoLocated()
            listState.scrollToItem(LIBRARY_HEADER_ITEM_COUNT + currentTrackIndex)
        } else {
            markAutoLocated()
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
                    3 -> foldersListState.animateScrollToItem(0)
                }
            }
        }
    }

    val currentRoute: LibraryScreenRoute = when {
        showTrashScreen -> LibraryScreenRoute.Trash
        detailStack.isNotEmpty() -> LibraryScreenRoute.Detail(
            target = detailStack.last(),
            depth = detailStack.size,
        )
        else -> LibraryScreenRoute.Home
    }

    val isOverlayActive = currentRoute != LibraryScreenRoute.Home
    val overlayTarget: LibraryScreenRoute? = if (isOverlayActive) currentRoute else null
    val homeAlpha by animateFloatAsState(
        targetValue = if (isOverlayActive) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (isOverlayActive) 190 else 240,
            easing = FastOutSlowInEasing,
        ),
        label = "library_home_alpha",
    )
    val homeOffsetFraction by animateFloatAsState(
        targetValue = if (isOverlayActive) -1f / 6f else 0f,
        animationSpec = tween(
            durationMillis = if (isOverlayActive) 260 else 280,
            easing = FastOutSlowInEasing,
        ),
        label = "library_home_offset",
    )

    // Keep Home permanently composed behind Trash/Detail overlays so exiting any tab detail
    // returns to the exact pixel scroll offset without a re-layout flash or jump to top.
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = homeAlpha
                    translationX = size.width * homeOffsetFraction
                }
                .then(if (isOverlayActive) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
    Box(modifier = Modifier.fillMaxSize()) {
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onImportAudio,
                        modifier = Modifier.testTag("library_header_import_audio_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = stringResource(R.string.action_import_audio),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                        )
                    }
                    Box(contentAlignment = Alignment.TopEnd) {
                        IconButton(
                            onClick = {
                                onOpenTrash()
                                showTrashScreen = true
                            },
                            modifier = Modifier.testTag("open_trash_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_open_trash),
                                tint = if (hasUnseenTrash && removedTracks.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                            )
                        }
                        if (hasUnseenTrash && removedTracks.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error)
                                    .testTag("trash_unread_dot"),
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
                    stringResource(R.string.library_tab_folders),
                ),
                selectedIndex = categoryPagerState.currentPage,
                onSelectTab = { index ->
                    scope.launch { categoryPagerState.animateScrollToPage(index) }
                },
                testTagPrefix = "library_category",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            AnimatedVisibility(
                visible = isSearchVisible,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val placeholder = when (categoryPagerState.currentPage) {
                    1 -> stringResource(R.string.library_search_artists_hint)
                    2 -> stringResource(R.string.library_search_albums_hint)
                    3 -> stringResource(R.string.library_search_folders_hint)
                    else -> stringResource(R.string.library_search_songs_hint)
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = updateSearchQuery,
                    singleLine = true,
                    placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    updateSearchQuery("")
                                } else {
                                    updateSearchVisible(false)
                                }
                            },
                            modifier = Modifier.testTag("library_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (searchQuery.isNotEmpty()) {
                                    stringResource(R.string.library_search_clear_cd)
                                } else {
                                    stringResource(R.string.library_search_close_cd)
                                },
                            )
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .focusRequester(searchFocusRequester)
                        .testTag("library_search_input"),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            HorizontalPager(
                state = categoryPagerState,
                userScrollEnabled = !isOverlayActive,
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
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 148.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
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
                    text = if (trimmedQuery.isEmpty()) {
                        stringResource(R.string.library_playlist_header, tracks.size)
                    } else {
                        stringResource(R.string.library_search_results_header, filteredTracks.size, tracks.size)
                    },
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
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.library_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onScanSystemMediaStore,
                        enabled = !scanProgress.isScanning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("library_empty_scan_mediastore_button"),
                    ) {
                        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(stringResource(R.string.library_scan_mediastore), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onImportAudio,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("library_empty_import_audio_button"),
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(stringResource(R.string.action_import_audio), maxLines = 1)
                    }
                }
            }
        }

        if (filteredTracks.isEmpty() && tracks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.70f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        .padding(vertical = 28.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_search_empty, trimmedQuery),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(items = filteredTracks, key = { it.id }, contentType = { "track_row" }) { track ->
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
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                showTrackMenu = true
                            },
                        )
                        .padding(10.dp)
                        .testTag("track_row_${track.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    ) {
                        TrackCoverImage(
                            track = track,
                            contentDescription = stringResource(R.string.common_cover_of, track.title),
                            thumbnailSizeDp = 80.dp,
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
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 1200,
                                repeatDelayMillis = 1500,
                            ),
                        )
                        val displayArtist = remember(track.artist) { LibraryCatalog.normalizeArtistName(track.artist) }
                        val displayAlbum = remember(track.album) { LibraryCatalog.normalizeAlbumName(track.album) }
                        ClickableArtistText(
                            rawArtist = displayArtist,
                            onArtistClick = openArtistDetail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            marquee = true,
                            modifier = Modifier
                                .padding(vertical = 1.dp)
                                .testTag("track_artist_link_${track.id}"),
                        )
                        Text(
                            text = displayAlbum,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    openAlbumDetail(displayAlbum, LibraryCatalog.resolveTrackAlbumArtist(track))
                                }
                                .padding(vertical = 1.dp)
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 1200,
                                    repeatDelayMillis = 1500,
                                )
                                .testTag("track_album_link_${track.id}"),
                        )
                        val audioQuality = rememberAudioQuality(track)
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            val lyricBadgeKey = remember(track.ttmlXml, track.lyricsSource) {
                                LyricFormatParser.detectLibraryTtmlBadgeFast(track.ttmlXml, track.lyricsSource)
                            }
                            if (lyricBadgeKey != null) {
                                val lyricBadgeDisplay = if (lyricBadgeKey == "外部·TTML") {
                                    stringResource(R.string.lyric_badge_external_ttml)
                                } else {
                                    lyricBadgeKey
                                }
                                TagPill(lyricBadgeDisplay, accent)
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

                TrackActionDropdownMenu(
                    expanded = showTrackMenu,
                    track = track,
                    styleConfig = styleConfig,
                    onDismiss = { showTrackMenu = false },
                    onViewDetails = { detailTrackForDialog = track },
                    onPlayNext = { onPlayNext(track) },
                    onLinkInstrumental = { onLinkInstrumental(track) },
                    onShare = {
                        TrackActionHelper.shareTrack(context, track)?.let(onShowMessage)
                    },
                    onOpenExternal = { app ->
                        TrackActionHelper.openInExternalApp(context, track, app)?.let(onShowMessage)
                    },
                    onRemove = { onDeleteTrack(track.id) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
                            }

                            LazyListFastScrollbar(
                                listState = listState,
                                accentColor = MaterialTheme.colorScheme.primary,
                                topPadding = 8.dp,
                                bottomPadding = 128.dp,
                                endPadding = 3.dp,
                                testTag = "library_songs_fast_scrollbar",
                                labelProvider = { idx, _ ->
                                    val total = filteredTracks.size
                                    if (total <= 0) return@LazyListFastScrollbar null
                                    val trackIdx = (idx - 1).coerceIn(0, total - 1)
                                    if (sortOption.field == LibrarySortField.NAME) {
                                        filteredTracks[trackIdx].title.trim().firstOrNull()?.uppercase()
                                    } else {
                                        "${trackIdx + 1} / $total"
                                    }
                                },
                            )
                        }
                    }
                    1 -> {
                        ArtistsCategoryList(
                            artists = filteredArtists,
                            listState = artistsListState,
                            onOpenArtist = openArtistDetail,
                            sortOption = artistSortOption,
                            onUpdateSortOption = onUpdateArtistSortOption,
                        )
                    }
                    2 -> {
                        AlbumsCategoryGrid(
                            albums = filteredAlbums,
                            gridState = albumsGridState,
                            onOpenAlbum = openAlbumDetail,
                            onOpenArtist = openArtistDetail,
                            sortOption = albumSortOption,
                            onUpdateSortOption = onUpdateAlbumSortOption,
                        )
                    }
                    3 -> {
                        FoldersCategoryList(
                            folders = filteredFolders,
                            listState = foldersListState,
                            onOpenFolder = openFolderDetail,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FloatingActionButton(
                onClick = {
                    if (isSearchVisible && searchQuery.isNotEmpty()) {
                        updateSearchQuery("")
                    }
                    val nextVisible = !isSearchVisible
                    updateSearchVisible(nextVisible)
                    if (nextVisible) {
                        searchFocusToken++
                    }
                },
                shape = CircleShape,
                containerColor = if (isSearchVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (isSearchVisible) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("library_search_fab"),
            ) {
                Icon(
                    imageVector = if (isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (isSearchVisible) {
                        stringResource(R.string.library_search_close_cd)
                    } else {
                        stringResource(R.string.library_search_open_cd)
                    },
                    modifier = Modifier.size(22.dp),
                )
            }

            if (currentTrack != null) {
                FloatingActionButton(
                    onClick = {
                        when (categoryPagerState.currentPage) {
                            0 -> {
                                val idx = filteredTracks.indexOfFirst { it.id == currentTrack.id }
                                if (idx >= 0) {
                                    scope.launch {
                                        listState.animateScrollToItem(LIBRARY_HEADER_ITEM_COUNT + idx)
                                    }
                                } else {
                                    onShowMessage(context.getString(R.string.library_current_track_not_in_search))
                                }
                            }
                            1 -> {
                                val split = LibraryCatalog.splitArtists(currentTrack.artist, currentTrack.title)
                                if (split.size > 1) {
                                    artistPickerChoices = split
                                } else {
                                    locateArtistInList(split.first())
                                }
                            }
                            2 -> {
                                val albumName = LibraryCatalog.normalizeAlbumName(currentTrack.album)
                                val idx = filteredAlbums.indexOfFirst { it.name.equals(albumName, ignoreCase = true) }
                                if (idx >= 0) {
                                    scope.launch {
                                        albumsGridState.animateScrollToItem(idx + 1)
                                    }
                                } else {
                                    onShowMessage(context.getString(R.string.library_current_album_not_in_search))
                                }
                            }
                            3 -> {
                                val folderPath = LibraryCatalog.resolveTrackFolderPath(currentTrack)
                                val idx = filteredFolders.indexOfFirst { it.path.equals(folderPath, ignoreCase = true) }
                                if (idx >= 0) {
                                    scope.launch {
                                        foldersListState.animateScrollToItem(idx)
                                    }
                                } else {
                                    onShowMessage(context.getString(R.string.library_current_folder_not_in_search))
                                }
                            }
                        }
                    },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("locate_current_track_fab"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = stringResource(R.string.cd_locate_current_track),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        artistPickerChoices?.let { choices ->
            AlertDialog(
                onDismissRequest = { artistPickerChoices = null },
                title = { Text(stringResource(R.string.library_locate_artist_dialog_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        choices.forEach { artistName ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        artistPickerChoices = null
                                        locateArtistInList(artistName)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("locate_artist_choice_$artistName"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = artistName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { artistPickerChoices = null }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
                modifier = Modifier.testTag("locate_artist_picker_dialog"),
            )
        }

        detailTrackForDialog?.let { target ->
            TrackDetailsDialog(
                track = target,
                onDismiss = { detailTrackForDialog = null },
                onCopied = onShowMessage,
            )
        }
    }
        }

        AnimatedContent(
            targetState = overlayTarget,
            transitionSpec = {
                val initialDepth = initialState?.depth ?: 0
                val targetDepth = targetState?.depth ?: 0
                val forward = targetDepth >= initialDepth
                if (forward) {
                    (slideInHorizontally(
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    ) { it / 4 } + fadeIn(
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    )) togetherWith (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    ) { -it / 6 } + fadeOut(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                    ))
                } else {
                    (slideInHorizontally(
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    ) { -it / 6 } + fadeIn(
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    )) togetherWith (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    ) { it / 4 } + fadeOut(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                    ))
                }
            },
            label = "library_overlay_transition",
            modifier = Modifier.fillMaxSize(),
        ) { route ->
            if (route != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {},
                ) {
                    when (route) {
                        is LibraryScreenRoute.Trash -> {
                            RemovedTracksScreen(
                                removedTracks = removedTracks,
                                onBack = { showTrashScreen = false },
                                onRestoreTrack = onRestoreTrack,
                                onRestoreAll = onRestoreAllRemoved,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        is LibraryScreenRoute.Detail -> {
                            when (val detail = route.target) {
                                is LibraryDetailTarget.Artist -> {
                                    val artistGroup = remember(artists, detail.name) {
                                        artists.firstOrNull { it.name == detail.name }
                                            ?: artists.firstOrNull { it.name.equals(detail.name, ignoreCase = true) }
                                    }
                                    ArtistDetailScreen(
                                        artistName = detail.name,
                                        artist = artistGroup,
                                        currentTrackId = currentTrackId,
                                        isPlaying = isPlaying,
                                        scrollToTopToken = scrollToTopToken,
                                        onBack = { updateDetailStack(detailStack.dropLast(1)) },
                                        onSelectTrack = onSelectTrack,
                                        onOpenAlbum = openAlbumDetail,
                                        styleConfig = styleConfig,
                                        onPlayNext = onPlayNext,
                                        onLinkInstrumental = onLinkInstrumental,
                                        onDeleteTrack = onDeleteTrack,
                                        onShowMessage = onShowMessage,
                                        initialScrollState = detailScrollSnapshots.artist[detail.name] ?: ArtistDetailScrollState(),
                                        onSaveScrollState = { snapshot ->
                                            if (detailStack.any { it is LibraryDetailTarget.Artist && it.name == detail.name }) {
                                                detailScrollSnapshots.artist[detail.name] = snapshot
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                is LibraryDetailTarget.Album -> {
                                    val albumGroup = remember(albums, detail.name, detail.artistHint) {
                                        LibraryCatalog.findAlbumInGroups(albums, detail.name, detail.artistHint)
                                    }
                                    AlbumDetailScreen(
                                        albumName = detail.name,
                                        album = albumGroup,
                                        currentTrackId = currentTrackId,
                                        isPlaying = isPlaying,
                                        scrollToTopToken = scrollToTopToken,
                                        onBack = { updateDetailStack(detailStack.dropLast(1)) },
                                        onSelectTrack = onSelectTrack,
                                        onPlayAlbum = onPlayAlbum,
                                        onOpenArtist = openArtistDetail,
                                        styleConfig = styleConfig,
                                        onPlayNext = onPlayNext,
                                        onLinkInstrumental = onLinkInstrumental,
                                        onDeleteTrack = onDeleteTrack,
                                        onShowMessage = onShowMessage,
                                        initialScrollState = detailScrollSnapshots.album[detail] ?: DetailListScrollState(),
                                        onSaveScrollState = { snapshot ->
                                            if (detailStack.any { it == detail }) {
                                                detailScrollSnapshots.album[detail] = snapshot
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                is LibraryDetailTarget.Folder -> {
                                    val folderGroup = remember(folders, detail.path) {
                                        LibraryCatalog.findFolderInGroups(folders, detail.path)
                                    }
                                    FolderDetailScreen(
                                        folderPath = detail.path,
                                        folder = folderGroup,
                                        currentTrackId = currentTrackId,
                                        isPlaying = isPlaying,
                                        scrollToTopToken = scrollToTopToken,
                                        onBack = { updateDetailStack(detailStack.dropLast(1)) },
                                        onSelectTrack = onSelectTrack,
                                        onPlayFolder = onPlayFolder,
                                        onOpenArtist = openArtistDetail,
                                        onOpenAlbum = openAlbumDetail,
                                        styleConfig = styleConfig,
                                        sortOption = sortOption,
                                        onUpdateSortOption = onUpdateSortOption,
                                        onPlayNext = onPlayNext,
                                        onLinkInstrumental = onLinkInstrumental,
                                        onDeleteTrack = onDeleteTrack,
                                        onShowMessage = onShowMessage,
                                        initialScrollState = detailScrollSnapshots.folder[detail.path] ?: DetailListScrollState(),
                                        onSaveScrollState = { snapshot ->
                                            if (detailStack.any { it is LibraryDetailTarget.Folder && it.path == detail.path }) {
                                                detailScrollSnapshots.folder[detail.path] = snapshot
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        is LibraryScreenRoute.Home -> Unit
                    }
                }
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

    val trashListState = rememberLazyListState()
    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        state = trashListState,
        modifier = Modifier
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
                    TrackCoverImage(track = track, contentDescription = stringResource(R.string.common_cover_of, track.title))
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
    LazyListFastScrollbar(
        listState = trashListState,
        accentColor = MaterialTheme.colorScheme.primary,
        topPadding = 12.dp,
        bottomPadding = 24.dp,
        endPadding = 3.dp,
        testTag = "trash_fast_scrollbar",
        labelProvider = { idx, _ ->
            val total = removedTracks.size
            if (total <= 0) null else "${idx.coerceIn(0, total - 1) + 1} / $total"
        },
    )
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
