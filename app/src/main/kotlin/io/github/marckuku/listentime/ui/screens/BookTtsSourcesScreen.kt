@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.SystemTtsEngineInfo
import io.github.marckuku.listentime.book.SystemTtsVoiceInfo
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.TtsEngineType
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

/**
 * Full-screen TTS & HTTP TTS engine manager navigated from Reading Settings.
 */
@Composable
internal fun BookTtsSourcesScreen(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onBack: () -> Unit,
) {
    var showAddSheet by remember { mutableStateOf(false) }

    BrowsePage(
        title = stringResource(R.string.book_tts_settings_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = { showAddSheet = true }) {
                Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_tts_http_add))
            }
        },
    ) {
        BookTtsManagerBody(
            bookManager = bookManager,
            readAloud = readAloud,
            showAddSheet = showAddSheet,
            onDismissAddSheet = { showAddSheet = false },
            onRequestAddSheet = { showAddSheet = true },
            inSheet = false,
        )
    }
}

/**
 * Modal bottom-sheet wrapper of the same TTS & HTTP TTS manager so it opens cleanly on top of [BookReaderScreen].
 */
@Composable
internal fun BookTtsManagerSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onDismiss: () -> Unit,
) {
    var showAddSheet by remember { mutableStateOf(false) }
    BookPanelSheet(onDismiss = onDismiss) {
        BookCompactHeader(
            title = stringResource(R.string.book_tts_settings_title),
            action = {
                IconButton(onClick = { showAddSheet = true }) {
                    Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_tts_http_add))
                }
            },
        )
        Box(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            BookTtsManagerBody(
                bookManager = bookManager,
                readAloud = readAloud,
                showAddSheet = showAddSheet,
                onDismissAddSheet = { showAddSheet = false },
                onRequestAddSheet = { showAddSheet = true },
                inSheet = true,
            )
        }
    }
}

