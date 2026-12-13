@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.BookSource
import io.github.marckuku.listentime.core.book.model.BookSourceImportResult
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI

/**
 * Book source management: import from local file / URL / pasted text, filter by group, toggle, test and delete.
 */
@Composable
fun BookSourcesScreen(
    bookManager: BookManager,
    onBack: () -> Unit,
) {
    val sources by bookManager.sources.collectAsStateWithLifecycle()
    val snackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var showImportMenu by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var testingUrl by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<BookSource?>(null) }

    val groups = remember(sources) {
        sources.flatMap { it.groups() }.distinct().sorted()
    }
    val filtered = remember(sources, filterQuery, selectedGroup) {
        val q = filterQuery.trim().lowercase()
        sources.filter { src ->
            val groupMatch = selectedGroup == null || selectedGroup in src.groups()
            val textMatch = q.isEmpty() ||
                src.bookSourceName.lowercase().contains(q) ||
                src.bookSourceGroup.orEmpty().lowercase().contains(q) ||
                src.bookSourceUrl.lowercase().contains(q)
            groupMatch && textMatch
        }
    }
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }

    fun reportImport(res: BookSourceImportResult) {
        scope.launch {
            val msg = if (res.totalImported > 0) {
                resources.getString(R.string.book_sources_import_done, res.totalImported, res.added, res.updated)
            } else {
                resources.getString(R.string.book_sources_import_none)
            }
            snackbar?.showSnackbar(msg)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        .orEmpty()
                    bookManager.importSourcesFromText(text)
                }
            }
            importing = false
            result.onSuccess(::reportImport).onFailure {
                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            placeholder = { Text(stringResource(R.string.book_sources_search_hint)) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Column {
                            Text(stringResource(R.string.book_sources_title))
                            if (sources.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.book_sources_count, enabledCount, sources.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (searching) {
                                searching = false
                                filterQuery = ""
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(XmIcons.Outlined.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (sources.isNotEmpty() && !searching) {
                        IconButton(onClick = { searching = true }) {
                            Icon(XmIcons.Outlined.Search, contentDescription = stringResource(R.string.book_sources_search_hint))
                        }
                    }
                    Box {
                        IconButton(onClick = { showImportMenu = true }, enabled = !importing) {
                            Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_import_sources))
                        }
                        DropdownMenu(
                            expanded = showImportMenu,
                            onDismissRequest = { showImportMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.book_sources_import_file)) },
                                leadingIcon = { Icon(XmIcons.Outlined.FileOpen, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.book_sources_import_url)) },
                                leadingIcon = { Icon(XmIcons.Outlined.Link, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    showUrlDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.book_sources_import_paste)) },
                                leadingIcon = { Icon(XmIcons.Outlined.ContentPaste, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    showPasteDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (importing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (sources.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.size(68.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    XmIcons.Outlined.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.book_sources_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                enabled = !importing,
                            ) {
                                Text(stringResource(R.string.book_sources_import_file))
                            }
                            FilledTonalButton(
                                onClick = { showUrlDialog = true },
                                enabled = !importing,
                            ) {
                                Text(stringResource(R.string.book_sources_import_url))
                            }
                        }
                        TextButton(onClick = { showPasteDialog = true }, enabled = !importing) {
                            Text(stringResource(R.string.book_sources_import_paste))
                        }
                    }
                }
            } else {
                if (groups.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = XmLayout.PagePadding, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedGroup == null,
                            onClick = { selectedGroup = null },
                            label = { Text(stringResource(R.string.book_sources_all_groups)) },
                        )
                        groups.forEach { group ->
                            FilterChip(
                                selected = selectedGroup == group,
                                onClick = { selectedGroup = if (selectedGroup == group) null else group },
                                label = { Text(group) },
                            )
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.bookSourceUrl }) { src ->
                        BookSourceRow(
                            source = src,
                            testing = testingUrl == src.bookSourceUrl,
                            onToggle = { bookManager.setSourceEnabled(src.bookSourceUrl, it) },
                            onTest = {
                                testingUrl = src.bookSourceUrl
                                scope.launch {
                                    val res = bookManager.testSource(src)
                                    testingUrl = null
                                    val msg = when {
                                        res.ok -> resources.getString(R.string.book_sources_test_ok, res.hitCount)
                                        res.error == null -> resources.getString(R.string.book_sources_test_empty)
                                        else -> resources.getString(R.string.book_sources_test_fail)
                                    }
                                    snackbar?.showSnackbar("${src.bookSourceName}: $msg")
                                }
                            },
                            onDelete = { deleteCandidate = src },
                        )
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        val clipboardUrl = remember {
            val cm = context.getSystemService(ClipboardManager::class.java)
            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (clip.startsWith("http://", true) || clip.startsWith("https://", true)) clip else ""
        }
        var urlInput by remember { mutableStateOf(clipboardUrl) }
        XmAlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text(stringResource(R.string.book_sources_import_url)) },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text(stringResource(R.string.book_sources_url_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = urlInput.isNotBlank() && !importing,
                    onClick = {
                        val target = urlInput.trim()
                        showUrlDialog = false
                        importing = true
                        scope.launch {
                            val res = bookManager.importSourcesFromUrl(target)
                            importing = false
                            res.onSuccess(::reportImport).onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.book_import_sources))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showPasteDialog) {
        var textInput by remember { mutableStateOf("") }
        XmAlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text(stringResource(R.string.book_sources_import_paste)) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text(stringResource(R.string.book_sources_paste_hint)) },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = textInput.isNotBlank() && !importing,
                    onClick = {
                        val raw = textInput
                        showPasteDialog = false
                        importing = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { bookManager.importSourcesFromText(raw) }
                            }
                            importing = false
                            res.onSuccess(::reportImport).onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.book_import_sources))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    deleteCandidate?.let { target ->
        XmAlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.book_sources_delete)) },
            text = { Text(stringResource(R.string.book_sources_delete_confirm, target.bookSourceName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        bookManager.removeSource(target.bookSourceUrl)
                        deleteCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.book_sources_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun BookSourceRow(
    source: BookSource,
    testing: Boolean,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val host = remember(source.bookSourceUrl) {
        runCatching { URI(source.bookSourceUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    val subLine = remember(source.bookSourceGroup, host) {
        listOfNotNull(
            source.bookSourceGroup?.takeIf { it.isNotBlank() },
            host,
        ).joinToString(" · ")
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = source.bookSourceName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subLine.isNotEmpty()) {
                    Text(
                        text = subLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (testing) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Switch(
                checked = source.enabled,
                onCheckedChange = onToggle,
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        XmIcons.Outlined.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.book_sources_test)) },
                        leadingIcon = { Icon(XmIcons.Outlined.Check, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onTest()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.book_sources_delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(XmIcons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}
