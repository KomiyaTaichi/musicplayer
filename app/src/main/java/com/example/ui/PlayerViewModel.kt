package com.example.ui

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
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
import com.example.parser.TtmlParser
import com.example.playback.AudioPlaybackController
import kotlinx.coroutines.Dispatchers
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

    init {
        viewModelScope.launch {
            trackRepository.seedIfEmpty()
        }

        // Observe track changes to load audio + parse TTML lyrics
        viewModelScope.launch {
            currentTrack.collect { track ->
                if (track == null) return@collect
                val trackKey = "${track.id}|${track.ttmlXml.hashCode()}"
                if (loadedTrackKey == null || !loadedTrackKey!!.startsWith("${track.id}|")) {
                    loadedTrackKey = trackKey
                    _currentTrackId.value = track.id
                    parseAndPublishTtml(track.ttmlXml)
                    playbackController.loadTrack(track, autoPlay = false)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
                } else if (loadedTrackKey != trackKey) {
                    loadedTrackKey = trackKey
                    parseAndPublishTtml(track.ttmlXml)
                    lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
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

    private fun parseAndPublishTtml(rawXml: String?) {
        if (rawXml.isNullOrBlank()) {
            _currentDocument.value = null
            return
        }
        when (val result = TtmlParser.parse(rawXml)) {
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
            parseAndPublishTtml(track.ttmlXml)
            playbackController.loadTrack(track, autoPlay = autoPlay)
            lyriconBridge.syncSong(track, _currentDocument.value, styleConfig.value)
        }
    }

    fun togglePlayPause() {
        playbackController.togglePlayPause()
    }

    fun seekTo(targetMs: Long) {
        playbackController.seekTo(targetMs)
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
            playbackController.seekTo(0L)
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
        val track = currentTrack.value ?: return
        when (val result = TtmlParser.parse(rawXml)) {
            is TtmlParseResult.Success -> {
                viewModelScope.launch {
                    trackRepository.updateTtml(track.id, rawXml)
                    _currentDocument.value = result.document
                    loadedTrackKey = "${track.id}|${rawXml.hashCode()}"
                    lyriconBridge.syncSong(track.copy(ttmlXml = rawXml), result.document, styleConfig.value)
                    _toastMessage.tryEmit(
                        "已解析 ${result.document.lines.size} 行歌詞（含 ${result.document.totalRubyAnnotations} 個注音）"
                    )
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
                extractAudioMetadata(uri)
            }
            trackRepository.addTrack(newTrack)
            selectTrack(newTrack, autoPlay = true)
            _toastMessage.tryEmit("已匯入音訊：${newTrack.title}")
        }
    }

    fun importTtmlFromUri(uri: Uri) {
        val app = getApplication<Application>()
        val track = currentTrack.value
        if (track == null) {
            _toastMessage.tryEmit("請先選擇或匯入一首音訊")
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
                _toastMessage.tryEmit("無法讀取所選 TTML 檔案")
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
            trackRepository.updateCover(track.id, uri.toString())
            _toastMessage.tryEmit("已更新專輯封面")
        }
    }

    fun deleteTrack(trackId: String) {
        viewModelScope.launch {
            val wasCurrent = currentTrack.value?.id == trackId
            trackRepository.deleteTrack(trackId)
            if (wasCurrent) {
                _currentTrackId.value = null
                loadedTrackKey = null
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
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 180_000L

        runCatching {
            retriever.setDataSource(app, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                duration = it.coerceAtLeast(1000L)
            }
        }
        runCatching { retriever.release() }

        val fallbackName = queryDisplayName(uri)?.substringBeforeLast('.') ?: "本機音訊"
        return TrackItem(
            id = "local_${UUID.randomUUID()}",
            title = title?.takeIf { it.isNotBlank() } ?: fallbackName,
            artist = artist?.takeIf { it.isNotBlank() } ?: "未知演出者",
            album = album?.takeIf { it.isNotBlank() } ?: "本機匯入",
            durationMs = duration,
            audioUri = uri.toString(),
            ttmlXml = null,
            isDemo = false,
            accentHex = 0xFF9F7AEA,
            secondaryAccentHex = 0xFF5CE1E6,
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
