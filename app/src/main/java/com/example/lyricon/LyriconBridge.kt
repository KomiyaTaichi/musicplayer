package com.example.lyricon

import android.content.Context
import android.content.pm.PackageManager
import com.example.R
import com.example.model.LyricGap
import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.LyricStyleConfig
import com.example.model.LyriconConnectionState
import com.example.model.LyriconStatus
import com.example.model.TrackItem
import com.example.model.TtmlDocument
import io.github.proify.lyricon.lyric.model.LyricWord
import io.github.proify.lyricon.lyric.model.RichLyricLine
import io.github.proify.lyricon.lyric.model.Song
import io.github.proify.lyricon.provider.ConnectionListener
import io.github.proify.lyricon.provider.LyriconFactory
import io.github.proify.lyricon.provider.LyriconProvider
import io.github.proify.lyricon.provider.ProviderLogo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Integrates the official Lyricon (詞幕) Provider SDK (`io.github.proify.lyricon:provider:0.1.70`).
 * Always pushes normalized word-by-word [LyricWord] timing (with explicit begin/end/duration)
 * AND translation lines (`setDisplayTranslation(true)`), and immediately re-syncs upon reconnection.
 */
class LyriconBridge(private val context: Context) {

    private var provider: LyriconProvider? = null
    private var lastSyncedSongKey: String? = null
    private var lastSong: Song? = null
    private var needsSongPush: Boolean = false
    private var lastPlaying: Boolean = false
    private var hasSentPausedState: Boolean = false
    private var lastPositionSentMs: Long = -1L
    private var wasInCountdownGap: Boolean = false
    private var lastCountdownSecond: Int = -1
    private var lastConfig: LyricStyleConfig = LyricStyleConfig()

    private val _status = MutableStateFlow(
        LyriconStatus(
            connectionState = LyriconConnectionState.WAITING_FOR_HOST,
            statusDetail = "尚未偵測到詞幕主程式",
        )
    )
    val status: StateFlow<LyriconStatus> = _status.asStateFlow()

    fun initialize(enabled: Boolean) {
        val detected = isLyriconInstalled()
        if (!enabled) {
            release()
            _status.update {
                it.copy(
                    connectionState = LyriconConnectionState.DISABLED,
                    isLyriconPackageDetected = detected,
                    isPushPaused = true,
                    statusDetail = "詞幕狀態列同步已關閉",
                )
            }
            return
        }

        if (provider != null) return

        runCatching {
            val created = LyriconFactory.createProvider(
                context = context,
                logo = ProviderLogo.fromDrawable(context, R.drawable.ic_notification_music),
            )
            created.service.addConnectionListener(object : ConnectionListener {
                override fun onConnected(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = LyriconConnectionState.CONNECTED,
                            isLyriconPackageDetected = true,
                            statusDetail = "已連線至詞幕中心服務 (System UI)",
                        )
                    }
                    pushSnapshotToRemote(provider)
                }

                override fun onReconnected(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = LyriconConnectionState.CONNECTED,
                            isLyriconPackageDetected = true,
                            statusDetail = "已重新連線至詞幕中心服務",
                        )
                    }
                    pushSnapshotToRemote(provider)
                }

