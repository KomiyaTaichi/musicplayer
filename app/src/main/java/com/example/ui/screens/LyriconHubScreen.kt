package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppLanguage
import com.example.data.CoverCacheLocationConfig
import com.example.data.CoverCacheMigrationMode
import com.example.data.CoverCacheOption
import com.example.data.CoverCacheStorageManager
import com.example.data.CoverCacheTaskProgress
import com.example.data.StorageBreakdown
import com.example.data.StorageTaskPhase
import com.example.data.StylePreferencesRepository
import com.example.model.AudioDecoderMode
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyriconConnectionState
import com.example.model.LyriconStatus
import com.example.model.MonetColorSource
import com.example.model.ScreenOrientationMode
import com.example.model.StartupScreenMode
import com.example.model.ThemeMode
import com.example.parser.SameFolderTtmlFinder
import com.example.ui.FolderScanProgress
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputCategory
import com.example.model.AudioOutputDevice
import com.example.model.AudioOutputMode
import com.example.model.AudioOutputTelemetry
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import com.example.ui.components.AudioDeviceOffsetCard
import com.example.ui.components.AudioOutputModeCard
import com.example.ui.theme.GlobalFontManager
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
    pureBlackBg: Boolean = false,
    onTogglePureBlackBg: (Boolean) -> Unit = {},
    monetColorEnabled: Boolean = false,
    onToggleMonetColor: (Boolean) -> Unit = {},
    monetColorSource: MonetColorSource = MonetColorSource.WALLPAPER,
    onSelectMonetColorSource: (MonetColorSource) -> Unit = {},
    screenOrientationMode: ScreenOrientationMode = ScreenOrientationMode.SYSTEM,
    onSelectScreenOrientationMode: (ScreenOrientationMode) -> Unit = {},
    startupScreenMode: StartupScreenMode = StartupScreenMode.LYRICS,
    onSelectStartupScreenMode: (StartupScreenMode) -> Unit = {},
    isLandscape: Boolean = false,
    globalDisplayScale: Float = StylePreferencesRepository.DEFAULT_GLOBAL_DISPLAY_SCALE,
    onUpdateGlobalDisplayScale: (Float) -> Unit = {},
    globalFontConfig: GlobalFontConfig = GlobalFontConfig(),
    onSelectGlobalFontMode: (GlobalFontMode) -> Unit = {},
    onUpdateGlobalFontWeight: (Int) -> Unit = {},
    onImportCustomFont: () -> Unit = {},
    onClearCustomFont: () -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    audioDecoderMode: AudioDecoderMode = AudioDecoderMode.HARDWARE,
    onSelectAudioDecoderMode: (AudioDecoderMode) -> Unit = {},
    audioOutputMode: AudioOutputMode = AudioOutputMode.HIGH_PRECISION_FLOAT,
    audioOutputTelemetry: AudioOutputTelemetry = AudioOutputTelemetry(),
    onSelectAudioOutputMode: (AudioOutputMode) -> Unit = {},
    replayGainEnabled: Boolean = false,
    onToggleReplayGain: (Boolean) -> Unit = {},
    activeAudioOutput: AudioOutputDevice = AudioOutputDevice(
        key = AudioDeviceOffsetRules.BUILTIN_SPEAKER_KEY,
        name = "",
        category = AudioOutputCategory.SPEAKER,
        isActive = true,
    ),
    connectedAudioOutputs: List<AudioOutputDevice> = emptyList(),
    deviceLyricOffsets: List<AudioDeviceOffsetProfile> = emptyList(),
    onUpdateDeviceLyricOffset: (AudioOutputDevice, Long) -> Unit = { _, _ -> },
    onUpdateSavedDeviceLyricOffset: (AudioDeviceOffsetProfile, Long) -> Unit = { _, _ -> },
    onRemoveDeviceLyricOffset: (String) -> Unit = {},
    onRefreshAudioOutputs: () -> Unit = {},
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
    storageBreakdown: StorageBreakdown = StorageBreakdown(),
    coverCacheOptions: List<CoverCacheOption> = emptyList(),
    storageTaskProgress: CoverCacheTaskProgress = CoverCacheTaskProgress(),
    pendingCustomCoverCacheTarget: CoverCacheOption? = null,
    onDismissPendingCustomCoverCacheTarget: () -> Unit = {},
    onRefreshStorageStats: () -> Unit = {},
    onChangeCoverCacheLocation: (CoverCacheLocationConfig, CoverCacheMigrationMode) -> Unit = { _, _ -> },
    onPickCustomCoverCacheFolder: () -> Unit = {},
    onClearCoverCache: () -> Unit = {},
    onOptimizeCoverCache: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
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
    val isPureBlack = isDark && pureBlackBg
    val onSurface = MaterialTheme.colorScheme.onSurface
    val cardBg = when {
        isPureBlack -> Color(0xFF0B0B0D)
        isDark -> Color.White.copy(alpha = 0.05f)
        else -> Color.White.copy(alpha = 0.88f)
    }
    val cardBgSubtle = when {
        isPureBlack -> Color(0xFF08080A)
        isDark -> Color.White.copy(alpha = 0.04f)
        else -> Color.White.copy(alpha = 0.80f)
    }
    val cardBorder = when {
        isPureBlack -> Color.White.copy(alpha = 0.12f)
        isDark -> Color.White.copy(alpha = 0.09f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val dividerColor = when {
        isPureBlack -> Color.White.copy(alpha = 0.10f)
        isDark -> Color.White.copy(alpha = 0.07f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)
    val uriHandler = LocalUriHandler.current
    val accent = if (monetColorEnabled || !isDark) MaterialTheme.colorScheme.primary else palette.activeStart
    val stateColor = when (lyriconStatus.connectionState) {
        LyriconConnectionState.CONNECTED -> MintEmerald
        LyriconConnectionState.WAITING_FOR_HOST -> WarmAmber
        LyriconConnectionState.NOT_INSTALLED -> WarmAmber
        LyriconConnectionState.DISABLED -> Color(0xFF6B7280)
    }
    val stateTitle = when (lyriconStatus.connectionState) {
        LyriconConnectionState.CONNECTED -> stringResource(R.string.lyricon_state_connected)
        LyriconConnectionState.WAITING_FOR_HOST -> stringResource(R.string.lyricon_state_waiting)
        LyriconConnectionState.NOT_INSTALLED -> stringResource(R.string.lyricon_state_not_installed)
        LyriconConnectionState.DISABLED -> stringResource(R.string.lyricon_state_disabled)
    }

    LaunchedEffect(Unit) {
        onRefreshStorageStats()
    }

    LazyColumn(
        state = listState,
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
                        Text(stringResource(R.string.action_import_audio), maxLines = 1)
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
                        Text(stringResource(R.string.action_import_ttml), maxLines = 1)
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
                        Text(stringResource(R.string.action_paste_ttml), maxLines = 1)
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
                        Text(stringResource(R.string.action_import_cover), maxLines = 1)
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
                    val listSep = if (LocalContext.current.resources.configuration.locales[0].language == "en") ", " else "、"
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.library_folder_scan_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = onSurface,
                        )
                        Text(
                            text = if (folderLabels.isEmpty()) {
                                stringResource(R.string.lyricon_folder_scan_desc)
                            } else {
                                stringResource(R.string.lyricon_folder_added_summary, folderLabels.size, folderLabels.joinToString(listSep))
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
                            Text(stringResource(R.string.common_clear))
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
                            text = stringResource(
                                R.string.lyricon_folder_scanning,
                                scanProgress.folderLabel,
                                scanProgress.foundAudio,
                                scanProgress.addedTracks,
                            ),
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
                        Text(
                            if (folderLabels.isEmpty()) {
                                stringResource(R.string.lyricon_folder_add_and_scan)
                            } else {
                                stringResource(R.string.lyricon_folder_add)
                            },
                            maxLines = 1,
                        )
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
                            Text(stringResource(R.string.lyricon_folder_rescan), maxLines = 1)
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = isDark) { onTogglePureBlackBg(!pureBlackBg) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = if (isDark) accent else onSurface.copy(alpha = 0.38f),
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_pure_black_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isDark) onSurface else onSurface.copy(alpha = 0.45f),
                        )
                        Text(
                            text = stringResource(
                                if (isDark) R.string.settings_pure_black_desc else R.string.settings_pure_black_light_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDark) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            },
                        )
                    }
                    Switch(
                        checked = isDark && pureBlackBg,
                        onCheckedChange = onTogglePureBlackBg,
                        enabled = isDark,
                        modifier = Modifier.testTag("settings_pure_black_switch"),
                    )
                }
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleMonetColor(!monetColorEnabled) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_monet_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_monet_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = monetColorEnabled,
                        onCheckedChange = onToggleMonetColor,
                        modifier = Modifier.testTag("settings_monet_switch"),
                    )
                }
                AnimatedVisibility(visible = monetColorEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val monetOptions = listOf(
                            MonetColorSource.WALLPAPER to R.string.monet_source_wallpaper,
                            MonetColorSource.COVER to R.string.monet_source_cover,
                        )
                        monetOptions.forEach { (source, labelRes) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectMonetColorSource(source) }
                                    .padding(horizontal = 4.dp)
                                    .testTag("monet_source_option_${source.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RadioButton(
                                    selected = monetColorSource == source,
                                    onClick = { onSelectMonetColorSource(source) },
                                )
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = onSurface,
                                )
                            }
                        }
                        if (monetColorSource == MonetColorSource.WALLPAPER && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            Text(
                                text = stringResource(R.string.settings_monet_wallpaper_api_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.ScreenRotation, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.settings_orientation_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                val orientationOptions = listOf(
                    ScreenOrientationMode.SYSTEM to R.string.orientation_system,
                    ScreenOrientationMode.FULL_SENSOR to R.string.orientation_full_sensor,
                    ScreenOrientationMode.LANDSCAPE to R.string.orientation_landscape,
                    ScreenOrientationMode.PORTRAIT to R.string.orientation_portrait,
                )
                orientationOptions.forEach { (mode, labelRes) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectScreenOrientationMode(mode) }
                            .padding(horizontal = 4.dp)
                            .testTag("orientation_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = screenOrientationMode == mode,
                            onClick = { onSelectScreenOrientationMode(mode) },
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = onSurface,
                        )
                    }
                }
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        stringResource(R.string.settings_startup_screen_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                    )
                }
                if (isLandscape) {
                    val isCoverLyricsSelected = startupScreenMode == StartupScreenMode.COVER ||
                        startupScreenMode == StartupScreenMode.LYRICS
                    val coverLyricsTarget = if (startupScreenMode == StartupScreenMode.COVER) {
                        StartupScreenMode.COVER
                    } else {
                        StartupScreenMode.LYRICS
                    }
                    val landscapeStartupOptions = listOf(
                        Triple(StartupScreenMode.LAST_EXIT, R.string.startup_screen_last_exit, startupScreenMode == StartupScreenMode.LAST_EXIT),
                        Triple(StartupScreenMode.FULLSCREEN_MV, R.string.startup_screen_fullscreen_mv, startupScreenMode == StartupScreenMode.FULLSCREEN_MV),
                        Triple(coverLyricsTarget, R.string.startup_screen_cover_lyrics, isCoverLyricsSelected),
                        Triple(StartupScreenMode.LIBRARY, R.string.startup_screen_library, startupScreenMode == StartupScreenMode.LIBRARY),
                    )
                    landscapeStartupOptions.forEach { (targetMode, labelRes, isSelected) ->
                        val tagSuffix = if (labelRes == R.string.startup_screen_cover_lyrics) "cover_lyrics" else targetMode.name.lowercase()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectStartupScreenMode(targetMode) }
                                .padding(horizontal = 4.dp)
                                .testTag("startup_screen_option_$tagSuffix"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelectStartupScreenMode(targetMode) },
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurface,
                            )
                        }
                    }
                } else {
                    val portraitStartupOptions = listOf(
                        StartupScreenMode.LAST_EXIT to R.string.startup_screen_last_exit,
                        StartupScreenMode.FULLSCREEN_MV to R.string.startup_screen_fullscreen_mv,
                        StartupScreenMode.COVER to R.string.startup_screen_cover,
                        StartupScreenMode.LYRICS to R.string.startup_screen_lyrics,
                        StartupScreenMode.LIBRARY to R.string.startup_screen_library,
                    )
                    portraitStartupOptions.forEach { (mode, labelRes) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectStartupScreenMode(mode) }
                                .padding(horizontal = 4.dp)
                                .testTag("startup_screen_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = startupScreenMode == mode,
                                onClick = { onSelectStartupScreenMode(mode) },
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurface,
                            )
                        }
                    }
                }
                HorizontalDivider(color = dividerColor)
                val minScale = StylePreferencesRepository.MIN_GLOBAL_DISPLAY_SCALE
                val maxScale = StylePreferencesRepository.MAX_GLOBAL_DISPLAY_SCALE
                val defaultScale = StylePreferencesRepository.DEFAULT_GLOBAL_DISPLAY_SCALE
                var draftScale by remember {
                    mutableFloatStateOf(globalDisplayScale.coerceIn(minScale, maxScale))
                }
                var isDraggingScale by remember { mutableStateOf(false) }
                LaunchedEffect(globalDisplayScale, isDraggingScale) {
                    if (!isDraggingScale) {
                        draftScale = globalDisplayScale.coerceIn(minScale, maxScale)
                    }
                }
                val snappedDraftScale = ((draftScale * 20f).roundToInt() / 20f).coerceIn(minScale, maxScale)
                val formattedScale = remember(snappedDraftScale) {
                    val raw = String.format(Locale.US, "%.2f", snappedDraftScale)
                    raw.trimEnd('0').trimEnd('.')
                }
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.settings_display_scale_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = onSurface,
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_display_scale_value, formattedScale),
                            style = MaterialTheme.typography.labelLarge,
                            color = accent,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_display_scale_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = snappedDraftScale,
                        onValueChange = { value ->
                            isDraggingScale = true
                            draftScale = ((value * 20f).roundToInt() / 20f).coerceIn(minScale, maxScale)
                        },
                        onValueChangeFinished = {
                            val committed = ((draftScale * 20f).roundToInt() / 20f).coerceIn(minScale, maxScale)
                            isDraggingScale = false
                            onUpdateGlobalDisplayScale(committed)
                        },
                        valueRange = minScale..maxScale,
                        steps = 29,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_display_scale_slider"),
                    )
                    if (abs(globalDisplayScale - defaultScale) > 0.001f || abs(snappedDraftScale - defaultScale) > 0.001f) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                onClick = {
                                    isDraggingScale = false
                                    draftScale = defaultScale
                                    onUpdateGlobalDisplayScale(defaultScale)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_display_scale_reset_button"),
                            ) {
                                Text(stringResource(R.string.settings_display_scale_reset))
                            }
                        }
                    }
                }
                HorizontalDivider(color = dividerColor)
                GlobalFontSettingsSection(
                    config = globalFontConfig,
                    accent = accent,
                    onSurface = onSurface,
                    dividerColor = dividerColor,
                    isDarkTheme = isDark,
                    onSelectMode = onSelectGlobalFontMode,
                    onUpdateWeight = onUpdateGlobalFontWeight,
                    onImportCustomFont = onImportCustomFont,
                    onClearCustomFont = onClearCustomFont,
                )
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                AppLanguage.entries.forEach { lang ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectAppLanguage(lang) }
                            .padding(horizontal = 4.dp)
                            .testTag("language_option_${lang.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = appLanguage == lang,
                            onClick = { onSelectAppLanguage(lang) },
                        )
                        Text(
                            text = stringResource(lang.labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = onSurface,
                        )
                    }
                }
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.style_keep_screen_on),
                    subtitle = stringResource(R.string.style_keep_screen_on_desc),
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
                            title = stringResource(R.string.style_play_btn_solid),
                            subtitle = if (styleConfig.playButtonSolidColor) {
                                stringResource(R.string.style_play_btn_solid_on_desc)
                            } else {
                                stringResource(R.string.style_play_btn_solid_off_desc)
                            },
                            checked = styleConfig.playButtonSolidColor,
                            onCheckedChange = { onUpdateConfig(styleConfig.copy(playButtonSolidColor = it)) },
                            testTag = "settings_switch_play_button_solid_color",
                        )
                    }
                }
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.style_load_original_cover),
                    subtitle = stringResource(R.string.style_load_original_cover_desc),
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

        // Audio Output Precision & USB DAC Mode Card
        item {
            AudioOutputModeCard(
                selectedMode = audioOutputMode,
                telemetry = audioOutputTelemetry,
                accent = accent,
                cardBg = cardBg,
                cardBorder = cardBorder,
                dividerColor = dividerColor,
                onSelectMode = onSelectAudioOutputMode,
            )
        }

        // Per-device Bluetooth headphones / speaker lyric latency offset card
        item {
            val resolvedActiveOutput = if (activeAudioOutput.name.isBlank()) {
                activeAudioOutput.copy(name = stringResource(R.string.audio_device_builtin_speaker))
            } else {
                activeAudioOutput
            }
            AudioDeviceOffsetCard(
                activeDevice = resolvedActiveOutput,
                connectedDevices = connectedAudioOutputs,
                savedProfiles = deviceLyricOffsets,
                baseLyricOffsetMs = styleConfig.lyricOffsetMs,
                accent = accent,
                cardBg = cardBg,
                cardBorder = cardBorder,
                dividerColor = dividerColor,
                onUpdateConnectedDeviceOffset = onUpdateDeviceLyricOffset,
                onUpdateSavedDeviceOffset = onUpdateSavedDeviceLyricOffset,
                onRemoveSavedDevice = onRemoveDeviceLyricOffset,
                onRefreshDevices = onRefreshAudioOutputs,
            )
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

        // Storage Management Card
        item {
            StorageManagementCard(
                breakdown = storageBreakdown,
                options = coverCacheOptions,
                taskProgress = storageTaskProgress,
                pendingExternalTarget = pendingCustomCoverCacheTarget,
                onDismissPendingExternalTarget = onDismissPendingCustomCoverCacheTarget,
                accent = accent,
                onSurface = onSurface,
                cardBg = cardBg,
                cardBorder = cardBorder,
                dividerColor = dividerColor,
                onRefresh = onRefreshStorageStats,
                onSelectLocation = onChangeCoverCacheLocation,
                onPickCustomFolder = onPickCustomCoverCacheFolder,
                onClearCache = onClearCoverCache,
                onOptimizeCache = onOptimizeCoverCache,
            )
        }

        // Realistic Simulated Status Bar Preview (clearly labeled as simulation!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        when {
                            isPureBlack -> Color(0xFF0B0B0D)
                            isDark -> ObsidianSurface.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.90f)
                        }
                    )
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
                        text = stringResource(R.string.lyricon_preview_header),
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                    )
                    Text(
                        text = if (lyriconStatus.isPushPaused) {
                            stringResource(R.string.lyricon_push_paused, lyriconStatus.pushCount)
                        } else {
                            stringResource(R.string.lyricon_push_count, lyriconStatus.pushCount)
                        },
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
                            stringResource(R.string.lyricon_preview_paused_text)
                        } else {
                            currentLineText.ifBlank {
                                lyriconStatus.lastPushedText.ifBlank {
                                    stringResource(R.string.lyricon_preview_waiting)
                                }
                            }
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
                        text = stringResource(R.string.lyricon_preview_translation_prefix, currentTranslation),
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
                    Text(stringResource(R.string.lyricon_send_test))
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
                    title = stringResource(R.string.lyricon_enable_sync),
                    subtitle = stringResource(R.string.lyricon_enable_sync_desc),
                    checked = styleConfig.lyriconEnabled,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconEnabled = it)) },
                    testTag = "switch_lyricon_enabled",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_push_ruby),
                    subtitle = stringResource(R.string.lyricon_push_ruby_desc),
                    checked = styleConfig.lyriconPushRuby,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushRuby = it)) },
                    testTag = "switch_lyricon_ruby",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_push_translation),
                    subtitle = stringResource(R.string.lyricon_push_translation_desc),
                    checked = styleConfig.lyriconPushTranslation,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushTranslation = it)) },
                    testTag = "switch_lyricon_translation",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_syllable),
                    subtitle = stringResource(R.string.lyricon_syllable_desc),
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
                    Text(stringResource(R.string.lyricon_external_apps_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_ext_lyrico),
                    subtitle = "com.lonx.lyrico",
                    checked = styleConfig.showExternalLyrico,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalLyrico = it)) },
                    testTag = "switch_external_lyrico",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_ext_music_tag),
                    subtitle = "com.xjcheng.musictageditor",
                    checked = styleConfig.showExternalMusicTag,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalMusicTag = it)) },
                    testTag = "switch_external_music_tag",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_ext_salt_analyzer),
                    subtitle = "com.xuncorp.saltaudioanalyzer",
                    checked = styleConfig.showExternalSaltAnalyzer,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(showExternalSaltAnalyzer = it)) },
                    testTag = "switch_external_salt_analyzer",
                )
                HorizontalDivider(color = dividerColor)
                LyriconToggleRow(
                    title = stringResource(R.string.lyricon_ext_hearusy),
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
                    Text(stringResource(R.string.lyricon_provider_info_title), style = MaterialTheme.typography.titleMedium, color = onSurface)
                }
                InfoRow(stringResource(R.string.lyricon_sdk_package), "io.github.proify.lyricon:provider:0.1.70")
                InfoRow(stringResource(R.string.about_package_label), "com.komiya.music")
                InfoRow(stringResource(R.string.lyricon_capability_tags), "\$syllable, \$translation, \$ruby")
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
                InfoRow(stringResource(R.string.about_version_label), BuildConfig.VERSION_NAME)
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

