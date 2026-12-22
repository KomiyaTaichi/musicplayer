package com.example.lyricon

import android.content.Context
import android.content.pm.PackageManager
import com.example.R
import com.example.model.LyricLine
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
 * Integrates the official Lyricon (詞幕) Provider SDK (`io.github.proify.lyricon:provider`).
 * Gracefully degrades when running on devices without Lyricon/LSPosed installed while
 * still exposing formatted live preview output for the in-app status bar simulator.
 */
class LyriconBridge(private val context: Context) {

    private var provider: LyriconProvider? = null
    private var lastSyncedSongKey: String? = null
    private var lastPositionSentMs: Long = -1L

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
                    statusDetail = "詞幕狀態列同步已關閉",
                )
            }
            return
        }

        if (provider != null) return

        runCatching {
            val created = LyriconFactory.createProvider(
                context = context,
                logo = ProviderLogo.fromDrawable(context, R.drawable.ic_launcher_foreground),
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
                    lastSyncedSongKey = null
                }

                override fun onReconnected(provider: LyriconProvider) {
                    _status.update {
                        it.copy(
                            connectionState = LyriconConnectionState.CONNECTED,
                            isLyriconPackageDetected = true,
                            statusDetail = "已重新連線至詞幕中心服務",
                        )
                    }
                    lastSyncedSongKey = null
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
                            statusDetail = "連線詞幕中心逾時，仍可使用內建狀態列預覽",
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
                        "裝置未安裝詞幕主程式（仍可使用內建預覽列）"
                    },
                )
            }
        }.onFailure { err ->
            _status.update {
                it.copy(
                    connectionState = LyriconConnectionState.NOT_INSTALLED,
                    isLyriconPackageDetected = detected,
                    statusDetail = "詞幕 SDK 就緒（本地環境：${err.javaClass.simpleName}）",
                )
            }
        }
    }

    fun syncSong(
        track: TrackItem,
        document: TtmlDocument?,
        config: LyricStyleConfig,
    ) {
        if (!config.lyriconEnabled) return
        val syncKey = "${track.id}|${config.lyriconPushRuby}|${config.lyriconPushTranslation}|${config.lyriconWordByWord}|${document?.lines?.size ?: 0}"
        if (lastSyncedSongKey == syncKey) return
        lastSyncedSongKey = syncKey

        val richLines = document?.lines?.map { line ->
            val lineText = if (config.lyriconPushRuby) line.rubyAnnotatedText else line.plainText
            val words = if (config.lyriconWordByWord && !config.lyriconPushRuby) {
                line.segments
                    .filter { it.text.isNotEmpty() }
                    .map { seg ->
                        LyricWord(
                            text = seg.text,
                            begin = seg.startMs,
                            end = seg.endMs,
                        )
                    }
            } else {
                emptyList()
            }

            RichLyricLine(
                begin = line.startMs,
                end = line.endMs,
                text = lineText,
                secondary = if (config.showRomanization) line.romanization else null,
                translation = if (config.lyriconPushTranslation) line.translation else null,
                words = words,
            )
        }.orEmpty()

        val song = Song(
            id = track.id,
            name = track.title,
            artist = track.artist,
            duration = track.durationMs,
            lyrics = richLines,
        )

        runCatching {
            provider?.player?.apply {
                setDisplayTranslation(config.lyriconPushTranslation)
                setSong(song)
            }
        }
    }

    fun syncPlayback(
        isPlaying: Boolean,
        positionMs: Long,
        activeLine: LyricLine?,
        config: LyricStyleConfig,
    ) {
        if (!config.lyriconEnabled) return

        val previewText = activeLine?.let {
            if (config.lyriconPushRuby) it.rubyAnnotatedText else it.plainText
        }.orEmpty()
        val previewTranslation = if (config.lyriconPushTranslation) {
            activeLine?.translation.orEmpty()
        } else {
            ""
        }

        val textChanged = previewText != _status.value.lastPushedText
        val shouldThrottlePush = kotlin.math.abs(positionMs - lastPositionSentMs) >= 180L || textChanged

        if (shouldThrottlePush) {
            lastPositionSentMs = positionMs
            runCatching {
                provider?.player?.apply {
                    setPlaybackState(isPlaying)
                    setPosition(positionMs)
                }
            }
            if (previewText.isNotEmpty() && textChanged) {
                _status.update {
                    it.copy(
                        lastPushedText = previewText,
                        lastPushedTranslation = previewTranslation,
                        lastPushTimestampMs = System.currentTimeMillis(),
                        pushCount = it.pushCount + 1,
                    )
                }
            }
        }
    }

    fun sendTestPing(message: String = "♪ 韻幕 × 詞幕 狀態列歌詞已連線") {
        runCatching {
            provider?.player?.apply {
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
            )
        }
    }

    fun release() {
        runCatching {
            provider?.unregister()
            provider?.destroy()
        }
        provider = null
        lastSyncedSongKey = null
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
}
