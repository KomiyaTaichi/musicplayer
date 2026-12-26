package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.TtmlParseResult
import com.example.parser.LyricFormatParser
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.SoftCoral

/**
 * Interactive Lyrics Inspector & Live Editor.
 * Auto-detects and parses TTML/TTML2, Enhanced word-by-word LRC, word-by-word LRC,
 * line-by-line LRC, and plain text in real time via [LyricFormatParser].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TtmlInspectorDialog(
    trackTitle: String,
    initialXml: String,
    onPickTtmlFile: () -> Unit,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var xmlText by remember(initialXml) { mutableStateOf(initialXml) }
    val detectedFormat = remember(xmlText, context) {
        if (xmlText.isBlank()) "" else LyricFormatParser.detectFormatLabel(context, xmlText)
    }
    val liveResult = remember(xmlText) {
        if (xmlText.isBlank()) null else LyricFormatParser.parse(xmlText)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.ttml_inspector_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = trackTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        onClick = onPickTtmlFile,
                        modifier = Modifier.testTag("dialog_pick_ttml_file"),
                    ) {
                        Text(stringResource(R.string.ttml_inspector_pick_file))
                    }
                }

                // Live parser diagnostics badges
                when (liveResult) {
                    is TtmlParseResult.Success -> {
                        val doc = liveResult.document
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (detectedFormat.isNotEmpty()) {
                                DiagnosticChip(detectedFormat, MaterialTheme.colorScheme.primary)
                            }
                            DiagnosticChip(stringResource(R.string.ttml_inspector_lines_count, doc.lines.size), MintEmerald)
                            if (doc.totalRubyAnnotations > 0) {
                                DiagnosticChip(stringResource(R.string.ttml_inspector_ruby_count, doc.totalRubyAnnotations), MaterialTheme.colorScheme.primary)
                            }
                            if (doc.hasWordTiming) {
                                DiagnosticChip(stringResource(R.string.ttml_inspector_word_timing), MaterialTheme.colorScheme.secondary)
                            }
                            if (doc.hasTranslations) {
                                DiagnosticChip(stringResource(R.string.ttml_inspector_has_translation), MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                    is TtmlParseResult.Error -> {
                        Text(
                            text = LyricFormatParser.localizedErrorMessage(context, liveResult.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftCoral,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(SoftCoral.copy(alpha = 0.14f))
                                .padding(10.dp),
                        )
                    }
                    null -> Unit
                }

                OutlinedTextField(
                    value = xmlText,
                    onValueChange = { xmlText = it },
                    label = { Text(stringResource(R.string.ttml_inspector_input_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp, max = 320.dp)
                        .testTag("ttml_xml_input"),
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    Spacer(modifier = Modifier.padding(6.dp))
                    Button(
                        onClick = { onApply(xmlText) },
                        enabled = liveResult is TtmlParseResult.Success,
                        modifier = Modifier.testTag("apply_ttml_button"),
                    ) {
                        Text(stringResource(R.string.ttml_inspector_apply))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticChip(label: String, color: Color) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
