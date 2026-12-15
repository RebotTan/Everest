package io.github.marckuku.listentime.ui.screens

import io.github.marckuku.listentime.ui.components.softScrollEdges
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.account.*
import io.github.marckuku.listentime.core.designsystem.*
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.components.rememberBottomBarClearance
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.SettingsAvatarBadge
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietToggleable
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal fun AccountScaffold(title: Int, onBack: () -> Unit, content: @Composable () -> Unit) {
    BrowsePage(stringResource(title), onBack) {
        content()
    }
}

@Composable
internal fun AccountsContent(
    state: AccountsState, busy: Boolean, errorCode: String?, onBack: () -> Unit, onImport: () -> Unit,
    onPrimary: (String) -> Unit, onRemove: (String) -> Unit, onRefresh: (String) -> Unit, onRetry: () -> Unit,
    onReimport: (String) -> Unit = {}, onClaim: (String) -> Unit = {}, onResume: (String) -> Unit = {},
    onAutoClaim: (Boolean) -> Unit = {}, avatars: Map<String, String> = emptyMap(),
) {
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var rewardPrompt by rememberSaveable { mutableStateOf<RewardPrompt?>(null) }
    var rewardTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val accounts = (state as? AccountsState.Ready)?.accounts.orEmpty()
    AccountScaffold(R.string.account_manage, onBack) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val edgeState = rememberLazyListState()
            LazyColumn(Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxWidth().softScrollEdges(edgeState), state = edgeState,
                contentPadding = PaddingValues(start = XmLayout.PagePadding, top = XmLayout.PagePadding,
                    end = XmLayout.PagePadding, bottom = rememberBottomBarClearance(XmLayout.PagePadding)), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { AccountOperationFeedback(busy, errorCode) }
                when (state) {
                    AccountsState.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    AccountsState.Unavailable -> item { AccountReadError(onRetry, busy) }
                    is AccountsState.Ready -> {
                        if (accounts.isEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                AccountAvatar()
                                Text(stringResource(R.string.account_empty), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        if (accounts.isNotEmpty()) item {
                            SwitchRow(R.string.reward_auto, R.string.reward_auto_summary, state.autoClaim, !busy) {
                                // Turning it on needs a deliberate yes; turning it off never does.
                                if (it) rewardPrompt = RewardPrompt.AutoClaim else onAutoClaim(false)
                            }
                        }
                        items(accounts, key = { it.identity }) { account ->
                            AccountRow(account, avatars[account.identity], busy, { onPrimary(account.identity) }, { removing = account.identity },
                                { onRefresh(account.identity) }, { onReimport(account.identity) },
                                { rewardTarget = account.identity; rewardPrompt = RewardPrompt.Claim },
                                { rewardTarget = account.identity; rewardPrompt = RewardPrompt.Resume })
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Icon(XmIcons.Outlined.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.account_add))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    rewardPrompt?.let { prompt ->
        val account = accounts.firstOrNull { it.identity == rewardTarget }
        if (prompt == RewardPrompt.AutoClaim || account != null) RewardConfirmation(prompt, account?.uid.orEmpty(),
            onConfirm = {
                rewardPrompt = null
                when (prompt) {
                    RewardPrompt.AutoClaim -> onAutoClaim(true)
                    RewardPrompt.Claim -> onClaim(requireNotNull(account).identity)
                    RewardPrompt.Resume -> onResume(requireNotNull(account).identity)
                }
            }, onDismiss = { rewardPrompt = null })
    }
    val target = accounts.firstOrNull { it.identity == removing }
    if (target != null) XmAlertDialog(
        onDismissRequest = { removing = null },
        title = { Text(stringResource(R.string.account_remove_title)) },
        text = { Text(stringResource(R.string.account_remove_detail, accountName(target))) },
        confirmButton = {
            SettingsPillButton(
                label = stringResource(R.string.account_remove),
                danger = true,
                enabled = !busy,
                onClick = { removing = null; onRemove(target.identity) },
            )
        },
        dismissButton = {
            SettingsPillButton(
                label = stringResource(R.string.action_cancel),
                onClick = { removing = null },
            )
        },
    )
}

@Composable
private fun AccountRow(account: AccountSummary, avatar: String?, busy: Boolean, onPrimary: () -> Unit, onRemove: () -> Unit,
    onRefresh: () -> Unit, onImport: () -> Unit, onClaim: () -> Unit, onResume: () -> Unit) {
    var actions by remember { mutableStateOf(false) }
    val palette = rememberSettingsSplicedPalette()
    Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            SettingsAvatarBadge(
                url = avatar,
                fallbackText = account.uid.take(1),
                tone = if (account.expired || account.rewardPaused) SettingsTone.Danger else SettingsTone.Listen,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(accountName(account), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (account.primary) Text(stringResource(R.string.account_primary), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.account_device, account.deviceHint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(R.string.account_quota_value, quotaText(account)), style = MaterialTheme.typography.bodyMedium)
                Text(if (account.expired) stringResource(R.string.account_expired) else checkedText(account),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (account.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (account.rewardPaused) Text(stringResource(R.string.reward_paused), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = { actions = true }, enabled = !busy) {
                Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.account_options, accountName(account)))
            }
        }
    }
    if (actions) AccountActions(account, onDismiss = { actions = false }, onPrimary, onRefresh, onImport, onClaim, onResume, onRemove)
}

/** The per-account actions, as a floating v4.0 sheet matching other settings/player sheets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountActions(account: AccountSummary, onDismiss: () -> Unit, onPrimary: () -> Unit, onRefresh: () -> Unit,
    onImport: () -> Unit, onClaim: () -> Unit, onResume: () -> Unit, onRemove: () -> Unit) {
    FloatingSheet(onDismiss = onDismiss, verticalSpacing = 4.dp) { dismiss ->
        FloatingSheetHeader(title = accountName(account), onDismiss = dismiss)
        Spacer(Modifier.height(4.dp))
        if (!account.primary) AccountAction(XmIcons.Outlined.Star, R.string.account_make_primary) { dismiss(); onPrimary() }
        AccountAction(XmIcons.Outlined.Refresh, R.string.account_refresh) { dismiss(); onRefresh() }
        if (account.rewardPaused) AccountAction(XmIcons.Outlined.PlayArrow, R.string.reward_resume) { dismiss(); onResume() }
        else AccountAction(XmIcons.Outlined.Redeem, R.string.reward_claim) { dismiss(); onClaim() }
        AccountAction(XmIcons.Outlined.Key, R.string.account_reimport) { dismiss(); onImport() }
        AccountAction(XmIcons.Outlined.Delete, R.string.account_remove, destructive = true) { dismiss(); onRemove() }
    }
}

@Composable
private fun AccountAction(icon: ImageVector, @StringRes label: Int, destructive: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsToneBadge(
            icon = icon,
            tone = if (destructive) SettingsTone.Danger else SettingsTone.Neutral,
        )
        Text(
            text = stringResource(label),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (destructive) scheme.error else scheme.onSurface,
        )
    }
}

@Composable
internal fun ImportAccountContent(
    draft: String, makePrimary: Boolean, busy: Boolean, errorCode: String?, onDraft: (String) -> Unit,
    onPrimary: (Boolean) -> Unit, onSubmit: () -> Unit, onBack: () -> Unit,
    recovery: Boolean = false, showPrimaryOption: Boolean = true, onPhoneLogin: () -> Unit = {},
) {
    var visible by remember { mutableStateOf(false) }
    FormPage(XmIcons.Outlined.Key, if (recovery) R.string.account_reimport else R.string.account_import,
        R.string.account_import_detail, onBack) {
        io.github.marckuku.listentime.ui.components.XmTextField(draft, onDraft, Modifier.fillMaxWidth(),
            label = stringResource(R.string.account_login_info),
            enabled = !busy, minLines = 5, maxLines = 8, isError = errorCode != null,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardType = KeyboardType.Password, autoCorrect = false,
            trailingIcon = { IconButton(onClick = { visible = !visible }) {
                io.github.marckuku.listentime.ui.components.XmSwap(visible) { shown ->
                    Icon(if (shown) XmIcons.Outlined.VisibilityOff else XmIcons.Outlined.Visibility,
                        stringResource(if (shown) R.string.account_hide_info else R.string.account_show_info))
                }
            } })
        if (!recovery && showPrimaryOption) PrimaryAccountOption(makePrimary, !busy, onPrimary)
        AccountOperationFeedback(busy, errorCode)
        PrimaryAction(stringResource(if (busy) R.string.account_verifying else R.string.account_import), onSubmit,
            enabled = !busy && draft.isNotBlank())
        Text(stringResource(R.string.account_import_privacy), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!recovery) TextButton(onClick = onPhoneLogin, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.login_use_phone))
        }
    }
}

private enum class RewardPrompt { Claim, Resume, AutoClaim }

@Composable
private fun RewardConfirmation(prompt: RewardPrompt, uid: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val (title, detail, action) = when (prompt) {
        RewardPrompt.Claim -> Triple(R.string.reward_claim_title, stringResource(R.string.reward_claim_detail, uid), R.string.reward_claim)
        RewardPrompt.Resume -> Triple(R.string.reward_resume_title, stringResource(R.string.reward_resume_detail, uid), R.string.reward_resume_confirm)
        RewardPrompt.AutoClaim -> Triple(R.string.reward_auto_title, stringResource(R.string.reward_auto_detail), R.string.reward_auto_enable)
    }
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(detail) },
        confirmButton = {
            SettingsPillButton(
                label = stringResource(action),
                primary = true,
                onClick = onConfirm,
            )
        },
        dismissButton = {
            SettingsPillButton(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

@Composable
private fun SwitchRow(@StringRes title: Int, @StringRes summary: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val palette = rememberSettingsSplicedPalette()
    Surface(shape = RoundedCornerShape(18.dp), color = palette.cardSurface) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .quietToggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(icon = XmIcons.Outlined.Redeem, tone = SettingsTone.Listen)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(title), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(summary), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            XmSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
internal fun PrimaryAccountOption(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .quietToggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.account_make_primary), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun AccountReadError(onRetry: () -> Unit, busy: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.account_read_error), color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = onRetry, enabled = !busy) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
internal fun AccountOperationFeedback(busy: Boolean, errorCode: String?) {
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (errorCode != null) {
        Surface(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(XmIcons.Outlined.ErrorOutline, contentDescription = null)
                Text(stringResource(errorMessage(errorCode)), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@StringRes
private fun errorMessage(code: String): Int = when (code) {
    "invalid_credentials" -> R.string.account_invalid_info
    "credential_mismatch" -> R.string.account_mismatched_info
    "input_too_long" -> R.string.account_input_too_long
    "login_expired", "login_required" -> R.string.account_expired
    "network", "network_error", "http_error" -> R.string.account_network_error
    "uncertain" -> R.string.account_uncertain
    "reward_paused" -> R.string.reward_paused_error
    "reward_rejected" -> R.string.reward_rejected_error
    "invalid_mobile" -> R.string.login_error_mobile
    "invalid_code" -> R.string.login_error_code
    "sms_verify_rejected" -> R.string.login_error_sms_verify
    "sms_send_rejected" -> R.string.login_error_sms_send
    "quick_login_rejected" -> R.string.login_error_quick
    "invalid_captcha", "captcha_reused" -> R.string.login_error_captcha
    "challenge_invalid", "challenge_expired" -> R.string.login_error_challenge
    "rate_limited", "sms_cooldown" -> R.string.account_rate_limited
    "invalid_quota", "invalid_json", "invalid_response", "protocol", "response_too_large" -> R.string.account_verification_error
    "account_read_failed" -> R.string.account_read_error
    "account_write_failed" -> R.string.account_write_error
    else -> R.string.account_operation_error
}

/** The primary-account choice only means something once another account exists. */
internal val AccountsState.hasAccounts: Boolean
    get() = this is AccountsState.Ready && accounts.isNotEmpty()

@Composable
internal fun accountName(account: AccountSummary): String = stringResource(R.string.account_name, account.uid)

@Composable
internal fun quotaText(account: AccountSummary): String = listeningTimeText(account.quota.remainingSeconds)

/** Listening time as hours and minutes, or 不足 1 分钟 below a minute. */
@Composable
internal fun listeningTimeText(seconds: Long): String {
    val format = NumberFormat.getIntegerInstance()
    return if (seconds in 1..59) stringResource(R.string.account_quota_less_minute)
        else stringResource(R.string.account_quota_duration, format.format(seconds / 3600), format.format(seconds % 3600 / 60))
}

@Composable
internal fun checkedText(account: AccountSummary): String = stringResource(R.string.account_checked,
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(account.quota.checkedAt.toEpochMilliseconds())))

@XmPreviews
@Composable
private fun ImportPreview() = XmPreview { ImportAccountContent("", true, false, null, {}, {}, {}, {}) }
