package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.media.EpisodeMediaCache
import io.github.marckuku.listentime.core.media.HistoryUploader
import io.github.marckuku.listentime.core.speech.TranscriptManager
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.SettingsAvatarBadge
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SplicedSettingsGroup
import io.github.marckuku.listentime.ui.components.SplicedSettingsRow
import io.github.marckuku.listentime.ui.icons.XmIcons

/**
 * 听书设置: Ximalaya account & playback progress upload, offline episode cache, and on-device speech-to-text settings
 * including all modified album glossaries.
 */
@Composable
internal fun ListenSettingsPage(
    accounts: AccountsState? = null,
    accountAvatars: Map<String, String> = emptyMap(),
    accountBusy: Boolean = false,
    accountErrorCode: String? = null,
    onAccounts: () -> Unit = {},
    onLogin: () -> Unit = {},
    uploader: HistoryUploader?,
    episodeCache: EpisodeMediaCache?,
    speech: TranscriptManager? = null,
    onOpenGlossaries: () -> Unit = {},
    onBack: () -> Unit,
) {
    BrowsePage(stringResource(R.string.settings_listen_settings), onBack) {
        SettingsPage {
            if (accountBusy || accountErrorCode != null) {
                Box(Modifier.padding(horizontal = XmLayout.PagePadding)) {
                    AccountOperationFeedback(accountBusy, accountErrorCode)
                }
            }
            if (accounts != null || uploader != null) {
                SplicedSettingsGroup(R.string.settings_listen_account_sync) {
                    if (accounts != null) {
                        val primary = (accounts as? AccountsState.Ready)?.accounts?.firstOrNull { it.primary }
                        val addable = accounts is AccountsState.Ready && primary == null
                        val tone = if (accounts is AccountsState.Unavailable || primary?.expired == true) {
                            SettingsTone.Danger
                        } else {
                            SettingsTone.Listen
                        }
                        val avatar = primary?.let { accountAvatars[it.identity] }
                        val supporting = when (accounts) {
                            AccountsState.Loading -> stringResource(R.string.settings_ximalaya_loading_hint)
                            AccountsState.Unavailable -> stringResource(R.string.settings_ximalaya_error_hint)
                            is AccountsState.Ready -> when {
                                primary == null -> stringResource(R.string.settings_ximalaya_signed_out_hint)
                                primary.expired -> stringResource(R.string.settings_ximalaya_expired_summary, primary.uid)
                                else -> stringResource(
                                    R.string.settings_ximalaya_primary_summary,
                                    primary.uid,
                                    quotaText(primary),
                                )
                            }
                        }
                        item { shape ->
                            SplicedSettingsRow(
                                shape = shape,
                                title = stringResource(R.string.settings_ximalaya_account),
                                leading = {
                                    SettingsAvatarBadge(
                                        url = avatar,
                                        fallbackText = primary?.uid?.take(1),
                                        icon = XmIcons.Outlined.Person,
                                        tone = tone,
                                    )
                                },
                                supporting = supporting,
                                showChevron = true,
                                onClick = if (addable) onLogin else onAccounts,
                            )
                        }
                    }
                    if (uploader != null) {
                        historyUploadItems(uploader)
                    }
                }
            }
            if (episodeCache != null) {
                SplicedSettingsGroup(R.string.settings_storage_cache) {
                    episodeCacheItem(episodeCache)
                }
            }
            if (speech != null) {
                SpeechSettingsSection(speech, onOpenGlossaries)
            }
        }
    }
}
