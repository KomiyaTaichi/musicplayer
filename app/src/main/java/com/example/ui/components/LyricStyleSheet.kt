package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LyricAlignment
import com.example.model.LyricStyleConfig
import com.example.model.LyricStylePresets
import com.example.model.LyricThemePalette
import com.example.model.LyricVisualStyle
import com.example.model.RubyPosition
import com.example.ui.theme.LocalIsDarkTheme
import kotlin.math.roundToInt

private enum class StyleSheetTab {
    FULL_LYRICS,
    MINI_LYRICS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricStyleSheet(
    config: LyricStyleConfig,
    onUpdate: (LyricStyleConfig) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    resolvedPalette: LyricThemePalette? = null,
    miniResolvedPalette: LyricThemePalette? = null,
    initialMiniTab: Boolean = false,
    showMiniLyricsSettings: Boolean = true,
    onCommitStyle: () -> Unit = {},
    visible: Boolean = true,
    activeDeviceName: String? = null,
    activeDeviceOffsetMs: Long = 0L,
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember {
        mutableStateOf(
            if (showMiniLyricsSettings && initialMiniTab) StyleSheetTab.MINI_LYRICS else StyleSheetTab.FULL_LYRICS
        )
    }
    LaunchedEffect(visible) {
        if (visible) {
            activeTab = if (showMiniLyricsSettings && initialMiniTab) {
                StyleSheetTab.MINI_LYRICS
            } else {
                StyleSheetTab.FULL_LYRICS
            }
        }
    }
    val effectiveTab = if (showMiniLyricsSettings) activeTab else StyleSheetTab.FULL_LYRICS

    val activePalette = when (effectiveTab) {
        StyleSheetTab.FULL_LYRICS -> resolvedPalette ?: LyricStylePresets.byId(config.preset)
        StyleSheetTab.MINI_LYRICS -> {
            if (config.miniFollowFullStyle) {
                resolvedPalette ?: LyricStylePresets.byId(config.preset)
            } else {
                miniResolvedPalette ?: LyricStylePresets.byId(config.miniStyle.preset)
            }
        }
    }
    val accent = if (isDark) activePalette.activeStart else MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)

