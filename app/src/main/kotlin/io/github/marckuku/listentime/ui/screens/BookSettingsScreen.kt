package io.github.marckuku.listentime.ui.screens

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReadMode
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SplicedSettingsGroup
import io.github.marckuku.listentime.ui.components.SplicedSettingsRow
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietSelectable
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@StringRes
internal fun PageAnimMode.labelRes(): Int = when (this) {
    PageAnimMode.Cover -> R.string.book_reader_anim_cover
    PageAnimMode.Slide -> R.string.book_reader_anim_slide
    PageAnimMode.Fade -> R.string.book_reader_anim_fade
    PageAnimMode.Scroll -> R.string.book_reader_anim_scroll
    PageAnimMode.None -> R.string.book_reader_anim_none
}

internal fun PageAnimMode.icon(): ImageVector = when (this) {
    PageAnimMode.Cover -> XmIcons.Outlined.FlipToFront
    PageAnimMode.Slide -> XmIcons.Outlined.ViewCarousel
    PageAnimMode.Fade -> XmIcons.Outlined.BlurOn
    PageAnimMode.Scroll -> XmIcons.Outlined.SwapVert
    PageAnimMode.None -> XmIcons.Outlined.Block
}

internal fun ReaderSettings.withPageMode(mode: PageAnimMode) =
    copy(pageAnim = mode, readMode = if (mode == PageAnimMode.Scroll) ReadMode.Scroll else ReadMode.Paged)

