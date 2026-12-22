package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.LibraryCatalog
import com.example.model.TrackItem
import com.example.parser.LyricFormatParser
import com.example.parser.TtmlTimeParser
import com.example.util.TrackActionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                text = "歌曲具體資訊",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Quality badge summary
                if (audioQuality != null) {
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
                        AudioQualityBadge(quality = audioQuality, compact = false)
                        Text(
                            text = audioQuality.detailLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                DetailSection("基本資訊") {
                    DetailInfoRow("歌名", track.title)
                    DetailInfoRow("藝術家", LibraryCatalog.normalizeArtistName(track.artist))
                    if (splitArtists.size > 1) {
                        DetailInfoRow("拆分藝術家", splitArtists.joinToString(" / "))
                    }
                    DetailInfoRow("專輯", LibraryCatalog.normalizeAlbumName(track.album))
                    DetailInfoRow("時長", TtmlTimeParser.formatTimestamp(track.durationMs))
                    DetailInfoRow("歌詞格式", lyricLabel)
                }

                DetailSection("音訊規格") {
                    DetailInfoRow(
                        "格式 / 編碼",
                        track.audioFormat.ifBlank { audioQuality?.codecLabel.orEmpty() }.ifBlank { "未知" },
                    )
                    DetailInfoRow(
                        "位元率",
                        if (track.bitrateKbps > 0) "${track.bitrateKbps} kbps" else "未知",
                    )
                    DetailInfoRow(
                        "取樣率",
                        if (track.sampleRateHz > 0) {
                            if (track.sampleRateHz >= 1_000_000) {
                                String.format(Locale.US, "%.2f MHz", track.sampleRateHz / 1_000_000.0)
                            } else {
                                String.format(Locale.US, "%.1f kHz", track.sampleRateHz / 1000.0)
                            }
                        } else "未知",
                    )
                    DetailInfoRow(
                        "位元深度",
                        if (track.bitDepth > 0) "${track.bitDepth} bit" else "未知",
                    )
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