@Composable
private fun StorageManagementCard(
    breakdown: StorageBreakdown,
    options: List<CoverCacheOption>,
    taskProgress: CoverCacheTaskProgress,
    pendingExternalTarget: CoverCacheOption?,
    onDismissPendingExternalTarget: () -> Unit,
    accent: Color,
    onSurface: Color,
    cardBg: Color,
    cardBorder: Color,
    dividerColor: Color,
    onRefresh: () -> Unit,
    onSelectLocation: (CoverCacheLocationConfig, CoverCacheMigrationMode) -> Unit,
    onPickCustomFolder: () -> Unit,
    onClearCache: () -> Unit,
    onOptimizeCache: () -> Unit,
) {
    var pendingMigrateOption by remember { mutableStateOf<CoverCacheOption?>(null) }
    var selectedMigrationMode by remember { mutableStateOf(CoverCacheMigrationMode.MOVE) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val activeMigrateTarget = pendingMigrateOption ?: pendingExternalTarget
    val dismissMigrateDialog = {
        pendingMigrateOption = null
        onDismissPendingExternalTarget()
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.settings_storage_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = onSurface,
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !taskProgress.isBusy,
                modifier = Modifier.testTag("settings_storage_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.settings_storage_refresh_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_storage_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        InfoRow(
            label = stringResource(R.string.settings_storage_total_label),
            value = CoverCacheStorageManager.formatBytes(breakdown.totalTrackedBytes),
        )
        InfoRow(
            label = stringResource(R.string.settings_storage_cover_std_label, breakdown.coverCacheFileCount),
            value = CoverCacheStorageManager.formatBytes(breakdown.coverCacheBytes),
        )
        InfoRow(
            label = stringResource(R.string.settings_storage_cover_orig_label, breakdown.originalCoverFileCount),
            value = CoverCacheStorageManager.formatBytes(breakdown.originalCoverBytes),
        )
        if (breakdown.legacyCoversBytes > 0L) {
            InfoRow(
                label = stringResource(R.string.settings_storage_legacy_label),
                value = CoverCacheStorageManager.formatBytes(breakdown.legacyCoversBytes),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WarmAmber.copy(alpha = 0.14f))
                    .border(1.dp, WarmAmber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = WarmAmber,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(
                        R.string.settings_storage_legacy_warning,
                        CoverCacheStorageManager.formatBytes(breakdown.legacyCoversBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        InfoRow(
            label = stringResource(R.string.settings_storage_coil_label),
            value = CoverCacheStorageManager.formatBytes(breakdown.coilDiskCacheBytes),
        )
        if (breakdown.sharedCoversBytes > 0L) {
            InfoRow(
                label = stringResource(R.string.settings_storage_shared_label),
                value = CoverCacheStorageManager.formatBytes(breakdown.sharedCoversBytes),
            )
        }
        if (breakdown.customFontBytes > 0L) {
            InfoRow(
                label = stringResource(R.string.settings_storage_fonts_label),
                value = CoverCacheStorageManager.formatBytes(breakdown.customFontBytes),
            )
        }
        InfoRow(
            label = stringResource(R.string.settings_storage_db_label),
            value = CoverCacheStorageManager.formatBytes(breakdown.databaseBytes),
        )

        if (breakdown.activePathDisplay.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.settings_storage_active_path_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = breakdown.activePathDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    color = onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HorizontalDivider(color = dividerColor)

        Text(
            text = stringResource(R.string.settings_storage_path_section),
            style = MaterialTheme.typography.labelLarge,
            color = onSurface,
        )

        options.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !taskProgress.isBusy && !option.isSelected) {
                        selectedMigrationMode = CoverCacheMigrationMode.MOVE
                        pendingMigrateOption = option
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("storage_option_${option.id.lowercase(Locale.ROOT)}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    RadioButton(
                        selected = option.isSelected,
                        onClick = null,
                        enabled = !taskProgress.isBusy,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = option.displayLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = onSurface,
                    )
                    val detail = if (option.availableBytes > 0L) {
                        "${option.pathSummary} · ${stringResource(R.string.settings_storage_free_space, CoverCacheStorageManager.formatBytes(option.availableBytes))}"
                    } else {
                        option.pathSummary
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onPickCustomFolder,
            enabled = !taskProgress.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("settings_storage_pick_custom_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(stringResource(R.string.settings_storage_pick_custom), maxLines = 1)
        }

        AnimatedVisibility(visible = taskProgress.isBusy) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val statusText = when (taskProgress.phase) {
                    StorageTaskPhase.CLEARING -> stringResource(R.string.settings_storage_progress_clearing)
                    StorageTaskPhase.MOVING -> if (taskProgress.total > 0) {
                        stringResource(
                            R.string.settings_storage_progress_moving,
                            taskProgress.processed,
                            taskProgress.total,
                        )
                    } else {
                        stringResource(R.string.settings_storage_progress_moving_indeterminate)
                    }
                    StorageTaskPhase.OPTIMIZING -> stringResource(R.string.settings_storage_progress_optimizing)
                    StorageTaskPhase.REBUILDING -> stringResource(
                        R.string.settings_storage_progress_rebuilding,
                        taskProgress.processed,
                        taskProgress.total,
                    )
                    StorageTaskPhase.IDLE -> ""
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                )
                if ((taskProgress.phase == StorageTaskPhase.REBUILDING || taskProgress.phase == StorageTaskPhase.MOVING) && taskProgress.total > 0) {
                    LinearProgressIndicator(
                        progress = {
                            (taskProgress.processed.toFloat() / taskProgress.total.toFloat()).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { showClearConfirm = true },
                enabled = !taskProgress.isBusy,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("settings_storage_clear_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.settings_storage_clear_button), maxLines = 1)
            }
            Button(
                onClick = onOptimizeCache,
                enabled = !taskProgress.isBusy,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("settings_storage_optimize_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.settings_storage_optimize_button), maxLines = 1)
            }
        }
    }

    activeMigrateTarget?.let { target ->
        AlertDialog(
            onDismissRequest = dismissMigrateDialog,
            title = { Text(stringResource(R.string.settings_storage_migrate_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_storage_migrate_dialog_msg, target.displayLabel))
                    val modeOptions = listOf(
                        Triple(
                            CoverCacheMigrationMode.MOVE,
                            R.string.settings_storage_mode_move_title,
                            R.string.settings_storage_mode_move_desc,
                        ),
                        Triple(
                            CoverCacheMigrationMode.CLEAR_AND_REBUILD,
                            R.string.settings_storage_mode_rebuild_title,
                            R.string.settings_storage_mode_rebuild_desc,
                        ),
                    )
                    modeOptions.forEach { (mode, titleRes, descRes) ->
                        val isModeSelected = selectedMigrationMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isModeSelected) {
                                        accent.copy(alpha = 0.12f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isModeSelected) accent.copy(alpha = 0.55f) else dividerColor,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable { selectedMigrationMode = mode }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag(
                                    if (mode == CoverCacheMigrationMode.MOVE) {
                                        "settings_storage_migrate_mode_move"
                                    } else {
                                        "settings_storage_migrate_mode_rebuild"
                                    }
                                ),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(22.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                RadioButton(
                                    selected = isModeSelected,
                                    onClick = null,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(titleRes),
                                    style = MaterialTheme.typography.bodyMedium,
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val mode = selectedMigrationMode
                        dismissMigrateDialog()
                        onSelectLocation(
                            CoverCacheLocationConfig(
                                type = target.type,
                                volumeIndex = target.volumeIndex,
                                customTreeUri = target.customTreeUri,
                            ),
                            mode,
                        )
                    },
                    modifier = Modifier.testTag("settings_storage_migrate_confirm_button"),
                ) {
                    Text(
                        stringResource(
                            if (selectedMigrationMode == CoverCacheMigrationMode.MOVE) {
                                R.string.settings_storage_migrate_confirm_move
                            } else {
                                R.string.settings_storage_migrate_confirm
                            }
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = dismissMigrateDialog,
                    modifier = Modifier.testTag("settings_storage_migrate_cancel_button"),
                ) {
                    Text(stringResource(R.string.settings_storage_cancel))
                }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.settings_storage_clear_dialog_title)) },
            text = { Text(stringResource(R.string.settings_storage_clear_dialog_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearCache()
                    },
                    modifier = Modifier.testTag("settings_storage_clear_confirm_button"),
                ) {
                    Text(stringResource(R.string.settings_storage_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.testTag("settings_storage_clear_cancel_button"),
                ) {
                    Text(stringResource(R.string.settings_storage_cancel))
                }
            },
        )
    }
}

@Composable
private fun GlobalFontSettingsSection(
    config: GlobalFontConfig,
    accent: Color,
    onSurface: Color,
    dividerColor: Color,
    isDarkTheme: Boolean,
    onSelectMode: (GlobalFontMode) -> Unit,
    onUpdateWeight: (Int) -> Unit,
    onImportCustomFont: () -> Unit,
    onClearCustomFont: () -> Unit,
) {
    val isCustomVf = config.mode == GlobalFontMode.CUSTOM &&
        config.customFontIsVariable &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    val minWeight = config.effectiveMinWeight
    val maxWeight = config.effectiveMaxWeight
    val defaultWeight = config.effectiveDefaultWeight
    val committedWeight = config.clampedWeight

    var draftWeight by remember(minWeight, maxWeight) {
        mutableFloatStateOf(committedWeight.toFloat())
    }
    var isDraggingWeight by remember { mutableStateOf(false) }
    LaunchedEffect(committedWeight, isDraggingWeight) {
        if (!isDraggingWeight) {
            draftWeight = committedWeight.toFloat()
        }
    }

    val draftWeightInt = if (isCustomVf) {
        draftWeight.roundToInt().coerceIn(minWeight, maxWeight)
    } else {
        ((draftWeight / 10f).roundToInt() * 10).coerceIn(minWeight, maxWeight)
    }
    val previewFamily = remember(config, draftWeightInt) {
        GlobalFontManager.buildPreviewFontFamily(config, draftWeightInt)
    }
    val previewWeight = FontWeight(draftWeightInt.coerceIn(100, 900))

    val fontModeOptions = listOf(
        GlobalFontMode.DEFAULT to R.string.global_font_mode_default,
        GlobalFontMode.SYSTEM_SANS to R.string.global_font_mode_sans,
        GlobalFontMode.SYSTEM_SERIF to R.string.global_font_mode_serif,
        GlobalFontMode.SYSTEM_MONOSPACE to R.string.global_font_mode_mono,
        GlobalFontMode.CUSTOM to R.string.global_font_mode_custom,
    )

    Column(
        modifier = Modifier.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.TextFields, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.settings_global_font_title),
                style = MaterialTheme.typography.titleMedium,
                color = onSurface,
            )
        }
        Text(
            text = stringResource(R.string.settings_global_font_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        fontModeOptions.forEach { (mode, labelRes) ->
            val selected = config.mode == mode
            val isCustomOption = mode == GlobalFontMode.CUSTOM
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        if (isCustomOption && !config.hasCustomFont) {
                            onImportCustomFont()
                        } else {
                            onSelectMode(mode)
                        }
                    }
                    .padding(horizontal = 4.dp)
                    .testTag("font_mode_option_${mode.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(
                    selected = selected,
                    onClick = {
                        if (isCustomOption && !config.hasCustomFont) {
                            onImportCustomFont()
                        } else {
                            onSelectMode(mode)
                        }
                    },
                )
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (isCustomOption && config.hasCustomFont) {
                    val badgeText = if (config.customFontIsVariable) {
                        stringResource(
                            R.string.settings_font_badge_vf,
                            config.effectiveMinWeight,
                            config.effectiveMaxWeight,
                        )
                    } else {
                        stringResource(R.string.settings_font_badge_static)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Custom font file info & actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDarkTheme) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                .border(1.dp, dividerColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = config.customFontName?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.settings_font_not_selected),
                style = MaterialTheme.typography.bodyMedium,
                color = if (config.hasCustomFont) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onImportCustomFont,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_font_import_button"),
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        stringResource(
                            if (config.hasCustomFont) R.string.settings_font_replace else R.string.settings_font_import
                        )
                    )
                }
                if (config.hasCustomFont) {
                    TextButton(
                        onClick = onClearCustomFont,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_font_clear_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(stringResource(R.string.settings_font_clear))
                    }
                }
            }
        }

        // Font weight slider (supports continuous VF wght axis and UI weight offset)
        Column(
            modifier = Modifier.padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings_font_weight_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.settings_font_weight_value, draftWeightInt),
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
            }
            Text(
                text = stringResource(R.string.settings_font_weight_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = draftWeightInt.toFloat(),
                onValueChange = { value ->
                    isDraggingWeight = true
                    draftWeight = value.coerceIn(minWeight.toFloat(), maxWeight.toFloat())
                },
                onValueChangeFinished = {
                    val committed = if (isCustomVf) {
                        draftWeight.roundToInt().coerceIn(minWeight, maxWeight)
                    } else {
                        ((draftWeight / 10f).roundToInt() * 10).coerceIn(minWeight, maxWeight)
                    }
                    isDraggingWeight = false
                    onUpdateWeight(committed)
                },
                valueRange = minWeight.toFloat()..maxWeight.toFloat(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_font_weight_slider"),
            )
            Text(
                text = stringResource(R.string.settings_font_weight_vf_only_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (committedWeight != defaultWeight || draftWeightInt != defaultWeight) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            isDraggingWeight = false
                            draftWeight = defaultWeight.toFloat()
                            onUpdateWeight(defaultWeight)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_font_weight_reset_button"),
                    ) {
                        Text(stringResource(R.string.settings_font_weight_reset, defaultWeight))
                    }
                }
            }
        }

        // Live font & weight preview card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDarkTheme) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                .border(1.dp, dividerColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.settings_font_preview_sample),
                fontFamily = previewFamily,
                fontWeight = previewWeight,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                color = onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("settings_font_preview_text"),
            )
        }
    }
}