@Composable
internal fun BookSettingsPage(
    bookManager: BookManager,
    onOpenSources: () -> Unit,
    onOpenTts: () -> Unit,
    onBack: () -> Unit,
) {
    val sources by bookManager.sources.collectAsStateWithLifecycle()
    val httpTtsSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }

    var cacheBytes by remember { mutableLongStateOf(0L) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showAnimDialog by rememberSaveable { mutableStateOf(false) }
    var showPrefetchDialog by rememberSaveable { mutableStateOf(false) }
    var showConcurrencyDialog by rememberSaveable { mutableStateOf(false) }
    var showClearCacheDialog by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { bookManager.chapterCache.totalSizeBytes() }
    }

    BrowsePage(stringResource(R.string.settings_book_settings), onBack) {
        SettingsPage {
            SplicedSettingsGroup(R.string.book_settings_section_sources) {
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_sources_title),
                        icon = XmIcons.Outlined.LibraryBooks,
                        tone = SettingsTone.Book,
                        supporting = if (sources.isEmpty()) {
                            stringResource(R.string.book_settings_sources_empty)
                        } else {
                            stringResource(R.string.book_settings_sources_hint, enabledCount, sources.size)
                        },
                        showChevron = true,
                        onClick = onOpenSources,
                    )
                }
                item { shape ->
                    val activeHttpTts = httpTtsSources.firstOrNull { it.id == settings.ttsHttpSourceId }
                        ?: httpTtsSources.firstOrNull()
                    val ttsSummary = if (settings.ttsEngineType == TtsEngineType.Http && activeHttpTts != null) {
                        stringResource(R.string.book_tts_summary_http, activeHttpTts.name, settings.ttsSpeechRate)
                    } else {
                        stringResource(R.string.book_tts_summary_system, settings.ttsSpeechRate)
                    }
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_tts_settings_title),
                        icon = XmIcons.Outlined.Headphones,
                        tone = SettingsTone.Listen,
                        supporting = ttsSummary,
                        showChevron = true,
                        onClick = onOpenTts,
                    )
                }
            }

            SplicedSettingsGroup(R.string.book_settings_section_layout) {
                item { shape ->
                    ReaderLayoutPreviewCard(
                        shape = shape,
                        settings = settings,
                        onAdjust = { showAppearance = true },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_page_anim),
                        icon = settings.pageAnim.icon(),
                        tone = SettingsTone.Book,
                        endValue = stringResource(settings.pageAnim.labelRes()),
                        showDropdownCaret = true,
                        onClick = { showAnimDialog = true },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_volume_turn),
                        icon = XmIcons.Outlined.VolumeUp,
                        tone = SettingsTone.Neutral,
                        checked = settings.volumeKeyTurnPage,
                        onClick = {
                            bookManager.updateReaderSettings { it.copy(volumeKeyTurnPage = !it.volumeKeyTurnPage) }
                        },
                        trailing = { XmSwitch(checked = settings.volumeKeyTurnPage, onCheckedChange = null) },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_reader_keep_screen_on),
                        icon = XmIcons.Outlined.LightMode,
                        tone = SettingsTone.Neutral,
                        checked = settings.keepScreenOn,
                        onClick = {
                            bookManager.updateReaderSettings { it.copy(keepScreenOn = !it.keepScreenOn) }
                        },
                        trailing = { XmSwitch(checked = settings.keepScreenOn, onCheckedChange = null) },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_immersive),
                        icon = XmIcons.Outlined.Fullscreen,
                        tone = SettingsTone.Neutral,
                        checked = settings.immersiveStatusBar,
                        onClick = {
                            bookManager.updateReaderSettings { it.copy(immersiveStatusBar = !it.immersiveStatusBar) }
                        },
                        trailing = { XmSwitch(checked = settings.immersiveStatusBar, onCheckedChange = null) },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_reset_reader),
                        icon = XmIcons.Outlined.RestartAlt,
                        tone = SettingsTone.Neutral,
                        onClick = {
                            bookManager.updateReaderSettings {
                                ReaderSettings(
                                    theme = it.theme,
                                    activePresetId = it.activePresetId,
                                    themePresets = it.themePresets,
                                    pageAnim = it.pageAnim,
                                    readMode = it.readMode,
                                    followSystemBrightness = it.followSystemBrightness,
                                    brightness = it.brightness,
                                    volumeKeyTurnPage = it.volumeKeyTurnPage,
                                    keepScreenOn = it.keepScreenOn,
                                    immersiveStatusBar = it.immersiveStatusBar,
                                    prefetchChapterCount = it.prefetchChapterCount,
                                    ttsHighlightColor = it.ttsHighlightColor,
                                    cacheConcurrency = it.cacheConcurrency,
                                    ttsEngineType = it.ttsEngineType,
                                    ttsSystemEnginePkg = it.ttsSystemEnginePkg,
                                    ttsSystemVoiceName = it.ttsSystemVoiceName,
                                    ttsHttpSourceId = it.ttsHttpSourceId,
                                    ttsSpeechRate = it.ttsSpeechRate,
                                    ttsPitch = it.ttsPitch,
                                    ttsAutoNextChapter = it.ttsAutoNextChapter,
                                    ttsFollowPage = it.ttsFollowPage,
                                )
                            }
                            scope.launch {
                                snackbar?.showSnackbar(resources.getString(R.string.book_settings_reset_done))
                            }
                        },
                    )
                }
            }

            SplicedSettingsGroup(R.string.book_settings_section_cache) {
                item { shape ->
                    val prefetchLabel = if (settings.prefetchChapterCount <= 0) {
                        stringResource(R.string.book_settings_prefetch_off)
                    } else {
                        stringResource(R.string.book_settings_prefetch_count, settings.prefetchChapterCount)
                    }
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_prefetch),
                        icon = XmIcons.Outlined.Downloading,
                        tone = SettingsTone.Amber,
                        supporting = stringResource(R.string.book_settings_prefetch_hint),
                        endValue = prefetchLabel,
                        showDropdownCaret = true,
                        onClick = { showPrefetchDialog = true },
                    )
                }
                item { shape ->
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_cache_concurrency),
                        icon = XmIcons.Outlined.Speed,
                        tone = SettingsTone.Neutral,
                        supporting = stringResource(R.string.book_settings_concurrency_hint),
                        endValue = stringResource(
                            R.string.book_settings_cache_concurrency_value,
                            settings.cacheConcurrency.coerceIn(1, 8),
                        ),
                        showDropdownCaret = true,
                        onClick = { showConcurrencyDialog = true },
                    )
                }
                item { shape ->
                    val hasCache = cacheBytes > 0L
                    SplicedSettingsRow(
                        shape = shape,
                        title = stringResource(R.string.book_settings_offline_cache),
                        icon = XmIcons.Outlined.Storage,
                        tone = SettingsTone.Danger,
                        supporting = if (hasCache) {
                            Formatter.formatShortFileSize(context, cacheBytes)
                        } else {
                            stringResource(R.string.book_settings_cache_count_zero)
                        },
                        enabled = hasCache,
                        onClick = if (hasCache) ({ showClearCacheDialog = true }) else null,
                        trailing = {
                            SettingsPillButton(
                                label = stringResource(R.string.settings_action_clear),
                                danger = true,
                                enabled = hasCache,
                                onClick = { showClearCacheDialog = true },
                            )
                        },
                    )
                }
            }
        }
    }

    if (showAppearance) {
        BookReaderSettingsSheet(
            settings = settings,
            settingsStore = bookManager.readerSettingsStore,
            onUpdate = bookManager::updateReaderSettings,
            onDismiss = { showAppearance = false },
        )
    }

    if (showClearCacheDialog) {
        val sizeText = Formatter.formatShortFileSize(context, cacheBytes)
        XmAlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text(stringResource(R.string.book_settings_cache_clear_title)) },
            text = { Text(stringResource(R.string.book_settings_cache_clear_body, sizeText)) },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCacheDialog = false
                        scope.launch {
                            withContext(Dispatchers.IO) { bookManager.chapterCache.clearAll() }
                            cacheBytes = 0L
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_clear), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    if (showAnimDialog) {
        XmAlertDialog(
            onDismissRequest = { showAnimDialog = false },
            title = { Text(stringResource(R.string.book_settings_page_anim)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    PageAnimMode.entries.forEach { option ->
                        val selected = settings.pageAnim == option
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .quietSelectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        bookManager.updateReaderSettings { it.withPageMode(option) }
                                        showAnimDialog = false
                                    },
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(option.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Text(stringResource(option.labelRes()), Modifier.weight(1f))
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnimDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showPrefetchDialog) {
        val options = listOf(0, 1, 3, 5, 10, 20)
        XmAlertDialog(
            onDismissRequest = { showPrefetchDialog = false },
            title = { Text(stringResource(R.string.book_settings_prefetch)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    options.forEach { count ->
                        val selected = settings.prefetchChapterCount == count
                        val label = if (count == 0) {
                            stringResource(R.string.book_settings_prefetch_off)
                        } else {
                            stringResource(R.string.book_settings_prefetch_count, count)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .quietSelectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        bookManager.updateReaderSettings { it.copy(prefetchChapterCount = count) }
                                        showPrefetchDialog = false
                                    },
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, Modifier.weight(1f))
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrefetchDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showConcurrencyDialog) {
        val options = listOf(1, 2, 4, 6, 8)
        val current = settings.cacheConcurrency.coerceIn(1, 8)
        XmAlertDialog(
            onDismissRequest = { showConcurrencyDialog = false },
            title = { Text(stringResource(R.string.book_settings_cache_concurrency)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    options.forEach { count ->
                        val selected = current == count
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .quietSelectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        bookManager.updateReaderSettings { it.copy(cacheConcurrency = count) }
                                        showConcurrencyDialog = false
                                    },
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.book_settings_cache_concurrency_value, count),
                                Modifier.weight(1f),
                            )
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showConcurrencyDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ReaderLayoutPreviewCard(
    shape: Shape,
    settings: ReaderSettings,
    onAdjust: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val splicedPalette = rememberSettingsSplicedPalette()
    val readerPalette = resolveActivePalette(settings)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = splicedPalette.cardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(role = Role.Button, onClick = onAdjust)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_settings_preview_label),
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
                SettingsPillButton(
                    label = stringResource(R.string.book_settings_preview_adjust),
                    onClick = onAdjust,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(readerPalette.background)
                    .border(
                        width = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                val previewSize = settings.fontSizeSp.coerceIn(12f, 24f)
                Text(
                    text = stringResource(R.string.book_settings_preview_sample),
                    color = readerPalette.text,
                    fontSize = previewSize.sp,
                    lineHeight = (previewSize * settings.lineHeightMultiplier).sp,
                    fontWeight = settings.fontWeight.toComposeWeight(),
                    letterSpacing = settings.letterSpacingEm.em,
                )
            }
        }
    }
}
