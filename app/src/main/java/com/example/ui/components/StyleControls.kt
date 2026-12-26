package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LyricPresetId
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.ui.theme.LocalIsDarkTheme
import kotlin.math.roundToInt

/**
 * Configuration describing how a slider's underlying value maps to the number the user types
 * in the manual-entry dialog (for example, 0.44f -> 44% or 26f -> 26 sp).
 */
internal data class NumericInputSpec(
    val displayValue: String,
    val minDisplay: Float,
    val maxDisplay: Float,
    val unit: String,
    val isInteger: Boolean = true,
    val stepSnap: Int? = null,
    val parseAndApply: (Float) -> Float,
)

@Composable
internal fun PresetSelectorSection(
    selectedPreset: LyricPresetId,
    resolvedDynamicPalette: LyricThemePalette?,
    testTagPrefix: String,
    onSelectPreset: (LyricPresetId) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val cardUnselectedBg = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.04f)
    val cardUnselectedBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.10f)

    Text(stringResource(R.string.style_preset_title), style = MaterialTheme.typography.labelLarge)
    val dynamicPreset = LyricStylePresets.byId(LyricPresetId.COVER_DYNAMIC)
    val dynamicPreview = if (selectedPreset == LyricPresetId.COVER_DYNAMIC && resolvedDynamicPalette != null) {
        resolvedDynamicPalette
    } else {
        dynamicPreset
    }
    val dynamicSelected = selectedPreset == LyricPresetId.COVER_DYNAMIC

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
            .clickable { onSelectPreset(LyricPresetId.COVER_DYNAMIC) }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("${testTagPrefix}preset_cover_dynamic"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(dynamicPreview.activeStart, dynamicPreview.activeEnd))),
            contentAlignment = Alignment.Center,
        ) {
            if (dynamicSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.common_selected),
                    tint = Color(0xFF0A0D14),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.style_preset_cover_dynamic),
                style = MaterialTheme.typography.titleSmall,
                color = if (dynamicSelected) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.style_preset_cover_dynamic_desc),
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
            val selected = preset.id == selectedPreset
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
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
                    .clickable { onSelectPreset(preset.id) }
                    .padding(vertical = 10.dp)
                    .testTag("${testTagPrefix}preset_${preset.id.name.lowercase()}"),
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
                            contentDescription = stringResource(R.string.common_selected),
                            tint = Color(0xFF0A0D14),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(preset.labelRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun StyleSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    inputSpec: NumericInputSpec,
    steps: Int = 0,
    testTag: String? = null,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
) {
    val isDark = LocalIsDarkTheme.current
    var isDragging by remember { mutableStateOf(false) }
    var draftValue by remember { mutableFloatStateOf(value) }
    var showInputDialog by remember { mutableStateOf(false) }

    LaunchedEffect(value, isDragging) {
        if (!isDragging) {
            draftValue = value
        }
    }

    if (showInputDialog) {
        NumericInputDialog(
            title = label,
            initialText = inputSpec.displayValue,
            minValue = inputSpec.minDisplay,
            maxValue = inputSpec.maxDisplay,
            unit = inputSpec.unit,
            isInteger = inputSpec.isInteger,
            stepSnap = inputSpec.stepSnap,
            onDismiss = { showInputDialog = false },
            onConfirm = { enteredDisplay ->
                val rawValue = inputSpec.parseAndApply(enteredDisplay).coerceIn(range)
                draftValue = rawValue
                onValueChange(rawValue)
                onValueChangeFinished()
                showInputDialog = false
            },
        )
    }

    Column(modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            ValueEditBadge(
                valueLabel = valueLabel,
                accent = accent,
                contentDescription = stringResource(R.string.style_manual_input_cd, label),
                testTag = testTag?.let { "${it}_value_button" },
                onClick = { showInputDialog = true },
            )
        }
        Slider(
            value = draftValue.coerceIn(range),
            onValueChange = { next ->
                isDragging = true
                draftValue = next
                onValueChange(next)
            },
            onValueChangeFinished = {
                isDragging = false
                onValueChangeFinished()
            },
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
internal fun StyleOffsetRow(
    offsetMs: Long,
    minOffsetMs: Long,
    maxOffsetMs: Long,
    accent: Color,
    testTagPrefix: String,
    onUpdateOffset: (Long) -> Unit,
    onCommit: () -> Unit,
) {
    var showInputDialog by remember { mutableStateOf(false) }

    if (showInputDialog) {
        NumericInputDialog(
            title = stringResource(R.string.style_offset_title),
            initialText = offsetMs.toString(),
            minValue = minOffsetMs.toFloat(),
            maxValue = maxOffsetMs.toFloat(),
            unit = "ms",
            isInteger = true,
            onDismiss = { showInputDialog = false },
            onConfirm = { entered ->
                onUpdateOffset(entered.roundToInt().toLong().coerceIn(minOffsetMs, maxOffsetMs))
                onCommit()
                showInputDialog = false
            },
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.style_offset_title), style = MaterialTheme.typography.bodyLarge)
            ValueEditBadge(
                valueLabel = "${if (offsetMs >= 0) "+" else ""}$offsetMs ms",
                accent = accent,
                contentDescription = stringResource(R.string.style_manual_input_cd, stringResource(R.string.style_offset_title)),
                testTag = "${testTagPrefix}offset_value_button",
                onClick = { showInputDialog = true },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    onUpdateOffset((offsetMs - 100L).coerceAtLeast(minOffsetMs))
                    onCommit()
                },
                modifier = Modifier.testTag("${testTagPrefix}offset_minus_button"),
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.style_offset_minus_cd))
            }
            IconButton(
                onClick = {
                    onUpdateOffset((offsetMs + 100L).coerceAtMost(maxOffsetMs))
                    onCommit()
                },
                modifier = Modifier.testTag("${testTagPrefix}offset_plus_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.style_offset_plus_cd))
            }
        }
    }
}

