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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.model.AudioDecoderMode
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyriconConnectionState
import com.example.model.LyriconStatus
import com.example.model.ThemeMode
import com.example.parser.SameFolderTtmlFinder
import com.example.ui.FolderScanProgress
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.WarmAmber

@Composable
fun LyriconHubScreen(
    styleConfig: LyricStyleConfig,
    lyriconStatus: LyriconStatus,
    currentLineText: String,
    currentTranslation: String,
    onUpdateConfig: (LyricStyleConfig) -> Unit,
    onSendTestPing: () -> Unit,
    modifier: Modifier = Modifier,
    resolvedPalette: LyricThemePalette? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    audioDecoderMode: AudioDecoderMode = AudioDecoderMode.HARDWARE,
    onSelectAudioDecoderMode: (AudioDecoderMode) -> Unit = {},
    replayGainEnabled: Boolean = false,
    onToggleReplayGain: (Boolean) -> Unit = {},
    toastFontSizeSp: Float = 12f,
    onUpdateToastFontSizeSp: (Float) -> Unit = {},
    toastDurationSec: Int = 2,
    onUpdateToastDurationSec: (Int) -> Unit = {},
    crashRecoveryEnabled: Boolean = true,
    onToggleCrashRecovery: (Boolean) -> Unit = {},
    autoRefreshLibraryOnStart: Boolean = true,
    onToggleAutoRefreshLibraryOnStart: (Boolean) -> Unit = {},
    backupBusy: Boolean = false,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    authorizedFolderUris: Set<String> = emptySet(),
    scanProgress: FolderScanProgress = FolderScanProgress(),
    onScanSystemMediaStore: () -> Unit = {},
    onImportAudio: () -> Unit = {},
    onImportTtmlForCurrent: () -> Unit = {},
    onPickCoverForCurrent: () -> Unit = {},
    onOpenTtmlEditor: () -> Unit = {},
    onAuthorizeLyricsFolder: () -> Unit = {},
    onRescanSameFolderTtml: () -> Unit = {},
    onClearAuthorizedFolders: () -> Unit = {},
) {
    val isDark = LocalIsDarkTheme.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val cardBg = if (isDark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.88f)
    val cardBgSubtle = if (isDark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.80f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.08f)
    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)
    val uriHandler = LocalUriHandler.current
    val accent = if (isDark) palette.activeStart else MaterialTheme.colorScheme.primary
    val stateColor = when (lyriconStatus.connectionState) {
        LyriconConnectionState.CONNECTED -> MintEmerald
        LyriconConnectionState.WAITING_FOR_HOST -> WarmAmber
        LyriconConnectionState.NOT_INSTALLED -> WarmAmber
        LyriconConnectionState.DISABLED -> Color(0xFF6B7280)
    }
    val stateTitle = when (lyriconStatus.connectionState) {
        LyriconConnectionState.CONNECTED -> "已連線詞幕中心服務"
        LyriconConnectionState.WAITING_FOR_HOST -> "等待 System UI 掛鉤連線"
        LyriconConnectionState.NOT_INSTALLED -> "未偵測到詞幕主程式"
        LyriconConnectionState.DISABLED -> "狀態列同步已暫停"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = onSurface,
                )
                Text(
                    text = stringResource(R.string.app_name) + " · " + stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Library Scan & Import Controls (moved from Library top)
        item {
            val folderLabels = remember(authorizedFolderUris) {
                authorizedFolderUris.map { SameFolderTtmlFinder.extractFolderDisplayLabel(it) }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onScanSystemMediaStore,
                    enabled = !scanProgress.isScanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("scan_mediastore_button"),
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.library_scan_mediastore), maxLines = 1)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onImportAudio,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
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
                            .heightIn(min = 48.dp)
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
                            .heightIn(min = 48.dp)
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
                            .heightIn(min = 48.dp)
                            .testTag("pick_cover_library_button"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("更換封面", maxLines = 1)
                    }
                }

                HorizontalDivider(color = dividerColor)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "資料夾掃描與自動配對",
                            style = MaterialTheme.typography.titleSmall,
                            color = onSurface,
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
                            color = accent,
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
                            .heightIn(min = 48.dp)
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
                                .heightIn(min = 48.dp)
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

        // Display Mode Selection Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Contrast, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.settings_theme_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                val themeOptions = listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.DARK to R.string.theme_dark,
                    ThemeMode.LIGHT to R.string.theme_light,
                )
                themeOptions.forEach { (mode, labelRes) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectThemeMode(mode) }
                            .padding(horizontal = 4.dp)
                            .testTag("theme_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = themeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = onSurface,
                        )
                    }
                }
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "歌詞頁常亮顯示",
                    subtitle = "停留於歌詞頁面時保持螢幕喚醒不自動熄滅",
                    checked = styleConfig.keepScreenOnOnLyrics,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(keepScreenOnOnLyrics = it)) },
                    testTag = "settings_switch_keep_screen_on_lyrics",
                )
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val previewBg = if (styleConfig.playButtonSolidColor) {
                        Modifier.background(palette.activeStart, CircleShape)
                    } else {
                        Modifier.background(Brush.linearGradient(listOf(palette.activeStart, palette.activeEnd)), CircleShape)
                    }
                    val previewLum = if (styleConfig.playButtonSolidColor) {
                        palette.activeStart.luminance()
                    } else {
                        (palette.activeStart.luminance() + palette.activeEnd.luminance()) * 0.5f
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .then(previewBg)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (previewLum < 0.35f) Color.White else Color(0xFF07090F),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        LyriconToggleRow(
                            title = "播放/暫停按鈕純色",
                            subtitle = if (styleConfig.playButtonSolidColor) {
                                "使用單一主題色填充按鈕背景"
                            } else {
                                "使用雙色漸層填充按鈕背景"
                            },
                            checked = styleConfig.playButtonSolidColor,
                            onCheckedChange = { onUpdateConfig(styleConfig.copy(playButtonSolidColor = it)) },
                            testTag = "settings_switch_play_button_solid_color",
                        )
                    }
                }
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "封面圖加載原圖",
                    subtitle = "播放頁與歌詞頁以原始解析度載入封面（並優先讀取內嵌原圖），關閉可節省記憶體",
                    checked = styleConfig.loadOriginalCover,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(loadOriginalCover = it)) },
                    testTag = "settings_switch_load_original_cover",
                )
            }
        }

        // Audio Decoder Selection Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.settings_decoder_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                    )
                }
                val decoderOptions = listOf(
                    Triple(
                        AudioDecoderMode.HARDWARE,
                        R.string.decoder_hardware_title,
                        R.string.decoder_hardware_desc,
                    ),
                    Triple(
                        AudioDecoderMode.SOFTWARE,
                        R.string.decoder_software_title,
                        R.string.decoder_software_desc,
                    ),
                )
                decoderOptions.forEach { (mode, titleRes, descRes) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectAudioDecoderMode(mode) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("decoder_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = audioDecoderMode == mode,
                            onClick = { onSelectAudioDecoderMode(mode) },
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurface,
                            )
                            Text(
                                text = stringResource(descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.settings_replay_gain_title),
                    subtitle = stringResource(R.string.settings_replay_gain_desc),
                    checked = replayGainEnabled,
                    onCheckedChange = onToggleReplayGain,
                    testTag = "settings_switch_replay_gain",
                )
            }
        }

        // Toast Notification Settings Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_toast_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_toast_font_size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurface,
                        )
                        Text(
                            text = "${toastFontSizeSp.roundToInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
                    }
                    Slider(
                        value = toastFontSizeSp.coerceIn(10f, 16f),
                        onValueChange = { value -> onUpdateToastFontSizeSp(value.roundToInt().toFloat()) },
                        valueRange = 10f..16f,
                        steps = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_toast_font_size_slider"),
                    )
                }

                HorizontalDivider(color = dividerColor)

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_toast_duration),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_toast_duration_value, toastDurationSec.coerceIn(1, 5)),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
                    }
                    Slider(
                        value = toastDurationSec.coerceIn(1, 5).toFloat(),
                        onValueChange = { value -> onUpdateToastDurationSec(value.roundToInt().coerceIn(1, 5)) },
                        valueRange = 1f..5f,
                        steps = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_toast_duration_slider"),
                    )
                }
            }
        }

        // Crash Recovery & Backup/Restore Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Backup,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_backup_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                    )
                }
                LyriconToggleRow(
                    title = stringResource(R.string.settings_auto_refresh_on_start_title),
                    subtitle = stringResource(R.string.settings_auto_refresh_on_start_desc),
                    checked = autoRefreshLibraryOnStart,
                    onCheckedChange = onToggleAutoRefreshLibraryOnStart,
                    testTag = "settings_switch_auto_refresh_on_start",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.settings_crash_recovery_title),
                    subtitle = stringResource(R.string.settings_crash_recovery_desc),
                    checked = crashRecoveryEnabled,
                    onCheckedChange = onToggleCrashRecovery,
                    testTag = "settings_switch_crash_recovery",
                )
                HorizontalDivider(color = dividerColor)
                Text(
                    text = stringResource(R.string.settings_backup_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onExportBackup,
                        enabled = !backupBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_export_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.settings_backup_export), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onImportBackup,
                        enabled = !backupBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_import_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.settings_backup_restore), maxLines = 1)
                    }
                }
            }
        }

        // Realistic Simulated Status Bar Preview (clearly labeled as simulation!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isDark) ObsidianSurface.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f))
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "狀態列輸出即時模擬預覽",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                    )
                    Text(
                        text = if (lyriconStatus.isPushPaused) "已暫停推送 · #${lyriconStatus.pushCount}" else "推播 #${lyriconStatus.pushCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (lyriconStatus.isPushPaused) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Simulated phone status bar strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "21:48",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Subtitles,
                        contentDescription = null,
                        tint = if (lyriconStatus.isPushPaused) MaterialTheme.colorScheme.onSurfaceVariant else palette.activeStart,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (lyriconStatus.isPushPaused) {
                            "播放已暫停，已停止推送詞幕歌詞"
                        } else {
                            currentLineText.ifBlank { lyriconStatus.lastPushedText.ifBlank { "等待播放歌詞中…" } }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (lyriconStatus.isPushPaused) MaterialTheme.colorScheme.onSurfaceVariant else palette.activeStart,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = Color.White.copy(0.8f), modifier = Modifier.size(14.dp))
                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = Color.White.copy(0.8f), modifier = Modifier.size(14.dp))
                }

                if (!lyriconStatus.isPushPaused && styleConfig.lyriconPushTranslation && currentTranslation.isNotBlank()) {
                    Text(
                        text = "翻譯軌：$currentTranslation",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Connection Status Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, stateColor.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(stateColor),
                    )
                    Text(
                        text = stateTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                    )
                }
                Text(
                    text = lyriconStatus.statusDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSendTestPing,
                    enabled = styleConfig.lyriconEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyricon_test_ping_button"),
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("發送測試歌詞至詞幕")
                }
            }
        }

        // Sync Controls
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                LyriconToggleRow(
                    title = "啟用詞幕狀態列同步",
                    subtitle = "自動透過 LyriconProvider 註冊並同步播放狀態",
                    checked = styleConfig.lyriconEnabled,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconEnabled = it)) },
                    testTag = "switch_lyricon_enabled",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "主歌詞附帶注音",
                    subtitle = "直接將注音套用至詞幕主歌詞中（整行與逐字皆同步顯示）",
                    checked = styleConfig.lyriconPushRuby,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushRuby = it)) },
                    testTag = "switch_lyricon_ruby",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "推送翻譯軌道",
                    subtitle = "同步 TTML x-translation 至詞幕雙行顯示",
                    checked = styleConfig.lyriconPushTranslation,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushTranslation = it)) },
                    testTag = "switch_lyricon_translation",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "逐字時間軸 (Syllable)",
                    subtitle = "將 TTML span 時間軸映射為 LyricWord 卡拉 OK 掃光",
                    checked = styleConfig.lyriconWordByWord,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconWordByWord = it)) },
                    testTag = "switch_lyricon_syllable",
                )
            }
        }

        // External App Menu Toggles
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("歌曲長按選單 · 外部應用", style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                LyriconToggleRow(
                    title = "使用 Lyrico 編輯歌曲資訊",
                    subtitle = "com.lonx.lyrico",
                    checked = styleConfig.showExternalLyrico,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalLyrico = it)) },
                    testTag = "switch_external_lyrico",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "使用音樂標籤編輯歌曲資訊",
                    subtitle = "com.xjcheng.musictageditor",
                    checked = styleConfig.showExternalMusicTag,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalMusicTag = it)) },
                    testTag = "switch_external_music_tag",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "使用椒鹽音訊解析查看資訊",
                    subtitle = "com.xuncorp.saltaudioanalyzer",
                    checked = styleConfig.showExternalSaltAnalyzer,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalSaltAnalyzer = it)) },
                    testTag = "switch_external_salt_analyzer",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = "使用 Hearusy Spectrum 查看頻譜",
                    subtitle = "com.hearusy.spectrum",
                    checked = styleConfig.showExternalHearusySpectrum,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalHearusySpectrum = it)) },
                    testTag = "switch_external_hearusy_spectrum",
                )
            }
        }

        // Manifest & SDK Metadata Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBgSubtle)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("Provider 模組資訊", style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                InfoRow("SDK 套件", "io.github.proify.lyricon:provider:0.1.70")
                InfoRow(stringResource(R.string.about_package_label), "com.komiya.music")
                InfoRow("能力標籤", "\$syllable, \$translation, \$ruby")
            }
        }

        // About App Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBgSubtle)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.bodyLarge, color = accent)
                InfoRow("版本", BuildConfig.VERSION_NAME)
                Text(
                    stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    color = dividerColor,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                val githubUrl = stringResource(R.string.about_github_url)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { runCatching { uriHandler.openUri(githubUrl) } }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .testTag("settings_github_link"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.about_github_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onSurface,
                        )
                        Text(
                            text = githubUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.about_github_label),
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun LyriconToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
