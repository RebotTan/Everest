package io.github.marckuku.listentime.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.settings.AppLanguage
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SplicedSettingsGroup
import io.github.marckuku.listentime.ui.components.SplicedSettingsRow
import io.github.marckuku.listentime.ui.components.rememberBottomBarClearance
import io.github.marckuku.listentime.ui.components.softVerticalScroll
import io.github.marckuku.listentime.ui.icons.XmIcons

enum class MeSettingSection {
    Listen,
    Appearance,
    Downloads,
    Ai,
    Backup,
    About,
}

/**
 * What 我的 holds: Content (听书), General, and Data & more — rendered as clean M3 Expressive spliced cards on a
 * neutral canvas. Accounts live exclusively inside 听书设置 -> 喜马拉雅账号.
 */
@Composable
internal fun SettingsGroups(
    listenSummary: String?,
    appearanceSummary: String?,
    downloadsSummary: String?,
    aiSummary: String? = null,
    versionEndLabel: String?,
    language: AppLanguage,
    onLanguage: () -> Unit,
    onDownloads: () -> Unit,
    onAiSettings: () -> Unit = {},
    onListen: () -> Unit,
    onAppearance: () -> Unit,
    onBackup: () -> Unit,
    onAbout: () -> Unit,
    selectedSection: MeSettingSection? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(XmLayout.SectionGap)) {
        SplicedSettingsGroup(R.string.settings_content_section) {
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.settings_listen_settings),
                    icon = XmIcons.Outlined.Headphones,
                    tone = SettingsTone.Listen,
                    supporting = listenSummary,
                    selected = selectedSection == MeSettingSection.Listen,
                    showChevron = selectedSection == null,
                    onClick = onListen,
                )
            }
        }
        SplicedSettingsGroup(R.string.settings_general_section) {
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.settings_appearance),
                    icon = XmIcons.Outlined.Palette,
                    tone = SettingsTone.Amber,
                    supporting = appearanceSummary,
                    selected = selectedSection == MeSettingSection.Appearance,
                    showChevron = selectedSection == null,
                    onClick = onAppearance,
                )
            }
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.setting_language),
                    icon = XmIcons.Outlined.Language,
                    tone = SettingsTone.Neutral,
                    endValue = languageLabel(language),
                    showDropdownCaret = true,
                    onClick = onLanguage,
                )
            }
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.downloads_title),
                    icon = XmIcons.Outlined.Download,
                    tone = SettingsTone.Listen,
                    supporting = downloadsSummary,
                    selected = selectedSection == MeSettingSection.Downloads,
                    showChevron = selectedSection == null,
                    onClick = onDownloads,
                )
            }
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.settings_ai_service),
                    icon = XmIcons.Outlined.AutoAwesome,
                    tone = SettingsTone.Indigo,
                    supporting = aiSummary,
                    selected = selectedSection == MeSettingSection.Ai,
                    showChevron = selectedSection == null,
                    onClick = onAiSettings,
                )
            }
        }
        SplicedSettingsGroup(R.string.settings_data_other_section) {
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.settings_backup),
                    icon = XmIcons.Outlined.CloudUpload,
                    tone = SettingsTone.Neutral,
                    selected = selectedSection == MeSettingSection.Backup,
                    showChevron = selectedSection == null,
                    onClick = onBackup,
                )
            }
            item { shape ->
                SplicedSettingsRow(
                    shape = shape,
                    title = stringResource(R.string.settings_about),
                    icon = XmIcons.Outlined.Info,
                    tone = SettingsTone.Neutral,
                    endValue = versionEndLabel,
                    selected = selectedSection == MeSettingSection.About,
                    showChevron = selectedSection == null,
                    onClick = onAbout,
                )
            }
        }
    }
}

/** One titled group of cards, headed the way legacy settings pages head their own rows. */
@Composable
internal fun SettingsGroup(@StringRes label: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(XmLayout.ItemGap)) {
        Text(
            stringResource(label), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = XmLayout.PagePadding),
        )
        content()
    }
}

/**
 * The body of a settings page: cards down one column, narrow enough to read and scrollable when they do not fit, so a
 * tablet does not stretch rows across the whole window.
 */
@Composable
internal fun SettingsPage(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxSize().softVerticalScroll()
                .padding(top = 8.dp, bottom = rememberBottomBarClearance(24.dp)),
            verticalArrangement = Arrangement.spacedBy(XmLayout.SectionGap),
            content = content,
        )
    }
}