    val sheetBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = if (showMiniLyricsSettings) 0.dp else 18.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.style_sheet_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.style_sheet_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        if (effectiveTab == StyleSheetTab.MINI_LYRICS) {
                            onUpdate(
                                config.copy(
                                    miniFollowFullStyle = true,
                                    miniStyle = LyricVisualStyle.defaultMini(),
                                )
                            )
                            onCommitStyle()
                        } else {
                            onReset()
                        }
                    },
                    modifier = Modifier.testTag("reset_style_button"),
                ) {
                    Text(
                        if (effectiveTab == StyleSheetTab.MINI_LYRICS) {
                            stringResource(R.string.style_reset_mini)
                        } else {
                            stringResource(R.string.style_reset)
                        }
                    )
                }
            }

            // Segmented tab selector: hidden in landscape/expanded mode where no mini lyrics exist
            if (showMiniLyricsSettings) {
                StyleTabSelector(
                    activeTab = effectiveTab,
                    accent = accent,
                    onSelectTab = { activeTab = it },
                )
            }

            when (effectiveTab) {
                StyleSheetTab.FULL_LYRICS -> {
                    LyricVisualStyleEditor(
                        style = config.extractFullVisualStyle(),
                        minFontSizeSp = LyricVisualStyle.MIN_FONT_SIZE_SP,
                        accent = accent,
                        dividerColor = dividerColor,
                        resolvedDynamicPalette = resolvedPalette,
                        testTagPrefix = "full_",
                        positionHint = stringResource(R.string.style_pos_hint_full),
                        activeDeviceName = activeDeviceName,
                        activeDeviceOffsetMs = activeDeviceOffsetMs,
                        onUpdateStyle = { updated ->
                            onUpdate(config.withFullVisualStyle(updated))
                        },
                        onCommitStyle = onCommitStyle,
                    )

                    HorizontalDivider(color = dividerColor)

                    StyleSwitchRow(
                        label = stringResource(R.string.style_keep_screen_on),
                        checked = config.keepScreenOnOnLyrics,
                        testTag = "switch_keep_screen_on_lyrics",
                    ) {
                        onUpdate(config.copy(keepScreenOnOnLyrics = it))
                        onCommitStyle()
                    }
                    StyleSwitchRow(
                        label = stringResource(R.string.style_play_btn_solid),
                        checked = config.playButtonSolidColor,
                        testTag = "switch_play_button_solid_color",
                    ) {
                        onUpdate(config.copy(playButtonSolidColor = it))
                        onCommitStyle()
                    }
                    StyleSwitchRow(
                        label = stringResource(R.string.style_load_original_cover),
                        checked = config.loadOriginalCover,
                        testTag = "switch_load_original_cover",
                    ) {
                        onUpdate(config.copy(loadOriginalCover = it))
                        onCommitStyle()
                    }
                }

                StyleSheetTab.MINI_LYRICS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.04f)
                                else Color.Black.copy(alpha = 0.03f)
                            )
                            .border(
                                1.dp,
                                if (config.miniFollowFullStyle) accent.copy(alpha = 0.45f) else dividerColor,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        StyleSwitchRow(
                            label = stringResource(R.string.style_mini_follow_full),
                            checked = config.miniFollowFullStyle,
                            testTag = "switch_mini_follow_full_style",
                        ) { follow ->
                            onUpdate(config.copy(miniFollowFullStyle = follow))
                            onCommitStyle()
                        }
                        Text(
                            text = if (config.miniFollowFullStyle) {
                                stringResource(R.string.style_mini_follow_full_on_desc)
                            } else {
                                stringResource(R.string.style_mini_follow_full_off_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }

                    AnimatedVisibility(
                        visible = !config.miniFollowFullStyle,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdate(config.copy(miniStyle = config.extractFullVisualStyle()))
                                    onCommitStyle()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_full_style_to_mini_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.style_copy_full_to_mini))
                            }

                            LyricVisualStyleEditor(
                                style = config.miniStyle,
                                minFontSizeSp = LyricVisualStyle.MIN_MINI_FONT_SIZE_SP,
                                accent = accent,
                                dividerColor = dividerColor,
                                resolvedDynamicPalette = miniResolvedPalette,
                                testTagPrefix = "mini_",
                                positionHint = stringResource(R.string.style_pos_hint_mini),
                                activeDeviceName = activeDeviceName,
                                activeDeviceOffsetMs = activeDeviceOffsetMs,
                                onUpdateStyle = { updated ->
                                    onUpdate(config.copy(miniStyle = updated))
                                },
                                onCommitStyle = onCommitStyle,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showMiniLyricsSettings) {
        if (visible) {
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = onSurface,
            ) {
                sheetBody()
            }
        }
    } else {
        if (visible) {
            BackHandler(onBack = onDismiss)
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val panelWidth = minOf(maxWidth * 0.56f, 640.dp * (2f / 3f))
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                )
            }
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    initialOffsetX = { -it },
                ) + scaleIn(
                    initialScale = 0.96f,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    targetOffsetX = { -it },
                ) + scaleOut(
                    targetScale = 0.96f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ) + fadeOut(animationSpec = tween(durationMillis = 160)),
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.94f else 0.96f),
                    contentColor = onSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                    ),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .width(panelWidth)
                        .fillMaxHeight(0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .testTag("lyric_style_sheet"),
                ) {
                    sheetBody()
                }
            }
        }
    }
}

