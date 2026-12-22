package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.StylePreferencesRepository
import com.example.data.TrackRepository
import com.example.lyricon.LyriconBridge
import com.example.model.AppLanguage
import com.example.model.LibrarySortOption
import com.example.model.LyricStyleConfig
import com.example.model.LyriconStatus
import com.example.model.PlaybackMode
import com.example.model.TrackItem
import com.example.model.TrackSorter
import com.example.model.TtmlDocument
import com.example.model.TtmlParseResult
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.FolderAudioScanner
import com.example.parser.LyricFormatParser
import com.example.parser.MediaStoreAudioScanner
import com.example.parser.SameFolderTtmlFinder
import com.example.playback.AudioPlaybackController
import com.example.playback.PlaybackQueueController
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppDestination {
    PLAYER,
    LIBRARY,
    LYRICON,
}

data class FolderScanProgress(
    val isScanning: Boolean = false,
    val folderLabel: String = "",
    val foundAudio: Int = 0,
    val addedTracks: Int = 0,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val trackRepository = TrackRepository(database.trackDao())
    private val styleRepository = StylePreferencesRepository(application)
    private val lyriconBridge = LyriconBridge(application)
    private val queueController = PlaybackQueueController()

    private val playbackController = AudioPlaybackController(
        context = application,
        scope = viewModelScope,
        onTrackEnded = { handleTrackEnded() },
    )

    private val rawTracks: StateFlow<List<TrackItem>> = trackRepository.tracks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val sortOption: StateFlow<LibrarySortOption> = styleRepository.sortOptionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibrarySortOption(),
    )

    val tracks: StateFlow<List<TrackItem>> = combine(rawTracks, sortOption) { list, option ->
        TrackSorter.sortTracks(list, option)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val playbackMode: StateFlow<PlaybackMode> = styleRepository.playbackModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaybackMode.LIST_LOOP,
    )

    val appLanguage: StateFlow<AppLanguage> = styleRepository.appLanguageFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppLanguage.SYSTEM,
    )

    val styleConfig: StateFlow<LyricStyleConfig> = styleRepository.styleConfigFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LyricStyleConfig(),
    )

    val authorizedFolderUris: StateFlow<Set<String>> = styleRepository.authorizedFolderUrisFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet(),
    )

    val isPlaying: StateFlow<Boolean> = playbackController.isPlaying
    val positionMs: StateFlow<Long> = playbackController.positionMs
    val durationMs: StateFlow<Long> = playbackController.durationMs
    val lyriconStatus: StateFlow<LyriconStatus> = lyriconBridge.status

    private val _currentTrackId = MutableStateFlow<String?>(null)
    val currentTrack: StateFlow<TrackItem?> = combine(tracks, _currentTrackId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
    )

    private val _currentDocument = MutableStateFlow<TtmlDocument?>(null)
    val currentDocument: StateFlow<TtmlDocument?> = _currentDocument.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _folderScanProgress = MutableStateFlow(FolderScanProgress())
    val folderScanProgress: StateFlow<FolderScanProgress> = _folderScanProgress.asStateFlow()

    private var loadedTrackKey: String? = null
    private var sameFolderLookupJob: Job? = null
    private var lazyEnrichJob: Job? = null
    private var folderScanJob: Job? = null
    private var hasAttemptedAutoMediaStoreScan = false

    init {
        viewModelScope.launch {
            trackRepository.clearLegacyDemoTracks()
        }

        // Observe track changes to load audio + parse TTML lyrics
        viewModelScope.launch {
            currentTrack.collect { track ->
                if (track == null) {
                    loadedTrackKey = null
                    _currentDocument.value = null
                    return@collect
                }
                val trackKey = "${track.id}|${track.ttmlXml.hashCode()}"
                if (loadedTrackKey == null || !loadedTrackKey!!.startsWith("${track.id}|")) {
                    loadedTrackKey = trackKey
                    _currentTrackId.value = track.id
                    parseAndPublishTtml(track.ttmlXml, track.durationMs)
                    playbackController.loadTrack(track, autoPlay = false)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                    tryAutoLoadSameFolderTtml(track, force = false)
                } else if (loadedTrackKey != trackKey) {
                    loadedTrackKey = trackKey
                    parseAndPublishTtml(track.ttmlXml, track.durationMs)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                } else {
                    // Ensure updated cover artwork propagates to the media notification
                    playbackController.updateCurrentCover(track)
                }
            }
        }

        // Auto-attempt same-folder TTML pairing once authorized folders finish loading from DataStore
        viewModelScope.launch {
            authorizedFolderUris.collect { uris ->
                if (uris.isNotEmpty()) {
                    currentTrack.value?.let { track ->
                        tryAutoLoadSameFolderTtml(track, force = false)
                    }
                }
            }
        }

        // Observe style config for Lyricon initialization & song re-sync
        viewModelScope.launch {
            styleConfig.collect { cfg ->
                lyriconBridge.initialize(cfg.lyriconEnabled)
                currentTrack.value?.let { track ->
                    lyriconBridge.syncSong(track, _currentDocument.value, cfg)
                }
            }
        }

        // Observe playback position & state to push live Lyricon updates (including 5s+ gap countdown)
        viewModelScope.launch {
            combine(isPlaying, positionMs, currentDocument, styleConfig) { playing, pos, doc, cfg ->
                val adjusted = (pos + cfg.lyricOffsetMs).coerceAtLeast(0L)
                val idx = doc?.findActiveLineIndex(adjusted) ?: -1
                val activeGap = doc?.findActiveGap(adjusted)
                val activeLine = if (activeGap == null && idx >= 0) doc?.lines?.getOrNull(idx) else null
                PlaybackSyncSnapshot(playing, pos, activeLine, activeGap, cfg)
            }.collect { snap ->
                lyriconBridge.syncPlayback(
                    isPlaying = snap.isPlaying,
                    positionMs = snap.positionMs,
                    activeLine = snap.activeLine,
                    activeGap = snap.activeGap,
                    config = snap.config,
                )
            }
        }
    }

    private data class PlaybackSyncSnapshot(
        val isPlaying: Boolean,
        val positionMs: Long,
        val activeLine: com.example.model.LyricLine?,
        val activeGap: com.example.model.LyricGap?,
        val config: LyricStyleConfig,
    )

    private fun parseAndPublishTtml(rawXml: String?, fallbackDurationMs: Long = currentTrack.value?.durationMs ?: 0L) {
        if (rawXml.isNullOrBlank()) {
            _currentDocument.value = null
            return
        }
        when (val result = LyricFormatParser.parse(rawXml, fallbackDurationMs)) {
            is TtmlParseResult.Success -> _currentDocument.value = result.document
            is TtmlParseResult.Error -> {
                _currentDocument.value = null
                _toastMessage.tryEmit(result.message)
            }
        }
    }

    fun selectTrack(track: TrackItem, autoPlay: Boolean = true) {
        viewModelScope.launch {
            _currentTrackId.value = track.id
            loadedTrackKey = "${track.id}|${track.ttmlXml.hashCode()}"
            parseAndPublishTtml(track.ttmlXml, track.durationMs)
            playbackController.loadTrack(track, autoPlay = autoPlay)
            lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
            tryLazyEnrichTrackMetadata(track)
            tryAutoLoadSameFolderTtml(track, force = false)
        }
    }

    fun togglePlayPause() {
        val track = currentTrack.value ?: return
        if (!isPlaying.value) {
            tryLazyEnrichTrackMetadata(track)
            tryAutoLoadSameFolderTtml(track, force = false)
        }
        playbackController.togglePlayPause()
    }

    fun seekTo(targetMs: Long) {
        playbackController.seekTo(targetMs)
        lyriconBridge.onSeek(targetMs)
    }

    private fun handleTrackEnded() {
        val list = tracks.value
        if (list.isEmpty()) return
        val next = queueController.nextTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id,
            mode = playbackMode.value,
            fromTrackEnded = true,
        )
        if (next != null) {
            if (playbackMode.value == PlaybackMode.SINGLE_LOOP && next.id == currentTrack.value?.id) {
                seekTo(0L)
                playbackController.togglePlayPause()
            } else {
                selectTrack(next, autoPlay = true)
            }
        }
    }

    fun skipNext() {
        val list = tracks.value
        if (list.isEmpty()) return
        val next = queueController.nextTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id,
            mode = playbackMode.value,
            fromTrackEnded = false,
        ) ?: return
        selectTrack(next, autoPlay = true)
    }

    fun skipPrevious() {
        val list = tracks.value
        if (list.isEmpty()) return
        if (positionMs.value > 3500L) {
            seekTo(0L)
            return
        }
        val prev = queueController.previousTrack(
            tracks = list,
            currentTrackId = currentTrack.value?.id,
            mode = playbackMode.value,
        ) ?: return
        selectTrack(prev, autoPlay = true)
    }

    fun updateSortOption(option: LibrarySortOption) {
        viewModelScope.launch {
            styleRepository.saveSortOption(option)
        }
    }

    fun updatePlaybackMode(mode: PlaybackMode) {
        viewModelScope.launch {
            styleRepository.savePlaybackMode(mode)
        }
    }

    fun cyclePlaybackMode() {
        val values = PlaybackMode.entries
        val next = values[(values.indexOf(playbackMode.value) + 1) % values.size]
        updatePlaybackMode(next)
    }

    fun updateAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            styleRepository.saveAppLanguage(language)
        }
    }

    fun updateStyleConfig(newConfig: LyricStyleConfig) {
        viewModelScope.launch {
            styleRepository.save(newConfig)
        }
    }

    fun resetStyleConfig() {
        updateStyleConfig(LyricStyleConfig())
        _toastMessage.tryEmit("已恢復預設歌詞樣式")
    }

    fun applyTtmlXml(rawXml: String) {
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit("請先匯入一首本機音訊")
            return
        }
        when (val result = LyricFormatParser.parse(rawXml, track.durationMs)) {
            is TtmlParseResult.Success -> {
                viewModelScope.launch {
                    trackRepository.updateTtml(track.id, rawXml)
                    _currentDocument.value = result.document
                    loadedTrackKey = "${track.id}|${rawXml.hashCode()}"
                    lyriconBridge.syncSong(track.copy(ttmlXml = rawXml), result.document, styleConfig.value)
                    val formatLabel = LyricFormatParser.detectFormatLabel(rawXml)
                    val transCount = result.document.lines.count { !it.translation.isNullOrBlank() }
                    val extras = buildList {
                        if (result.document.totalRubyAnnotations > 0) add("注音 ${result.document.totalRubyAnnotations}")
                        if (transCount > 0) add("翻譯 $transCount")
                    }
                    val suffix = if (extras.isNotEmpty()) "（${extras.joinToString("・")}）" else ""
                    _toastMessage.tryEmit("[$formatLabel] 已解析 ${result.document.lines.size} 行$suffix")
                }
            }
            is TtmlParseResult.Error -> {
                _toastMessage.tryEmit(result.message)
            }
        }
    }

    fun importAudioFromUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val newTrack = withContext(Dispatchers.IO) {
                val baseTrack = extractAudioMetadata(uri)
                val shouldCheckSibling = !SameFolderTtmlFinder.isTtmlContent(baseTrack.ttmlXml)
                if (shouldCheckSibling) {
                    val matched = SameFolderTtmlFinder.findMatchingTtml(
                        context = app,
                        audioUriString = baseTrack.audioUri,
                        fallbackTitle = baseTrack.title,
                        authorizedFolderUris = authorizedFolderUris.value,
                    )
                    if (matched != null && LyricFormatParser.parse(matched.content, baseTrack.durationMs) is TtmlParseResult.Success) {
                        baseTrack.copy(ttmlXml = matched.content)
                    } else {
                        baseTrack
                    }
                } else {
                    baseTrack
                }
            }
            val hadActiveTrack = currentTrack.value != null
            if (!hadActiveTrack) {
                // Pre-set active track key so the Room emission doesn't trigger a duplicate autoPlay=false load
                _currentTrackId.value = newTrack.id
                loadedTrackKey = "${newTrack.id}|${newTrack.ttmlXml.hashCode()}"
                trackRepository.addTrack(newTrack)
                parseAndPublishTtml(newTrack.ttmlXml, newTrack.durationMs)
                playbackController.loadTrack(newTrack, autoPlay = true)
                lyriconBridge.syncSong(newTrack, _currentDocument.value, styleConfig.value)
            } else {
                trackRepository.addTrack(newTrack)
            }

            val loadedExtras = buildList {
                if (!newTrack.coverUri.isNullOrBlank()) add("封面")
                if (!newTrack.ttmlXml.isNullOrBlank()) {
                    add("${LyricFormatParser.detectFormatLabel(newTrack.ttmlXml)} 歌詞")
                }
            }
            val extraText = if (loadedExtras.isNotEmpty()) "（已自動讀取${loadedExtras.joinToString("與")}）" else ""
            val prefix = if (hadActiveTrack) "已加入曲庫" else "已匯入音訊"
            _toastMessage.tryEmit("$prefix：${newTrack.title}$extraText")
        }
    }

    fun authorizeLyricsFolder(uri: Uri) {
        addAndScanMusicFolder(uri)
    }

    fun addAndScanMusicFolder(uri: Uri) {
        val app = getApplication<Application>()
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit("正在掃描資料夾中，請稍候…")
            return
        }
        val uriString = uri.toString()
        folderScanJob = viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            styleRepository.addAuthorizedFolder(uriString)
            executeFolderScan(setOf(uriString), forceTtmlRescan = false)
        }
    }

    fun rescanSameFolderTtml() {
        rescanAllAuthorizedFolders()
    }

    fun rescanAllAuthorizedFolders() {
        val uris = authorizedFolderUris.value
        if (uris.isEmpty()) {
            _toastMessage.tryEmit("請先添加音樂資料夾")
            return
        }
        if (folderScanJob?.isActive == true) {
            _toastMessage.tryEmit("正在掃描資料夾中，請稍候…")
            return
        }
        folderScanJob = viewModelScope.launch {
            executeFolderScan(uris, forceTtmlRescan = true)
        }
    }

    fun maybeAutoScanMediaStore() {
        if (hasAttemptedAutoMediaStoreScan) return
        hasAttemptedAutoMediaStoreScan = true
        scanSystemMediaStore(silentIfNoNew = true)
    }

    fun scanSystemMediaStore(silentIfNoNew: Boolean = false) {
        val app = getApplication<Application>()
        if (folderScanJob?.isActive == true) {
            if (!silentIfNoNew) _toastMessage.tryEmit("正在掃描媒體庫中，請稍候…")
            return
        }
        folderScanJob = viewModelScope.launch {
            try {
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = "MediaStore",
                    foundAudio = 0,
                    addedTracks = 0,
                )
                val existingIds = rawTracks.value.mapTo(HashSet()) { it.id }
                val existingUris = rawTracks.value.mapNotNullTo(HashSet()) { it.audioUri }

                val scanned = withContext(Dispatchers.IO) {
                    MediaStoreAudioScanner.scanAllAudio(app) { found ->
                        _folderScanProgress.value = FolderScanProgress(
                            isScanning = true,
                            folderLabel = "MediaStore",
                            foundAudio = found,
                            addedTracks = 0,
                        )
                    }
                }

                val newTracks = scanned.filter { it.id !in existingIds && (it.audioUri == null || it.audioUri !in existingUris) }
                if (newTracks.isNotEmpty()) {
                    var addedCount = 0
                    val hadActiveTrack = currentTrack.value != null
                    for (chunk in newTracks.chunked(200)) {
                        trackRepository.addTracks(chunk)
                        addedCount += chunk.size
                        _folderScanProgress.value = FolderScanProgress(
                            isScanning = true,
                            folderLabel = "MediaStore",
                            foundAudio = scanned.size,
                            addedTracks = addedCount,
                        )
                    }
                    if (!hadActiveTrack) {
                        val first = newTracks.first()
                        _currentTrackId.value = first.id
                        loadedTrackKey = "${first.id}|${first.ttmlXml.hashCode()}"
                        parseAndPublishTtml(first.ttmlXml, first.durationMs)
                        playbackController.loadTrack(first, autoPlay = false)
                        lyriconBridge.syncSong(first, _currentDocument.value, styleConfig.value)
                    }
                    _toastMessage.tryEmit("系統媒體庫掃描完成：新增 $addedCount 首（共 ${scanned.size} 首）")
                } else if (!silentIfNoNew) {
                    _toastMessage.tryEmit("系統媒體庫掃描完成（共 ${scanned.size} 首，無新增曲目）")
                }
            } finally {
                _folderScanProgress.value = FolderScanProgress(isScanning = false)
            }
        }
    }

    private suspend fun executeFolderScan(folderUris: Set<String>, forceTtmlRescan: Boolean) {
        val app = getApplication<Application>()
        var totalFound = 0
        var totalAdded = 0
        val existingUris = rawTracks.value.mapNotNullTo(HashSet()) { it.audioUri }
        val semaphore = Semaphore(6)
        val importedNow = System.currentTimeMillis()

        try {
            for (folderUri in folderUris) {
                val label = SameFolderTtmlFinder.extractFolderDisplayLabel(folderUri)
                _folderScanProgress.value = FolderScanProgress(
                    isScanning = true,
                    folderLabel = label,
                    foundAudio = totalFound,
                    addedTracks = totalAdded,
                )

                val baseFound = totalFound
                val entries = withContext(Dispatchers.IO) {
                    FolderAudioScanner.scanFolderTree(app, folderUri) { found ->
                        _folderScanProgress.value = FolderScanProgress(
                            isScanning = true,
                            folderLabel = label,
                            foundAudio = baseFound + found,
                            addedTracks = totalAdded,
                        )
                    }
                }
                totalFound += entries.size
                val candidates = entries.filter { it.audioUri !in existingUris }

                for (batch in candidates.chunked(48)) {
                    val preparedBatch = withContext(Dispatchers.IO) {
                        coroutineScope {
                            batch.map { entry ->
                                async {
                                    semaphore.withPermit {
                                        val externalLyric = entry.matchedLyricUri?.let {
                                            FolderAudioScanner.readLyricText(app, it)
                                        }?.takeIf { raw ->
                                            LyricFormatParser.parse(raw, 180_000L) is TtmlParseResult.Success
                                        }
                                        val trackId = "local_${UUID.nameUUIDFromBytes(entry.audioUri.toByteArray(Charsets.UTF_8))}"
                                        // Extract basic tags fast only when batch is small; large libraries stay super fast
                                        // and enrich embedded cover/lyrics lazily on play!
                                        val fastTrack = if (candidates.size <= 150) {
                                            val base = extractAudioMetadata(
                                                uri = Uri.parse(entry.audioUri),
                                                fallbackNameOverride = entry.baseName,
                                                explicitId = trackId,
                                                sizeHint = entry.sizeBytes,
                                                modifiedHint = entry.lastModifiedMs,
                                            )
                                            if (externalLyric != null &&
                                                (!SameFolderTtmlFinder.isTtmlContent(base.ttmlXml) ||
                                                    entry.matchedLyricName?.endsWith(".ttml", ignoreCase = true) == true)
                                            ) {
                                                base.copy(ttmlXml = externalLyric)
                                            } else {
                                                base
                                            }
                                        } else {
                                            TrackItem(
                                                id = trackId,
                                                title = entry.baseName.ifBlank { entry.displayName },
                                                artist = "Local Folder",
                                                album = label,
                                                durationMs = 180_000L,
                                                audioUri = entry.audioUri,
                                                coverUri = null,
                                                ttmlXml = externalLyric,
                                                isDemo = false,
                                                accentHex = 0xFF5CE1E6,
                                                secondaryAccentHex = 0xFF9F7AEA,
                                                createdAtMs = entry.lastModifiedMs,
                                                modifiedAtMs = entry.lastModifiedMs,
                                                importedAtMs = importedNow,
                                                fileSizeBytes = entry.sizeBytes,
                                            )
                                        }
                                        fastTrack
                                    }
                                }
                            }.awaitAll()
                        }
                    }

                    val hadActiveTrack = currentTrack.value != null
                    trackRepository.addTracks(preparedBatch)
                    preparedBatch.forEach { it.audioUri?.let(existingUris::add) }
                    if (!hadActiveTrack && preparedBatch.isNotEmpty()) {
                        val first = preparedBatch.first()
                        _currentTrackId.value = first.id
                        loadedTrackKey = "${first.id}|${first.ttmlXml.hashCode()}"
                        parseAndPublishTtml(first.ttmlXml, first.durationMs)
                        playbackController.loadTrack(first, autoPlay = false)
                        lyriconBridge.syncSong(first, _currentDocument.value, styleConfig.value)
                    }
                    totalAdded += preparedBatch.size
                    _folderScanProgress.value = FolderScanProgress(
                        isScanning = true,
                        folderLabel = label,
                        foundAudio = totalFound,
                        addedTracks = totalAdded,
                    )
                }
            }

            // Also update same-folder TTML lyrics on previously imported tracks (only for small counts or forced)
            val matchedLyrics = if (forceTtmlRescan || rawTracks.value.size <= 300) {
                scanTracksForSameFolderTtml(
                    uris = authorizedFolderUris.value + folderUris,
                    force = forceTtmlRescan,
                )
            } else {
                0
            }

            val summary = buildList {
                if (totalAdded > 0) add("新增 $totalAdded 首音訊")
                if (matchedLyrics > 0) add("配對 $matchedLyrics 首歌詞")
            }
            if (summary.isNotEmpty()) {
                _toastMessage.tryEmit("資料夾掃描完成：${summary.joinToString("、")}")
            } else {
                _toastMessage.tryEmit("掃描完成（共發現 $totalFound 首音訊，無新增曲目）")
            }
        } finally {
            _folderScanProgress.value = FolderScanProgress(isScanning = false)
        }
    }

    fun clearAuthorizedFolders() {
        viewModelScope.launch {
            styleRepository.clearAuthorizedFolders()
            _toastMessage.tryEmit("已清除已授權的音樂資料夾")
        }
    }

    private fun tryAutoLoadSameFolderTtml(track: TrackItem, force: Boolean) {
        if (!force && SameFolderTtmlFinder.isTtmlContent(track.ttmlXml)) return
        val app = getApplication<Application>()
        val folderUris = authorizedFolderUris.value
        sameFolderLookupJob?.cancel()
        sameFolderLookupJob = viewModelScope.launch {
            val matched = withContext(Dispatchers.IO) {
                SameFolderTtmlFinder.findMatchingTtml(
                    context = app,
                    audioUriString = track.audioUri,
                    fallbackTitle = track.title,
                    authorizedFolderUris = folderUris,
                )
            } ?: return@launch

            if (matched.content == track.ttmlXml) return@launch
            val parsed = LyricFormatParser.parse(matched.content, track.durationMs)
            if (parsed !is TtmlParseResult.Success) return@launch

            trackRepository.updateTtml(track.id, matched.content)
            if (_currentTrackId.value == track.id) {
                loadedTrackKey = "${track.id}|${matched.content.hashCode()}"
                _currentDocument.value = parsed.document
                lyriconBridge.syncSong(
                    track.copy(ttmlXml = matched.content),
                    parsed.document,
                    styleConfig.value,
                )
                _toastMessage.tryEmit("已自動讀取同名歌詞：${matched.fileName}")
            }
        }
    }

    private suspend fun scanTracksForSameFolderTtml(uris: Set<String>, force: Boolean): Int {
        val app = getApplication<Application>()
        val currentList = tracks.value
        if (currentList.isEmpty()) return 0

        var matchedCount = 0
        for (track in currentList) {
            if (!force && SameFolderTtmlFinder.isTtmlContent(track.ttmlXml)) continue
            val matched = withContext(Dispatchers.IO) {
                SameFolderTtmlFinder.findMatchingTtml(
                    context = app,
                    audioUriString = track.audioUri,
                    fallbackTitle = track.title,
                    authorizedFolderUris = uris,
                )
            } ?: continue
            if (matched.content == track.ttmlXml) continue
            val parsed = LyricFormatParser.parse(matched.content, track.durationMs)
            if (parsed !is TtmlParseResult.Success) continue

            trackRepository.updateTtml(track.id, matched.content)
            matchedCount++
            if (currentTrack.value?.id == track.id) {
                loadedTrackKey = "${track.id}|${matched.content.hashCode()}"
                _currentDocument.value = parsed.document
                lyriconBridge.syncSong(
                    track.copy(ttmlXml = matched.content),
                    parsed.document,
                    styleConfig.value,
                )
            }
        }
        return matchedCount
    }

    fun importTtmlFromUri(uri: Uri) {
        val app = getApplication<Application>()
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit("請先匯入一首本機音訊")
            return
        }
        viewModelScope.launch {
            val resultText = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }
                }.getOrNull()
            }
            if (resultText.isNullOrBlank()) {
                _toastMessage.tryEmit("無法讀取所選歌詞檔案（支援 .ttml / .elrc / .lrc / .txt）")
                return@launch
            }
            applyTtmlXml(resultText)
        }
    }

    fun importCoverFromUri(uri: Uri) {
        val app = getApplication<Application>()
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val updated = track.copy(coverUri = uri.toString())
            trackRepository.updateCover(track.id, uri.toString())
            playbackController.updateCurrentCover(updated)
            _toastMessage.tryEmit("已更新專輯封面")
        }
    }

    fun deleteTrack(trackId: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val wasCurrent = currentTrack.value?.id == trackId
            trackRepository.deleteTrack(trackId)
            withContext(Dispatchers.IO) {
                val coversDir = File(app.filesDir, "covers")
                listOf("jpg", "png").forEach { ext ->
                    runCatching { File(coversDir, "$trackId.$ext").delete() }
                }
            }
            if (wasCurrent) {
                sameFolderLookupJob?.cancel()
                _currentTrackId.value = null
                loadedTrackKey = null
                _currentDocument.value = null
                playbackController.clear()
                lyriconBridge.onStopped()
            }
            _toastMessage.tryEmit("已從曲庫移除")
        }
    }

    fun sendLyriconTestPing() {
        lyriconBridge.sendTestPing()
        _toastMessage.tryEmit("已發送測試歌詞至詞幕 Provider")
    }

    private fun tryLazyEnrichTrackMetadata(track: TrackItem) {
        if (!track.ttmlXml.isNullOrBlank() && !track.coverUri.isNullOrBlank()) return
        val audioUriStr = track.audioUri ?: return
        val app = getApplication<Application>()
        lazyEnrichJob?.cancel()
        lazyEnrichJob = viewModelScope.launch {
            val extracted = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extract(app, Uri.parse(audioUriStr), track.id)
            }
            val newCover = track.coverUri ?: extracted.coverUri
            val newLyrics = track.ttmlXml ?: extracted.embeddedLyrics
            if (newCover != track.coverUri && newCover != null) {
                trackRepository.updateCover(track.id, newCover)
                playbackController.updateCurrentCover(track.copy(coverUri = newCover))
            }
            if (newLyrics != track.ttmlXml && newLyrics != null) {
                val parsed = LyricFormatParser.parse(newLyrics, track.durationMs)
                if (parsed is TtmlParseResult.Success) {
                    trackRepository.updateTtml(track.id, newLyrics)
                    if (_currentTrackId.value == track.id) {
                        loadedTrackKey = "${track.id}|${newLyrics.hashCode()}"
                        _currentDocument.value = parsed.document
                        lyriconBridge.syncSong(
                            track.copy(ttmlXml = newLyrics),
                            parsed.document,
                            styleConfig.value,
                        )
                    }
                }
            }
        }
    }

    private fun extractAudioMetadata(
        uri: Uri,
        fallbackNameOverride: String? = null,
        explicitId: String? = null,
        sizeHint: Long = 0L,
        modifiedHint: Long = 0L,
    ): TrackItem {
        val app = getApplication<Application>()
        val trackId = explicitId ?: "local_${UUID.randomUUID()}"
        val extracted = EmbeddedMediaMetadataExtractor.extract(app, uri, trackId)
        val queried = queryFileColumns(uri)
        val fallbackName = fallbackNameOverride?.takeIf { it.isNotBlank() }
            ?: queried.first?.substringBeforeLast('.')
            ?: "Local Audio"
        val sizeBytes = if (sizeHint > 0L) sizeHint else queried.second
        val modMs = if (modifiedHint > 0L) modifiedHint else System.currentTimeMillis()
        return TrackItem(
            id = trackId,
            title = extracted.title?.takeIf { it.isNotBlank() } ?: fallbackName,
            artist = extracted.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
            album = extracted.album?.takeIf { it.isNotBlank() } ?: "Local Import",
            durationMs = extracted.durationMs,
            audioUri = uri.toString(),
            coverUri = extracted.coverUri,
            ttmlXml = extracted.embeddedLyrics,
            isDemo = false,
            accentHex = 0xFF5CE1E6,
            secondaryAccentHex = 0xFF9F7AEA,
            createdAtMs = modMs,
            modifiedAtMs = modMs,
            importedAtMs = System.currentTimeMillis(),
            fileSizeBytes = sizeBytes,
        )
    }

    private fun queryFileColumns(uri: Uri): Pair<String?, Long> {
        val app = getApplication<Application>()
        return runCatching {
            app.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = if (!cursor.isNull(0)) cursor.getString(0) else null
                    val size = if (!cursor.isNull(1)) cursor.getLong(1).coerceAtLeast(0L) else 0L
                    name to size
                } else {
                    null to 0L
                }
            } ?: (null to 0L)
        }.getOrDefault(null to 0L)
    }

    override fun onCleared() {
        lyriconBridge.release()
        playbackController.release()
        super.onCleared()
    }
}
