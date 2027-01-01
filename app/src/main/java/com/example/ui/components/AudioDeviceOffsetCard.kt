package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioDeviceOffsetProfile
import com.example.model.AudioDeviceOffsetRules
import com.example.model.AudioOutputCategory
import com.example.model.AudioOutputDevice
import com.example.model.LyricVisualStyle
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalAppFontFamily
import kotlin.math.roundToInt

@Composable
fun AudioDeviceOffsetCard(
    activeDevice: AudioOutputDevice,
    connectedDevices: List<AudioOutputDevice>,
    savedProfiles: List<AudioDeviceOffsetProfile>,
    baseLyricOffsetMs: Long,
    accent: Color,
    cardBg: Color,
    cardBorder: Color,
    dividerColor: Color,
    onUpdateConnectedDeviceOffset: (AudioOutputDevice, Long) -> Unit,
    onUpdateSavedDeviceOffset: (AudioDeviceOffsetProfile, Long) -> Unit,
    onRemoveSavedDevice: (String) -> Unit,
    onRefreshDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val savedByKey = remember(savedProfiles) { savedProfiles.associateBy { it.key } }
    val activeOffsetMs = savedByKey[activeDevice.key]?.offsetMs ?: 0L
    val totalOffsetMs = AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(baseLyricOffsetMs, activeOffsetMs)

    val otherConnected = remember(connectedDevices, activeDevice.key) {
        connectedDevices.filter { it.key != activeDevice.key }
    }
    val connectedKeys = remember(connectedDevices, activeDevice.key) {
        buildSet {
            add(activeDevice.key)
            connectedDevices.forEach { add(it.key) }
        }
    }
    val disconnectedSaved = remember(savedProfiles, connectedKeys) {
        savedProfiles.filter { it.key !in connectedKeys }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .testTag("settings_audio_device_offset_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BluetoothAudio,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.settings_audio_device_offset_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRefreshDevices,
                modifier = Modifier.testTag("settings_audio_device_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.settings_audio_device_refresh_cd),
                    tint = onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_audio_device_offset_desc),
            style = MaterialTheme.typography.bodySmall,
            color = onSurfaceVariant,
        )

        // Currently active output route (Bluetooth headphones/speaker, wired, USB, or built-in speaker)
        DeviceOffsetItemRow(
            name = activeDevice.name,
            category = activeDevice.category,
            offsetMs = activeOffsetMs,
            isActive = true,
            subtitle = if (baseLyricOffsetMs != 0L || activeOffsetMs != 0L) {
                stringResource(
                    R.string.settings_audio_device_base_total_hint,
                    formatSignedOffsetMs(baseLyricOffsetMs),
                    formatSignedOffsetMs(totalOffsetMs),
                )
            } else {
                null
            },
            accent = accent,
            canDelete = false,
            testTagPrefix = "active_audio_device_",
            onUpdateOffset = { next -> onUpdateConnectedDeviceOffset(activeDevice, next) },
            onDelete = {},
        )

        if (otherConnected.isNotEmpty()) {
            HorizontalDivider(color = dividerColor)
            Text(
                text = stringResource(R.string.settings_audio_device_connected_section),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = onSurfaceVariant,
            )
            otherConnected.forEachIndexed { index, device ->
                DeviceOffsetItemRow(
                    name = device.name,
                    category = device.category,
                    offsetMs = savedByKey[device.key]?.offsetMs ?: 0L,
                    isActive = false,
                    subtitle = null,
                    accent = accent,
                    canDelete = false,
                    testTagPrefix = "connected_audio_device_${index}_",
                    onUpdateOffset = { next -> onUpdateConnectedDeviceOffset(device, next) },
                    onDelete = {},
                )
            }
        }

        if (disconnectedSaved.isNotEmpty()) {
            HorizontalDivider(color = dividerColor)
            Text(
                text = stringResource(R.string.settings_audio_device_saved_section),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = onSurfaceVariant,
            )
            disconnectedSaved.forEachIndexed { index, profile ->
                DeviceOffsetItemRow(
                    name = profile.name,
                    category = profile.category,
                    offsetMs = profile.offsetMs,
                    isActive = false,
                    subtitle = null,
                    accent = accent,
                    canDelete = true,
                    testTagPrefix = "saved_audio_device_${index}_",
                    onUpdateOffset = { next -> onUpdateSavedDeviceOffset(profile, next) },
                    onDelete = { onRemoveSavedDevice(profile.key) },
                )
            }
        }
    }
}

