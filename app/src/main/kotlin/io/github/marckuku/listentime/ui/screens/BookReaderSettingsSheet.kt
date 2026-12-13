@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.model.DefaultReaderPresets
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReadMode
import io.github.marckuku.listentime.core.book.model.ReaderFontWeight
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.ReaderThemePreset
import io.github.marckuku.listentime.core.book.store.ReaderSettingsStore
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val CuratedTextColors = listOf(
    0xFF1F1F1FL, 0xFF2B2620L, 0xFF3A2E1EL, 0xFF203324L, 0xFF243447L,
    0xFF5C4B3BL, 0xFFD6DAE0L, 0xFFC9CDD3L, 0xFFA8AEB8L, 0xFFE6DCC8L,
)

private val CuratedBgColors = listOf(
    0xFFFFFFFFL, 0xFFF8F4ECL, 0xFFEEE2CAL, 0xFFF6F1D8L, 0xFFE1EFE3L,
    0xFFECEFF1L, 0xFFF2E6E6L, 0xFF24272CL, 0xFF1C1D20L, 0xFF000000L,
)

@Composable
internal fun presetDisplayName(preset: ReaderThemePreset): String {
    if (preset.name.isNotBlank()) return preset.name
    val res = when (preset.id) {
        "paper" -> R.string.book_reader_theme_paper
        "warm" -> R.string.book_reader_theme_warm
        "cream" -> R.string.book_reader_theme_cream
        "green" -> R.string.book_reader_theme_green
        "mist" -> R.string.book_reader_theme_mist
        "dark" -> R.string.book_reader_theme_dark
        "amoled" -> R.string.book_reader_theme_amoled
        else -> R.string.book_preset_default_name
    }
    return stringResource(res)
}

/**
 * 3-tab reader settings sheet with full custom theme preset creation (text color, bg color, bg image) and ordering.
 */
@Composable
internal fun BookReaderSettingsSheet(
    settings: ReaderSettings,
    settingsStore: ReaderSettingsStore,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingPreset by remember { mutableStateOf<ReaderThemePreset?>(null) }
    var creatingNewPreset by remember { mutableStateOf(false) }
    var managingPresets by remember { mutableStateOf(false) }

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
                    .padding(horizontal = 20.dp, vertical = 4.dp),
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
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (selectedTab) {
                    0 -> ReaderStyleTab(
                        settings = settings,
                        onUpdate = onUpdate,
                        onEditPreset = { preset ->
                            creatingNewPreset = false
                            editingPreset = preset
                        },
                        onCreatePreset = {
                            val active = settings.activePreset()
                            creatingNewPreset = true
                            editingPreset = ReaderThemePreset(
                                id = "custom_${System.currentTimeMillis()}",
                                name = "",
                                textColor = active?.textColor ?: 0xFF2B2620L,
                                bgColor = active?.bgColor ?: 0xFFF8F4ECL,
                                bgImagePath = active?.bgImagePath,
                                bgDimAlpha = active?.bgDimAlpha ?: 0.14f,
                                isDark = active?.isDark ?: false,
                                builtIn = false,
                            )
                        },
                        onManagePresets = { managingPresets = true },
                    )
                    1 -> ReaderTypographyTab(settings, onUpdate)
                    else -> ReaderMarginsAndMoreTab(settings, onUpdate)
                }
            }
        }
    }

    editingPreset?.let { draft ->
        ThemePresetEditorSheet(
            initial = draft,
            isNew = creatingNewPreset,
            settingsStore = settingsStore,
            onSave = { saved, saveAsNew ->
                onUpdate { cur ->
                    val list = cur.resolvedPresets().toMutableList()
                    val finalPreset = if (saveAsNew || creatingNewPreset) {
                        saved.copy(id = "custom_${System.currentTimeMillis()}", builtIn = false)
                    } else {
                        saved
                    }
                    val existingIdx = list.indexOfFirst { it.id == finalPreset.id }
                    if (existingIdx >= 0) list[existingIdx] = finalPreset else list.add(finalPreset)
                    cur.copy(themePresets = list, activePresetId = finalPreset.id)
                }
                editingPreset = null
            },
            onDismiss = { editingPreset = null },
        )
    }

    if (managingPresets) {
        ThemePresetManageSheet(
            presets = settings.resolvedPresets(),
            activeId = settings.activePresetId,
            onReorder = { reordered ->
                onUpdate { it.copy(themePresets = reordered) }
            },
            onEdit = { preset ->
                managingPresets = false
                creatingNewPreset = false
                editingPreset = preset
            },
            onDelete = { preset ->
                settingsStore.deleteBackgroundImage(preset.bgImagePath)
                onUpdate { cur ->
                    val nextList = cur.resolvedPresets().filterNot { it.id == preset.id }
                    val nextActive = if (cur.activePresetId == preset.id) {
                        nextList.firstOrNull()?.id ?: DefaultReaderPresets.SYSTEM_ID
                    } else {
                        cur.activePresetId
                    }
                    cur.copy(themePresets = nextList, activePresetId = nextActive)
                }
            },
            onCreateNew = {
                managingPresets = false
                creatingNewPreset = true
                editingPreset = ReaderThemePreset(
                    id = "custom_${System.currentTimeMillis()}",
                    name = "",
                    textColor = 0xFF2B2620L,
                    bgColor = 0xFFF8F4ECL,
                    builtIn = false,
                )
            },
            onDismiss = { managingPresets = false },
        )
    }
}