@Composable
private fun StyleTabSelector(
    activeTab: StyleSheetTab,
    accent: Color,
    onSelectTab: (StyleSheetTab) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    val containerBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(containerBg)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StyleTabChip(
            label = stringResource(R.string.style_tab_full),
            selected = activeTab == StyleSheetTab.FULL_LYRICS,
            accent = accent,
            testTag = "style_tab_full_lyrics",
            onClick = { onSelectTab(StyleSheetTab.FULL_LYRICS) },
            modifier = Modifier.weight(1f),
        )
        StyleTabChip(
            label = stringResource(R.string.style_tab_mini),
            selected = activeTab == StyleSheetTab.MINI_LYRICS,
            accent = accent,
            testTag = "style_tab_mini_lyrics",
            onClick = { onSelectTab(StyleSheetTab.MINI_LYRICS) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StyleTabChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) {
                    if (isDark) accent.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surface
                } else {
                    Color.Transparent
                }
            )
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) accent.copy(alpha = 0.55f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LyricVisualStyleEditor(
    style: LyricVisualStyle,
    minFontSizeSp: Float,
    accent: Color,
    dividerColor: Color,
    resolvedDynamicPalette: LyricThemePalette?,
    testTagPrefix: String,
    positionHint: String,
    activeDeviceName: String? = null,
    activeDeviceOffsetMs: Long = 0L,
    onUpdateStyle: (LyricVisualStyle) -> Unit,
    onCommitStyle: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PresetSelectorSection(
            selectedPreset = style.preset,
            resolvedDynamicPalette = resolvedDynamicPalette,
            testTagPrefix = testTagPrefix,
            onSelectPreset = { preset ->
                onUpdateStyle(style.copy(preset = preset))
                onCommitStyle()
            },
        )

        HorizontalDivider(color = dividerColor)

        // Active line vertical position slider (5% - 75%)
        val posPercent = (style.activeLinePositionFraction * 100f).roundToInt()
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StyleSliderRow(
                label = stringResource(R.string.style_active_line_pos),
                valueLabel = "$posPercent%",
                value = style.activeLinePositionFraction.coerceIn(
                    LyricVisualStyle.MIN_ACTIVE_LINE_POS,
                    LyricVisualStyle.MAX_ACTIVE_LINE_POS,
                ),
                range = LyricVisualStyle.MIN_ACTIVE_LINE_POS..LyricVisualStyle.MAX_ACTIVE_LINE_POS,
                accent = accent,
                testTag = "${testTagPrefix}slider_active_line_pos",
                inputSpec = NumericInputSpec(
                    displayValue = posPercent.toString(),
                    minDisplay = (LyricVisualStyle.MIN_ACTIVE_LINE_POS * 100f).roundToInt().toFloat(),
                    maxDisplay = (LyricVisualStyle.MAX_ACTIVE_LINE_POS * 100f).roundToInt().toFloat(),
                    unit = "%",
                    isInteger = true,
                    parseAndApply = { it / 100f },
                ),
                onValueChange = { onUpdateStyle(style.copy(activeLinePositionFraction = it)) },
                onValueChangeFinished = onCommitStyle,
            )
            Text(
                text = positionHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Font size slider
        val fontSizeInt = style.fontSizeSp.roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_font_size),
            valueLabel = "$fontSizeInt sp",
            value = style.fontSizeSp.coerceIn(minFontSizeSp, LyricVisualStyle.MAX_FONT_SIZE_SP),
            range = minFontSizeSp..LyricVisualStyle.MAX_FONT_SIZE_SP,
            accent = accent,
            testTag = "${testTagPrefix}slider_font_size",
            inputSpec = NumericInputSpec(
                displayValue = fontSizeInt.toString(),
                minDisplay = minFontSizeSp,
                maxDisplay = LyricVisualStyle.MAX_FONT_SIZE_SP,
                unit = "sp",
                isInteger = true,
                parseAndApply = { it },
            ),
            onValueChange = { onUpdateStyle(style.copy(fontSizeSp = it)) },
            onValueChangeFinished = onCommitStyle,
        )

        // Translation font size slider (range follows main lyric font size)
        val translationFontSizeInt = style.translationFontSizeSp
            .coerceIn(minFontSizeSp, LyricVisualStyle.MAX_FONT_SIZE_SP)
            .roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_translation_font_size),
            valueLabel = "$translationFontSizeInt sp",
            value = style.translationFontSizeSp.coerceIn(minFontSizeSp, LyricVisualStyle.MAX_FONT_SIZE_SP),
            range = minFontSizeSp..LyricVisualStyle.MAX_FONT_SIZE_SP,
            accent = accent,
            testTag = "${testTagPrefix}slider_translation_font_size",
            inputSpec = NumericInputSpec(
                displayValue = translationFontSizeInt.toString(),
                minDisplay = minFontSizeSp,
                maxDisplay = LyricVisualStyle.MAX_FONT_SIZE_SP,
                unit = "sp",
                isInteger = true,
                parseAndApply = { it },
            ),
            onValueChange = { onUpdateStyle(style.copy(translationFontSizeSp = it)) },
            onValueChangeFinished = onCommitStyle,
        )

        // Font weight slider (100 - 900)
        StyleSliderRow(
            label = stringResource(R.string.style_font_weight),
            valueLabel = formatFontWeightLabel(style.fontWeight),
            value = style.fontWeight.coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT).toFloat(),
            range = LyricVisualStyle.MIN_FONT_WEIGHT.toFloat()..LyricVisualStyle.MAX_FONT_WEIGHT.toFloat(),
            steps = 7,
            accent = accent,
            testTag = "${testTagPrefix}slider_font_weight",
            inputSpec = NumericInputSpec(
                displayValue = style.fontWeight.toString(),
                minDisplay = LyricVisualStyle.MIN_FONT_WEIGHT.toFloat(),
                maxDisplay = LyricVisualStyle.MAX_FONT_WEIGHT.toFloat(),
                unit = "",
                isInteger = true,
                stepSnap = 100,
                parseAndApply = { it },
            ),
            onValueChange = {
                val snapped = ((it / 100f).roundToInt() * 100).coerceIn(
                    LyricVisualStyle.MIN_FONT_WEIGHT,
                    LyricVisualStyle.MAX_FONT_WEIGHT,
                )
                onUpdateStyle(style.copy(fontWeight = snapped))
            },
            onValueChangeFinished = onCommitStyle,
        )

        // Ruby size ratio slider (25% - 100%)
        val rubyRatioPct = (style.rubySizeRatio * 100f).roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_ruby_ratio),
            valueLabel = "$rubyRatioPct%",
            value = style.rubySizeRatio.coerceIn(LyricVisualStyle.MIN_RUBY_RATIO, LyricVisualStyle.MAX_RUBY_RATIO),
            range = LyricVisualStyle.MIN_RUBY_RATIO..LyricVisualStyle.MAX_RUBY_RATIO,
            accent = accent,
            testTag = "${testTagPrefix}slider_ruby_ratio",
            inputSpec = NumericInputSpec(
                displayValue = rubyRatioPct.toString(),
                minDisplay = (LyricVisualStyle.MIN_RUBY_RATIO * 100f).roundToInt().toFloat(),
                maxDisplay = (LyricVisualStyle.MAX_RUBY_RATIO * 100f).roundToInt().toFloat(),
                unit = "%",
                isInteger = true,
                parseAndApply = { it / 100f },
            ),
            onValueChange = { onUpdateStyle(style.copy(rubySizeRatio = it)) },
            onValueChangeFinished = onCommitStyle,
        )

        // Ruby spacing slider (-20 - 20 dp)
        val rubySpacingInt = style.rubySpacingDp.roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_ruby_spacing),
            valueLabel = "$rubySpacingInt dp",
            value = style.rubySpacingDp.coerceIn(LyricVisualStyle.MIN_RUBY_SPACING_DP, LyricVisualStyle.MAX_RUBY_SPACING_DP),
            range = LyricVisualStyle.MIN_RUBY_SPACING_DP..LyricVisualStyle.MAX_RUBY_SPACING_DP,
            accent = accent,
            testTag = "${testTagPrefix}slider_ruby_spacing",
            inputSpec = NumericInputSpec(
                displayValue = rubySpacingInt.toString(),
                minDisplay = LyricVisualStyle.MIN_RUBY_SPACING_DP,
                maxDisplay = LyricVisualStyle.MAX_RUBY_SPACING_DP,
                unit = "dp",
                isInteger = true,
                parseAndApply = { it },
            ),
            onValueChange = { onUpdateStyle(style.copy(rubySpacingDp = it)) },
            onValueChangeFinished = onCommitStyle,
        )

        // Ruby position toggle (above / below)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.style_ruby_position), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlignmentChip(
                    label = stringResource(R.string.style_ruby_pos_over),
                    icon = Icons.Rounded.VerticalAlignTop,
                    selected = style.rubyPosition == RubyPosition.OVER,
                    accent = accent,
                    onClick = {
                        onUpdateStyle(style.copy(rubyPosition = RubyPosition.OVER))
                        onCommitStyle()
                    },
                    testTag = if (testTagPrefix == "full_") "ruby_position_over" else "${testTagPrefix}ruby_position_over",
                )
                AlignmentChip(
                    label = stringResource(R.string.style_ruby_pos_under),
                    icon = Icons.Rounded.VerticalAlignBottom,
                    selected = style.rubyPosition == RubyPosition.UNDER,
                    accent = accent,
                    onClick = {
                        onUpdateStyle(style.copy(rubyPosition = RubyPosition.UNDER))
                        onCommitStyle()
                    },
                    testTag = if (testTagPrefix == "full_") "ruby_position_under" else "${testTagPrefix}ruby_position_under",
                )
            }
        }

        // Line spacing slider (0 - 75 dp)
        val lineSpacingInt = style.lineSpacingDp.roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_line_spacing),
            valueLabel = "$lineSpacingInt dp",
            value = style.lineSpacingDp.coerceIn(LyricVisualStyle.MIN_LINE_SPACING_DP, LyricVisualStyle.MAX_LINE_SPACING_DP),
            range = LyricVisualStyle.MIN_LINE_SPACING_DP..LyricVisualStyle.MAX_LINE_SPACING_DP,
            accent = accent,
            testTag = "${testTagPrefix}slider_line_spacing",
            inputSpec = NumericInputSpec(
                displayValue = lineSpacingInt.toString(),
                minDisplay = LyricVisualStyle.MIN_LINE_SPACING_DP,
                maxDisplay = LyricVisualStyle.MAX_LINE_SPACING_DP,
                unit = "dp",
                isInteger = true,
                parseAndApply = { it },
            ),
            onValueChange = { onUpdateStyle(style.copy(lineSpacingDp = it)) },
            onValueChangeFinished = onCommitStyle,
        )

        // Glow intensity slider (slider 0% - 200%, manual input unbounded max)
        val glowSafe = if (style.glowIntensity.isFinite()) {
            style.glowIntensity.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
        } else {
            LyricVisualStyle.MIN_GLOW_INTENSITY
        }
        val glowPct = (glowSafe * 100f).roundToInt()
        StyleSliderRow(
            label = stringResource(R.string.style_glow_intensity),
            valueLabel = "$glowPct%",
            value = glowSafe,
            range = LyricVisualStyle.MIN_GLOW_INTENSITY..LyricVisualStyle.MAX_GLOW_INTENSITY,
            accent = accent,
            testTag = "${testTagPrefix}slider_glow_intensity",
            inputSpec = NumericInputSpec(
                displayValue = glowPct.toString(),
                minDisplay = (LyricVisualStyle.MIN_GLOW_INTENSITY * 100f).roundToInt().toFloat(),
                maxDisplay = (LyricVisualStyle.MAX_GLOW_INTENSITY * 100f).roundToInt().toFloat(),
                unit = "%",
                isInteger = true,
                parseAndApply = { it / 100f },
            ),
            onValueChange = { raw ->
                val safe = if (raw.isFinite()) {
                    raw.coerceIn(LyricVisualStyle.MIN_GLOW_INTENSITY, LyricVisualStyle.MAX_GLOW_INTENSITY)
                } else {
                    0f
                }
                onUpdateStyle(style.copy(glowIntensity = safe))
            },
            onValueChangeFinished = onCommitStyle,
        )

        // Sweep blur slider (0.0 - 12.0 dp)
        val sweepBlurSafe = if (style.sweepBlurDp.isFinite()) {
            style.sweepBlurDp.coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
        } else {
            LyricVisualStyle.MIN_SWEEP_BLUR_DP
        }
        val sweepBlurLabel = String.format(java.util.Locale.US, "%.1f", sweepBlurSafe)
        StyleSliderRow(
            label = stringResource(R.string.style_sweep_blur),
            valueLabel = "$sweepBlurLabel dp",
            value = sweepBlurSafe,
            range = LyricVisualStyle.MIN_SWEEP_BLUR_DP..LyricVisualStyle.MAX_SWEEP_BLUR_DP,
            accent = accent,
            testTag = "${testTagPrefix}slider_sweep_blur",
            inputSpec = NumericInputSpec(
                displayValue = sweepBlurLabel,
                minDisplay = LyricVisualStyle.MIN_SWEEP_BLUR_DP,
                maxDisplay = LyricVisualStyle.MAX_SWEEP_BLUR_DP,
                unit = "dp",
                isInteger = false,
                parseAndApply = { it },
            ),
            onValueChange = { raw ->
                val safe = if (raw.isFinite()) raw else 0f
                val snapped = ((safe * 2f).roundToInt() / 2f)
                    .coerceIn(LyricVisualStyle.MIN_SWEEP_BLUR_DP, LyricVisualStyle.MAX_SWEEP_BLUR_DP)
                onUpdateStyle(style.copy(sweepBlurDp = snapped))
            },
            onValueChangeFinished = onCommitStyle,
        )

        // Sweep feather slider (0.0 - 24.0 dp)
        val sweepFeatherClamped = style.sweepFeatherDp.coerceIn(
            LyricVisualStyle.MIN_SWEEP_FEATHER_DP,
            LyricVisualStyle.MAX_SWEEP_FEATHER_DP,
        )
        val sweepFeatherLabel = String.format(java.util.Locale.US, "%.1f", sweepFeatherClamped)
        StyleSliderRow(
            label = stringResource(R.string.style_sweep_feather),
            valueLabel = "$sweepFeatherLabel dp",
            value = sweepFeatherClamped,
            range = LyricVisualStyle.MIN_SWEEP_FEATHER_DP..LyricVisualStyle.MAX_SWEEP_FEATHER_DP,
            accent = accent,
            testTag = "${testTagPrefix}slider_sweep_feather",
            inputSpec = NumericInputSpec(
                displayValue = sweepFeatherLabel,
                minDisplay = LyricVisualStyle.MIN_SWEEP_FEATHER_DP,
                maxDisplay = LyricVisualStyle.MAX_SWEEP_FEATHER_DP,
                unit = "dp",
                isInteger = false,
                parseAndApply = { it },
            ),
            onValueChange = { raw ->
                val snapped = ((raw * 2f).roundToInt() / 2f)
                    .coerceIn(LyricVisualStyle.MIN_SWEEP_FEATHER_DP, LyricVisualStyle.MAX_SWEEP_FEATHER_DP)
                onUpdateStyle(style.copy(sweepFeatherDp = snapped))
            },
            onValueChangeFinished = onCommitStyle,
        )

        // Alignment toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.style_alignment), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlignmentChip(
                    label = stringResource(R.string.style_align_start),
                    icon = Icons.Rounded.FormatAlignLeft,
                    selected = style.alignment == LyricAlignment.START,
                    accent = accent,
                    onClick = {
                        onUpdateStyle(style.copy(alignment = LyricAlignment.START))
                        onCommitStyle()
                    },
                    testTag = "${testTagPrefix}alignment_start",
                )
                AlignmentChip(
                    label = stringResource(R.string.style_align_center),
                    icon = Icons.Rounded.FormatAlignCenter,
                    selected = style.alignment == LyricAlignment.CENTER,
                    accent = accent,
                    onClick = {
                        onUpdateStyle(style.copy(alignment = LyricAlignment.CENTER))
                        onCommitStyle()
                    },
                    testTag = "${testTagPrefix}alignment_center",
                )
            }
        }

        // Lyric time offset stepper + manual entry
        StyleOffsetRow(
            offsetMs = style.lyricOffsetMs,
            minOffsetMs = LyricVisualStyle.MIN_OFFSET_MS,
            maxOffsetMs = LyricVisualStyle.MAX_OFFSET_MS,
            accent = accent,
            testTagPrefix = testTagPrefix,
            onUpdateOffset = { onUpdateStyle(style.copy(lyricOffsetMs = it)) },
            onCommit = onCommitStyle,
        )
        if (activeDeviceOffsetMs != 0L && !activeDeviceName.isNullOrBlank()) {
            val totalMs = com.example.model.AudioDeviceOffsetRules.resolveEffectiveLyricOffsetMs(
                baseOffsetMs = style.lyricOffsetMs,
                deviceOffsetMs = activeDeviceOffsetMs,
            )
            Text(
                text = stringResource(
                    R.string.style_device_offset_active_hint,
                    activeDeviceName,
                    formatSignedOffsetMs(activeDeviceOffsetMs),
                    formatSignedOffsetMs(totalMs),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = accent,
                modifier = Modifier.testTag("${testTagPrefix}device_offset_active_hint"),
            )
        }

        HorizontalDivider(color = dividerColor)

        StyleSwitchRow(stringResource(R.string.style_show_song_part), style.showSongPart, testTag = "${testTagPrefix}switch_song_part") {
            onUpdateStyle(style.copy(showSongPart = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_show_agent_label), style.showAgentLabel, testTag = "${testTagPrefix}switch_agent_label") {
            onUpdateStyle(style.copy(showAgentLabel = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_show_ruby), style.showRuby, testTag = "${testTagPrefix}switch_ruby") {
            onUpdateStyle(style.copy(showRuby = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_show_translation), style.showTranslation, testTag = "${testTagPrefix}switch_translation") {
            onUpdateStyle(style.copy(showTranslation = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_show_romanization), style.showRomanization, testTag = "${testTagPrefix}switch_romanization") {
            onUpdateStyle(style.copy(showRomanization = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_karaoke_sweep), style.karaokeSweepEnabled, testTag = "${testTagPrefix}switch_karaoke_sweep") {
            onUpdateStyle(style.copy(karaokeSweepEnabled = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_enhanced_sweep_contrast), style.enhancedSweepContrast, testTag = "${testTagPrefix}switch_enhanced_sweep_contrast") {
            onUpdateStyle(style.copy(enhancedSweepContrast = it))
            onCommitStyle()
        }
        StyleSwitchRow(stringResource(R.string.style_blur_inactive), style.blurInactiveLines, testTag = "${testTagPrefix}switch_blur_inactive") {
            onUpdateStyle(style.copy(blurInactiveLines = it))
            onCommitStyle()
        }

        HorizontalDivider(color = dividerColor)

        val isDark = LocalIsDarkTheme.current
        Text(
            text = stringResource(R.string.style_harmony_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = accent,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isDark) Color.White.copy(alpha = 0.04f)
                    else Color.Black.copy(alpha = 0.03f),
                )
                .border(
                    1.dp,
                    if (style.harmonyFollowMainStyle) accent.copy(alpha = 0.45f) else dividerColor,
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            StyleSwitchRow(
                label = stringResource(R.string.style_harmony_follow_main),
                checked = style.harmonyFollowMainStyle,
                testTag = "${testTagPrefix}switch_harmony_follow_main",
            ) { follow ->
                onUpdateStyle(style.copy(harmonyFollowMainStyle = follow))
                onCommitStyle()
            }
            Text(
                text = if (style.harmonyFollowMainStyle) {
                    stringResource(R.string.style_harmony_follow_main_on_desc)
                } else {
                    stringResource(R.string.style_harmony_follow_main_off_desc)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = style.harmonyFollowMainStyle,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            val scaleClamped = style.harmonyScale.coerceIn(
                LyricVisualStyle.MIN_HARMONY_SCALE,
                LyricVisualStyle.MAX_HARMONY_SCALE,
            )
            val scaleLabel = String.format(java.util.Locale.US, "%.2f", scaleClamped)
            StyleSliderRow(
                label = stringResource(R.string.style_harmony_scale),
                valueLabel = "${scaleLabel}x",
                value = scaleClamped,
                range = LyricVisualStyle.MIN_HARMONY_SCALE..LyricVisualStyle.MAX_HARMONY_SCALE,
                accent = accent,
                testTag = "${testTagPrefix}slider_harmony_scale",
                inputSpec = NumericInputSpec(
                    displayValue = scaleLabel,
                    minDisplay = LyricVisualStyle.MIN_HARMONY_SCALE,
                    maxDisplay = LyricVisualStyle.MAX_HARMONY_SCALE,
                    unit = "x",
                    isInteger = false,
                    parseAndApply = { it },
                ),
                onValueChange = { raw ->
                    val snapped = ((raw * 100f).roundToInt() / 100f).coerceIn(
                        LyricVisualStyle.MIN_HARMONY_SCALE,
                        LyricVisualStyle.MAX_HARMONY_SCALE,
                    )
                    onUpdateStyle(style.copy(harmonyScale = snapped))
                },
                onValueChangeFinished = onCommitStyle,
            )
        }

        AnimatedVisibility(
            visible = !style.harmonyFollowMainStyle,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        val scale = style.harmonyScale.coerceIn(
                            LyricVisualStyle.MIN_HARMONY_SCALE,
                            LyricVisualStyle.MAX_HARMONY_SCALE,
                        )
                        onUpdateStyle(
                            style.copy(
                                harmonyFontSizeSp = (style.fontSizeSp * scale)
                                    .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                                harmonyTranslationFontSizeSp = (style.translationFontSizeSp * scale)
                                    .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP),
                                harmonyFontWeight = style.fontWeight,
                                harmonyRubySizeRatio = style.rubySizeRatio,
                                harmonyRubySpacingDp = style.rubySpacingDp,
                            ),
                        )
                        onCommitStyle()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}copy_main_to_harmony_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.style_harmony_copy_from_main))
                }

                val hFontSizeInt = style.harmonyFontSizeSp
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
                    .roundToInt()
                StyleSliderRow(
                    label = stringResource(R.string.style_harmony_font_size),
                    valueLabel = "$hFontSizeInt sp",
                    value = style.harmonyFontSizeSp.coerceIn(
                        LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP,
                        LyricVisualStyle.MAX_FONT_SIZE_SP,
                    ),
                    range = LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP..LyricVisualStyle.MAX_FONT_SIZE_SP,
                    accent = accent,
                    testTag = "${testTagPrefix}slider_harmony_font_size",
                    inputSpec = NumericInputSpec(
                        displayValue = hFontSizeInt.toString(),
                        minDisplay = LyricVisualStyle.MIN_HARMONY_FONT_SIZE_SP,
                        maxDisplay = LyricVisualStyle.MAX_FONT_SIZE_SP,
                        unit = "sp",
                        isInteger = true,
                        parseAndApply = { it },
                    ),
                    onValueChange = { onUpdateStyle(style.copy(harmonyFontSizeSp = it)) },
                    onValueChangeFinished = onCommitStyle,
                )

                val hTransFontSizeInt = style.harmonyTranslationFontSizeSp
                    .coerceIn(LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP, LyricVisualStyle.MAX_FONT_SIZE_SP)
                    .roundToInt()
                StyleSliderRow(
                    label = stringResource(R.string.style_harmony_translation_font_size),
                    valueLabel = "$hTransFontSizeInt sp",
                    value = style.harmonyTranslationFontSizeSp.coerceIn(
                        LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP,
                        LyricVisualStyle.MAX_FONT_SIZE_SP,
                    ),
                    range = LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP..LyricVisualStyle.MAX_FONT_SIZE_SP,
                    accent = accent,
                    testTag = "${testTagPrefix}slider_harmony_translation_font_size",
                    inputSpec = NumericInputSpec(
                        displayValue = hTransFontSizeInt.toString(),
                        minDisplay = LyricVisualStyle.MIN_HARMONY_TRANSLATION_FONT_SIZE_SP,
                        maxDisplay = LyricVisualStyle.MAX_FONT_SIZE_SP,
                        unit = "sp",
                        isInteger = true,
                        parseAndApply = { it },
                    ),
                    onValueChange = { onUpdateStyle(style.copy(harmonyTranslationFontSizeSp = it)) },
                    onValueChangeFinished = onCommitStyle,
                )

                StyleSliderRow(
                    label = stringResource(R.string.style_harmony_font_weight),
                    valueLabel = formatFontWeightLabel(style.harmonyFontWeight),
                    value = style.harmonyFontWeight
                        .coerceIn(LyricVisualStyle.MIN_FONT_WEIGHT, LyricVisualStyle.MAX_FONT_WEIGHT)
                        .toFloat(),
                    range = LyricVisualStyle.MIN_FONT_WEIGHT.toFloat()..LyricVisualStyle.MAX_FONT_WEIGHT.toFloat(),
                    steps = 7,
                    accent = accent,
                    testTag = "${testTagPrefix}slider_harmony_font_weight",
                    inputSpec = NumericInputSpec(
                        displayValue = style.harmonyFontWeight.toString(),
                        minDisplay = LyricVisualStyle.MIN_FONT_WEIGHT.toFloat(),
                        maxDisplay = LyricVisualStyle.MAX_FONT_WEIGHT.toFloat(),
                        unit = "",
                        isInteger = true,
                        stepSnap = 100,
                        parseAndApply = { it },
                    ),
                    onValueChange = {
                        val snapped = ((it / 100f).roundToInt() * 100).coerceIn(
                            LyricVisualStyle.MIN_FONT_WEIGHT,
                            LyricVisualStyle.MAX_FONT_WEIGHT,
                        )
                        onUpdateStyle(style.copy(harmonyFontWeight = snapped))
                    },
                    onValueChangeFinished = onCommitStyle,
                )

                val hRubyRatioPct = (style.harmonyRubySizeRatio * 100f).roundToInt()
                StyleSliderRow(
                    label = stringResource(R.string.style_harmony_ruby_ratio),
                    valueLabel = "$hRubyRatioPct%",
                    value = style.harmonyRubySizeRatio.coerceIn(
                        LyricVisualStyle.MIN_RUBY_RATIO,
                        LyricVisualStyle.MAX_RUBY_RATIO,
                    ),
                    range = LyricVisualStyle.MIN_RUBY_RATIO..LyricVisualStyle.MAX_RUBY_RATIO,
                    accent = accent,
                    testTag = "${testTagPrefix}slider_harmony_ruby_ratio",
                    inputSpec = NumericInputSpec(
                        displayValue = hRubyRatioPct.toString(),
                        minDisplay = (LyricVisualStyle.MIN_RUBY_RATIO * 100f).roundToInt().toFloat(),
                        maxDisplay = (LyricVisualStyle.MAX_RUBY_RATIO * 100f).roundToInt().toFloat(),
                        unit = "%",
                        isInteger = true,
                        parseAndApply = { it / 100f },
                    ),
                    onValueChange = { onUpdateStyle(style.copy(harmonyRubySizeRatio = it)) },
                    onValueChangeFinished = onCommitStyle,
                )

                val hRubySpacingInt = style.harmonyRubySpacingDp.roundToInt()
                StyleSliderRow(
                    label = stringResource(R.string.style_harmony_ruby_spacing),
                    valueLabel = "$hRubySpacingInt dp",
                    value = style.harmonyRubySpacingDp.coerceIn(
                        LyricVisualStyle.MIN_RUBY_SPACING_DP,
                        LyricVisualStyle.MAX_RUBY_SPACING_DP,
                    ),
                    range = LyricVisualStyle.MIN_RUBY_SPACING_DP..LyricVisualStyle.MAX_RUBY_SPACING_DP,
                    accent = accent,
                    testTag = "${testTagPrefix}slider_harmony_ruby_spacing",
                    inputSpec = NumericInputSpec(
                        displayValue = hRubySpacingInt.toString(),
                        minDisplay = LyricVisualStyle.MIN_RUBY_SPACING_DP,
                        maxDisplay = LyricVisualStyle.MAX_RUBY_SPACING_DP,
                        unit = "dp",
                        isInteger = true,
                        parseAndApply = { it },
                    ),
                    onValueChange = { onUpdateStyle(style.copy(harmonyRubySpacingDp = it)) },
                    onValueChangeFinished = onCommitStyle,
                )
            }
        }
    }
}
