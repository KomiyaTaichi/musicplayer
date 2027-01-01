package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioOutputFormatter
import com.example.model.AudioOutputMode
import com.example.model.AudioOutputRuntimeStatus
import com.example.model.AudioOutputTelemetry
import com.example.model.ReplayGainCalculator
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalAppFontFamily
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.WarmAmber

@Composable
fun AudioOutputModeCard(
    selectedMode: AudioOutputMode,
    telemetry: AudioOutputTelemetry,
    accent: Color,
    cardBg: Color,
    cardBorder: Color,
    dividerColor: Color,
    onSelectMode: (AudioOutputMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val statusColor = when (telemetry.runtimeStatus) {
        AudioOutputRuntimeStatus.USB_BIT_PERFECT_ACTIVE,
        AudioOutputRuntimeStatus.FLOAT_PRECISION,
        -> MintEmerald
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_API_LEGACY,
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_UNSUPPORTED,
        AudioOutputRuntimeStatus.USB_WAITING_DEVICE,
        -> WarmAmber
        AudioOutputRuntimeStatus.STANDARD_PCM -> onSurfaceVariant
    }

    val statusBadgeText = when (telemetry.runtimeStatus) {
        AudioOutputRuntimeStatus.STANDARD_PCM -> stringResource(R.string.audio_output_status_standard)
        AudioOutputRuntimeStatus.FLOAT_PRECISION -> stringResource(R.string.audio_output_status_float)
        AudioOutputRuntimeStatus.USB_BIT_PERFECT_ACTIVE -> stringResource(R.string.audio_output_status_usb_bit_perfect)
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_API_LEGACY -> stringResource(R.string.audio_output_status_usb_float_legacy)
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_UNSUPPORTED -> stringResource(R.string.audio_output_status_usb_float_fallback)
        AudioOutputRuntimeStatus.USB_WAITING_DEVICE -> stringResource(R.string.audio_output_status_usb_waiting)
    }

    val statusDetailText = when (telemetry.runtimeStatus) {
        AudioOutputRuntimeStatus.USB_BIT_PERFECT_ACTIVE -> stringResource(R.string.audio_output_detail_usb_bit_perfect)
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_API_LEGACY -> stringResource(R.string.audio_output_detail_usb_float_legacy)
        AudioOutputRuntimeStatus.USB_FLOAT_FALLBACK_UNSUPPORTED -> stringResource(R.string.audio_output_detail_usb_float_fallback)
        AudioOutputRuntimeStatus.USB_WAITING_DEVICE -> stringResource(R.string.audio_output_detail_usb_waiting)
        AudioOutputRuntimeStatus.FLOAT_PRECISION -> stringResource(R.string.audio_output_detail_float)
        AudioOutputRuntimeStatus.STANDARD_PCM -> stringResource(R.string.audio_output_detail_standard)
    }

    val inputSummary = remember(telemetry.inputSampleRateHz, telemetry.inputChannelCount, telemetry.inputPcmEncoding) {
        AudioOutputFormatter.formatStreamSummary(
            sampleRateHz = telemetry.inputSampleRateHz,
            channelCount = telemetry.inputChannelCount,
            encoding = telemetry.inputPcmEncoding,
        )
    }
    val outputSummary = remember(telemetry.outputSampleRateHz, telemetry.outputChannelCount, telemetry.outputEncoding) {
        AudioOutputFormatter.formatStreamSummary(
            sampleRateHz = telemetry.outputSampleRateHz,
            channelCount = telemetry.outputChannelCount,
            encoding = telemetry.outputEncoding,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .testTag("settings_audio_output_mode_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.settings_audio_output_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusColor.copy(alpha = 0.14f),
            ) {
                Text(
                    text = statusBadgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = statusColor,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        // Real-time output pipeline summary block
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(statusColor.copy(alpha = 0.08f))
                .border(1.dp, statusColor.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = statusDetailText,
                style = MaterialTheme.typography.bodySmall,
                color = onSurface,
            )
            if (telemetry.usbConnected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.audio_output_usb_detected,
                            telemetry.usbDeviceName ?: stringResource(R.string.audio_device_usb_audio),
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (inputSummary != null || outputSummary != null) {
                val pipelineText = when {
                    inputSummary != null && outputSummary != null -> "$inputSummary  →  $outputSummary"
                    outputSummary != null -> stringResource(R.string.audio_output_stream_out, outputSummary)
                    else -> stringResource(R.string.audio_output_stream_in, inputSummary.orEmpty())
                }
                Text(
                    text = pipelineText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = LocalAppFontFamily.current ?: JetBrainsMono,
                    ),
                    color = onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (telemetry.replayGainBypassedForBitPerfect) {
                Text(
                    text = stringResource(R.string.audio_output_rg_bypassed_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmAmber,
                )
            } else if (telemetry.replayGainActive) {
                Text(
                    text = stringResource(
                        R.string.audio_output_rg_float_active_hint,
                        ReplayGainCalculator.formatGainDb(telemetry.effectiveReplayGainDb),
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = LocalAppFontFamily.current ?: JetBrainsMono,
                    ),
                    color = onSurfaceVariant,
                )
            }
        }

        HorizontalDivider(color = dividerColor)

        val options = listOf(
            Triple(
                AudioOutputMode.HIGH_PRECISION_FLOAT,
                R.string.audio_output_mode_float_title,
                R.string.audio_output_mode_float_desc,
            ),
            Triple(
                AudioOutputMode.USB_DAC_BIT_PERFECT,
                R.string.audio_output_mode_usb_title,
                R.string.audio_output_mode_usb_desc,
            ),
            Triple(
                AudioOutputMode.STANDARD,
                R.string.audio_output_mode_standard_title,
                R.string.audio_output_mode_standard_desc,
            ),
        )

        options.forEach { (mode, titleRes, descRes) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("audio_output_option_${mode.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(
                    selected = selectedMode == mode,
                    onClick = { onSelectMode(mode) },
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
                        color = onSurfaceVariant,
                    )
                }
            }
        }
    }
}
