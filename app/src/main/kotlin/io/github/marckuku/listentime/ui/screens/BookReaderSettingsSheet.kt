@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReadMode
import io.github.marckuku.listentime.core.book.model.ReaderFontWeight
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.ReaderTheme
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 3-tab reader settings sheet aligned with reference/legado-with-MD3's clean grouping:
 * 外观 (brightness, 8 paper/night themes, 5 page-turn animations),
 * 排版 (font size, weight, line/paragraph/letter spacing, indent, justify, title align),
 * 边距与更多 (4-side margins, volume-key turn, immersive bars, header/footer, reset).
 */
@Composable
internal fun BookReaderSettingsSheet(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabLabels = listOf(
        R.string.book_reader_tab_style,
        R.string.book_reader_tab_typography,
        R.string.book_reader_tab_margins,
    )

    XmSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                tabLabels.forEachIndexed { idx, labelRes ->
                    SegmentedButton(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabLabels.size),
                    ) {
                        Text(stringResource(labelRes), maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (selectedTab) {
                    0 -> ReaderStyleTab(settings, onUpdate)
                    1 -> ReaderTypographyTab(settings, onUpdate)
                    else -> ReaderMarginsAndMoreTab(settings, onUpdate)
                }
            }
        }
    }
}

@Composable
private fun ReaderStyleTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    // Brightness row
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            XmIcons.Outlined.LightMode,
            contentDescription = stringResource(R.string.book_reader_brightness),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Slider(
            value = settings.brightness,
            onValueChange = { v ->
                onUpdate { it.copy(followSystemBrightness = false, brightness = v) }
            },
            valueRange = 0.05f..1f,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = settings.followSystemBrightness,
            onClick = { onUpdate { it.copy(followSystemBrightness = !it.followSystemBrightness) } },
            label = { Text(stringResource(R.string.book_reader_brightness_auto)) },
        )
    }

    // Reading theme palette cards with typographic sample
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.book_reader_theme),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            items(ReaderTheme.entries, key = { it.name }) { theme ->
                val palette = resolveReaderPalette(theme)
                val selected = settings.theme == theme
                val label = stringResource(theme.labelRes())
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onUpdate { it.copy(theme = theme) } }
                        .padding(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 60.dp, height = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.background)
                            .border(
                                BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                ),
                                RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.book_reader_theme_sample),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = palette.text,
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    XmIcons.Outlined.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(10.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // Page animation selector
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.book_settings_page_anim),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PageAnimMode.entries.forEach { mode ->
                val selected = settings.pageAnim == mode
                Surface(
                    onClick = {
                        onUpdate {
                            it.copy(
                                pageAnim = mode,
                                readMode = if (mode == PageAnimMode.Scroll) ReadMode.Scroll else ReadMode.Paged,
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(mode.labelRes()),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderTypographyTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    // Font size stepper + slider
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.book_reader_font_size),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(68.dp),
        )
        FilledTonalIconButton(
            onClick = { onUpdate { it.copy(fontSizeSp = (it.fontSizeSp - 1f).coerceIn(12f, 36f)) } },
            modifier = Modifier.size(34.dp),
        ) {
            Icon(XmIcons.Filled.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        Slider(
            value = settings.fontSizeSp,
            onValueChange = { v -> onUpdate { it.copy(fontSizeSp = v.roundToInt().toFloat()) } },
            valueRange = 12f..36f,
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(
            onClick = { onUpdate { it.copy(fontSizeSp = (it.fontSizeSp + 1f).coerceIn(12f, 36f)) } },
            modifier = Modifier.size(34.dp),
        ) {
            Icon(XmIcons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        Text(
            text = settings.fontSizeSp.roundToInt().toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp),
            textAlign = TextAlign.End,
        )
    }

    // Font weight
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.book_reader_weight),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(68.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            val weights = ReaderFontWeight.entries
            weights.forEachIndexed { idx, w ->
                SegmentedButton(
                    selected = settings.fontWeight == w,
                    onClick = { onUpdate { it.copy(fontWeight = w) } },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = weights.size),
                ) {
                    Text(
                        stringResource(
                            when (w) {
                                ReaderFontWeight.Light -> R.string.book_reader_weight_light
                                ReaderFontWeight.Normal -> R.string.book_reader_weight_normal
                                ReaderFontWeight.Medium -> R.string.book_reader_weight_medium
                                ReaderFontWeight.Bold -> R.string.book_reader_weight_bold
                            },
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    // Line spacing
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_line_spacing),
        value = settings.lineHeightMultiplier,
        valueRange = 1.2f..2.4f,
        display = String.format(Locale.US, "%.2f", settings.lineHeightMultiplier),
        onChange = { v -> onUpdate { it.copy(lineHeightMultiplier = (v * 20f).roundToInt() / 20f) } },
    )

    // Paragraph spacing
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_paragraph_spacing),
        value = settings.paragraphSpacingDp,
        valueRange = 0f..32f,
        display = settings.paragraphSpacingDp.roundToInt().toString(),
        onChange = { v -> onUpdate { it.copy(paragraphSpacingDp = v.roundToInt().toFloat()) } },
    )

    // Letter spacing
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_letter_spacing),
        value = settings.letterSpacingEm,
        valueRange = -0.02f..0.20f,
        display = String.format(Locale.US, "%.2f", settings.letterSpacingEm),
        onChange = { v -> onUpdate { it.copy(letterSpacingEm = (v * 100f).roundToInt() / 100f) } },
    )

    // First-line indent
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.book_reader_indent),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(68.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            val options = listOf(
                0 to R.string.book_reader_indent_none,
                1 to R.string.book_reader_indent_one,
                2 to R.string.book_reader_indent_two,
            )
            options.forEachIndexed { idx, (indent, labelRes) ->
                SegmentedButton(
                    selected = settings.paragraphIndent == indent,
                    onClick = { onUpdate { it.copy(paragraphIndent = indent) } },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                ) {
                    Text(stringResource(labelRes), maxLines = 1)
                }
            }
        }
    }

    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

    ReaderSwitchRow(
        label = stringResource(R.string.book_reader_justify),
        checked = settings.justifyText,
        onCheckedChange = { checked -> onUpdate { it.copy(justifyText = checked) } },
    )
    ReaderSwitchRow(
        label = stringResource(R.string.book_reader_title_center),
        checked = settings.titleCenter,
        onCheckedChange = { checked -> onUpdate { it.copy(titleCenter = checked) } },
    )
}

