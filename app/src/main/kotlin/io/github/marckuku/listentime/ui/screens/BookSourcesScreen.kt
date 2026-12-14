@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.BookSource
import io.github.marckuku.listentime.core.book.model.BookSourceImportResult
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.XmMenu
import io.github.marckuku.listentime.ui.components.XmMenuItem
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Book source management mirroring PluginsScreen's Material 3 Expressive visual rhythm:
 * clean single-line TopAppBar, unified import sheet, XmTextField dialogs and open rows.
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

    var showImportSheet by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var testingUrl by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<BookSource?>(null) }

    val groups = remember(sources) { sources.flatMap { it.groups() }.distinct().sorted() }
    LaunchedEffect(groups) {
        if (selectedGroup !in groups) selectedGroup = null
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
                title = { Text(stringResource(R.string.book_sources_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(XmIcons.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (sources.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                searching = !searching
                                if (!searching) filterQuery = ""
                            },
                        ) {
                            Icon(
                                if (searching) XmIcons.Outlined.Close else XmIcons.Outlined.Search,
                                contentDescription = stringResource(R.string.book_sources_search_hint),
                            )
                        }
                    }
                    IconButton(onClick = { showImportSheet = true }, enabled = !importing) {
                        Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_import_sources))
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = XmLayout.ContentWidth)
                    .fillMaxSize(),
            ) {
                if (importing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = searching && sources.isNotEmpty(),
                    enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                    exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                ) {
                    val filterFocus = remember { FocusRequester() }
                    LaunchedEffect(searching) { if (searching) runCatching { filterFocus.requestFocus() } }
                    XmTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 6.dp)
                            .focusRequester(filterFocus),
                        placeholder = stringResource(R.string.book_sources_search_hint),
                        leadingIcon = XmIcons.Outlined.Search,
                        imeAction = ImeAction.Search,
                    )
                }

                if (sources.isEmpty()) {
                    EmptyState(
                        text = stringResource(R.string.book_sources_empty),
                        icon = XmIcons.Outlined.LibraryBooks,
                        actionLabel = stringResource(R.string.book_import_sources),
                        onAction = { showImportSheet = true },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    if (groups.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = XmLayout.PagePadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                shape = CircleShape,
                                selected = selectedGroup == null,
                                onClick = { selectedGroup = null },
                                label = { Text(stringResource(R.string.book_sources_all_groups)) },
                            )
                            groups.forEach { group ->
                                FilterChip(
                                    shape = CircleShape,
                                    selected = selectedGroup == group,
                                    onClick = { selectedGroup = if (selectedGroup == group) null else group },
                                    label = { Text(group) },
                                )
                            }
                        }
                    }
                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 28.dp + navBottom),
                    ) {
                        item(key = "summary") {
                            Text(
                                text = stringResource(R.string.book_sources_count, enabledCount, sources.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = XmLayout.PagePadding, vertical = 8.dp),
                            )
                        }
                        if (filtered.isEmpty()) {
                            item(key = "empty_filter") {
                                EmptyState(
                                    text = stringResource(R.string.book_sources_none),
                                    icon = XmIcons.Outlined.Search,
                                    modifier = Modifier.fillMaxWidth().fillParentMaxHeight(0.72f),
                                )
                            }
                        }
                        itemsIndexed(filtered, key = { _, src -> src.bookSourceUrl }) { index, src ->
                            BookSourceRow(
                                source = src,
                                first = index == 0,
                                last = index == filtered.lastIndex,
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
    }

    if (showImportSheet) {
        BookPanelSheet(onDismiss = { showImportSheet = false }) {
            BookCompactHeader(title = stringResource(R.string.book_source_import_title))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                BookPanelCard(contentPadding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SourceImportTile(
                            icon = XmIcons.Outlined.FileOpen,
                            label = stringResource(R.string.book_sources_import_file),
                            onClick = {
                                showImportSheet = false
                                filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SourceImportTile(
                            icon = XmIcons.Outlined.Link,
                            label = stringResource(R.string.book_sources_import_url),
                            onClick = {
                                showImportSheet = false
                                showUrlDialog = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SourceImportTile(
                            icon = XmIcons.Outlined.ContentPaste,
                            label = stringResource(R.string.book_sources_import_paste),
                            onClick = {
                                showImportSheet = false
                                showPasteDialog = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showUrlDialog) {
        val clipboardUrl = remember {
            val cm = context.getSystemService(ClipboardManager::class.java)
            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (clip.startsWith("http://", true) || clip.startsWith("https://", true)) clip else ""
        }
        var urlInput by remember { mutableStateOf(clipboardUrl) }
        val focus = remember { FocusRequester() }
        fun submitUrl() {
            val target = urlInput.trim()
            if (target.isEmpty()) return
            showUrlDialog = false
            importing = true
            scope.launch {
                val res = bookManager.importSourcesFromUrl(target)
                importing = false
                res.onSuccess(::reportImport).onFailure {
                    snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                }
            }
        }
        XmAlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text(stringResource(R.string.book_sources_import_url)) },
            text = {
                XmTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = stringResource(R.string.book_sources_url_hint),
                    leadingIcon = XmIcons.Outlined.Link,
                    keyboardType = KeyboardType.Uri,
                    autoCorrect = false,
                    imeAction = ImeAction.Done,
                    onImeAction = ::submitUrl,
                )
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            },
            confirmButton = {
                TextButton(enabled = urlInput.isNotBlank() && !importing, onClick = ::submitUrl) {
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
        val focus = remember { FocusRequester() }
        XmAlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text(stringResource(R.string.book_sources_import_paste)) },
            text = {
                XmTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = stringResource(R.string.book_sources_paste_hint),
                    leadingIcon = XmIcons.Outlined.ContentPaste,
                    minLines = 4,
                    maxLines = 8,
                    autoCorrect = false,
                )
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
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
private fun SourceImportTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
            .heightIn(min = 66.dp)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BookSourceRow(
    source: BookSource,
    first: Boolean,
    last: Boolean,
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

    val top = if (first) 20.dp else 4.dp
    val bottom = if (last) 20.dp else 4.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = XmLayout.PagePadding, vertical = 1.dp)
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .toggleable(source.enabled, role = Role.Switch, onValueChange = onToggle)
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = source.bookSourceName,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.bodyLarge,
                color = if (source.enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subLine.isNotEmpty()) {
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (source.enabled) 1f else 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (testing) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Switch(checked = source.enabled, onCheckedChange = null)
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    XmIcons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.action_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            XmMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                XmMenuItem(
                    text = stringResource(R.string.book_sources_test),
                    icon = XmIcons.Outlined.Check,
                    index = 0,
                    count = 2,
                    onClick = {
                        menuOpen = false
                        onTest()
                    },
                )
                XmMenuItem(
                    text = stringResource(R.string.book_sources_delete),
                    icon = XmIcons.Outlined.Delete,
                    index = 1,
                    count = 2,
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}
