package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AudioQualityInfo
import com.example.model.LibraryCatalog
import com.example.model.ReplayGainCalculator
import com.example.model.ReplayGainInfo
import com.example.model.TrackItem
import com.example.parser.AudioQualityInspector
import com.example.parser.EmbeddedMediaMetadataExtractor
import com.example.parser.LyricFormatParser
import com.example.parser.TtmlTimeParser
import com.example.util.TrackActionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TrackDetailsDialog(
    track: TrackItem,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val audioQuality = rememberAudioQuality(track)
    val fileName = remember(track) { TrackActionHelper.resolveDisplayFileName(track) }
    val splitArtists = remember(track.artist, track.title) {
        LibraryCatalog.splitArtists(track.artist, track.title)
    }
    val lyricLabel = remember(track.ttmlXml) {
        if (track.ttmlXml.isNullOrBlank()) "無歌詞"
        else LyricFormatParser.detectFormatLabel(track.ttmlXml)
    }

    var qualityDetails by remember(track.id, track.audioUri) {
        mutableStateOf(
            AudioQualityInspector.AudioQualityDetails(
                info = audioQuality,
                containerOrFormat = track.audioFormat.ifBlank { audioQuality?.codecLabel },
                sampleRateHz = track.sampleRateHz.takeIf { it > 0 } ?: audioQuality?.sampleRateHz,
                bitrateKbps = track.bitrateKbps.takeIf { it > 0 } ?: audioQuality?.bitrateKbps,
                bitDepth = track.bitDepth.takeIf { it > 0 } ?: audioQuality?.bitDepth,
                channels = audioQuality?.channels,
                durationMs = track.durationMs,
                fileSizeBytes = track.fileSizeBytes,
            )
        )
    }
    var isLoadingQuality by remember(track.id, track.audioUri) { mutableStateOf(true) }
    var replayGain by remember(track.id, track.audioUri, track.replayGainDb, track.replayGainPeak) {
        mutableStateOf(ReplayGainInfo(track.replayGainDb, track.replayGainPeak))
    }
    var embeddedLyrics by remember(track.id, track.audioUri) { mutableStateOf<String?>(null) }
    var isLoadingEmbeddedLyrics by remember(track.id, track.audioUri) {
        mutableStateOf(!track.audioUri.isNullOrBlank())
    }
    var expandEmbeddedLyrics by remember(track.id, track.audioUri) { mutableStateOf(false) }

    LaunchedEffect(track.id, track.audioUri) {
        isLoadingQuality = true
        val resolvedDetails = withContext(Dispatchers.IO) {
            AudioQualityInspector.inspectDetailed(context, track, audioQuality)
        }
        qualityDetails = resolvedDetails
        if (track.replayGainDb == null && track.replayGainPeak == null && !track.audioUri.isNullOrBlank()) {
            val extractedGain = withContext(Dispatchers.IO) {
                EmbeddedMediaMetadataExtractor.extractReplayGain(context, Uri.parse(track.audioUri))
            }
            if (extractedGain.gainDb != null || extractedGain.peak != null) {
                replayGain = extractedGain
            }
        }
        isLoadingQuality = false
    }

    LaunchedEffect(track.id, track.audioUri) {
        val uriStr = track.audioUri?.takeIf { it.isNotBlank() }
        if (uriStr == null) {
            embeddedLyrics = null
            isLoadingEmbeddedLyrics = false
            return@LaunchedEffect
        }
        isLoadingEmbeddedLyrics = true
        val extracted = withContext(Dispatchers.IO) {
            EmbeddedMediaMetadataExtractor.extractEmbeddedLyrics(context, Uri.parse(uriStr))
        }
        embeddedLyrics = extracted
        isLoadingEmbeddedLyrics = false
    }

    val effectiveQuality = qualityDetails.info ?: audioQuality
    val formatLabel = buildString {
        val baseFormat = qualityDetails.containerOrFormat?.takeIf { it.isNotBlank() }
            ?: track.audioFormat.takeIf { it.isNotBlank() }
            ?: effectiveQuality?.codecLabel.orEmpty()
        append(baseFormat.ifBlank { "未知" })
        val mime = qualityDetails.mimeType?.takeIf { it.isNotBlank() }
        if (mime != null) {
            append(" ($mime)")
        }
    }
    val sampleRateLabel = qualityDetails.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
        "${AudioQualityInfo.formatSampleRate(hz)} (${String.format(Locale.US, "%,d Hz", hz)})"
    } ?: "未知"
    val bitrateLabel = qualityDetails.bitrateKbps?.takeIf { it > 0 }?.let { kbps ->
        String.format(Locale.US, "%,d kbps", kbps)
    } ?: "未知"
    val bitDepthLabel = qualityDetails.bitDepth?.takeIf { it > 0 }?.let { "$it bit" } ?: "未知"
    val channelLabel = qualityDetails.channels?.takeIf { it > 0 }?.let { ch ->
        AudioQualityInfo(
            codecLabel = effectiveQuality?.codecLabel.orEmpty(),
            tier = effectiveQuality?.tier ?: com.example.model.AudioQualityTier.STANDARD,
            channels = ch,
        ).channelLabel
    } ?: "未知"
    val embeddedLyricFormat = remember(embeddedLyrics) {
        embeddedLyrics?.takeIf { it.isNotBlank() }?.let { LyricFormatParser.detectFormatLabel(it) }
    }
    val embeddedLyricsPreviewLines = remember(embeddedLyrics, expandEmbeddedLyrics) {
        val text = embeddedLyrics.orEmpty()
        val lines = text.lines()
        if (expandEmbeddedLyrics || lines.size <= 10) text to false
        else lines.take(10).joinToString("\n") + "\n…" to true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = "歌曲詳細資訊",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Quality badge summary
                if (effectiveQuality != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AudioQualityBadge(quality = effectiveQuality, compact = false, track = track)
                        Text(
                            text = effectiveQuality.tierDisplayName,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (isLoadingQuality) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }

                DetailSection("基本資訊") {
                    DetailInfoRow("歌名", track.title)
                    DetailInfoRow("藝術家", LibraryCatalog.normalizeArtistName(track.artist))
                    if (splitArtists.size > 1) {
                        DetailInfoRow("拆分藝術家", splitArtists.joinToString(" / "))
                    }
                    if (track.albumArtist.isNotBlank()) {
                        DetailInfoRow("專輯藝術家", track.albumArtist)
                    }
                    DetailInfoRow("專輯", LibraryCatalog.normalizeAlbumName(track.album))
                    DetailInfoRow("時長", TtmlTimeParser.formatTimestamp(track.durationMs))
                    DetailInfoRow("目前歌詞格式", lyricLabel)
                }

                DetailSection("音質詳細資訊") {
                    if (effectiveQuality != null) {
                        DetailInfoRow("音質等級", effectiveQuality.tierDisplayName)
                    }
                    DetailInfoRow("格式 / 編碼", formatLabel)
                    DetailInfoRow("採樣率", sampleRateLabel)
                    DetailInfoRow("比特率", bitrateLabel)
                    DetailInfoRow("位元深度", bitDepthLabel)
                    DetailInfoRow("通道數", channelLabel)
                    DetailInfoRow(
                        "回放增益",
                        ReplayGainCalculator.formatDetailValue(replayGain.gainDb, replayGain.peak),
                    )
                    replayGain.peak?.takeIf { it.isFinite() && it > 0f }?.let { peak ->
                        DetailInfoRow("回放增益峰值", ReplayGainCalculator.formatPeak(peak))
                    }
                }

                DetailSection("內嵌歌詞") {
                    when {
                        isLoadingEmbeddedLyrics -> {
                            Text(
                                text = "正在讀取檔案內嵌歌詞…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        !embeddedLyrics.isNullOrBlank() -> {
                            val rawLyrics = embeddedLyrics!!
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "偵測格式：${embeddedLyricFormat ?: "純文字"}（${rawLyrics.lines().size} 行 · ${rawLyrics.length} 字元）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyToClipboard(context, "內嵌歌詞", rawLyrics)
                                        onCopied("已複製內嵌歌詞")
                                    },
                                    modifier = Modifier.testTag("copy_embedded_lyrics_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "複製內嵌歌詞",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = embeddedLyricsPreviewLines.first,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("embedded_lyrics_content"),
                                )
                            }
                            if (embeddedLyricsPreviewLines.second || (expandEmbeddedLyrics && rawLyrics.lines().size > 10)) {
                                TextButton(
                                    onClick = { expandEmbeddedLyrics = !expandEmbeddedLyrics },
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .testTag("toggle_embedded_lyrics_expand_button"),
                                ) {
                                    Text(if (expandEmbeddedLyrics) "收起" else "展開全部歌詞")
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = "檔案內無內嵌歌詞",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!track.ttmlXml.isNullOrBlank()) {
                                Text(
                                    text = "目前使用：$lyricLabel（外部或已匯入歌詞）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                }

                DetailSection("檔案資訊") {
                    CopyableInfoRow(
                        label = "檔案名稱",
                        value = fileName,
                        onCopy = {
                            copyToClipboard(context, "檔案名稱", fileName)
                            onCopied("已複製檔案名稱")
                        },
                    )
                    if (track.filePath.isNotBlank()) {
                        CopyableInfoRow(
                            label = "檔案路徑",
                            value = track.filePath,
                            onCopy = {
                                copyToClipboard(context, "檔案路徑", track.filePath)
                                onCopied("已複製檔案路徑")
                            },
                        )
                    }
                    DetailInfoRow("檔案大小", formatFileSize(track.fileSizeBytes))
                    if (!track.audioUri.isNullOrBlank()) {
                        CopyableInfoRow(
                            label = "來源 URI",
                            value = track.audioUri,
                            onCopy = {
                                copyToClipboard(context, "來源 URI", track.audioUri)
                                onCopied("已複製來源 URI")
                            },
                        )
                    }
                }

                DetailSection("時間紀錄") {
                    DetailInfoRow("建立時間", formatTimestampMs(track.createdAtMs))
                    DetailInfoRow("修改時間", formatTimestampMs(track.modifiedAtMs))
                    DetailInfoRow("匯入時間", formatTimestampMs(track.importedAtMs))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("track_details_close_button"),
            ) {
                Text("關閉")
            }
        },
        modifier = Modifier.testTag("track_details_dialog"),
    )
}

@Composable
private fun DetailSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                RoundedCornerShape(14.dp),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CopyableInfoRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "複製$label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "未知"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatTimestampMs(ms: Long): String {
    if (ms <= 0L) return "未知"
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(ms))
}
