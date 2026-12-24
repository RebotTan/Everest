package io.github.marckuku.listentime.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.LocalDockHeight
import io.github.marckuku.listentime.ui.components.SettingsCard
import io.github.marckuku.listentime.ui.components.SettingsDivider
import io.github.marckuku.listentime.ui.components.SettingsRow
import io.github.marckuku.listentime.ui.components.openUrl
import io.github.marckuku.listentime.ui.components.softVerticalScroll
import io.github.marckuku.listentime.ui.icons.XmIcons

/** Who wrote each part of this app, under which licence, and the licence text itself. */
internal enum class License(@StringRes val label: Int, val asset: String) {
    Agpl(R.string.license_agpl, "agpl-3.0-or-later"),
    Apache(R.string.license_apache, "apache-2.0"),
    Mit(R.string.license_mit, "mit"),
}

/**
 * 开源许可: this app, the upstream audiobook projects it builds upon, and the libraries it links.
 * Licence texts ship with the app, so they read the same offline.
 */
@Composable
internal fun LicensesPage(onOpenText: (License) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current

    BrowsePage(stringResource(R.string.settings_licenses), onBack) {
        SettingsPage {
            SettingsGroup(R.string.licenses_own) {
                SettingsCard {
                    SettingsRow(
                        stringResource(R.string.about_app_name),
                        leading = { XmIcons.AppLogo(24.dp) },
                        supporting = stringResource(License.Agpl.label),
                        onClick = { onOpenText(License.Agpl) },
                    )
                }
            }
            SettingsGroup(R.string.licenses_origin) {
                SettingsCard {
                    SettingsRow(
                        stringResource(R.string.licenses_xmplus),
                        icon = XmIcons.Outlined.Headphones,
                        supporting = stringResource(License.Agpl.label),
                        onClick = { openUrl(context, "https://github.com/teikengstudio/XMPlus") },
                    )
                    SettingsDivider()
                    SettingsRow(
                        stringResource(R.string.licenses_downloader),
                        icon = XmIcons.Outlined.CloudUpload,
                        supporting = stringResource(License.Agpl.label),
                        onClick = { openUrl(context, "https://github.com/sld272/Ximalaya-Downloader-Next") },
                    )
                }
            }
            SettingsGroup(R.string.licenses_dependencies) {
                SettingsCard {
                    LicenseRow(License.Apache, R.string.licenses_libs_apache, onOpenText)
                    SettingsDivider()
                    LicenseRow(License.Mit, R.string.licenses_libs_mit, onOpenText)
                }
            }
        }
    }
}

/** One licence with the names it covers, which opens the text. */
@Composable
private fun LicenseRow(license: License, @StringRes libraries: Int, onOpenText: (License) -> Unit) {
    SettingsRow(
        stringResource(license.label),
        supporting = stringResource(libraries),
        onClick = { onOpenText(license) },
    )
}

/** A licence read in place: the whole text, selectable, so a copy can be kept elsewhere. */
@Composable
internal fun LicenseTextPage(license: License, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember(license) {
        runCatching { context.assets.open("licenses/${license.asset}.txt").use { it.readBytes().decodeToString() } }
            .getOrDefault("")
    }

    BrowsePage(stringResource(license.label), onBack) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = XmLayout.ContentWidth)
                    .fillMaxSize()
                    .softVerticalScroll()
                    .padding(bottom = LocalDockHeight.current)
                    .padding(horizontal = XmLayout.PagePadding, vertical = XmLayout.SectionGap),
            ) {
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