@Composable
internal fun ValueEditBadge(
    valueLabel: String,
    accent: Color,
    contentDescription: String,
    testTag: String?,
    enabled: Boolean = true,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(if (compact) Modifier.widthIn(min = 48.dp) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = if (compact) 6.dp else 8.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = if (enabled) 0.12f else 0.06f))
                .border(1.dp, accent.copy(alpha = if (enabled) 0.28f else 0.14f), RoundedCornerShape(8.dp))
                .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 3.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
        ) {
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) accent else accent.copy(alpha = 0.55f),
            )
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = contentDescription,
                tint = accent.copy(alpha = if (enabled) 0.85f else 0.45f),
                modifier = Modifier.size(if (compact) 11.dp else 12.dp),
            )
        }
    }
}

@Composable
internal fun NumericInputDialog(
    title: String,
    initialText: String,
    minValue: Float,
    maxValue: Float,
    unit: String,
    isInteger: Boolean,
    stepSnap: Int? = null,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val allowsNegative = minValue < 0f
    val minText = formatBound(minValue, isInteger)
    val maxText = formatBound(maxValue, isInteger)
    val invalidNumberMsg = stringResource(R.string.style_input_invalid_number)
    val outOfRangeMsg = stringResource(R.string.style_input_out_of_range, minText, maxText)
    val rangeHint = stringResource(R.string.style_input_range_hint, minText, maxText)
    val stepHint = if (stepSnap != null && stepSnap > 0) stringResource(R.string.style_input_step_hint, stepSnap) else ""

    fun attemptConfirm() {
        val cleaned = text.trim().replace("＋", "+").replace("－", "-").removePrefix("+")
        val parsed = cleaned.toFloatOrNull()
        if (parsed == null || !parsed.isFinite()) {
            errorMessage = invalidNumberMsg
            return
        }
        val normalized = when {
            stepSnap != null && stepSnap > 0 -> ((parsed / stepSnap).roundToInt() * stepSnap).toFloat()
            isInteger -> parsed.roundToInt().toFloat()
            else -> parsed
        }
        if (normalized < minValue || normalized > maxValue) {
            errorMessage = outOfRangeMsg
            return
        }
        onConfirm(normalized)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = buildString {
                        append(rangeHint)
                        if (unit.isNotBlank()) append(" $unit")
                        if (stepHint.isNotEmpty()) append(stepHint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { next ->
                            text = next
                            errorMessage = null
                        },
                        singleLine = true,
                        isError = errorMessage != null,
                        suffix = if (unit.isNotBlank()) {
                            { Text(unit, style = MaterialTheme.typography.labelMedium) }
                        } else null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (isInteger) KeyboardType.Number else KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { attemptConfirm() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("numeric_input_field"),
                    )
                    if (allowsNegative) {
                        TextButton(
                            onClick = {
                                val trimmed = text.trim()
                                text = when {
                                    trimmed.startsWith("-") -> trimmed.removePrefix("-")
                                    trimmed.startsWith("+") -> "-${trimmed.removePrefix("+")}"
                                    else -> "-$trimmed"
                                }
                                errorMessage = null
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("numeric_input_toggle_sign"),
                        ) {
                            Text("±", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = ::attemptConfirm,
                modifier = Modifier.testTag("numeric_input_confirm_button"),
            ) {
                Text(stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("numeric_input_cancel_button"),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

private fun formatBound(value: Float, isInteger: Boolean): String {
    return if (isInteger || value == value.roundToInt().toFloat()) {
        value.roundToInt().toString()
    } else {
        value.toString()
    }
}

internal fun formatFontWeightLabel(weight: Int): String {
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
internal fun StyleSwitchRow(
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun AlignmentChip(
    label: String,
    icon: ImageVector,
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
