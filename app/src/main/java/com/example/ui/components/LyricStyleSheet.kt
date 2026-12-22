package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.LyricAlignment
import com.example.model.LyricPresetId
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.RubyPosition
import com.example.ui.theme.LocalIsDarkTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricStyleSheet(
    config: LyricStyleConfig,
    onUpdate: (LyricStyleConfig) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    resolvedPalette: LyricThemePalette? = null,
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = resolvedPalette ?: LyricStylePresets.byId(config.preset)
    val accent = if (isDark) palette.activeStart else MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val cardUnselectedBg = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.04f)
    val cardUnselectedBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.10f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = onSurface,
        modifier = Modifier.testTag("lyric_style_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("歌詞樣式調節", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "即時預覽動態歌詞、注音與光暈效果",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("reset_style_button"),
                ) {
                    Text("重置")
                }
            }

            // Color theme preset selector: featured dynamic cover-color card + 4 fixed presets
            Text("流光配色主題", style = MaterialTheme.typography.labelLarge)
            val dynamicPreset = LyricStylePresets.byId(LyricPresetId.COVER_DYNAMIC)
            val dynamicPreview = if (config.preset == LyricPresetId.COVER_DYNAMIC && resolvedPalette != null) {
                resolvedPalette
            } else {
                dynamicPreset
            }
            val dynamicSelected = config.preset == LyricPresetId.COVER_DYNAMIC
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (dynamicSelected) dynamicPreview.activeStart.copy(alpha = 0.14f)
                        else cardUnselectedBg
                    )
                    .border(
                        width = if (dynamicSelected) 1.5.dp else 1.dp,
                        color = if (dynamicSelected) dynamicPreview.activeStart else cardUnselectedBorder,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clickable { onUpdate(config.copy(preset = LyricPresetId.COVER_DYNAMIC)) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("preset_cover_dynamic"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(dynamicPreview.activeStart, dynamicPreview.activeEnd)
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (dynamicSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已選擇",
                            tint = Color(0xFF0A0D14),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "封面流光（自適應）",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (dynamicSelected) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "依封面取色並自動壓暗防晃眼，確保走字清晰可讀",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LyricStylePresets.all.filter { it.id != LyricPresetId.COVER_DYNAMIC }.forEach { preset ->
                    val selected = preset.id == config.preset
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) preset.activeStart.copy(alpha = 0.14f)
                                else cardUnselectedBg
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) preset.activeStart else cardUnselectedBorder,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { onUpdate(config.copy(preset = preset.id)) }
                            .padding(vertical = 10.dp)
                            .testTag("preset_${preset.id.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(preset.activeStart, preset.activeEnd))),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已選擇",
                                    tint = Color(0xFF0A0D14),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Text(
                            text = preset.labelZh,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            HorizontalDivider(color = dividerColor)

            // Font size slider (18 - 75 sp)
            StyleSliderRow(
                label = "主歌詞字級",
                valueLabel = "${config.fontSizeSp.roundToInt()} sp",
                value = config.fontSizeSp.coerceIn(18f, 75f),
                range = 18f..75f,
                accent = accent,
                onValueChange = { onUpdate(config.copy(fontSizeSp = it)) },
            )

            // Font weight slider (100 - 900)
            StyleSliderRow(
                label = "字體粗細",
                valueLabel = formatFontWeightLabel(config.fontWeight),
                value = config.fontWeight.coerceIn(100, 900).toFloat(),
                range = 100f..900f,
                steps = 7,
                accent = accent,
                onValueChange = {
                    val snapped = ((it / 100f).roundToInt() * 100).coerceIn(100, 900)
                    onUpdate(config.copy(fontWeight = snapped))
                },
            )

            // Ruby size ratio slider (25% - 100%)
            StyleSliderRow(
                label = "注音（Ruby）比例",
                valueLabel = "${(config.rubySizeRatio * 100).roundToInt()}%",
                value = config.rubySizeRatio.coerceIn(0.25f, 1.0f),
                range = 0.25f..1.0f,
                accent = accent,
                onValueChange = { onUpdate(config.copy(rubySizeRatio = it)) },
            )

            // Ruby spacing slider (0 - 35 dp)
            StyleSliderRow(
                label = "注音與原文間距",
                valueLabel = "${config.rubySpacingDp.roundToInt()} dp",
                value = config.rubySpacingDp.coerceIn(0f, 35f),
                range = 0f..35f,
                accent = accent,
                onValueChange = { onUpdate(config.copy(rubySpacingDp = it)) },
            )

            // Ruby position toggle (above / below)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("注音位置", style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlignmentChip(
                        label = "上方",
                        icon = Icons.Rounded.VerticalAlignTop,
                        selected = config.rubyPosition == RubyPosition.OVER,
                        accent = accent,
                        onClick = { onUpdate(config.copy(rubyPosition = RubyPosition.OVER)) },
                        testTag = "ruby_position_over",
                    )
                    AlignmentChip(
                        label = "下方",
                        icon = Icons.Rounded.VerticalAlignBottom,
                        selected = config.rubyPosition == RubyPosition.UNDER,
                        accent = accent,
                        onClick = { onUpdate(config.copy(rubyPosition = RubyPosition.UNDER)) },
                        testTag = "ruby_position_under",
                    )
                }
            }

            // Line spacing slider (0 - 75 dp)
            StyleSliderRow(
                label = "行距留白",
                valueLabel = "${config.lineSpacingDp.roundToInt()} dp",
                value = config.lineSpacingDp.coerceIn(0f, 75f),
                range = 0f..75f,
                accent = accent,
                onValueChange = { onUpdate(config.copy(lineSpacingDp = it)) },
            )

            // Glow intensity slider (0% - 200%)
            StyleSliderRow(
                label = "流光暈染強度",
                valueLabel = "${(config.glowIntensity * 100).roundToInt()}%",
                value = config.glowIntensity.coerceIn(0f, 2f),
                range = 0f..2f,
                accent = accent,
                onValueChange = { onUpdate(config.copy(glowIntensity = it)) },
            )

            // Alignment toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("歌詞對齊方式", style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlignmentChip(
                        label = "靠左",
                        icon = Icons.Rounded.FormatAlignLeft,
                        selected = config.alignment == LyricAlignment.START,
                        accent = accent,
                        onClick = { onUpdate(config.copy(alignment = LyricAlignment.START)) },
                    )
                    AlignmentChip(
                        label = "置中",
                        icon = Icons.Rounded.FormatAlignCenter,
                        selected = config.alignment == LyricAlignment.CENTER,
                        accent = accent,
                        onClick = { onUpdate(config.copy(alignment = LyricAlignment.CENTER)) },
                    )
                }
            }

            // Lyric time offset stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("時間軸微調偏移", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "${if (config.lyricOffsetMs >= 0) "+" else ""}${config.lyricOffsetMs} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdate(config.copy(lyricOffsetMs = (config.lyricOffsetMs - 100L).coerceAtLeast(-5000L))) },
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "歌詞延後 100ms")
                    }
                    IconButton(
                        onClick = { onUpdate(config.copy(lyricOffsetMs = (config.lyricOffsetMs + 100L).coerceAtMost(5000L))) },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "歌詞提前 100ms")
                    }
                }
            }

            HorizontalDivider(color = dividerColor)

            StyleSwitchRow("顯示 TTML 段落注釋", config.showSongPart) {
                onUpdate(config.copy(showSongPart = it))
            }
            StyleSwitchRow("顯示 TTML 注音（Ruby）", config.showRuby) {
                onUpdate(config.copy(showRuby = it))
            }
            StyleSwitchRow("顯示翻譯行", config.showTranslation) {
                onUpdate(config.copy(showTranslation = it))
            }
            StyleSwitchRow("顯示羅馬字 / 拼音副行", config.showRomanization) {
                onUpdate(config.copy(showRomanization = it))
            }
            StyleSwitchRow("逐字卡拉 OK 掃光動畫", config.karaokeSweepEnabled) {
                onUpdate(config.copy(karaokeSweepEnabled = it))
            }
            StyleSwitchRow("非當前行景深模糊", config.blurInactiveLines) {
                onUpdate(config.copy(blurInactiveLines = it))
            }
            StyleSwitchRow(
                label = "歌詞頁常亮顯示",
                checked = config.keepScreenOnOnLyrics,
                testTag = "switch_keep_screen_on_lyrics",
            ) {
                onUpdate(config.copy(keepScreenOnOnLyrics = it))
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun formatFontWeightLabel(weight: Int): String {
    val safe = weight.coerceIn(100, 900)
    val name = when (safe) {
        100 -> "Thin"
        200 -> "ExtraLight"
        300 -> "Light"
        400 -> "Regular"
        500 -> "Medium"
        600 -> "SemiBold"
        700 -> "Bold"
        800 -> "ExtraBold"
        900 -> "Black"
        else -> ""
    }
    return if (name.isNotEmpty()) "$safe · $name" else safe.toString()
}

@Composable
private fun StyleSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = if (isDark) Color.White else accent,
                activeTrackColor = accent,
                inactiveTrackColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f),
            ),
        )
    }
}

@Composable
private fun StyleSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AlignmentChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    val isDark = LocalIsDarkTheme.current
    val unselectedColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) accent.copy(alpha = 0.18f)
                else if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f)
            )
            .border(
                1.dp,
                if (selected) accent else if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) accent else unselectedColor, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (selected) accent else unselectedColor)
    }
}