@Composable
private fun BookTtsManagerBody(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    showAddSheet: Boolean,
    onDismissAddSheet: () -> Unit,
    onRequestAddSheet: () -> Unit,
    inSheet: Boolean,
) {
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    var systemEngines by remember { mutableStateOf<List<SystemTtsEngineInfo>>(emptyList()) }
    var systemVoices by remember { mutableStateOf<List<SystemTtsVoiceInfo>>(emptyList()) }
    var showEnginePicker by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }

    var showUrlImport by remember { mutableStateOf(false) }
    var showPasteImport by remember { mutableStateOf(false) }
    var editingSource by remember { mutableStateOf<HttpTtsSource?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<HttpTtsSource?>(null) }
    var importing by remember { mutableStateOf(false) }
    var testingKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        systemEngines = readAloud.querySystemEngines()
    }
    LaunchedEffect(settings.ttsSystemEnginePkg) {
        systemVoices = readAloud.querySystemVoices(settings.ttsSystemEnginePkg)
    }
    DisposableEffect(Unit) {
        onDispose { readAloud.stopPreview() }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Empty file")
                    bookManager.importHttpTtsFromText(text)
                }
            }
            importing = false
            res.onSuccess { r ->
                val msg = if (r.totalImported > 0) {
                    resources.getString(R.string.book_tts_http_import_done, r.totalImported, r.added, r.updated)
                } else {
                    resources.getString(R.string.book_tts_http_import_none)
                }
                snackbar?.showSnackbar(msg)
            }.onFailure {
                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
            }
        }
    }

    val activeEngineLabel = systemEngines
        .firstOrNull { it.packageName == settings.ttsSystemEnginePkg }
        ?.label
        ?: stringResource(R.string.book_tts_system_default)
    val activeVoiceLabel = systemVoices
        .firstOrNull { it.name == settings.ttsSystemVoiceName }
        ?.displayName
        ?: settings.ttsSystemVoiceName.ifBlank { stringResource(R.string.book_tts_system_voice_default) }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isSystemActive = settings.ttsEngineType == TtsEngineType.System || httpSources.isEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = if (inSheet) 4.dp else 12.dp,
            bottom = 24.dp + if (inSheet) 0.dp else navBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Section 1: System TTS
        item(key = "sys_header") {
            Text(
                text = stringResource(R.string.book_tts_engine_system),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        item(key = "sys_card") {
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            bookManager.updateReaderSettings { it.copy(ttsEngineType = TtsEngineType.System) }
                            readAloud.applySettingsChanged(requeueAudio = true)
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = isSystemActive, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.book_tts_engine_system),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        val sysSummary = listOf(activeEngineLabel, activeVoiceLabel).joinToString(" · ")
                        Text(
                            text = sysSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        enabled = testingKey == null,
                        onClick = {
                            scope.launch {
                                testingKey = "sys"
                                val sample = resources.getString(R.string.book_tts_preview_sample)
                                val r = readAloud.previewSystemTts(
                                    sampleText = sample,
                                    enginePkg = settings.ttsSystemEnginePkg,
                                    voiceName = settings.ttsSystemVoiceName,
                                )
                                testingKey = null
                                if (r.isFailure) {
                                    snackbar?.showSnackbar(resources.getString(R.string.book_tts_preview_failed))
                                }
                            }
                        },
                    ) {
                        if (testingKey == "sys") {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.book_tts_preview))
                        }
                    }
                }
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_tts_system_engine),
                    icon = XmIcons.Outlined.Smartphone,
                    supporting = activeEngineLabel,
                    onClick = { showEnginePicker = true },
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.book_tts_system_voice),
                    icon = XmIcons.Outlined.VolumeUp,
                    supporting = activeVoiceLabel,
                    onClick = { showVoicePicker = true },
                )
            }
        }

        // Section 2: HTTP TTS sources
        item(key = "http_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.book_tts_http_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurfaceVariant,
                )
                TextButton(onClick = onRequestAddSheet, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Icon(XmIcons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.book_tts_http_add))
                }
            }
        }

        if (importing) {
            item(key = "importing") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
        }

        if (httpSources.isEmpty()) {
            item(key = "http_empty") {
                BookPanelCard(color = if (inSheet) colors.surface else colors.surfaceContainerLow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.book_tts_http_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                        FilledTonalButton(onClick = onRequestAddSheet) {
                            Icon(XmIcons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.book_tts_http_add))
                        }
                    }
                }
            }
        } else {
            items(httpSources, key = { it.id }) { source ->
                val selected = settings.ttsEngineType == TtsEngineType.Http &&
                    (settings.ttsHttpSourceId == source.id || (settings.ttsHttpSourceId == null && httpSources.firstOrNull()?.id == source.id))
                val key = "http:${source.id}"
                BookPanelCard(
                    color = if (selected) colors.primaryContainer.copy(alpha = 0.35f)
                    else if (inSheet) colors.surface else colors.surfaceContainerLow,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                bookManager.updateReaderSettings {
                                    it.copy(ttsEngineType = TtsEngineType.Http, ttsHttpSourceId = source.id)
                                }
                                readAloud.applySettingsChanged(requeueAudio = true)
                            }
                            .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = source.url.substringBefore(',').trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            enabled = testingKey == null,
                            onClick = {
                                scope.launch {
                                    testingKey = key
                                    val sample = resources.getString(R.string.book_tts_preview_sample)
                                    val r = readAloud.previewHttpTts(source, sample)
                                    testingKey = null
                                    r.onFailure { err ->
                                        val msg = err.message?.takeIf { it.isNotBlank() }
                                            ?: resources.getString(R.string.book_tts_preview_failed)
                                        snackbar?.showSnackbar(msg)
                                    }
                                }
                            },
                        ) {
                            if (testingKey == key) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    XmIcons.Outlined.PlayArrow,
                                    contentDescription = stringResource(R.string.book_tts_preview),
                                    tint = colors.primary,
                                )
                            }
                        }
                        IconButton(onClick = { editingSource = source }) {
                            Icon(
                                XmIcons.Outlined.Edit,
                                contentDescription = stringResource(R.string.book_tts_http_edit),
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { deleteTarget = source }) {
                            Icon(
                                XmIcons.Outlined.Delete,
                                contentDescription = stringResource(R.string.book_sources_delete),
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Add HTTP TTS action sheet (matches BookSourcesScreen's tonal tile sheet)
    if (showAddSheet) {
        BookPanelSheet(onDismiss = onDismissAddSheet) {
            BookCompactHeader(title = stringResource(R.string.book_tts_http_add))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BookPanelCard(contentPadding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TtsImportTile(
                            icon = XmIcons.Outlined.Edit,
                            label = stringResource(R.string.book_tts_http_new),
                            onClick = {
                                onDismissAddSheet()
                                creatingNew = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TtsImportTile(
                            icon = XmIcons.Outlined.FileOpen,
                            label = stringResource(R.string.book_sources_import_file),
                            onClick = {
                                onDismissAddSheet()
                                filePicker.launch(arrayOf("application/json", "text/*", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TtsImportTile(
                            icon = XmIcons.Outlined.Link,
                            label = stringResource(R.string.book_sources_import_url),
                            onClick = {
                                onDismissAddSheet()
                                showUrlImport = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TtsImportTile(
                            icon = XmIcons.Outlined.ContentPaste,
                            label = stringResource(R.string.book_sources_import_paste),
                            onClick = {
                                onDismissAddSheet()
                                showPasteImport = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // System Engine picker dialog
    if (showEnginePicker) {
        XmAlertDialog(
            onDismissRequest = { showEnginePicker = false },
            title = { Text(stringResource(R.string.book_tts_system_engine)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    val options = listOf(SystemTtsEngineInfo("", stringResource(R.string.book_tts_system_default))) + systemEngines
                    options.forEach { eng ->
                        val selected = settings.ttsSystemEnginePkg == eng.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        bookManager.updateReaderSettings {
                                            it.copy(
                                                ttsEngineType = TtsEngineType.System,
                                                ttsSystemEnginePkg = eng.packageName,
                                                ttsSystemVoiceName = "",
                                            )
                                        }
                                        readAloud.applySettingsChanged(requeueAudio = true)
                                        showEnginePicker = false
                                    },
                                )
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(eng.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEnginePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // System Voice picker sheet (supports searching when an engine exposes many voices)
    if (showVoicePicker) {
        val searchState = rememberTextFieldState()
        val query = searchState.text.toString().trim()
        val filtered = remember(systemVoices, query) {
            if (query.isEmpty()) systemVoices
            else systemVoices.filter {
                it.displayName.contains(query, ignoreCase = true) || it.localeTag.contains(query, ignoreCase = true)
            }
        }
        BookPanelSheet(onDismiss = { showVoicePicker = false }) {
            BookCompactHeader(title = stringResource(R.string.book_tts_system_voice))
            if (systemVoices.size > 10) {
                TextField(
                    state = searchState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    placeholder = { Text(stringResource(R.string.book_tts_search_voice)) },
                    leadingIcon = { Icon(XmIcons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                item(key = "default_voice") {
                    val isDefault = settings.ttsSystemVoiceName.isBlank()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                bookManager.updateReaderSettings {
                                    it.copy(ttsEngineType = TtsEngineType.System, ttsSystemVoiceName = "")
                                }
                                readAloud.applySettingsChanged(requeueAudio = true)
                                showVoicePicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.book_tts_system_voice_default),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        RadioButton(selected = isDefault, onClick = null)
                    }
                }
                if (filtered.isEmpty()) {
                    item(key = "no_voices") {
                        Text(
                            text = stringResource(R.string.book_tts_system_voice_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    items(filtered, key = { it.name }) { voice ->
                        val selected = settings.ttsSystemVoiceName == voice.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    bookManager.updateReaderSettings {
                                        it.copy(ttsEngineType = TtsEngineType.System, ttsSystemVoiceName = voice.name)
                                    }
                                    readAloud.applySettingsChanged(requeueAudio = true)
                                    showVoicePicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = voice.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (voice.localeTag.isNotBlank()) {
                                    Text(
                                        text = voice.localeTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    // Import from URL dialog
    if (showUrlImport) {
        val urlState = rememberTextFieldState()
        XmAlertDialog(
            onDismissRequest = { showUrlImport = false },
            title = { Text(stringResource(R.string.book_sources_import_url)) },
            text = {
                TextField(
                    state = urlState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    placeholder = { Text(stringResource(R.string.book_tts_http_import_url_hint)) },
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = urlState.text.isNotBlank(),
                    onClick = {
                        val url = urlState.text.toString().trim()
                        showUrlImport = false
                        scope.launch {
                            importing = true
                            val res = bookManager.importHttpTtsFromUrl(url)
                            importing = false
                            res.onSuccess { r ->
                                val msg = if (r.totalImported > 0) {
                                    resources.getString(R.string.book_tts_http_import_done, r.totalImported, r.added, r.updated)
                                } else {
                                    resources.getString(R.string.book_tts_http_import_none)
                                }
                                snackbar?.showSnackbar(msg)
                            }.onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.book_tts_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlImport = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // Import from pasted JSON dialog
    if (showPasteImport) {
        val pasteState = rememberTextFieldState()
        XmAlertDialog(
            onDismissRequest = { showPasteImport = false },
            title = { Text(stringResource(R.string.book_sources_import_paste)) },
            text = {
                TextField(
                    state = pasteState,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 8),
                    placeholder = { Text(stringResource(R.string.book_tts_http_import_paste_hint)) },
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = pasteState.text.isNotBlank(),
                    onClick = {
                        val raw = pasteState.text.toString()
                        showPasteImport = false
                        scope.launch {
                            val res = runCatching { bookManager.importHttpTtsFromText(raw) }
                            res.onSuccess { r ->
                                val msg = if (r.totalImported > 0) {
                                    resources.getString(R.string.book_tts_http_import_done, r.totalImported, r.added, r.updated)
                                } else {
                                    resources.getString(R.string.book_tts_http_import_none)
                                }
                                snackbar?.showSnackbar(msg)
                            }.onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.book_tts_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteImport = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // Manual Create / Edit HTTP TTS source sheet
    if (creatingNew || editingSource != null) {
        val existing = editingSource
        HttpTtsEditorSheet(
            initial = existing,
            onCopyJson = if (existing != null) {
                {
                    val json = bookManager.httpTtsStore.exportJson(listOf(existing))
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText(existing.name, json))
                    scope.launch { snackbar?.showSnackbar(resources.getString(R.string.book_tts_export_copied)) }
                }
            } else {
                null
            },
            onSave = { updated ->
                val saved = bookManager.saveHttpTts(updated)
                if (settings.ttsHttpSourceId == null) {
                    bookManager.updateReaderSettings { it.copy(ttsHttpSourceId = saved.id) }
                } else if (settings.ttsHttpSourceId == saved.id && settings.ttsEngineType == TtsEngineType.Http) {
                    readAloud.applySettingsChanged(requeueAudio = true)
                }
                creatingNew = false
                editingSource = null
            },
            onDismiss = {
                creatingNew = false
                editingSource = null
            },
        )
    }

    // Delete confirmation
    deleteTarget?.let { target ->
        XmAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.book_sources_delete)) },
            text = { Text(stringResource(R.string.book_tts_http_delete_confirm, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        bookManager.removeHttpTts(target.id)
                        readAloud.applySettingsChanged(requeueAudio = true)
                        deleteTarget = null
                    },
                ) {
                    Text(stringResource(R.string.book_sources_delete), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun TtsImportTile(
    icon: ImageVector,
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
            .heightIn(min = 58.dp)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HttpTtsEditorSheet(
    initial: HttpTtsSource?,
    onCopyJson: (() -> Unit)?,
    onSave: (HttpTtsSource) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val nameState = rememberTextFieldState(initial?.name.orEmpty())
    val urlState = rememberTextFieldState(initial?.url.orEmpty())
    val ctState = rememberTextFieldState(initial?.contentType.orEmpty())
    val headerState = rememberTextFieldState(initial?.header.orEmpty())
    val rateState = rememberTextFieldState(initial?.concurrentRate?.takeIf { it != "0" }.orEmpty())

    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainerHigh,
        unfocusedContainerColor = colors.surfaceContainerHigh,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    )

    BookPanelSheet(onDismiss = onDismiss) {
        BookCompactHeader(
            title = stringResource(if (initial == null) R.string.book_tts_http_new else R.string.book_tts_http_edit),
            action = {
                if (onCopyJson != null) {
                    TextButton(onClick = onCopyJson) {
                        Text(stringResource(R.string.book_selection_copy))
                    }
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BookPanelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        state = nameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        placeholder = { Text(stringResource(R.string.book_tts_http_name_hint)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        state = urlState,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
                        placeholder = { Text(stringResource(R.string.book_tts_http_url_hint)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        state = ctState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        placeholder = { Text(stringResource(R.string.book_tts_http_content_type_hint)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        state = headerState,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
                        placeholder = { Text(stringResource(R.string.book_tts_http_header_hint)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        state = rateState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        placeholder = { Text(stringResource(R.string.book_tts_http_rate_hint)) },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val canSave = nameState.text.isNotBlank() && urlState.text.isNotBlank()
            Button(
                enabled = canSave,
                onClick = {
                    val base = initial ?: HttpTtsSource(id = System.currentTimeMillis())
                    onSave(
                        base.copy(
                            name = nameState.text.toString().trim(),
                            url = urlState.text.toString().trim(),
                            contentType = ctState.text.toString().trim().ifEmpty { null },
                            header = headerState.text.toString().trim().ifEmpty { null },
                            concurrentRate = rateState.text.toString().trim().ifEmpty { "0" },
                        ),
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(stringResource(R.string.book_preset_save))
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
