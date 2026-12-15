@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.ProcessedChapter
import io.github.marckuku.listentime.core.book.engine.BookHttpClient
import io.github.marckuku.listentime.core.book.engine.BookNetworkUtils
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.BookJson
import io.github.marckuku.listentime.core.book.store.Purification
import io.github.marckuku.listentime.core.book.store.ReplaceRule
import io.github.marckuku.listentime.core.book.store.ReplaceRuleStore
import io.github.marckuku.listentime.core.book.store.RuleImport
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.components.animateUiColor
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.Request

internal val ruleSaver = Saver<ReplaceRule, String>(
    save = { BookJson.encodeToString(it) }, restore = { BookJson.decodeFromString<ReplaceRule>(it) },
)

@Composable
internal fun RuleEditor(
    manager: BookManager,
    initial: ReplaceRule,
    book: Book?,
    chapter: BookChapter?,
    content: ProcessedChapter?,
    config: Purification,
    message: Int,
    onCancel: () -> Unit,
    onSave: (ReplaceRule) -> Unit,
    onDelete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val editing = config.rules.any { it.id == initial.id }
    var draft by rememberSaveable(initial.id, stateSaver = ruleSaver) { mutableStateOf(initial) }
    var timeout by rememberSaveable { mutableStateOf(draft.timeoutMillisecond.toString()) }
    var advanced by rememberSaveable { mutableStateOf(!draft.excludeScope.isNullOrEmpty()) }
    var error by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ProcessedChapter?>(null) }
    var before by remember { mutableStateOf(false) }

    fun submit(test: Boolean) {
        val rule = draft.copy(
            name = draft.name.trim().ifBlank { draft.pattern.take(48) },
            timeoutMillisecond = timeout.toLongOrNull()?.takeIf { it > 0 } ?: 3000L,
        )
        error = !rule.valid() || (!rule.scopeTitle && !rule.scopeContent)
        if (error) return
        if (!test) {
            onSave(rule)
        } else if (book != null && chapter != null && content != null) {
            running = true
            scope.launch {
                val settings = config.forBook(book, true).merge(listOf(rule.copy(isEnabled = true)))
                preview = manager.contentProcessor.process(book, chapter, content.original, settings, preview = true)
                before = false
                running = false
            }
        }
    }

    val close = { if (preview != null) preview = null else onCancel() }
    FloatingSheet(onDismiss = close, scrollable = true, verticalSpacing = 8.dp) { dismiss ->
        val result = preview
        if (result != null) {
            FloatingSheetHeader(stringResource(R.string.purify_preview), onDismiss = dismiss)
            if (book != null && !config.active(book)) Text(stringResource(R.string.purify_preview_off))
            if (draft.id in result.failed) Text(stringResource(R.string.purify_rule_error), color = MaterialTheme.colorScheme.error)
            RuleChips {
                FilterChip(before, { before = true }, { Text(stringResource(R.string.purify_before)) }, shape = CircleShape)
                FilterChip(!before, { before = false }, { Text(stringResource(R.string.purify_after)) }, shape = CircleShape)
                Text(stringResource(R.string.purify_hits, result.hits[draft.id] ?: 0))
            }
            Text(if (before) chapter?.title.orEmpty() else result.title, style = MaterialTheme.typography.titleMedium)
            Text(if (before) result.original else result.text)
            return@FloatingSheet
        }

        FloatingSheetHeader(stringResource(if (editing) R.string.purify_edit else R.string.purify_create),
            action = {
                if (editing) IconButton(onClick = onDelete) {
                    Icon(XmIcons.Outlined.Delete, stringResource(R.string.purify_delete))
                }
            }, onDismiss = dismiss)
        XmTextField(
            value = draft.name,
            onValueChange = { draft = draft.copy(name = it) },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.purify_name),
        )
        XmTextField(
            value = draft.pattern,
            onValueChange = { draft = draft.copy(pattern = it); error = false },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.purify_pattern),
            maxLines = 6,
            isError = error,
        )
        XmTextField(
            value = draft.replacement,
            onValueChange = { draft = draft.copy(replacement = it) },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.purify_replacement),
            maxLines = 6,
        )
        if (book != null) RuleChips {
            listOf(book.name to R.string.purify_by_name, book.origin to R.string.purify_by_source,
                "" to R.string.purify_all).forEach { (value, label) ->
                FilterChip(
                    selected = draft.scope.orEmpty() == value,
                    onClick = { draft = draft.copy(scope = value) },
                    shape = CircleShape,
                    label = { Text(stringResource(label)) },
                )
            }
        }
        XmTextField(
            value = draft.scope.orEmpty(),
            onValueChange = { draft = draft.copy(scope = it) },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.purify_scope),
            supportingText = stringResource(R.string.purify_scope_hint),
            maxLines = 3,
        )
        RuleChips {
            FilterChip(
                selected = draft.scopeContent,
                onClick = { draft = draft.copy(scopeContent = !draft.scopeContent) },
                shape = CircleShape,
                label = { Text(stringResource(R.string.purify_body)) },
            )
            FilterChip(
                selected = draft.scopeTitle,
                onClick = { draft = draft.copy(scopeTitle = !draft.scopeTitle) },
                shape = CircleShape,
                label = { Text(stringResource(R.string.purify_chapter)) },
            )
            FilterChip(
                selected = draft.isRegex,
                onClick = { draft = draft.copy(isRegex = !draft.isRegex) },
                shape = CircleShape,
                label = { Text(stringResource(R.string.purify_regex)) },
            )
        }
        TextButton(onClick = { advanced = !advanced }) {
            Text(stringResource(R.string.purify_advanced))
            Icon(if (advanced) XmIcons.Filled.KeyboardArrowUp else XmIcons.Filled.KeyboardArrowDown, null)
        }
        if (advanced) {
            XmTextField(
                value = draft.group.orEmpty(),
                onValueChange = { draft = draft.copy(group = it) },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.purify_group),
            )
            XmTextField(
                value = draft.excludeScope.orEmpty(),
                onValueChange = { draft = draft.copy(excludeScope = it) },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.purify_exclude),
                maxLines = 3,
            )
            if (draft.isRegex) {
                XmTextField(
                    value = timeout,
                    onValueChange = { timeout = it.filter(Char::isDigit) },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.purify_timeout),
                    keyboardType = KeyboardType.Number,
                )
            }
            RuleToggle(stringResource(R.string.purify_enabled), draft.isEnabled) { draft = draft.copy(isEnabled = it) }
        }
        if (error || message != 0) Text(stringResource(if (error) R.string.purify_bad_rule else message),
            color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (content != null && chapter != null) {
                SettingsPillButton(
                    label = stringResource(R.string.purify_preview),
                    neutral = true,
                    enabled = !running,
                    onClick = { submit(true) },
                )
            }
            SettingsPillButton(
                label = stringResource(R.string.purify_save),
                primary = true,
                enabled = !running,
                onClick = { submit(false) },
            )
        }
    }
}