                override fun onDisconnected(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = if (isLyriconInstalled()) {
                                LyriconConnectionState.WAITING_FOR_HOST
                            } else {
                                LyriconConnectionState.NOT_INSTALLED
                            },
                            statusDetail = "詞幕服務連線中斷，等待重新連接",
                        )
                    }
                }

                override fun onConnectTimeout(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = if (isLyriconInstalled()) {
                                LyriconConnectionState.WAITING_FOR_HOST
                            } else {
                                LyriconConnectionState.NOT_INSTALLED
                            },
                            statusDetail = "連線詞幕中心逾時",
                        )
                    }
                }
            })
            created.register()
            provider = created
            _status.update {
                it.copy(
                    connectionState = if (detected) {
                        LyriconConnectionState.WAITING_FOR_HOST
                    } else {
                        LyriconConnectionState.NOT_INSTALLED
                    },
                    isLyriconPackageDetected = detected,
                    statusDetail = if (detected) {
                        "已註冊 Provider，等待 System UI 掛鉤連線"
                    } else {
                        "裝置未安裝詞幕主程式"
                    },
                )
            }
        }.onFailure { err ->
            _status.update {
                it.copy(
                    connectionState = LyriconConnectionState.NOT_INSTALLED,
                    isLyriconPackageDetected = detected,
                    statusDetail = "詞幕 SDK 就緒（${err.javaClass.simpleName}）",
                )
            }
        }
    }

    private fun pushSnapshotToRemote(target: LyriconProvider) {
        val cfg = lastConfig
        runCatching {
            target.player.apply {
                setPositionUpdateInterval(60)
                setDisplayTranslation(cfg.lyriconPushTranslation)
                setDisplayRoma(cfg.showRomanization || cfg.lyriconPushRuby)
                if (lastPlaying) {
                    lastSong?.let {
                        setSong(it)
                        needsSongPush = false
                    }
                    setPlaybackState(true)
                    if (lastPositionSentMs >= 0L) {
                        setPosition(lastPositionSentMs)
                    }
                    hasSentPausedState = false
                } else {
                    setPlaybackState(false)
                    hasSentPausedState = true
                    needsSongPush = lastSong != null
                }
            }
        }
    }

    private fun pushSongToRemote(target: LyriconProvider, song: Song, config: LyricStyleConfig) {
        runCatching {
            target.player.apply {
                setPositionUpdateInterval(60)
                setDisplayTranslation(config.lyriconPushTranslation)
                setDisplayRoma(config.showRomanization || config.lyriconPushRuby)
                setSong(song)
            }
            needsSongPush = false
        }
    }

    private fun restoreSongAfterGap(
        target: LyriconProvider,
        song: Song?,
        positionMs: Long,
        config: LyricStyleConfig,
    ) {
        val restored = restoreSongAfterGapOnPlayer(
            player = target.player,
            song = song,
            positionMs = positionMs,
            displayTranslation = config.lyriconPushTranslation,
            displayRoma = config.showRomanization || config.lyriconPushRuby,
        )
        if (restored && song != null) {
            needsSongPush = false
        }
    }

    fun syncSong(
        track: TrackItem?,
        document: TtmlDocument?,
        config: LyricStyleConfig,
    ) {
        lastConfig = config
        if (!config.lyriconEnabled || track == null) return

        val syncKey = buildString {
            append(track.id)
            append('|').append(config.lyriconPushRuby)
            append('|').append(config.lyriconPushTranslation)
            append('|').append(config.lyriconWordByWord)
            append('|').append(config.showRomanization)
            append('|').append(document?.lines?.size ?: 0)
            append('|').append(document?.rawXml?.hashCode() ?: 0)
        }
        if (lastSyncedSongKey == syncKey) return
        lastSyncedSongKey = syncKey

        val richLines = document?.lines?.map { line ->
            // Merge whitespace into adjacent word tokens so Lyricon's `.normalize()` sort never bunches spaces after word #1
            val wordList = buildLyricWordsForLine(line, config.lyriconWordByWord)

            // Keep main line `text` clean so word indices align 1:1 with `words`;
            // send ruby readings in `roma` when enabled so syllable timing AND ruby coexist!
            val romaText = when {
                config.lyriconPushRuby && line.rubyCount > 0 -> line.rubyAnnotatedText
                config.showRomanization -> line.romanization
                else -> null
            }

            RichLyricLine(
                begin = line.startMs,
                end = line.endMs,
                duration = (line.endMs - line.startMs).coerceAtLeast(1L),
                isAlignedRight = line.isRightAligned,
                metadata = null,
                text = line.plainText,
                words = wordList,
                secondary = null,
                secondaryWords = emptyList(),
                translation = if (config.lyriconPushTranslation) line.translation else null,
                translationWords = emptyList(),
                roma = romaText,
            )
        }.orEmpty()

        val song = Song(
            id = track.id,
            name = track.title,
            artist = track.artist,
            duration = track.durationMs.coerceAtLeast(1L),
            lyrics = richLines,
        ).normalize()

        lastSong = song
        needsSongPush = true

        // Only push immediately when actively playing; when paused/stopped, defer until playback resumes.
        if (lastPlaying) {
            provider?.let { pushSongToRemote(it, song, config) }
        }
    }

    fun syncPlayback(
        isPlaying: Boolean,
        positionMs: Long,
        activeLine: LyricLine?,
        activeGap: LyricGap? = null,
        config: LyricStyleConfig,
    ) {
        val wasPlaying = lastPlaying
        lastConfig = config
        lastPlaying = isPlaying
        if (!config.lyriconEnabled) return

        // Pause / Stop: inform Lyricon once to halt status-bar lyric advancement, then stop pushing.
        if (!isPlaying) {
            lastPositionSentMs = positionMs
            if (wasPlaying || !hasSentPausedState) {
                hasSentPausedState = true
                runCatching {
                    provider?.player?.apply {
                        setPlaybackState(false)
                        setPosition(positionMs)
                    }
                }
                _status.update {
                    it.copy(isPushPaused = true)
                }
            }
            return
        }

        val resumed = !wasPlaying || hasSentPausedState
        hasSentPausedState = false

        // 5s+ lyric blank countdown push (intro or interlude)
        if (activeGap != null) {
            val remainingSec = activeGap.remainingSeconds(positionMs)
            val countdownChanged = !wasInCountdownGap || remainingSec != lastCountdownSecond || resumed
            if (countdownChanged) {
                wasInCountdownGap = true
                lastCountdownSecond = remainingSec
                lastPositionSentMs = positionMs
                val countdownText = formatCountdownLabel(remainingSec)
                runCatching {
                    provider?.player?.apply {
                        setDisplayTranslation(false)
                        setPlaybackState(true)
                        sendText(countdownText)
                    }
                }
                _status.update {
                    it.copy(
                        lastPushedText = countdownText,
                        lastPushedTranslation = "",
                        lastPushTimestampMs = System.currentTimeMillis(),
                        pushCount = it.pushCount + 1,
                        isPushPaused = false,
                    )
                }
            }
            return
        }

        val exitedGap = wasInCountdownGap
        if (exitedGap) {
            wasInCountdownGap = false
            lastCountdownSecond = -1
            needsSongPush = true
        }

        val previewText = activeLine?.plainText.orEmpty()
        val previewTranslation = if (config.lyriconPushTranslation) {
            activeLine?.translation.orEmpty()
        } else {
            ""
        }

        val textChanged = previewText != _status.value.lastPushedText
        val shouldPush = resumed || exitedGap || kotlin.math.abs(positionMs - lastPositionSentMs) >= 120L || textChanged

        if (shouldPush) {
            lastPositionSentMs = positionMs
            val currentProvider = provider
            if (currentProvider != null) {
                if (exitedGap) {
                    restoreSongAfterGap(currentProvider, lastSong, positionMs, config)
                } else {
                    if (needsSongPush || resumed) {
                        lastSong?.let { pushSongToRemote(currentProvider, it, config) }
                    }
                    runCatching {
                        currentProvider.player.apply {
                            setPlaybackState(true)
                            setPosition(positionMs)
                        }
                    }
                }
            }
            _status.update { current ->
                if (previewText.isNotEmpty() && (textChanged || resumed || exitedGap)) {
                    current.copy(
                        lastPushedText = previewText,
                        lastPushedTranslation = previewTranslation,
                        lastPushTimestampMs = System.currentTimeMillis(),
                        pushCount = current.pushCount + 1,
                        isPushPaused = false,
                    )
                } else {
                    current.copy(isPushPaused = false)
                }
            }
        }
    }

    fun onStopped() {
        lastPlaying = false
        hasSentPausedState = true
        wasInCountdownGap = false
        lastCountdownSecond = -1
        lastPositionSentMs = 0L
        lastSong = null
        lastSyncedSongKey = null
        needsSongPush = false
        runCatching {
            provider?.player?.apply {
                runCatching { sendText(null) }
                setPlaybackState(false)
                setPosition(0L)
            }
        }
        _status.update {
            it.copy(
                lastPushedText = "",
                lastPushedTranslation = "",
                isPushPaused = true,
            )
        }
    }

    fun onSeek(positionMs: Long) {
        lastPositionSentMs = positionMs
        if (!lastPlaying) return
        runCatching {
            provider?.player?.seekTo(positionMs)
            provider?.player?.setPosition(positionMs)
        }
    }

    fun sendTestPing(message: String = "♪ Fox's Music Player × 詞幕 狀態列逐字歌詞已連線") {
        runCatching {
            provider?.player?.apply {
                setDisplayTranslation(true)
                setPlaybackState(true)
                sendText(message)
            }
        }
        _status.update {
            it.copy(
                lastPushedText = message,
                lastPushedTranslation = "測試推播封包已發送",
                lastPushTimestampMs = System.currentTimeMillis(),
                pushCount = it.pushCount + 1,
                isPushPaused = false,
            )
        }
    }

    fun release() {
        runCatching {
            provider?.player?.let { p ->
                runCatching { p.sendText(null) }
                p.setPlaybackState(false)
            }
            provider?.unregister()
            provider?.destroy()
        }
        provider = null
        lastSyncedSongKey = null
        needsSongPush = false
        hasSentPausedState = true
        wasInCountdownGap = false
        lastCountdownSecond = -1
    }

    private fun isLyriconInstalled(): Boolean {
        val knownPackages = listOf(
            "io.github.proify.lyricon",
            "com.tomakino.lyricon",
        )
        return knownPackages.any { pkg ->
            runCatching {
                context.packageManager.getPackageInfo(pkg, PackageManager.GET_META_DATA)
                true
            }.getOrDefault(false)
        }
    }

    companion object {
        internal fun formatCountdownLabel(remainingSeconds: Int): String = "••• ${remainingSeconds}s"

        /**
         * Safely exits Lyricon's `sendText(...)` countdown mode and switches the status bar back
         * to normal song lyric playback.
         */
        internal fun restoreSongAfterGapOnPlayer(
            player: io.github.proify.lyricon.provider.RemotePlayer,
            song: Song?,
            positionMs: Long,
            displayTranslation: Boolean,
            displayRoma: Boolean,
        ): Boolean {
            return runCatching {
                // Clear sticky custom text overlay first (isolated in case a host rejects null)
                runCatching { player.sendText(null) }
                player.setPositionUpdateInterval(60)
                player.setDisplayTranslation(displayTranslation)
                player.setDisplayRoma(displayRoma)
                if (song != null) {
                    player.setSong(song)
                }
                player.setPlaybackState(true)
                player.seekTo(positionMs)
                player.setPosition(positionMs)
                true
            }.getOrDefault(false)
        }

        /**
         * Returns word-by-word [LyricWord] items only when enabled AND the line genuinely has
         * per-word timing. Line-by-line lyrics always emit an empty list so Lyricon displays
         * them as standard line lyrics rather than sweeping across the entire line.
         */
        internal fun buildLyricWordsForLine(
            line: LyricLine,
            wordByWordEnabled: Boolean,
        ): List<LyricWord> {
            return if (wordByWordEnabled && line.hasWordTiming) {
                buildMonotonicLyricWords(line)
            } else {
                emptyList()
            }
        }

        /**
         * Builds strictly monotonic [LyricWord] items while attaching standalone whitespace
         * segments onto adjacent words so Lyricon's `.normalize()` sort never bunches spaces
         * after the first word.
         */
        internal fun buildMonotonicLyricWords(line: LyricLine): List<LyricWord> {
            return buildMonotonicLyricWords(line.segments, line.startMs, line.endMs)
        }

        internal fun buildMonotonicLyricWords(
            segments: List<LyricSegment>,
            lineStartMs: Long,
            lineEndMs: Long,
        ): List<LyricWord> {
            data class DraftWord(var text: String, val startMs: Long, val endMs: Long)

            val drafts = mutableListOf<DraftWord>()
            val pendingLeadingSpace = StringBuilder()

            for (seg in segments) {
                if (seg.text.isEmpty()) continue
                if (seg.isWhitespace) {
                    if (drafts.isNotEmpty()) {
                        drafts.last().text += seg.text
                    } else {
                        pendingLeadingSpace.append(seg.text)
                    }
                } else {
                    val start = seg.startMs.coerceIn(lineStartMs, lineEndMs.coerceAtLeast(lineStartMs))
                    val end = seg.endMs.coerceAtLeast(start + 1L)
                    val prefix = if (pendingLeadingSpace.isNotEmpty()) {
                        pendingLeadingSpace.toString().also { pendingLeadingSpace.clear() }
                    } else {
                        ""
                    }
                    drafts.add(DraftWord(text = prefix + seg.text, startMs = start, endMs = end))
                }
            }

            if (drafts.isEmpty()) return emptyList()
            if (pendingLeadingSpace.isNotEmpty()) {
                drafts.last().text += pendingLeadingSpace.toString()
            }

            var lastBegin = lineStartMs
            return drafts.map { draft ->
                val start = draft.startMs.coerceAtLeast(lastBegin)
                val end = draft.endMs.coerceAtLeast(start + 1L)
                lastBegin = start
                LyricWord(
                    begin = start,
                    end = end,
                    duration = (end - start).coerceAtLeast(1L),
                    text = draft.text,
                    metadata = null,
                )
            }
        }
    }
}