@Composable
private fun ReaderStyleTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onEditPreset: (ReaderThemePreset) -> Unit,
    onCreatePreset: () -> Unit,
    onManagePresets: () -> Unit,
) {
    // Brightness card
    SheetSectionCard {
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
    }

    // Theme presets card
    SheetSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_reader_theme),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            val activePreset = settings.activePreset()
            if (activePreset != null) {
                TextButton(
                    onClick = { onEditPreset(activePreset) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(stringResource(R.string.book_preset_edit))
                }
            }
            TextButton(
                onClick = onManagePresets,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.book_preset_manage))
            }
        }
        Spacer(Modifier.height(8.dp))
        val presets = settings.resolvedPresets()
        val systemSelected = settings.activePresetId == DefaultReaderPresets.SYSTEM_ID
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // System auto swatch
            item(key = DefaultReaderPresets.SYSTEM_ID) {
                ThemeSwatchTile(
                    label = stringResource(R.string.book_reader_theme_system),
                    bgColor = MaterialTheme.colorScheme.surface,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    bgImagePath = null,
                    selected = systemSelected,
                    onClick = { onUpdate { it.copy(activePresetId = DefaultReaderPresets.SYSTEM_ID) } },
                )
            }
            items(presets, key = { it.id }) { preset ->
                val selected = settings.activePresetId == preset.id
                ThemeSwatchTile(
                    label = presetDisplayName(preset),
                    bgColor = Color(preset.bgColor),
                    textColor = Color(preset.textColor),
                    bgImagePath = preset.bgImagePath?.takeIf { File(it).exists() },
                    selected = selected,
                    onClick = { onUpdate { it.copy(activePresetId = preset.id) } },
                )
            }
            // Add new custom preset button
            item(key = "add_preset") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onCreatePreset)
                        .padding(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 58.dp, height = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            XmIcons.Outlined.Add,
                            contentDescription = stringResource(R.string.book_preset_new),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.book_preset_new),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // Page animation card
    SheetSectionCard {
        Text(
            text = stringResource(R.string.book_settings_page_anim),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(10.dp))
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
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeSwatchTile(
    label: String,
    bgColor: Color,
    textColor: Color,
    bgImagePath: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 58.dp, height = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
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
            if (bgImagePath != null) {
                AsyncImage(
                    model = File(bgImagePath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = stringResource(R.string.book_reader_theme_sample),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = textColor,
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(60.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReaderTypographyTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    SheetSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.book_reader_font_size),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.width(64.dp),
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
                modifier = Modifier.width(26.dp),
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.book_reader_weight),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.width(64.dp),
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
    }

    SheetSectionCard {
        ReaderSliderRow(
            label = stringResource(R.string.book_reader_line_spacing),
            value = settings.lineHeightMultiplier,
            valueRange = 1.2f..2.4f,
            display = String.format(Locale.US, "%.2f", settings.lineHeightMultiplier),
            onChange = { v -> onUpdate { it.copy(lineHeightMultiplier = (v * 20f).roundToInt() / 20f) } },
        )
        ReaderSliderRow(
            label = stringResource(R.string.book_reader_paragraph_spacing),
            value = settings.paragraphSpacingDp,
            valueRange = 0f..32f,
            display = settings.paragraphSpacingDp.roundToInt().toString(),
            onChange = { v -> onUpdate { it.copy(paragraphSpacingDp = v.roundToInt().toFloat()) } },
        )
        ReaderSliderRow(
            label = stringResource(R.string.book_reader_letter_spacing),
            value = settings.letterSpacingEm,
            valueRange = -0.02f..0.20f,
            display = String.format(Locale.US, "%.2f", settings.letterSpacingEm),
            onChange = { v -> onUpdate { it.copy(letterSpacingEm = (v * 100f).roundToInt() / 100f) } },
        )
    }

    SheetSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.book_reader_indent),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.width(64.dp),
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
        Spacer(Modifier.height(8.dp))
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
}

@Composable
private fun ReaderMarginsAndMoreTab(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    SheetSectionCard {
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
    }

    SheetSectionCard {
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
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(
            onClick = {
                onUpdate {
                    ReaderSettings(
                        activePresetId = it.activePresetId,
                        themePresets = it.themePresets,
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

/**
 * Full custom reading theme editor: preset name, live preview card, text color picker, solid bg color OR
 * gallery background image with readability dim slider, and save / save-as-new actions.
 */
@Composable
private fun ThemePresetEditorSheet(
    initial: ReaderThemePreset,
    isNew: Boolean,
    settingsStore: ReaderSettingsStore,
    onSave: (ReaderThemePreset, saveAsNew: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = presetDisplayName(initial)
    var name by remember(initial.id) { mutableStateOf(if (isNew) "" else defaultName) }
    var textColorLong by remember(initial.id) { mutableLongStateOf(initial.textColor) }
    var bgColorLong by remember(initial.id) { mutableLongStateOf(initial.bgColor) }
    var bgImagePath by remember(initial.id) { mutableStateOf(initial.bgImagePath) }
    var bgDimAlpha by remember(initial.id) { mutableFloatStateOf(initial.bgDimAlpha) }
    var isDark by remember(initial.id) { mutableStateOf(initial.isDark) }
    var useImageBg by remember(initial.id) { mutableStateOf(!initial.bgImagePath.isNullOrBlank()) }

    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@runCatching null
                    settingsStore.saveBackgroundImage(bytes, "jpg")
                }.getOrNull()
            }
            if (savedPath != null) {
                bgImagePath = savedPath
                useImageBg = true
            }
        }
    }

    val previewPalette = ReaderPalette(
        background = Color(bgColorLong),
        text = Color(textColorLong),
        muted = Color(textColorLong).copy(alpha = 0.65f),
        chromeBackground = Color(bgColorLong),
        isDark = isDark,
        bgImagePath = if (useImageBg) bgImagePath?.takeIf { File(it).exists() } else null,
        bgDimAlpha = bgDimAlpha,
    )

    XmSheet(onDismissRequest = onDismiss) {
        SheetHeader(title = stringResource(if (isNew) R.string.book_preset_new else R.string.book_preset_edit))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live typography preview card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        RoundedCornerShape(16.dp),
                    ),
            ) {
                ReaderPageBackground(palette = previewPalette, modifier = Modifier.fillMaxSize())
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.book_preset_preview_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = previewPalette.text,
                    )
                    Text(
                        text = stringResource(R.string.book_preset_preview_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = previewPalette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Preset name using app's native XmTextField
            XmTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = stringResource(R.string.book_preset_name_hint),
                modifier = Modifier.fillMaxWidth(),
            )

            // Text color picker
            SheetSectionCard {
                Text(stringResource(R.string.book_preset_text_color), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                ColorSwatchStrip(
                    colors = CuratedTextColors,
                    selected = textColorLong,
                    onSelect = { textColorLong = it },
                )
                Spacer(Modifier.height(6.dp))
                RgbSliders(colorLong = textColorLong, onChange = { textColorLong = it })
            }

            // Background color or image picker
            SheetSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.book_preset_bg_color),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = !useImageBg,
                            onClick = { useImageBg = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) {
                            Text(stringResource(R.string.book_preset_bg_solid))
                        }
                        SegmentedButton(
                            selected = useImageBg,
                            onClick = { useImageBg = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) {
                            Text(stringResource(R.string.book_preset_bg_image))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (!useImageBg) {
                    ColorSwatchStrip(
                        colors = CuratedBgColors,
                        selected = bgColorLong,
                        onSelect = {
                            bgColorLong = it
                            isDark = Color(it).luminance() < 0.35f
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    RgbSliders(
                        colorLong = bgColorLong,
                        onChange = {
                            bgColorLong = it
                            isDark = Color(it).luminance() < 0.35f
                        },
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = { imagePicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.book_preset_pick_image))
                        }
                        if (!bgImagePath.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    bgImagePath = null
                                    useImageBg = false
                                },
                            ) {
                                Text(stringResource(R.string.book_preset_clear_image))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    ReaderSliderRow(
                        label = stringResource(R.string.book_preset_bg_dim),
                        value = bgDimAlpha,
                        valueRange = 0f..0.75f,
                        display = "${(bgDimAlpha * 100).roundToInt()}%",
                        onChange = { bgDimAlpha = it },
                    )
                }
                ReaderSwitchRow(
                    label = stringResource(R.string.book_preset_dark_mode),
                    checked = isDark,
                    onCheckedChange = { isDark = it },
                )
            }

            // Save actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isNew) {
                    FilledTonalButton(
                        onClick = {
                            val finalName = name.trim().ifEmpty { resources.getString(R.string.book_preset_default_name) }
                            onSave(
                                initial.copy(
                                    name = finalName,
                                    textColor = textColorLong,
                                    bgColor = bgColorLong,
                                    bgImagePath = if (useImageBg) bgImagePath else null,
                                    bgDimAlpha = bgDimAlpha,
                                    isDark = isDark,
                                ),
                                true,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.book_preset_save_as_new))
                    }
                }
                Button(
                    onClick = {
                        val finalName = name.trim().ifEmpty { resources.getString(R.string.book_preset_default_name) }
                        onSave(
                            initial.copy(
                                name = finalName,
                                textColor = textColorLong,
                                bgColor = bgColorLong,
                                bgImagePath = if (useImageBg) bgImagePath else null,
                                bgDimAlpha = bgDimAlpha,
                                isDark = isDark,
                            ),
                            isNew,
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.book_preset_save))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * Manage and reorder reading theme presets (move up/down, edit, delete custom, add new).
 */
@Composable
private fun ThemePresetManageSheet(
    presets: List<ReaderThemePreset>,
    activeId: String,
    onReorder: (List<ReaderThemePreset>) -> Unit,
    onEdit: (ReaderThemePreset) -> Unit,
    onDelete: (ReaderThemePreset) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    XmSheet(onDismissRequest = onDismiss) {
        SheetHeader(
            title = stringResource(R.string.book_preset_manage),
            action = {
                TextButton(onClick = onCreateNew) {
                    Text(stringResource(R.string.book_preset_new))
                }
            },
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(presets, key = { _, p -> p.id }) { idx, preset ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (preset.id == activeId) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onEdit(preset) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(preset.bgColor))
                                .border(
                                    BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    RoundedCornerShape(10.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            preset.bgImagePath?.takeIf { File(it).exists() }?.let { path ->
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(
                                text = stringResource(R.string.book_reader_theme_sample),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(preset.textColor),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = presetDisplayName(preset),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val copy = presets.toMutableList()
                                    val moved = copy.removeAt(idx)
                                    copy.add(idx - 1, moved)
                                    onReorder(copy)
                                }
                            },
                            enabled = idx > 0,
                        ) {
                            Icon(
                                XmIcons.Filled.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.book_preset_move_up),
                            )
                        }
                        IconButton(
                            onClick = {
                                if (idx < presets.lastIndex) {
                                    val copy = presets.toMutableList()
                                    val moved = copy.removeAt(idx)
                                    copy.add(idx + 1, moved)
                                    onReorder(copy)
                                }
                            },
                            enabled = idx < presets.lastIndex,
                        ) {
                            Icon(
                                XmIcons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.book_preset_move_down),
                            )
                        }
                        IconButton(onClick = { onEdit(preset) }) {
                            Icon(
                                XmIcons.Outlined.Edit,
                                contentDescription = stringResource(R.string.book_preset_edit),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (!preset.builtIn && presets.size > 1) {
                            IconButton(onClick = { onDelete(preset) }) {
                                Icon(
                                    XmIcons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.book_sources_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ColorSwatchStrip(
    colors: List<Long>,
    selected: Long,
    onSelect: (Long) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(colors, key = { it }) { c ->
            val color = Color(c)
            val isSel = (c and 0xFFFFFFL) == (selected and 0xFFFFFFL)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        BorderStroke(
                            width = if (isSel) 2.dp else 1.dp,
                            color = if (isSel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        CircleShape,
                    )
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSel) {
                    Icon(
                        XmIcons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun RgbSliders(
    colorLong: Long,
    onChange: (Long) -> Unit,
) {
    val c = Color(colorLong)
    var r = (c.red * 255f).roundToInt()
    var g = (c.green * 255f).roundToInt()
    var b = (c.blue * 255f).roundToInt()

    fun emit(nr: Int, ng: Int, nb: Int) {
        val packed = Color(nr / 255f, ng / 255f, nb / 255f, 1f).toArgb().toLong() and 0xFFFFFFFFL
        onChange(packed)
    }

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        CompactColorSlider(r, Color(0xFFD9534F)) { r = it; emit(r, g, b) }
        CompactColorSlider(g, Color(0xFF4CAF50)) { g = it; emit(r, g, b) }
        CompactColorSlider(b, Color(0xFF3F88C5)) { b = it; emit(r, g, b) }
    }
}

@Composable
private fun CompactColorSlider(
    value: Int,
    dotColor: Color,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(26.dp),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun SheetSectionCard(
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            content()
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(64.dp),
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