@Composable
private fun DeviceOffsetItemRow(
    name: String,
    category: AudioOutputCategory,
    offsetMs: Long,
    isActive: Boolean,
    subtitle: String?,
    accent: Color,
    canDelete: Boolean,
    testTagPrefix: String,
    onUpdateOffset: (Long) -> Unit,
    onDelete: () -> Unit,
) {
    var showInputDialog by remember { mutableStateOf(false) }
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    if (showInputDialog) {
        NumericInputDialog(
            title = name,
            initialText = offsetMs.toString(),
            minValue = LyricVisualStyle.MIN_OFFSET_MS.toFloat(),
            maxValue = LyricVisualStyle.MAX_OFFSET_MS.toFloat(),
            unit = "ms",
            isInteger = true,
            onDismiss = { showInputDialog = false },
            onConfirm = { entered ->
                val clamped = entered.roundToInt().toLong()
                    .coerceIn(LyricVisualStyle.MIN_OFFSET_MS, LyricVisualStyle.MAX_OFFSET_MS)
                onUpdateOffset(clamped)
                showInputDialog = false
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isActive) accent.copy(alpha = 0.08f) else Color.Transparent
            )
            .then(
                if (isActive) {
                    Modifier.border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accent.copy(alpha = 0.16f) else onSurface.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = category.icon(),
                    contentDescription = null,
                    tint = if (isActive) accent else onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_audio_device_active_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LocalAppFontFamily.current ?: JetBrainsMono,
                        ),
                        color = onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("${testTagPrefix}delete_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.settings_audio_device_delete_cd),
                        tint = onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ValueEditBadge(
                valueLabel = formatSignedOffsetMs(offsetMs),
                accent = accent,
                contentDescription = stringResource(R.string.style_manual_input_cd, name),
                testTag = "${testTagPrefix}offset_value_button",
                compact = true,
                onClick = { showInputDialog = true },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (offsetMs != 0L) {
                    IconButton(
                        onClick = { onUpdateOffset(0L) },
                        modifier = Modifier.testTag("${testTagPrefix}offset_reset_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.settings_audio_device_reset_cd),
                            tint = onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val next = (offsetMs - AudioDeviceOffsetRules.STEP_MS)
                            .coerceAtLeast(LyricVisualStyle.MIN_OFFSET_MS)
                        onUpdateOffset(next)
                    },
                    modifier = Modifier.testTag("${testTagPrefix}offset_minus_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.style_offset_minus_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = {
                        val next = (offsetMs + AudioDeviceOffsetRules.STEP_MS)
                            .coerceAtMost(LyricVisualStyle.MAX_OFFSET_MS)
                        onUpdateOffset(next)
                    },
                    modifier = Modifier.testTag("${testTagPrefix}offset_plus_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.style_offset_plus_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Quick step chips for fast coarse adjustment alongside 1 ms fine steppers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val quickSteps = listOf(
                -AudioDeviceOffsetRules.COARSE_STEP_MS,
                -AudioDeviceOffsetRules.MEDIUM_STEP_MS,
                AudioDeviceOffsetRules.MEDIUM_STEP_MS,
                AudioDeviceOffsetRules.COARSE_STEP_MS,
            )
            quickSteps.forEach { delta ->
                val label = if (delta > 0L) "+$delta" else "$delta"
                val tagSuffix = if (delta > 0L) "plus_$delta" else "minus_${-delta}"
                Surface(
                    onClick = {
                        val next = AudioDeviceOffsetRules.clampOffsetMs(offsetMs + delta)
                        onUpdateOffset(next)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = onSurface.copy(alpha = 0.06f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}offset_quick_${tagSuffix}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = LocalAppFontFamily.current ?: JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun AudioOutputCategory.icon(): ImageVector = when (this) {
    AudioOutputCategory.BLUETOOTH_HEADSET -> Icons.Rounded.HeadsetMic
    AudioOutputCategory.BLUETOOTH_SPEAKER -> Icons.Rounded.Speaker
    AudioOutputCategory.BLUETOOTH_GENERIC -> Icons.Rounded.BluetoothAudio
    AudioOutputCategory.WIRED_HEADSET -> Icons.Rounded.Headphones
    AudioOutputCategory.USB_AUDIO -> Icons.Rounded.Usb
    AudioOutputCategory.HDMI_AUX -> Icons.Rounded.Tv
    AudioOutputCategory.SPEAKER -> Icons.Rounded.Speaker
    AudioOutputCategory.OTHER -> Icons.Rounded.BluetoothAudio
}

internal fun formatSignedOffsetMs(offsetMs: Long): String {
    return if (offsetMs > 0L) "+$offsetMs ms" else "$offsetMs ms"
}
