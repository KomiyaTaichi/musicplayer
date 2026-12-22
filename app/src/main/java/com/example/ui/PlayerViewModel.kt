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
import com.example.model.LyricStyleConfig
import com.example.model.LyriconStatus
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import com.example.model.TtmlParseResult
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.LyricFormatParser
import com.example.parser.SameFolderTtmlFinder
import com.example.playback.AudioPlaybackController
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppDestination {
    PLAYER,
    LIBRARY,
    LYRICON,
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val trackRepository = TrackRepository(database.trackDao())
    private val styleRepository = StylePreferencesRepository(application)
    private val lyriconBridge = LyriconBridge(application)

    private val playbackController = AudioPlaybackController(
        context = application,
        scope = viewModelScope,
        onTrackEnded = { skipNext() },
    )

    val tracks: StateFlow<List<TrackItem>> = trackRepository.tracks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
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

    private var loadedTrackKey: String? = null
    private var sameFolderLookupJob: Job? = null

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

        // Observe playback position & state to push live Lyricon updates
        viewModelScope.launch {
            combine(isPlaying, positionMs, currentDocument, styleConfig) { playing, pos, doc, cfg ->
                val adjusted = (pos + cfg.lyricOffsetMs).coerceAtLeast(0L)
                val idx = doc?.findActiveLineIndex(adjusted) ?: -1
                val activeLine = if (idx >= 0) doc?.lines?.getOrNull(idx) else null
                Triple(playing, pos, activeLine to cfg)
            }.collect { (playing, pos, lineAndCfg) ->
                val (activeLine, cfg) = lineAndCfg
                lyriconBridge.syncPlayback(playing, pos, activeLine, cfg)
            }
        }
    }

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
            tryAutoLoadSameFolderTtml(track, force = false)
        }
    }

    fun togglePlayPause() {
        val track = currentTrack.value ?: return
        if (!isPlaying.value) {
            tryAutoLoadSameFolderTtml(track, force = false)
        }
        playbackController.togglePlayPause()
    }

    fun seekTo(targetMs: Long) {
        playbackController.seekTo(targetMs)
        lyriconBridge.onSeek(targetMs)
    }

    fun skipNext() {
        val list = tracks.value
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == currentTrack.value?.id }
        val next = list[(idx + 1) % list.size]
        selectTrack(next, autoPlay = true)
    }

    fun skipPrevious() {
        val list = tracks.value
        if (list.isEmpty()) return
        if (positionMs.value > 3500L) {
            seekTo(0L)
            return
        }
        val idx = list.indexOfFirst { it.id == currentTrack.value?.id }
        val prev = list[if (idx <= 0) list.lastIndex else idx - 1]
        selectTrack(prev, autoPlay = true)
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
            trackRepository.addTrack(newTrack)
            selectTrack(newTrack, autoPlay = true)

            val loadedExtras = buildList {
                if (!newTrack.coverUri.isNullOrBlank()) add("封面")
                if (!newTrack.ttmlXml.isNullOrBlank()) {
                    add("${LyricFormatParser.detectFormatLabel(newTrack.ttmlXml)} 歌詞")
                }
            }
            val extraText = if (loadedExtras.isNotEmpty()) "（已自動讀取${loadedExtras.joinToString("與")}）" else ""
            _toastMessage.tryEmit("已匯入音訊：${newTrack.title}$extraText")
        }
    }

    fun authorizeLyricsFolder(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            styleRepository.addAuthorizedFolder(uri.toString())
            val label = SameFolderTtmlFinder.extractFolderDisplayLabel(uri.toString())
            val matchedCount = scanTracksForSameFolderTtml(
                uris = authorizedFolderUris.value + uri.toString(),
                force = false,
            )
            if (matchedCount > 0) {
                _toastMessage.tryEmit("已授權「$label」，自動配對 $matchedCount 首同名 TTML")
            } else {
                _toastMessage.tryEmit("已授權「$label」，播放時將自動讀取同名 TTML")
            }
        }
    }

    fun rescanSameFolderTtml() {
        val uris = authorizedFolderUris.value
        if (uris.isEmpty() && tracks.value.isEmpty()) return
        viewModelScope.launch {
            val matchedCount = scanTracksForSameFolderTtml(uris = uris, force = true)
            if (matchedCount > 0) {
                _toastMessage.tryEmit("已更新 $matchedCount 首曲目的同名 TTML 歌詞")
            } else {
                _toastMessage.tryEmit("未在已授權資料夾中找到新的同名 .ttml 檔案")
            }
        }
    }

    fun clearAuthorizedFolders() {
        viewModelScope.launch {
            styleRepository.clearAuthorizedFolders()
            _toastMessage.tryEmit("已清除授權的歌詞資料夾")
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

    private fun extractAudioMetadata(uri: Uri): TrackItem {
        val app = getApplication<Application>()
        val trackId = "local_${UUID.randomUUID()}"
        val extracted = EmbeddedMediaMetadataExtractor.extract(app, uri, trackId)
        val fallbackName = queryDisplayName(uri)?.substringBeforeLast('.') ?: "本機音訊"
        return TrackItem(
            id = trackId,
            title = extracted.title?.takeIf { it.isNotBlank() } ?: fallbackName,
            artist = extracted.artist?.takeIf { it.isNotBlank() } ?: "未知演出者",
            album = extracted.album?.takeIf { it.isNotBlank() } ?: "本機匯入",
            durationMs = extracted.durationMs,
            audioUri = uri.toString(),
            coverUri = extracted.coverUri,
            ttmlXml = extracted.embeddedLyrics,
            isDemo = false,
            accentHex = 0xFF5CE1E6,
            secondaryAccentHex = 0xFF9F7AEA,
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        val app = getApplication<Application>()
        return runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        lyriconBridge.release()
        playbackController.release()
        super.onCleared()
    }
}
