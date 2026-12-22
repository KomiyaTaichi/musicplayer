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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyriconConnectionState
import com.example.model.LyriconStatus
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
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    onSelectLanguage: (AppLanguage) -> Unit = {},
) {
    val palette = resolvedPalette ?: LyricStylePresets.byId(styleConfig.preset)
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
                    color = Color.White,
                )
                Text(
                    text = stringResource(R.string.app_name) + " · " + stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Language Selection Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = palette.activeStart, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                val langs = listOf(
                    AppLanguage.SYSTEM to R.string.lang_system,
                    AppLanguage.ZH_CN to R.string.lang_zh_cn,
                    AppLanguage.ZH_TW to R.string.lang_zh_tw,
                    AppLanguage.EN to R.string.lang_en,
                )
                langs.forEach { (lang, labelRes) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 4.dp)
                            .testTag("lang_option_${lang.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = appLanguage == lang,
                            onClick = { onSelectLanguage(lang) },
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                        )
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
                    .background(ObsidianSurface.copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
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
                        color = palette.activeStart,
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
                    .background(Color.White.copy(alpha = 0.05f))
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
                        color = Color.White,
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
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                LyriconToggleRow(
                    title = "啟用詞幕狀態列同步",
                    subtitle = "自動透過 LyriconProvider 註冊並同步播放狀態",
                    checked = styleConfig.lyriconEnabled,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconEnabled = it)) },
                    testTag = "switch_lyricon_enabled",
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
                LyriconToggleRow(
                    title = "附帶注音於副音軌 (Roma)",
                    subtitle = "保留逐字時間軸與翻譯，同時以 roma 軌道推送注音",
                    checked = styleConfig.lyriconPushRuby,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushRuby = it)) },
                    testTag = "switch_lyricon_ruby",
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
                LyriconToggleRow(
                    title = "推送翻譯軌道",
                    subtitle = "同步 TTML x-translation 至詞幕雙行顯示",
                    checked = styleConfig.lyriconPushTranslation,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconPushTranslation = it)) },
                    testTag = "switch_lyricon_translation",
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
                LyriconToggleRow(
                    title = "逐字時間軸 (Syllable)",
                    subtitle = "將 TTML span 時間軸映射為 LyricWord 卡拉 OK 掃光",
                    checked = styleConfig.lyriconWordByWord,
                    onCheckedChange = { onUpdateConfig(styleConfig.copy(lyriconWordByWord = it)) },
                    testTag = "switch_lyricon_syllable",
                )
            }
        }

        // Manifest & SDK Metadata Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = palette.activeStart, modifier = Modifier.size(18.dp))
                    Text("Provider 模組資訊", style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                InfoRow("SDK 套件", "io.github.proify.lyricon:provider:0.1.70")
                InfoRow(stringResource(R.string.about_package_label), "com.komiya.music")
                InfoRow("能力標籤", "\$syllable, \$translation, \$ruby")
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.activeStart.copy(alpha = 0.10f))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = palette.activeStart, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.lyricon_tip),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // About App Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.bodyLarge, color = palette.activeStart)
                Text(
                    stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Color.White)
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
        Text(value, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}
