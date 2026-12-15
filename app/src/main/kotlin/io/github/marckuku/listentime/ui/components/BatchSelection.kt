package io.github.marckuku.listentime.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.icons.XmIcons

/** Null means browsing. Empty means the user entered selection before picking any rows. */
internal class BatchSelection<K> {
    private var selection by mutableStateOf<Set<K>?>(null)
    val active get() = selection != null
    val keys get() = selection.orEmpty()

    fun start() { selection = emptySet() }
    fun close() { selection = null }
    fun toggle(key: K) = toggleGroup(setOf(key))
    fun toggleGroup(group: Set<K>) {
        selection = if (keys.containsAll(group)) keys - group else keys + group
    }
    fun retain(available: Set<K>) {
        if (active) selection = if (available.isEmpty()) null else keys.intersect(available)
    }
}

@Composable
internal fun <K> rememberBatchSelection(available: Set<K>, scope: Any? = Unit): BatchSelection<K> {
    val selection = remember(scope) { BatchSelection<K>() }
    LaunchedEffect(selection, available) { selection.retain(available) }
    BackHandler(selection.active) { selection.close() }
    return selection
}

@Composable
internal fun <K> BatchButton(selection: BatchSelection<K>, available: Set<K>, enabled: Boolean = true) {
    if (selection.active) {
        SelectAllButton(available.isNotEmpty() && selection.keys.containsAll(available), available.isNotEmpty()) {
            selection.toggleGroup(available)
        }
    } else if (available.isNotEmpty()) {
        IconButton(onClick = selection::start, enabled = enabled) {
            Icon(XmIcons.Outlined.Checklist, stringResource(R.string.history_select))
        }
    }
}

@Composable
internal fun SelectAllButton(all: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(XmIcons.Outlined.DoneAll,
            stringResource(if (all) R.string.batch_clear_selection else R.string.history_select_all),
            tint = if (all) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

internal fun Modifier.batchCheck(checked: Boolean, onClick: () -> Unit): Modifier =
    semantics { toggleableState = ToggleableState(checked) }
        .quietClickable(role = Role.Checkbox, onClick = onClick)

@Composable
internal fun BatchConfirmation(title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { SettingsPillButton(label = action, danger = true, onClick = onConfirm) },
        dismissButton = { SettingsPillButton(label = stringResource(R.string.action_cancel), onClick = onDismiss) },
    )
}

@Composable
internal fun batchNames(names: List<String>): String {
    val preview = names.take(4).joinToString("\n")
    return if (names.size > 4) stringResource(R.string.batch_names_more, preview, names.size - 4) else preview
}

internal fun CoroutineScope.applyLocalBatch(
    snackbar: SnackbarHostState?,
    failure: String,
    onSuccess: () -> Unit = {},
    change: () -> Unit,
) = launch {
    try {
        withContext(Dispatchers.IO) { change() }
        onSuccess()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        snackbar?.showSnackbar(failure)
    }
}
