package io.github.marckuku.listentime.ui.screens

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReadMode
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettingsCard
import io.github.marckuku.listentime.ui.components.SettingsDivider
import io.github.marckuku.listentime.ui.components.SettingsRow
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

/**
 * 我的 → 读书设置: mirrors 听书设置 and 音乐设置 cleanly — book sources, default reading controls and chapter cache.
 */
@Composable
internal fun BookSettingsPage(
    bookManager: BookManager,
    onOpenSources: () -> Unit,
    onBack: () -> Unit,
) {
    val sources by bookManager.sources.collectAsStateWithLifecycle()
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }

    var cacheBytes by remember { mutableLongStateOf(0L) }
    var showAnimDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { bookManager.chapterCache.totalSizeBytes() }
    }

    BrowsePage(stringResource(R.string.settings_book_settings), onBack) {
        SettingsPage {
            SettingsCard {
                SettingsRow(
                    title = stringResource(R.string.book_sources_title),
                    icon = XmIcons.Outlined.MenuBook,
                    supporting = if (sources.isEmpty()) {
                        stringResource(R.string.book_settings_sources_empty)
                    } else {
                        stringResource(R.string.book_settings_sources_hint, enabledCount, sources.size)
                    },
                    onClick = onOpenSources,
                )
            }

            SettingsCard {
                SettingsRow(
                    title = stringResource(R.string.book_settings_page_anim),
                    icon = XmIcons.Outlined.SwapHoriz,
                    supporting = stringResource(settings.pageAnim.labelRes()),
                    onClick = { showAnimDialog = true },
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_settings_volume_turn),
                    icon = XmIcons.Outlined.VolumeUp,
                    role = Role.Switch,
                    onClick = {
                        bookManager.updateReaderSettings { it.copy(volumeKeyTurnPage = !it.volumeKeyTurnPage) }
                    },
                    trailing = {
                        Switch(
                            checked = settings.volumeKeyTurnPage,
                            onCheckedChange = { checked ->
                                bookManager.updateReaderSettings { it.copy(volumeKeyTurnPage = checked) }
                            },
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_reader_keep_screen_on),
                    icon = XmIcons.Outlined.LightMode,
                    role = Role.Switch,
                    onClick = {
                        bookManager.updateReaderSettings { it.copy(keepScreenOn = !it.keepScreenOn) }
                    },
                    trailing = {
                        Switch(
                            checked = settings.keepScreenOn,
                            onCheckedChange = { checked ->
                                bookManager.updateReaderSettings { it.copy(keepScreenOn = checked) }
                            },
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_settings_immersive),
                    icon = XmIcons.Outlined.VisibilityOff,
                    role = Role.Switch,
                    onClick = {
                        bookManager.updateReaderSettings { it.copy(immersiveStatusBar = !it.immersiveStatusBar) }
                    },
                    trailing = {
                        Switch(
                            checked = settings.immersiveStatusBar,
                            onCheckedChange = { checked ->
                                bookManager.updateReaderSettings { it.copy(immersiveStatusBar = checked) }
                            },
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_settings_reset_reader),
                    icon = XmIcons.Outlined.RestartAlt,
                    onClick = {
                        bookManager.updateReaderSettings {
                            ReaderSettings(
                                theme = it.theme,
                                activePresetId = it.activePresetId,
                                themePresets = it.themePresets,
                                pageAnim = it.pageAnim,
                                readMode = it.readMode,
                                volumeKeyTurnPage = it.volumeKeyTurnPage,
                                keepScreenOn = it.keepScreenOn,
                                immersiveStatusBar = it.immersiveStatusBar,
                            )
                        }
                    },
                )
            }

            SettingsCard {
                SettingsRow(
                    title = stringResource(R.string.book_settings_cache_title),
                    icon = XmIcons.Outlined.DeleteOutline,
                    supporting = Formatter.formatShortFileSize(context, cacheBytes),
                    enabled = cacheBytes > 0L,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { bookManager.chapterCache.clearAll() }
                            cacheBytes = 0L
                            snackbar?.showSnackbar(resources.getString(R.string.book_settings_cache_cleared))
                        }
                    },
                )
            }
        }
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
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        bookManager.updateReaderSettings {
                                            it.copy(
                                                pageAnim = option,
                                                readMode = if (option == PageAnimMode.Scroll) ReadMode.Scroll else ReadMode.Paged,
                                            )
                                        }
                                        showAnimDialog = false
                                    },
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Spacer(Modifier.width(16.dp))
                            Text(stringResource(option.labelRes()))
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
}
