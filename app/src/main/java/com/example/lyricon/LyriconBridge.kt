package com.example.lyricon

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import com.example.R
import com.example.data.AppLanguageManager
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

    @Volatile
    private var provider: LyriconProvider? = null
    @Volatile
    private var lastSyncedSongKey: String? = null
    @Volatile
    private var lastSyncedTrackId: String? = null
    @Volatile
    private var lastTrackTitle: String = ""
    @Volatile
    private var lastSong: Song? = null
    @Volatile
    private var hasLyricsInLastSong: Boolean = false
    @Volatile
    private var needsSongPush: Boolean = false
    @Volatile
    private var lastPlaying: Boolean = false
    @Volatile
    private var hasSentPausedState: Boolean = false
    @Volatile
    private var lastPositionSentMs: Long = -1L
    @Volatile
    private var lastKeepaliveWallMs: Long = 0L
    @Volatile
    private var lastRegisterRetryWallMs: Long = 0L
    @Volatile
    private var lastEffectiveOffsetMs: Long = Long.MIN_VALUE
    @Volatile
    private var pendingForceSeek: Boolean = false
    @Volatile
    private var hasPushedRealLyricLineForTrack: Boolean = false
    private var wasInCountdownGap: Boolean = false
    private var lastCountdownSecond: Int = -1
    @Volatile
    private var lastConfig: LyricStyleConfig = LyricStyleConfig()

    fun hasSyncedSong(): Boolean = lastSong != null

    fun hasSyncedLyrics(): Boolean = hasLyricsInLastSong

    private fun s(resId: Int, vararg args: Any): String =
        AppLanguageManager.wrapContext(context).getString(resId, *args)

    private val _status = MutableStateFlow(
        LyriconStatus(
            connectionState = LyriconConnectionState.WAITING_FOR_HOST,
            statusDetail = s(R.string.lyricon_status_waiting_initial),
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
                    statusDetail = s(R.string.lyricon_status_disabled),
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
                            statusDetail = s(R.string.lyricon_status_connected),
                        )
                    }
                    needsSongPush = lastSong != null
                    pendingForceSeek = true
                    pushSnapshotToRemote(provider)
                }

                override fun onReconnected(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = LyriconConnectionState.CONNECTED,
                            isLyriconPackageDetected = true,
                            statusDetail = s(R.string.lyricon_status_reconnected),
                        )
                    }
                    needsSongPush = lastSong != null
                    pendingForceSeek = true
                    pushSnapshotToRemote(provider)
                }

                override fun onDisconnected(provider: LyriconProvider) {
                    if (lastSong != null) {
                        needsSongPush = true
                        pendingForceSeek = true
                    }
                    _status.update {
                        it.copy(
                            connectionState = if (isLyriconInstalled()) {
                                LyriconConnectionState.WAITING_FOR_HOST
                            } else {
                                LyriconConnectionState.NOT_INSTALLED
                            },
                            statusDetail = s(R.string.lyricon_status_disconnected),
                        )
                    }
                }

                override fun onConnectTimeout(provider: LyriconProvider) {
                    if (lastSong != null) {
                        needsSongPush = true
                        pendingForceSeek = true
                    }
                    _status.update {
                        it.copy(
                            connectionState = if (isLyriconInstalled()) {
                                LyriconConnectionState.WAITING_FOR_HOST
                            } else {
                                LyriconConnectionState.NOT_INSTALLED
                            },
                            statusDetail = s(R.string.lyricon_status_timeout),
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
                        s(R.string.lyricon_status_registered_waiting)
                    } else {
                        s(R.string.lyricon_status_not_installed)
                    },
                )
            }
        }.onFailure { err ->
            _status.update {
                it.copy(
                    connectionState = LyriconConnectionState.NOT_INSTALLED,
                    isLyriconPackageDetected = detected,
                    statusDetail = s(R.string.lyricon_status_sdk_ready, err.javaClass.simpleName),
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
                setDisplayRoma(cfg.showRomanization)
                if (lastPlaying) {
                    val targetPos = lastPositionSentMs.coerceAtLeast(0L)
                    seekTo(targetPos)
                    setPosition(targetPos)
                    lastSong?.let { song ->
                        val sent = setSong(song)
                        needsSongPush = !sent
                    }
                    setPlaybackState(true)
                    seekTo(targetPos)
                    setPosition(targetPos)
                    if (!needsSongPush) {
                        pendingForceSeek = false
                        lastKeepaliveWallMs = SystemClock.elapsedRealtime()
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

    private fun tryReRegisterIfDisconnected(target: LyriconProvider) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRegisterRetryWallMs < REGISTER_RETRY_INTERVAL_MS) return
        lastRegisterRetryWallMs = now
        runCatching { target.register() }
    }

    private fun pushSongToRemote(target: LyriconProvider, song: Song, config: LyricStyleConfig): Boolean {
        return runCatching {
            val sent = target.player.run {
                setPositionUpdateInterval(60)
                setDisplayTranslation(config.lyriconPushTranslation)
                setDisplayRoma(config.showRomanization)
                setSong(song)
            }
            if (sent) {
                needsSongPush = false
            }
            sent
        }.getOrDefault(false)
    }

    fun syncSong(
        track: TrackItem?,
        document: TtmlDocument?,
        config: LyricStyleConfig,
        forceImmediatePush: Boolean = false,
    ) {
        lastConfig = config
        if (!config.lyriconEnabled || track == null) return

        val syncKey = buildString {
            append(track.id)
            append('|').append(track.title)
            append('|').append(track.artist)
            append('|').append(track.durationMs)
            append('|').append(config.lyriconPushRuby)
            append('|').append(config.lyriconPushTranslation)
            append('|').append(config.lyriconWordByWord)
            append('|').append(config.showRomanization)
            append('|').append(document?.lines?.size ?: 0)
            append('|').append(document?.lines?.count { it.backgroundSegments.isNotEmpty() } ?: 0)
            append('|').append(document?.lines?.count { !it.distinctTranslation.isNullOrBlank() } ?: 0)
            append('|').append(document?.lines?.firstOrNull()?.startMs ?: -1L)
            append('|').append(document?.rawXml?.length ?: 0)
            append('|').append(document?.rawXml?.hashCode() ?: 0)
        }
        val trackChanged = lastSyncedTrackId != track.id
        if (lastSyncedSongKey == syncKey && !forceImmediatePush) return
        val hadLyricsPreviously = hasLyricsInLastSong
        lastSyncedSongKey = syncKey
        lastSyncedTrackId = track.id
        lastTrackTitle = track.title.ifBlank { document?.metadata?.title.orEmpty() }

        val richLines = buildRichLyricLinesWithCountdowns(
            document = document,
            config = config,
            songTitle = lastTrackTitle,
        )
        val songDurationMs = resolveSongDurationMs(track.durationMs, richLines)

        val song = Song(
            id = track.id,
            name = track.title,
            artist = track.artist,
            duration = songDurationMs,
            lyrics = richLines,
        ).normalize()

        lastSong = song
        hasLyricsInLastSong = richLines.isNotEmpty()
        needsSongPush = true
        val lyricsNewlyLoaded = !hadLyricsPreviously && richLines.isNotEmpty()
        if (trackChanged || forceImmediatePush || lyricsNewlyLoaded) {
            pendingForceSeek = true
            hasPushedRealLyricLineForTrack = false
        }

        if (trackChanged || forceImmediatePush) {
            wasInCountdownGap = false
            lastCountdownSecond = -1
            lastPositionSentMs = -1L
            lastKeepaliveWallMs = 0L
            _status.update {
                it.copy(
                    lastPushedText = if (richLines.isNotEmpty()) lastTrackTitle else "",
                    lastPushedTranslation = "",
                )
            }
        }

        // Push immediately when playing OR whenever switching songs so the previous song's
        // lyrics never linger in the status bar while the new track prepares/buffers.
        val shouldPushNow = lastPlaying || trackChanged || forceImmediatePush
        if (shouldPushNow) {
            val targetProvider = provider
            if (targetProvider != null) {
                val initialOffsetMs = lastEffectiveOffsetMs.takeIf { it != Long.MIN_VALUE } ?: 0L
                val targetPos = if (trackChanged || forceImmediatePush) {
                    initialOffsetMs.coerceAtLeast(0L)
                } else {
                    lastPositionSentMs.coerceAtLeast(0L)
                }
                if (trackChanged || forceImmediatePush) {
                    // Reset host timeline to the new track's start BEFORE binding setSong(songB),
                    // preventing Lyricon from briefly rendering songB at songA's timestamp (last line).
                    runCatching {
                        targetProvider.player.seekTo(targetPos)
                        targetProvider.player.setPosition(targetPos)
                    }
                }
                val sent = pushSongToRemote(targetProvider, song, config)
                if (sent) {
                    runCatching {
                        targetProvider.player.apply {
                            if (song.lyrics.isNullOrEmpty()) {
                                runCatching { sendText(null) }
                            }
                            if (trackChanged || forceImmediatePush || lyricsNewlyLoaded || lastPlaying) {
                                seekTo(targetPos)
                                setPosition(targetPos)
                            }
                            if (!lastPlaying) {
                                setPlaybackState(false)
                                hasSentPausedState = true
                            }
                        }
                    }
                    lastPositionSentMs = targetPos
                    lastKeepaliveWallMs = SystemClock.elapsedRealtime()
                    // Keep pendingForceSeek armed on track switches until the first live playback tick
                    // locks the host timeline to the new track's real playback position.
                    if (!trackChanged && !forceImmediatePush && lastPlaying) {
                        pendingForceSeek = false
                    }
                } else {
                    tryReRegisterIfDisconnected(targetProvider)
                }
            }
        }
    }

    fun syncPlayback(
        isPlaying: Boolean,
        positionMs: Long,
        activeLine: LyricLine?,
        activeGap: LyricGap? = null,
        config: LyricStyleConfig,
        effectiveOffsetMs: Long = 0L,
        trackTitle: String = lastTrackTitle,
    ) {
        val wasPlaying = lastPlaying
        val offsetChanged = lastEffectiveOffsetMs != Long.MIN_VALUE && lastEffectiveOffsetMs != effectiveOffsetMs
        lastEffectiveOffsetMs = effectiveOffsetMs
        lastConfig = config
        lastPlaying = isPlaying
        if (trackTitle.isNotBlank()) {
            lastTrackTitle = trackTitle
        }
        if (!config.lyriconEnabled) return

        val isIntroGap = activeGap != null && activeGap.startMs == 0L && activeGap.nextLineIndex == 0
        val useTitlePlaceholder = lastTrackTitle.isNotBlank() && (isIntroGap || (activeGap == null && activeLine == null))
        val previewText = when {
            useTitlePlaceholder -> lastTrackTitle
            activeGap != null -> formatCountdownLabel(activeGap.remainingSeconds(positionMs))
            activeLine == null -> ""
            else -> formatLinePreviewText(activeLine, includeRuby = config.lyriconPushRuby)
        }
        val previewTranslation = if (activeGap == null && !useTitlePlaceholder && config.lyriconPushTranslation) {
            activeLine?.let(::resolveCombinedTranslation).orEmpty()
        } else {
            ""
        }

        // Pause / Stop: inform Lyricon once to halt status-bar lyric advancement, then only re-push
        // if the user adjusts lyric offset while paused so preview and host position stay in sync.
        if (!isPlaying) {
            lastPositionSentMs = positionMs
            if (wasPlaying || !hasSentPausedState || offsetChanged) {
                hasSentPausedState = true
                runCatching {
                    provider?.player?.apply {
                        setPlaybackState(false)
                        if (offsetChanged) {
                            seekTo(positionMs)
                        }
                        setPosition(positionMs)
                    }
                }
                _status.update {
                    it.copy(
                        isPushPaused = true,
                        lastPushedText = if (offsetChanged) previewText else it.lastPushedText,
                        lastPushedTranslation = if (offsetChanged) previewTranslation else it.lastPushedTranslation,
                    )
                }
            }
            return
        }

        val resumed = !wasPlaying || hasSentPausedState
        hasSentPausedState = false
        val nowWallMs = SystemClock.elapsedRealtime()
        val keepaliveDue = nowWallMs - lastKeepaliveWallMs >= KEEPALIVE_INTERVAL_MS

        // Keep Lyricon continuously in SONG mode: intro title and 5s+ interlude countdowns are
        // embedded directly as timeline RichLyricLine entries so we never call sendText(...)
        // during playback.
        if (activeGap != null) {
            val remainingSec = activeGap.remainingSeconds(positionMs)
            val labelText = if (isIntroGap && lastTrackTitle.isNotBlank()) {
                lastTrackTitle
            } else {
                formatCountdownLabel(remainingSec)
            }
            val labelChanged = labelText != _status.value.lastPushedText
            val countdownChanged = !wasInCountdownGap || remainingSec != lastCountdownSecond || resumed || offsetChanged || labelChanged
            wasInCountdownGap = true
            lastCountdownSecond = remainingSec
            val currentProvider = provider
            val forceSeekGap = shouldForceSeekOnPlaybackPush(
                songPushed = needsSongPush,
                resumed = resumed,
                exitedGap = false,
                offsetChanged = offsetChanged,
                pendingForceSeek = pendingForceSeek,
                isFirstRealLineForTrack = false,
            )
            if (currentProvider != null && (forceSeekGap || keepaliveDue || kotlin.math.abs(positionMs - lastPositionSentMs) >= POSITION_PUSH_DELTA_MS)) {
                var pushedSongNow = false
                if (needsSongPush) {
                    runCatching {
                        currentProvider.player.seekTo(positionMs)
                        currentProvider.player.setPosition(positionMs)
                    }
                    pushedSongNow = lastSong?.let { pushSongToRemote(currentProvider, it, config) } == true
                    if (!pushedSongNow) {
                        tryReRegisterIfDisconnected(currentProvider)
                    }
                }
                val doSeek = shouldForceSeekOnPlaybackPush(
                    songPushed = pushedSongNow,
                    resumed = resumed,
                    exitedGap = false,
                    offsetChanged = offsetChanged,
                    pendingForceSeek = pendingForceSeek,
                    isFirstRealLineForTrack = false,
                )
                runCatching {
                    currentProvider.player.apply {
                        setPlaybackState(true)
                        if (doSeek) {
                            seekTo(positionMs)
                        }
                        setPosition(positionMs)
                    }
                }
                if (!needsSongPush) {
                    lastPositionSentMs = positionMs
                    lastKeepaliveWallMs = nowWallMs
                    if (doSeek) {
                        pendingForceSeek = false
                    }
                }
            }
            if (countdownChanged) {
                _status.update {
                    it.copy(
                        lastPushedText = labelText,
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
        }

        val isFirstRealLineForTrack = previewText.isNotEmpty() && !useTitlePlaceholder && !hasPushedRealLyricLineForTrack
        val textChanged = previewText != _status.value.lastPushedText
        val translationChanged = previewTranslation != _status.value.lastPushedTranslation
        val shouldSeekNow = shouldForceSeekOnPlaybackPush(
            songPushed = needsSongPush,
            resumed = resumed,
            exitedGap = exitedGap,
            offsetChanged = offsetChanged,
            pendingForceSeek = pendingForceSeek,
            isFirstRealLineForTrack = isFirstRealLineForTrack,
        )
        val shouldPush = shouldSeekNow || keepaliveDue || kotlin.math.abs(positionMs - lastPositionSentMs) >= POSITION_PUSH_DELTA_MS || textChanged || translationChanged

        if (shouldPush) {
            val currentProvider = provider
            if (currentProvider != null) {
                var pushedSongNow = false
                if (needsSongPush) {
                    runCatching {
                        currentProvider.player.seekTo(positionMs)
                        currentProvider.player.setPosition(positionMs)
                    }
                    pushedSongNow = lastSong?.let { pushSongToRemote(currentProvider, it, config) } == true
                    if (!pushedSongNow) {
                        tryReRegisterIfDisconnected(currentProvider)
                    }
                }
                val doSeek = shouldForceSeekOnPlaybackPush(
                    songPushed = pushedSongNow,
                    resumed = resumed,
                    exitedGap = exitedGap,
                    offsetChanged = offsetChanged,
                    pendingForceSeek = pendingForceSeek,
                    isFirstRealLineForTrack = isFirstRealLineForTrack,
                )
                runCatching {
                    currentProvider.player.apply {
                        setPlaybackState(true)
                        if (doSeek) {
                            seekTo(positionMs)
                        }
                        setPosition(positionMs)
                    }
                }
                if (!needsSongPush) {
                    lastPositionSentMs = positionMs
                    lastKeepaliveWallMs = nowWallMs
                    if (doSeek) {
                        pendingForceSeek = false
                    }
                    if (isFirstRealLineForTrack) {
                        hasPushedRealLyricLineForTrack = true
                    }
                }
            }
            _status.update { current ->
                if (previewText.isNotEmpty() && (textChanged || translationChanged || resumed || exitedGap || isFirstRealLineForTrack)) {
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
        hasLyricsInLastSong = false
        lastSyncedSongKey = null
        lastSyncedTrackId = null
        lastTrackTitle = ""
        lastKeepaliveWallMs = 0L
        needsSongPush = false
        pendingForceSeek = false
        hasPushedRealLyricLineForTrack = false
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
        if (!lastPlaying) {
            pendingForceSeek = true
            return
        }
        runCatching {
            provider?.player?.seekTo(positionMs)
            provider?.player?.setPosition(positionMs)
        }
    }

    fun sendTestPing(message: String = s(R.string.lyricon_test_ping_message)) {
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
                lastPushedTranslation = s(R.string.lyricon_test_ping_sent),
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
        lastSong = null
        hasLyricsInLastSong = false
        lastSyncedSongKey = null
        lastSyncedTrackId = null
        lastTrackTitle = ""
        lastKeepaliveWallMs = 0L
        needsSongPush = false
        pendingForceSeek = false
        hasPushedRealLyricLineForTrack = false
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
        private const val POSITION_PUSH_DELTA_MS = 60L
        private const val KEEPALIVE_INTERVAL_MS = 1_000L
        private const val REGISTER_RETRY_INTERVAL_MS = 1_500L

        internal fun formatCountdownLabel(remainingSeconds: Int): String = "••• ${remainingSeconds}s"

        internal fun resolveSongDurationMs(
            trackDurationMs: Long,
            richLines: List<RichLyricLine>,
        ): Long = maxOf(trackDurationMs, richLines.maxOfOrNull { it.end } ?: 0L, 1L)

        internal fun shouldForceSeekOnPlaybackPush(
            songPushed: Boolean,
            resumed: Boolean,
            exitedGap: Boolean,
            offsetChanged: Boolean,
            pendingForceSeek: Boolean,
            isFirstRealLineForTrack: Boolean,
        ): Boolean = songPushed || resumed || exitedGap || offsetChanged || pendingForceSeek || isFirstRealLineForTrack

        /**
         * Builds timeline-synced [RichLyricLine] entries including 1-second countdown lines
         * for every blank intro/interlude interval >= [minGapMs] (default 5s).
         * Embedding countdowns directly in the [Song] timeline keeps Lyricon strictly in SONG mode
         * so status bar lyrics never vanish or stick on countdown text.
         */
        internal fun buildRichLyricLinesWithCountdowns(
            document: TtmlDocument?,
            config: LyricStyleConfig,
            minGapMs: Long = TtmlDocument.DEFAULT_COUNTDOWN_GAP_MS,
            songTitle: String = "",
        ): List<RichLyricLine> {
            val lines = document?.lines ?: return emptyList()
            if (lines.isEmpty()) return emptyList()

            val result = mutableListOf<RichLyricLine>()

            fun appendCountdownLines(gapStartMs: Long, gapEndMs: Long, alignRight: Boolean) {
                if (gapEndMs - gapStartMs < minGapMs) return
                var cursor = gapStartMs
                while (cursor < gapEndMs) {
                    val remainingMs = gapEndMs - cursor
                    val sec = kotlin.math.ceil(remainingMs / 1000.0).toInt().coerceAtLeast(1)
                    val stepEnd = (gapEndMs - (sec - 1) * 1000L).coerceIn(cursor + 1L, gapEndMs)
                    result.add(
                        RichLyricLine(
                            begin = cursor,
                            end = stepEnd,
                            duration = (stepEnd - cursor).coerceAtLeast(1L),
                            isAlignedRight = alignRight,
                            metadata = null,
                            text = formatCountdownLabel(sec),
                            words = emptyList(),
                            secondary = null,
                            secondaryWords = emptyList(),
                            translation = null,
                            translationWords = emptyList(),
                            roma = null,
                        )
                    )
                    cursor = stepEnd
                }
            }

            // Intro placeholder (0 .. first line): show the song title whenever any intro precedes
            // the first lyric so Lyricon never falls into a dead gap or flashes the last line.
            val first = lines.first()
            val cleanTitle = songTitle.trim()
            if (first.startMs > 0L) {
                if (cleanTitle.isNotEmpty()) {
                    result.add(
                        RichLyricLine(
                            begin = 0L,
                            end = first.startMs,
                            duration = first.startMs.coerceAtLeast(1L),
                            isAlignedRight = first.isRightAligned,
                            metadata = null,
                            text = cleanTitle,
                            words = emptyList(),
                            secondary = null,
                            secondaryWords = emptyList(),
                            translation = null,
                            translationWords = emptyList(),
                            roma = null,
                        )
                    )
                } else if (first.startMs >= minGapMs) {
                    appendCountdownLines(0L, first.startMs, first.isRightAligned)
                }
            }

            val docHasWordTiming = lines.any { it.hasWordTiming }
            var prevMaxEnd = 0L
            for ((idx, line) in lines.withIndex()) {
                if (idx > 0 && line.startMs - prevMaxEnd >= minGapMs) {
                    appendCountdownLines(prevMaxEnd, line.startMs, line.isRightAligned)
                }

                val bgSegs = line.backgroundSegments
                val hasLeadText = line.segments.any { !it.isWhitespace && it.text.isNotBlank() }
                val hasBgText = bgSegs.any { !it.isWhitespace && it.text.isNotBlank() }

                val bgStartMs = if (hasBgText) {
                    (bgSegs.filter { !it.isWhitespace && it.text.isNotBlank() }.minOfOrNull { it.startMs }
                        ?: bgSegs.minOf { it.startMs }).coerceAtLeast(0L)
                } else {
                    line.startMs
                }
                val bgEndMs = if (hasBgText) {
                    bgSegs.maxOf { it.endMs }.coerceAtLeast(bgStartMs + 1L)
                } else {
                    line.endMs
                }
                val richLineBegin = if (hasBgText) minOf(line.startMs, bgStartMs).coerceAtLeast(0L) else line.startMs
                val richLineEnd = maxOf(line.effectiveEndMs, if (hasBgText) bgEndMs else line.endMs)
                    .coerceAtLeast(richLineBegin + 1L)

                val mainSegments = if (hasLeadText) line.segments else if (hasBgText) bgSegs else line.segments
                val promoteBgToMain = !hasLeadText && hasBgText

                val mainWordList = if (promoteBgToMain) {
                    buildLyricWordsForSegments(
                        segments = mainSegments,
                        lineStartMs = richLineBegin,
                        lineEndMs = richLineEnd,
                        hasOwnWordTiming = bgHasWordTiming(line),
                        wordByWordEnabled = config.lyriconWordByWord,
                        includeRuby = config.lyriconPushRuby,
                        forceWordTiming = docHasWordTiming,
                    )
                } else {
                    buildLyricWordsForLine(
                        line = line,
                        wordByWordEnabled = config.lyriconWordByWord,
                        includeRuby = config.lyriconPushRuby,
                        forceWordTiming = docHasWordTiming,
                    )
                }

                val mainText = formatSegmentsText(
                    segments = mainSegments,
                    includeRuby = config.lyriconPushRuby,
                )

                val secondaryText = if (!promoteBgToMain && hasBgText) {
                    formatSegmentsText(
                        segments = bgSegs,
                        includeRuby = config.lyriconPushRuby,
                    ).takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val secondaryWordList = if (secondaryText != null) {
                    buildLyricWordsForSegments(
                        segments = bgSegs,
                        lineStartMs = richLineBegin,
                        lineEndMs = richLineEnd,
                        hasOwnWordTiming = bgHasWordTiming(line),
                        wordByWordEnabled = config.lyriconWordByWord,
                        includeRuby = config.lyriconPushRuby,
                        forceWordTiming = docHasWordTiming,
                    )
                } else {
                    emptyList()
                }

                val mainTranslationText = if (config.lyriconPushTranslation) {
                    line.distinctTranslation?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val translationText = if (config.lyriconPushTranslation) {
                    resolveCombinedTranslation(line)
                } else {
                    null
                }
                val romaText = if (config.showRomanization) line.romanization else null

                // Many Lyricon status-bar renderers reserve the subtitle row for `secondary`
                // whenever `secondary` is non-null, hiding `translation` even before the backing
                // vocal begins. Emit a lead-only segment [richLineBegin, bgStartMs) with no
                // `secondary` so the main translation stays visible until harmony actually starts.
                val splitForPreHarmonyTranslation = secondaryText != null &&
                    mainTranslationText != null &&
                    bgStartMs > richLineBegin

                if (splitForPreHarmonyTranslation) {
                    result.add(
                        RichLyricLine(
                            begin = richLineBegin,
                            end = bgStartMs,
                            duration = (bgStartMs - richLineBegin).coerceAtLeast(1L),
                            isAlignedRight = line.isRightAligned,
                            metadata = null,
                            text = mainText,
                            words = mainWordList,
                            secondary = null,
                            secondaryWords = emptyList(),
                            translation = mainTranslationText,
                            translationWords = emptyList(),
                            roma = romaText,
                        )
                    )
                    result.add(
                        RichLyricLine(
                            begin = bgStartMs,
                            end = richLineEnd,
                            duration = (richLineEnd - bgStartMs).coerceAtLeast(1L),
                            isAlignedRight = line.isRightAligned,
                            metadata = null,
                            text = mainText,
                            words = mainWordList,
                            secondary = secondaryText,
                            secondaryWords = secondaryWordList,
                            translation = translationText,
                            translationWords = emptyList(),
                            roma = romaText,
                        )
                    )
                } else {
                    result.add(
                        RichLyricLine(
                            begin = richLineBegin,
                            end = richLineEnd,
                            duration = (richLineEnd - richLineBegin).coerceAtLeast(1L),
                            isAlignedRight = line.isRightAligned,
                            metadata = null,
                            text = mainText,
                            words = mainWordList,
                            secondary = secondaryText,
                            secondaryWords = secondaryWordList,
                            translation = translationText,
                            translationWords = emptyList(),
                            roma = romaText,
                        )
                    )
                }
                prevMaxEnd = maxOf(prevMaxEnd, richLineEnd)
            }
            return result
        }

        private fun formatSegmentsText(segments: List<LyricSegment>, includeRuby: Boolean): String =
            segments.joinToString(separator = "") { seg ->
                if (includeRuby && seg.hasRuby) "${seg.text}(${seg.ruby})" else seg.text
            }

        private fun bgHasWordTiming(line: LyricLine): Boolean {
            val bg = line.backgroundSegments
            return bg.size > 1 && bg.any { it.startMs != line.startMs || it.endMs != line.endMs }
        }

        internal fun formatLinePreviewText(line: LyricLine, includeRuby: Boolean): String {
            val hasLead = line.segments.any { !it.isWhitespace && it.text.isNotBlank() }
            val hasBg = line.backgroundSegments.any { !it.isWhitespace && it.text.isNotBlank() }
            val main = if (hasLead) formatSegmentsText(line.segments, includeRuby) else ""
            val bg = if (hasBg) formatSegmentsText(line.backgroundSegments, includeRuby) else ""
            return when {
                main.isNotBlank() && bg.isNotBlank() -> "$main ($bg)"
                main.isNotBlank() -> main
                else -> bg
            }
        }

        internal fun resolveCombinedTranslation(line: LyricLine): String? {
            val mainTrans = line.distinctTranslation?.trim()?.takeIf { it.isNotEmpty() }
            val bgTrans = line.distinctBackgroundTranslation?.trim()?.takeIf { it.isNotEmpty() }
            return when {
                mainTrans != null && bgTrans != null -> {
                    val wrappedBg = if (
                        (bgTrans.startsWith('(') && bgTrans.endsWith(')')) ||
                        (bgTrans.startsWith('（') && bgTrans.endsWith('）'))
                    ) {
                        bgTrans
                    } else {
                        "($bgTrans)"
                    }
                    "$mainTrans $wrappedBg"
                }
                mainTrans != null -> mainTrans
                bgTrans != null -> bgTrans
                else -> null
            }
        }

        private fun buildLyricWordsForSegments(
            segments: List<LyricSegment>,
            lineStartMs: Long,
            lineEndMs: Long,
            hasOwnWordTiming: Boolean,
            wordByWordEnabled: Boolean,
            includeRuby: Boolean,
            forceWordTiming: Boolean,
        ): List<LyricWord> {
            val effectiveWordTiming = hasOwnWordTiming || forceWordTiming
            val isSingleSpan = segments.count { !it.isWhitespace } <= 1
            return if (wordByWordEnabled && effectiveWordTiming) {
                buildMonotonicLyricWords(
                    segments = segments,
                    lineStartMs = lineStartMs,
                    lineEndMs = lineEndMs,
                    includeRuby = includeRuby,
                    synthesizeWordsForSingleSpan = (!hasOwnWordTiming && forceWordTiming) || isSingleSpan,
                )
            } else {
                emptyList()
            }
        }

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
         * Returns word-by-word [LyricWord] items when enabled AND either the line genuinely has
         * per-word timing OR [forceWordTiming] is true (used when the surrounding song document is
         * word-timed so single-span credit/lyric lines also sweep smoothly). Purely line-by-line
         * documents still emit an empty list so Lyricon displays them as standard line lyrics.
         */
        internal fun buildLyricWordsForLine(
            line: LyricLine,
            wordByWordEnabled: Boolean,
            includeRuby: Boolean = false,
            forceWordTiming: Boolean = false,
        ): List<LyricWord> {
            val effectiveWordTiming = line.hasWordTiming || forceWordTiming
            val isSingleSpan = line.segments.count { !it.isWhitespace } <= 1
            return if (wordByWordEnabled && effectiveWordTiming) {
                buildMonotonicLyricWords(
                    segments = line.segments,
                    lineStartMs = line.startMs,
                    lineEndMs = line.endMs,
                    includeRuby = includeRuby,
                    synthesizeWordsForSingleSpan = (!line.hasWordTiming && forceWordTiming) || isSingleSpan,
                )
            } else {
                emptyList()
            }
        }

        private fun tokenizeLineForWordSweep(text: String): List<Pair<String, Boolean>> {
            if (text.isEmpty()) return emptyList()
            val tokens = mutableListOf<Pair<String, Boolean>>()
            var i = 0
            val len = text.length
            fun isLatinWordChar(ch: Char): Boolean = ch.isLetterOrDigit() && ch.code < 0x0250
            fun isWordConnector(ch: Char): Boolean = ch == '\'' || ch == '’' || ch == '-'
            while (i < len) {
                val ch = text[i]
                when {
                    ch.isWhitespace() -> {
                        val start = i
                        while (i < len && text[i].isWhitespace()) i++
                        tokens.add(text.substring(start, i) to true)
                    }
                    isLatinWordChar(ch) -> {
                        val start = i
                        while (i < len) {
                            val cur = text[i]
                            if (isLatinWordChar(cur)) {
                                i++
                            } else if (isWordConnector(cur) && i + 1 < len && isLatinWordChar(text[i + 1])) {
                                i++
                            } else {
                                break
                            }
                        }
                        tokens.add(text.substring(start, i) to false)
                    }
                    else -> {
                        val cp = text.codePointAt(i)
                        val step = Character.charCount(cp)
                        tokens.add(text.substring(i, i + step) to false)
                        i += step
                    }
                }
            }
            return tokens
        }

        /**
         * Builds strictly monotonic [LyricWord] items while attaching standalone whitespace
         * segments onto adjacent words so Lyricon's `.normalize()` sort never bunches spaces
         * after the first word.
         */
        internal fun buildMonotonicLyricWords(
            line: LyricLine,
            includeRuby: Boolean = false,
        ): List<LyricWord> {
            return buildMonotonicLyricWords(line.segments, line.startMs, line.endMs, includeRuby)
        }

        internal fun buildMonotonicLyricWords(
            segments: List<LyricSegment>,
            lineStartMs: Long,
            lineEndMs: Long,
            includeRuby: Boolean = false,
            synthesizeWordsForSingleSpan: Boolean = false,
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
                } else if (synthesizeWordsForSingleSpan && !seg.hasRuby) {
                    val tokens = tokenizeLineForWordSweep(seg.text)
                    val totalWeight = tokens.filter { !it.second }
                        .sumOf { it.first.codePointCount(0, it.first.length).coerceAtLeast(1) }
                        .coerceAtLeast(1)
                    val segStart = seg.startMs.coerceIn(lineStartMs, lineEndMs.coerceAtLeast(lineStartMs))
                    val segDur = (seg.endMs - segStart).coerceAtLeast(1L)
                    var cumWeight = 0
                    for ((tokenText, isWs) in tokens) {
                        if (isWs) {
                            if (drafts.isNotEmpty()) {
                                drafts.last().text += tokenText
                            } else {
                                pendingLeadingSpace.append(tokenText)
                            }
                        } else {
                            val weight = tokenText.codePointCount(0, tokenText.length).coerceAtLeast(1)
                            val relStart = (cumWeight.toLong() * segDur) / totalWeight
                            val relEnd = ((cumWeight + weight).toLong() * segDur) / totalWeight
                            cumWeight += weight
                            val start = segStart + relStart
                            val end = (segStart + relEnd).coerceAtLeast(start + 1L)
                            val prefix = if (pendingLeadingSpace.isNotEmpty()) {
                                pendingLeadingSpace.toString().also { pendingLeadingSpace.clear() }
                            } else {
                                ""
                            }
                            drafts.add(DraftWord(text = prefix + tokenText, startMs = start, endMs = end))
                        }
                    }
                } else {
                    val start = seg.startMs.coerceIn(lineStartMs, lineEndMs.coerceAtLeast(lineStartMs))
                    val end = seg.endMs.coerceAtLeast(start + 1L)
                    val prefix = if (pendingLeadingSpace.isNotEmpty()) {
                        pendingLeadingSpace.toString().also { pendingLeadingSpace.clear() }
                    } else {
                        ""
                    }
                    val renderedText = if (includeRuby && seg.hasRuby) "${seg.text}(${seg.ruby})" else seg.text
                    drafts.add(DraftWord(text = prefix + renderedText, startMs = start, endMs = end))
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
