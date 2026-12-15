package io.github.marckuku.listentime.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.media.HistoryUploadFeedback
import io.github.marckuku.listentime.core.media.HistoryUploader
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SplicedGroupScope
import io.github.marckuku.listentime.ui.components.SplicedSettingsRow
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.icons.XmIcons

@Composable
internal fun SplicedGroupScope.historyUploadItems(uploader: HistoryUploader) {
    val state by uploader.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val canChange = state.ready && !state.saving && !state.consentError

    item { shape ->
        SplicedSettingsRow(
            shape = shape,
            title = stringResource(R.string.history_upload_title),
            icon = XmIcons.Outlined.CloudUpload,
            tone = SettingsTone.Listen,
            supporting = stringResource(if (state.enabled) R.string.history_upload_on_hint else R.string.history_upload_off_hint),
            enabled = canChange,
            checked = state.enabled,
            onClick = { if (state.enabled) uploader.setEnabled(false) else confirm = true },
            trailing = { XmSwitch(checked = state.enabled, onCheckedChange = null, enabled = canChange) },
        )

        if (confirm && canChange && !state.enabled) {
            XmAlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(stringResource(R.string.history_upload_confirm_title)) },
                text = { Text(stringResource(R.string.history_upload_confirm_body)) },
                confirmButton = {
                    SettingsPillButton(
                        label = stringResource(R.string.history_upload_enable),
                        primary = true,
                        onClick = { confirm = false; uploader.setEnabled(true) },
                    )
                },
                dismissButton = {
                    SettingsPillButton(
                        label = stringResource(R.string.action_cancel),
                        onClick = { confirm = false },
                    )
                },
            )
        }
    }

    if (state.consentError) {
        item { shape ->
            SplicedSettingsRow(
                shape = shape,
                title = stringResource(R.string.action_retry),
                icon = XmIcons.Outlined.ErrorOutline,
                tone = SettingsTone.Danger,
                supporting = stringResource(R.string.history_upload_setting_error),
                onClick = uploader::retryConsent,
                trailing = {
                    SettingsPillButton(
                        label = stringResource(R.string.settings_action_retry),
                        onClick = uploader::retryConsent,
                    )
                },
            )
        }
    } else if (state.enabled) {
        val feedback = when {
            state.sending -> R.string.history_upload_sending
            state.feedback == HistoryUploadFeedback.Uploaded -> R.string.history_upload_done
            state.feedback == HistoryUploadFeedback.Failed -> R.string.history_upload_failed
            state.feedback == HistoryUploadFeedback.SignIn -> R.string.history_upload_sign_in
            else -> R.string.history_upload_waiting
        }
        val dotColor = when {
            state.feedback == HistoryUploadFeedback.Failed -> MaterialTheme.colorScheme.error
            state.sending || state.feedback == HistoryUploadFeedback.SignIn -> Color(0xFFD9822B)
            else -> MaterialTheme.colorScheme.primary
        }
        item { shape ->
            SplicedSettingsRow(
                shape = shape,
                title = stringResource(feedback),
                icon = XmIcons.Outlined.Sync,
                tone = SettingsTone.Neutral,
                statusDotColor = dotColor,
                supporting = stringResource(R.string.history_upload_title),
                enabled = !state.sending,
                onClick = uploader::retry,
                trailing = {
                    SettingsPillButton(
                        label = stringResource(R.string.settings_action_sync_now),
                        enabled = !state.sending,
                        onClick = uploader::retry,
                    )
                },
            )
        }
    }
}