@Composable
private fun ReaderMarginsAndMoreTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_margin_horizontal),
        value = settings.horizontalPaddingDp,
        valueRange = 8f..40f,
        display = settings.horizontalPaddingDp.roundToInt().toString(),
        onChange = { v -> onUpdate { it.copy(horizontalPaddingDp = v.roundToInt().toFloat()) } },
    )
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_margin_top),
        value = settings.topPaddingDp,
        valueRange = 4f..48f,
        display = settings.topPaddingDp.roundToInt().toString(),
        onChange = { v -> onUpdate { it.copy(topPaddingDp = v.roundToInt().toFloat()) } },
    )
    ReaderSliderRow(
        label = stringResource(R.string.book_reader_margin_bottom),
        value = settings.bottomPaddingDp,
        valueRange = 4f..48f,
        display = settings.bottomPaddingDp.roundToInt().toString(),
        onChange = { v -> onUpdate { it.copy(bottomPaddingDp = v.roundToInt().toFloat()) } },
    )

    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

    ReaderSwitchRow(
        label = stringResource(R.string.book_settings_volume_turn),
        checked = settings.volumeKeyTurnPage,
        onCheckedChange = { checked -> onUpdate { it.copy(volumeKeyTurnPage = checked) } },
    )
    ReaderSwitchRow(
        label = stringResource(R.string.book_reader_keep_screen_on),
        checked = settings.keepScreenOn,
        onCheckedChange = { checked -> onUpdate { it.copy(keepScreenOn = checked) } },
    )
    ReaderSwitchRow(
        label = stringResource(R.string.book_settings_immersive),
        checked = settings.immersiveStatusBar,
        onCheckedChange = { checked -> onUpdate { it.copy(immersiveStatusBar = checked) } },
    )
    ReaderSwitchRow(
        label = stringResource(R.string.book_settings_show_header),
        checked = settings.showHeaderInfo,
        onCheckedChange = { checked -> onUpdate { it.copy(showHeaderInfo = checked) } },
    )
    ReaderSwitchRow(
        label = stringResource(R.string.book_settings_show_footer),
        checked = settings.showFooterInfo,
        onCheckedChange = { checked -> onUpdate { it.copy(showFooterInfo = checked) } },
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(
            onClick = {
                onUpdate {
                    ReaderSettings(
                        theme = it.theme,
                        pageAnim = it.pageAnim,
                        readMode = it.readMode,
                        followSystemBrightness = it.followSystemBrightness,
                        brightness = it.brightness,
                    )
                }
            },
        ) {
            Text(stringResource(R.string.book_settings_reset_reader))
        }
    }
}

@Composable
private fun ReaderSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    display: String,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(68.dp),
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onChange,
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = display,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(38.dp),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun ReaderSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

internal fun ReaderTheme.labelRes(): Int = when (this) {
    ReaderTheme.System -> R.string.book_reader_theme_system
    ReaderTheme.Paper -> R.string.book_reader_theme_paper
    ReaderTheme.Warm -> R.string.book_reader_theme_warm
    ReaderTheme.Cream -> R.string.book_reader_theme_cream
    ReaderTheme.Green -> R.string.book_reader_theme_green
    ReaderTheme.Mist -> R.string.book_reader_theme_mist
    ReaderTheme.Dark -> R.string.book_reader_theme_dark
    ReaderTheme.Amoled -> R.string.book_reader_theme_amoled
}