@Composable
internal fun RuleImportSheet(
    rules: List<ReplaceRule>, message: Int, onCancel: () -> Unit, onImport: (List<ReplaceRule>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var error by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<RuleImport?>(null) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val existing = remember(rules) { rules.associateBy { it.id } }
    fun same(rule: ReplaceRule) = existing[rule.id]?.copy(order = rule.order) == rule
    fun read(load: () -> String) {
        if (busy) return
        busy = true
        error = 0
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ReplaceRuleStore.parse(load()) } }
            busy = false
            val parsed = result.getOrNull()
            if (parsed == null || parsed.items.isEmpty()) {
                error = if (result.isFailure) R.string.purify_error else R.string.purify_invalid
            } else {
                preview = parsed
                selected = parsed.items.filterNot(::same).map { it.id }.toSet()
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) read { requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { it.readText() } }
    }
    val close = { if (preview != null) preview = null else onCancel() }
    FloatingSheet(onDismiss = close, scrollable = preview == null) { dismiss ->
        FloatingSheetHeader(stringResource(R.string.purify_import), onDismiss = dismiss)
        if (message != 0 || error != 0) Text(stringResource(if (error != 0) error else message), color = MaterialTheme.colorScheme.error)
        val current = preview
        if (current == null) {
            XmTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
                label = stringResource(R.string.purify_input),
            )
            RuleChips {
                SettingsPillButton(
                    label = stringResource(R.string.purify_file),
                    neutral = true,
                    enabled = !busy,
                    onClick = { picker.launch(arrayOf("*/*")) },
                )
                SettingsPillButton(
                    label = stringResource(R.string.purify_paste),
                    neutral = true,
                    enabled = !busy,
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        input = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    },
                )
                Spacer(Modifier.weight(1f))
                SettingsPillButton(
                    label = stringResource(R.string.purify_read),
                    primary = true,
                    enabled = !busy && input.isNotBlank(),
                    onClick = {
                        val text = input.trim()
                        read {
                            if (text.startsWith("https://", true) || text.startsWith("http://", true)) {
                                val request = Request.Builder().url(text).build()
                                BookHttpClient.defaultClient.newCall(request).execute().use {
                                    check(it.isSuccessful)
                                    BookNetworkUtils.decodeResponse(it, "UTF-8")
                                }
                            } else text
                        }
                    },
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape))
        } else {
            val added = current.items.count { it.id !in existing }
            val sameCount = current.items.count(::same)
            val scheme = MaterialTheme.colorScheme
            Text(stringResource(R.string.purify_import_summary, added, current.items.size - added - sameCount,
                sameCount + current.repeated, current.invalid), style = MaterialTheme.typography.bodyMedium)
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false).heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(current.items, key = { it.id }) { rule ->
                    val checked = rule.id in selected
                    val rowBg = animateUiColor(
                        if (checked) scheme.primaryContainer.copy(alpha = 0.45f) else scheme.surfaceContainerHigh,
                        "ruleRowBg",
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .quietClickable(role = Role.Checkbox) {
                                selected = if (checked) selected - rule.id else selected + rule.id
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = rowBg,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked, null)
                            Text(
                                text = rule.name.ifBlank { rule.pattern },
                                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(when {
                                    same(rule) -> R.string.purify_same
                                    rule.id in existing -> R.string.purify_update
                                    else -> R.string.purify_new
                                }),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            RuleChips {
                val all = current.items.size == selected.size
                SettingsPillButton(
                    label = stringResource(if (all) R.string.purify_select_none else R.string.purify_select_all),
                    neutral = true,
                    onClick = { selected = if (all) emptySet() else current.items.map { it.id }.toSet() },
                )
                Spacer(Modifier.weight(1f))
                SettingsPillButton(
                    label = stringResource(R.string.purify_import_confirm, selected.size),
                    primary = true,
                    enabled = selected.isNotEmpty(),
                    onClick = { onImport(current.items.filter { it.id in selected }) },
                )
            }
        }
    }
}
