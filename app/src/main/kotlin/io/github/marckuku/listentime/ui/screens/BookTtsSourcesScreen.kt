@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.SystemTtsEngineInfo
import io.github.marckuku.listentime.book.SystemTtsVoiceInfo
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.BookSourceImportResult
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.BrowsePage
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettingsChoiceDialog
import io.github.marckuku.listentime.ui.components.SettingsChoiceOption
import io.github.marckuku.listentime.ui.components.SettingsChoiceRow
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsRadioDot
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.components.XmMenu
import io.github.marckuku.listentime.ui.components.XmMenuItem
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietSelectable
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen TTS & HTTP TTS voice manager navigated from Reading Settings.
 */
@Composable
internal fun BookTtsSourcesScreen(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onBack: () -> Unit,
) {
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()

    var showAddSheet by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    BrowsePage(
        title = stringResource(R.string.book_tts_settings_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = { showAddSheet = true }) {
                Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_tts_http_add))
            }
            if (httpSources.isNotEmpty()) {
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(XmIcons.Outlined.MoreHoriz, contentDescription = stringResource(R.string.book_tts_http_more))
                    }
                    XmMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        XmMenuItem(
                            text = stringResource(R.string.book_tts_http_export_all),
                            icon = XmIcons.Outlined.ContentPaste,
                            index = 0,
                            count = 2,
                            onClick = {
                                showOverflow = false
                                val json = bookManager.httpTtsStore.exportJson(httpSources)
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("httpTTS", json))
                                scope.launch {
                                    snackbar?.showSnackbar(resources.getString(R.string.book_tts_export_copied))
                                }
                            },
                        )
                        XmMenuItem(
                            text = stringResource(R.string.book_tts_http_clear_all),
                            icon = XmIcons.Outlined.Delete,
                            index = 1,
                            count = 2,
                            onClick = {
                                showOverflow = false
                                showClearConfirm = true
                            },
                        )
                    }
                }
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

    if (showClearConfirm) {
        ClearAllHttpTtsDialog(
            count = httpSources.size,
            onConfirm = {
                bookManager.clearHttpTts()
                readAloud.applySettingsChanged(requeueAudio = true)
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

/**
 * Floating modal bottom sheet for switching voices quickly inside [NarrationPlayer].
 * Splits Network voices (HTTP TTS) and System voice into two swipeable tabs so HTTP TTS voices
 * get the full sheet height and stay searchable even with dozens of imported voices.
 */
@Composable
internal fun BookTtsManagerSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onDismiss: () -> Unit,
) {
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()

    var showAddSheet by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    FloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.book_tts_settings_title),
            onDismiss = dismiss,
            action = {
                IconButton(onClick = { showAddSheet = true }) {
                    Icon(XmIcons.Outlined.Add, contentDescription = stringResource(R.string.book_tts_http_add))
                }
                if (httpSources.isNotEmpty()) {
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(XmIcons.Outlined.MoreHoriz, contentDescription = stringResource(R.string.book_tts_http_more))
                        }
                        XmMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            XmMenuItem(
                                text = stringResource(R.string.book_tts_http_export_all),
                                icon = XmIcons.Outlined.ContentPaste,
                                index = 0,
                                count = 2,
                                onClick = {
                                    showOverflow = false
                                    val json = bookManager.httpTtsStore.exportJson(httpSources)
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("httpTTS", json))
                                    scope.launch {
                                        snackbar?.showSnackbar(resources.getString(R.string.book_tts_export_copied))
                                    }
                                },
                            )
                            XmMenuItem(
                                text = stringResource(R.string.book_tts_http_clear_all),
                                icon = XmIcons.Outlined.Delete,
                                index = 1,
                                count = 2,
                                onClick = {
                                    showOverflow = false
                                    showClearConfirm = true
                                },
                            )
                        }
                    }
                }
            },
        )

        BookTtsManagerBody(
            bookManager = bookManager,
            readAloud = readAloud,
            showAddSheet = showAddSheet,
            onDismissAddSheet = { showAddSheet = false },
            onRequestAddSheet = { showAddSheet = true },
            inSheet = true,
        )
    }

    if (showClearConfirm) {
        ClearAllHttpTtsDialog(
            count = httpSources.size,
            onConfirm = {
                bookManager.clearHttpTts()
                readAloud.applySettingsChanged(requeueAudio = true)
                showClearConfirm = false
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

@Composable
private fun TtsModeSegmentedSwitch(
    selected: TtsEngineType,
    httpCount: Int,
    onSelect: (TtsEngineType) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberSettingsSplicedPalette()
    val raised = sheetRaisedSurfaceColor()
    val tabs = listOf(
        TtsEngineType.Http to if (httpCount > 0) {
            stringResource(R.string.book_tts_http_section_count, httpCount)
        } else {
            stringResource(R.string.narration_network_voice)
        },
        TtsEngineType.System to stringResource(R.string.book_tts_engine_system),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(palette.softSurface)
            .selectableGroup()
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        tabs.forEach { (type, label) ->
            val active = selected == type
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .then(if (active) Modifier.shadow(1.dp, CircleShape) else Modifier)
                    .clip(CircleShape)
                    .background(if (active) raised else Color.Transparent)
                    .quietSelectable(selected = active, role = Role.Tab) { onSelect(type) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
    val palette = rememberSettingsSplicedPalette()
    val cardBg = if (inSheet) sheetRaisedSurfaceColor() else palette.cardSurface
    val animated = rememberAnimationsEnabled()

    val sheetPager = rememberPagerState(
        initialPage = if (settings.ttsEngineType == TtsEngineType.Http && httpSources.isNotEmpty()) 0 else 1,
    ) { 2 }
    val httpListState = rememberLazyListState()

    var systemEngines by remember { mutableStateOf<List<SystemTtsEngineInfo>>(emptyList()) }
    var systemVoices by remember { mutableStateOf<List<SystemTtsVoiceInfo>>(emptyList()) }
    var showEnginePicker by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var httpSearchQuery by rememberSaveable { mutableStateOf("") }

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
    LaunchedEffect(httpSources.size) {
        if (httpSources.size < 6 && httpSearchQuery.isNotEmpty()) {
            httpSearchQuery = ""
        }
    }
    DisposableEffect(Unit) {
        onDispose { readAloud.stopPreview() }
    }

    fun switchToHttpTab() {
        if (inSheet && sheetPager.currentPage != 0) {
            scope.launch {
                if (animated) sheetPager.animateScrollToPage(0) else sheetPager.scrollToPage(0)
            }
        }
    }

    fun handleImportSuccess(result: BookSourceImportResult) {
        if (result.totalImported > 0) {
            val currentSources = bookManager.httpTtsSources.value
            val currentId = bookManager.readerSettings.value.ttsHttpSourceId
            if (currentId == null || currentSources.none { it.id == currentId }) {
                currentSources.firstOrNull()?.let { first ->
                    bookManager.updateReaderSettings { it.copy(ttsHttpSourceId = first.id) }
                }
            }
            switchToHttpTab()
        }
        scope.launch {
            val msg = if (result.totalImported > 0) {
                resources.getString(R.string.book_tts_http_import_done, result.totalImported, result.added, result.updated)
            } else {
                resources.getString(R.string.book_tts_http_import_none)
            }
            snackbar?.showSnackbar(msg)
        }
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
            res.onSuccess(::handleImportSuccess).onFailure {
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

    val activeHttpId = remember(httpSources, settings.ttsHttpSourceId) {
        httpSources.firstOrNull { it.id == settings.ttsHttpSourceId }?.id ?: httpSources.firstOrNull()?.id
    }
    val isSystemActive = settings.ttsEngineType == TtsEngineType.System || activeHttpId == null
    val filteredHttpSources = remember(httpSources, httpSearchQuery) {
        val q = httpSearchQuery.trim()
        if (q.isEmpty()) httpSources
        else httpSources.filter { it.name.contains(q, ignoreCase = true) }
    }

    LaunchedEffect(inSheet) {
        if (inSheet && settings.ttsEngineType == TtsEngineType.Http && activeHttpId != null) {
            val idx = httpSources.indexOfFirst { it.id == activeHttpId }
            if (idx > 2) {
                httpListState.scrollToItem((idx - 1).coerceAtLeast(0))
            }
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val showHttpSearch = httpSources.size >= 6

    val systemGroupContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = splicedItemShape(0, 3),
                color = cardBg,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .quietClickable {
                            bookManager.updateReaderSettings { it.copy(ttsEngineType = TtsEngineType.System) }
                            readAloud.applySettingsChanged(requeueAudio = true)
                        }
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsToneBadge(icon = XmIcons.Outlined.Smartphone, tone = SettingsTone.Listen)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.book_tts_engine_system),
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = if (isSystemActive) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSystemActive) colors.primary else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOf(activeEngineLabel, activeVoiceLabel).joinToString(" · "),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (testingKey == "sys") {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        SettingsPillButton(
                            label = stringResource(R.string.book_tts_preview),
                            neutral = true,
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
                        )
                    }
                    SettingsRadioDot(selected = isSystemActive)
                }
            }

            TtsSystemOptionRow(
                shape = splicedItemShape(1, 3),
                cardBg = cardBg,
                icon = XmIcons.Outlined.Tune,
                title = stringResource(R.string.book_tts_system_engine),
                value = activeEngineLabel,
                onClick = { showEnginePicker = true },
            )

            TtsSystemOptionRow(
                shape = splicedItemShape(2, 3),
                cardBg = cardBg,
                icon = XmIcons.Outlined.VolumeUp,
                title = stringResource(R.string.book_tts_system_voice),
                value = activeVoiceLabel,
                onClick = { showVoicePicker = true },
            )
        }
    }

    if (inSheet) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TtsModeSegmentedSwitch(
                selected = if (sheetPager.currentPage == 0) TtsEngineType.Http else TtsEngineType.System,
                httpCount = httpSources.size,
                onSelect = { target ->
                    val page = if (target == TtsEngineType.Http) 0 else 1
                    scope.launch {
                        if (animated) sheetPager.animateScrollToPage(page) else sheetPager.scrollToPage(page)
                    }
                },
            )
            SettlingPager(
                state = sheetPager,
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                verticalAlignment = Alignment.Top,
            ) { page ->
                if (page == 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (showHttpSearch) {
                            XmTextField(
                                value = httpSearchQuery,
                                onValueChange = { httpSearchQuery = it },
                                placeholder = stringResource(R.string.book_tts_http_search),
                                leadingIcon = XmIcons.Outlined.Search,
                                imeAction = ImeAction.Search,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                            )
                        }
                        LazyColumn(
                            state = httpListState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 4.dp),
                        ) {
                            if (importing) {
                                item(key = "importing") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                    }
                                }
                            }
                            if (httpSources.isEmpty()) {
                                item(key = "http_empty") {
                                    HttpTtsEmptyCard(cardBg = cardBg, onAdd = onRequestAddSheet)
                                }
                            } else if (filteredHttpSources.isEmpty()) {
                                item(key = "http_search_empty") {
                                    HttpTtsSearchEmptyCard(cardBg = cardBg)
                                }
                            } else {
                                itemsIndexed(
                                    items = filteredHttpSources,
                                    key = { _, item -> item.id },
                                ) { index, source ->
                                    val selected = settings.ttsEngineType == TtsEngineType.Http && activeHttpId == source.id
                                    val key = "http:${source.id}"
                                    HttpTtsVoiceRow(
                                        source = source,
                                        shape = splicedItemShape(index, filteredHttpSources.size),
                                        cardBg = cardBg,
                                        selected = selected,
                                        testing = testingKey == key,
                                        testingBusy = testingKey != null,
                                        onSelect = {
                                            bookManager.updateReaderSettings {
                                                it.copy(ttsEngineType = TtsEngineType.Http, ttsHttpSourceId = source.id)
                                            }
                                            readAloud.applySettingsChanged(requeueAudio = true)
                                        },
                                        onPreview = {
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
                                        onEdit = { editingSource = source },
                                        onCopy = {
                                            val json = bookManager.httpTtsStore.exportJson(listOf(source))
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText(source.name, json))
                                            scope.launch {
                                                snackbar?.showSnackbar(resources.getString(R.string.book_tts_export_copied))
                                            }
                                        },
                                        onDelete = { deleteTarget = source },
                                        modifier = Modifier.padding(
                                            bottom = if (index < filteredHttpSources.lastIndex) 2.5.dp else 0.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        systemGroupContent()
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = XmLayout.PagePadding,
                end = XmLayout.PagePadding,
                top = 10.dp,
                bottom = 24.dp + navBottom,
            ),
        ) {
            item(key = "sys_header") {
                Text(
                    text = stringResource(R.string.book_tts_engine_system),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 8.dp),
                )
            }
            item(key = "sys_group") {
                systemGroupContent()
            }

            item(key = "http_header") {
                Text(
                    text = if (httpSources.isEmpty()) {
                        stringResource(R.string.book_tts_http_section)
                    } else {
                        stringResource(R.string.book_tts_http_section_count, httpSources.size)
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
                )
            }
            if (showHttpSearch) {
                item(key = "http_search") {
                    XmTextField(
                        value = httpSearchQuery,
                        onValueChange = { httpSearchQuery = it },
                        placeholder = stringResource(R.string.book_tts_http_search),
                        leadingIcon = XmIcons.Outlined.Search,
                        imeAction = ImeAction.Search,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                    )
                }
            }
            if (importing) {
                item(key = "importing") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
            }
            if (httpSources.isEmpty()) {
                item(key = "http_empty") {
                    HttpTtsEmptyCard(cardBg = cardBg, onAdd = onRequestAddSheet)
                }
            } else if (filteredHttpSources.isEmpty()) {
                item(key = "http_search_empty") {
                    HttpTtsSearchEmptyCard(cardBg = cardBg)
                }
            } else {
                itemsIndexed(
                    items = filteredHttpSources,
                    key = { _, item -> item.id },
                ) { index, source ->
                    val selected = settings.ttsEngineType == TtsEngineType.Http && activeHttpId == source.id
                    val key = "http:${source.id}"
                    HttpTtsVoiceRow(
                        source = source,
                        shape = splicedItemShape(index, filteredHttpSources.size),
                        cardBg = cardBg,
                        selected = selected,
                        testing = testingKey == key,
                        testingBusy = testingKey != null,
                        onSelect = {
                            bookManager.updateReaderSettings {
                                it.copy(ttsEngineType = TtsEngineType.Http, ttsHttpSourceId = source.id)
                            }
                            readAloud.applySettingsChanged(requeueAudio = true)
                        },
                        onPreview = {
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
                        onEdit = { editingSource = source },
                        onCopy = {
                            val json = bookManager.httpTtsStore.exportJson(listOf(source))
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText(source.name, json))
                            scope.launch {
                                snackbar?.showSnackbar(resources.getString(R.string.book_tts_export_copied))
                            }
                        },
                        onDelete = { deleteTarget = source },
                        modifier = Modifier.padding(
                            bottom = if (index < filteredHttpSources.lastIndex) 2.5.dp else 0.dp,
                        ),
                    )
                }
            }
        }
    }

    // Add HTTP TTS 2x2 action sheet
    if (showAddSheet) {
        AddHttpTtsActionSheet(
            onNew = {
                onDismissAddSheet()
                creatingNew = true
            },
            onFileImport = {
                onDismissAddSheet()
                filePicker.launch(arrayOf("application/json", "text/*", "*/*"))
            },
            onUrlImport = {
                onDismissAddSheet()
                showUrlImport = true
            },
            onPasteImport = {
                onDismissAddSheet()
                showPasteImport = true
            },
            onDismiss = onDismissAddSheet,
        )
    }

    // System Engine picker dialog
    if (showEnginePicker) {
        val options = listOf(SystemTtsEngineInfo("", stringResource(R.string.book_tts_system_default))) + systemEngines
        SettingsChoiceDialog(
            title = stringResource(R.string.book_tts_system_engine),
            options = options.map { eng ->
                SettingsChoiceOption(
                    value = eng.packageName,
                    label = eng.label,
                )
            },
            selected = settings.ttsSystemEnginePkg,
            onSelect = { pkg ->
                bookManager.updateReaderSettings {
                    it.copy(
                        ttsEngineType = TtsEngineType.System,
                        ttsSystemEnginePkg = pkg,
                        ttsSystemVoiceName = "",
                    )
                }
                readAloud.applySettingsChanged(requeueAudio = true)
            },
            onDismiss = { showEnginePicker = false },
        )
    }

    // System Voice picker sheet (with XmTextField search)
    if (showVoicePicker) {
        SystemVoicePickerSheet(
            voices = systemVoices,
            selectedVoiceName = settings.ttsSystemVoiceName,
            onSelect = { name ->
                bookManager.updateReaderSettings {
                    it.copy(ttsEngineType = TtsEngineType.System, ttsSystemVoiceName = name)
                }
                readAloud.applySettingsChanged(requeueAudio = true)
                showVoicePicker = false
            },
            onDismiss = { showVoicePicker = false },
        )
    }

    // Import from URL dialog
    if (showUrlImport) {
        var urlText by remember { mutableStateOf("") }
        XmAlertDialog(
            onDismissRequest = { showUrlImport = false },
            title = { Text(stringResource(R.string.book_sources_import_url)) },
            text = {
                XmTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = stringResource(R.string.book_tts_http_import_url_hint),
                    keyboardType = KeyboardType.Uri,
                    autoCorrect = false,
                    imeAction = ImeAction.Done,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                SettingsPillButton(
                    label = stringResource(R.string.book_tts_import),
                    primary = true,
                    enabled = urlText.isNotBlank(),
                    onClick = {
                        val url = urlText.trim()
                        showUrlImport = false
                        scope.launch {
                            importing = true
                            val res = bookManager.importHttpTtsFromUrl(url)
                            importing = false
                            res.onSuccess(::handleImportSuccess).onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                )
            },
            dismissButton = {
                SettingsPillButton(
                    label = stringResource(R.string.action_cancel),
                    onClick = { showUrlImport = false },
                )
            },
        )
    }

    // Import from pasted JSON dialog
    if (showPasteImport) {
        var pasteText by remember { mutableStateOf("") }
        XmAlertDialog(
            onDismissRequest = { showPasteImport = false },
            title = { Text(stringResource(R.string.book_sources_import_paste)) },
            text = {
                XmTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    placeholder = stringResource(R.string.book_tts_http_import_paste_hint),
                    minLines = 4,
                    maxLines = 8,
                    autoCorrect = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                SettingsPillButton(
                    label = stringResource(R.string.book_tts_import),
                    primary = true,
                    enabled = pasteText.isNotBlank(),
                    onClick = {
                        val raw = pasteText
                        showPasteImport = false
                        scope.launch {
                            importing = true
                            val res = withContext(Dispatchers.IO) {
                                runCatching { bookManager.importHttpTtsFromText(raw) }
                            }
                            importing = false
                            res.onSuccess(::handleImportSuccess).onFailure {
                                snackbar?.showSnackbar(resources.getString(R.string.book_sources_import_failed))
                            }
                        }
                    },
                )
            },
            dismissButton = {
                SettingsPillButton(
                    label = stringResource(R.string.action_cancel),
                    onClick = { showPasteImport = false },
                )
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
            onPreview = { draft ->
                val sample = resources.getString(R.string.book_tts_preview_sample)
                val r = readAloud.previewHttpTts(draft, sample)
                r.onFailure { err ->
                    val msg = err.message?.takeIf { it.isNotBlank() }
                        ?: resources.getString(R.string.book_tts_preview_failed)
                    snackbar?.showSnackbar(msg)
                }
            },
            onSave = { updated ->
                val saved = bookManager.saveHttpTts(updated)
                val curId = bookManager.readerSettings.value.ttsHttpSourceId
                if (curId == null || bookManager.httpTtsSources.value.none { it.id == curId }) {
                    bookManager.updateReaderSettings { it.copy(ttsHttpSourceId = saved.id) }
                } else if (curId == saved.id && bookManager.readerSettings.value.ttsEngineType == TtsEngineType.Http) {
                    readAloud.applySettingsChanged(requeueAudio = true)
                }
                switchToHttpTab()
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
                SettingsPillButton(
                    label = stringResource(R.string.book_sources_delete),
                    danger = true,
                    onClick = {
                        bookManager.removeHttpTts(target.id)
                        readAloud.applySettingsChanged(requeueAudio = true)
                        deleteTarget = null
                    },
                )
            },
            dismissButton = {
                SettingsPillButton(
                    label = stringResource(R.string.action_cancel),
                    onClick = { deleteTarget = null },
                )
            },
        )
    }
}

@Composable
private fun TtsSystemOptionRow(
    shape: Shape,
    cardBg: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = cardBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(icon = icon, tone = SettingsTone.Neutral)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = XmIcons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun HttpTtsVoiceRow(
    source: HttpTtsSource,
    shape: Shape,
    cardBg: Color,
    selected: Boolean,
    testing: Boolean,
    testingBusy: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberSettingsSplicedPalette()
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = cardBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .quietSelectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 54.dp)
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsRadioDot(selected = selected)
            Text(
                text = source.name,
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (selected) scheme.primaryContainer else palette.softSurface)
                    .quietClickable(enabled = !testingBusy, role = Role.Button, onClick = onPreview),
                contentAlignment = Alignment.Center,
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = if (selected) scheme.onPrimaryContainer else scheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = XmIcons.Outlined.PlayArrow,
                        contentDescription = stringResource(R.string.book_tts_preview),
                        modifier = Modifier.size(18.dp),
                        tint = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .quietClickable(role = Role.Button) { showMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = XmIcons.Outlined.MoreHoriz,
                        contentDescription = stringResource(R.string.book_tts_http_more),
                        modifier = Modifier.size(20.dp),
                        tint = scheme.onSurfaceVariant,
                    )
                }
                XmMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    XmMenuItem(
                        text = stringResource(R.string.book_tts_http_edit),
                        icon = XmIcons.Outlined.Edit,
                        index = 0,
                        count = 3,
                        onClick = {
                            showMenu = false
                            onEdit()
                        },
                    )
                    XmMenuItem(
                        text = stringResource(R.string.book_tts_http_copy_config),
                        icon = XmIcons.Outlined.ContentPaste,
                        index = 1,
                        count = 3,
                        onClick = {
                            showMenu = false
                            onCopy()
                        },
                    )
                    XmMenuItem(
                        text = stringResource(R.string.book_sources_delete),
                        icon = XmIcons.Outlined.Delete,
                        index = 2,
                        count = 3,
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AddHttpTtsActionSheet(
    onNew: () -> Unit,
    onFileImport: () -> Unit,
    onUrlImport: () -> Unit,
    onPasteImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.book_tts_http_add),
            onDismiss = dismiss,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BookActionTile(
                    icon = XmIcons.Outlined.Edit,
                    label = stringResource(R.string.book_tts_http_new),
                    onClick = onNew,
                    modifier = Modifier.weight(1f),
                )
                BookActionTile(
                    icon = XmIcons.Outlined.FileOpen,
                    label = stringResource(R.string.book_sources_import_file),
                    onClick = onFileImport,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BookActionTile(
                    icon = XmIcons.Outlined.Link,
                    label = stringResource(R.string.book_sources_import_url),
                    onClick = onUrlImport,
                    modifier = Modifier.weight(1f),
                )
                BookActionTile(
                    icon = XmIcons.Outlined.ContentPaste,
                    label = stringResource(R.string.book_sources_import_paste),
                    onClick = onPasteImport,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SystemVoicePickerSheet(
    voices: List<SystemTtsVoiceInfo>,
    selectedVoiceName: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val filtered = remember(voices, query) {
        val q = query.trim()
        if (q.isEmpty()) voices
        else voices.filter {
            it.displayName.contains(q, ignoreCase = true) || it.localeTag.contains(q, ignoreCase = true)
        }
    }

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.book_tts_system_voice),
            onDismiss = dismiss,
        )
        if (voices.size > 6) {
            XmTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.book_tts_search_voice),
                leadingIcon = XmIcons.Outlined.Search,
                imeAction = ImeAction.Search,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            if (query.isBlank()) {
                item(key = "default_voice") {
                    SettingsChoiceRow(
                        label = stringResource(R.string.book_tts_system_voice_default),
                        selected = selectedVoiceName.isBlank(),
                        onClick = { onSelect("") },
                    )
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
                    SettingsChoiceRow(
                        label = voice.displayName,
                        supporting = voice.localeTag.takeIf { it.isNotBlank() },
                        selected = selectedVoiceName == voice.name,
                        onClick = { onSelect(voice.name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClearAllHttpTtsDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_tts_http_clear_all)) },
        text = { Text(stringResource(R.string.book_tts_http_clear_confirm, count)) },
        confirmButton = {
            SettingsPillButton(
                label = stringResource(R.string.book_sources_delete),
                danger = true,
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
private fun HttpTtsEditorSheet(
    initial: HttpTtsSource?,
    onCopyJson: (() -> Unit)?,
    onPreview: suspend (HttpTtsSource) -> Unit,
    onSave: (HttpTtsSource) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial?.id) { mutableStateOf(initial?.url.orEmpty()) }
    var contentType by remember(initial?.id) { mutableStateOf(initial?.contentType.orEmpty()) }
    var header by remember(initial?.id) { mutableStateOf(initial?.header.orEmpty()) }
    var concurrentRate by remember(initial?.id) {
        mutableStateOf(initial?.concurrentRate?.takeIf { it != "0" }.orEmpty())
    }
    var testing by remember { mutableStateOf(false) }

    fun buildSource(): HttpTtsSource {
        val base = initial ?: HttpTtsSource(id = System.currentTimeMillis())
        return base.copy(
            name = name.trim(),
            url = url.trim(),
            contentType = contentType.trim().ifEmpty { null },
            header = header.trim().ifEmpty { null },
            concurrentRate = concurrentRate.trim().ifEmpty { "0" },
        )
    }

    val canSave = name.isNotBlank() && url.isNotBlank()

    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(if (initial == null) R.string.book_tts_http_new else R.string.book_tts_http_edit),
            onDismiss = dismiss,
            action = {
                if (onCopyJson != null) {
                    SettingsPillButton(
                        label = stringResource(R.string.book_selection_copy),
                        neutral = true,
                        onClick = onCopyJson,
                    )
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XmTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.book_tts_http_name_label),
                placeholder = stringResource(R.string.book_tts_http_name_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            XmTextField(
                value = url,
                onValueChange = { url = it },
                label = stringResource(R.string.book_tts_http_url_label),
                placeholder = stringResource(R.string.book_tts_http_url_hint),
                minLines = 3,
                maxLines = 6,
                autoCorrect = false,
                modifier = Modifier.fillMaxWidth(),
            )
            XmTextField(
                value = contentType,
                onValueChange = { contentType = it },
                label = stringResource(R.string.book_tts_http_content_type_label),
                placeholder = stringResource(R.string.book_tts_http_content_type_hint),
                autoCorrect = false,
                modifier = Modifier.fillMaxWidth(),
            )
            XmTextField(
                value = header,
                onValueChange = { header = it },
                label = stringResource(R.string.book_tts_http_header_label),
                placeholder = stringResource(R.string.book_tts_http_header_hint),
                minLines = 2,
                maxLines = 4,
                autoCorrect = false,
                modifier = Modifier.fillMaxWidth(),
            )
            XmTextField(
                value = concurrentRate,
                onValueChange = { concurrentRate = it },
                label = stringResource(R.string.book_tts_http_rate_label),
                placeholder = stringResource(R.string.book_tts_http_rate_hint),
                autoCorrect = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsPillButton(
                label = stringResource(R.string.book_tts_preview),
                neutral = true,
                enabled = url.isNotBlank() && !testing,
                onClick = {
                    scope.launch {
                        testing = true
                        onPreview(buildSource())
                        testing = false
                    }
                },
            )
            Spacer(Modifier.weight(1f))
            SettingsPillButton(
                label = stringResource(R.string.action_cancel),
                neutral = true,
                onClick = dismiss,
            )
            SettingsPillButton(
                label = stringResource(R.string.book_preset_save),
                primary = true,
                enabled = canSave,
                onClick = { onSave(buildSource()) },
            )
        }
    }
}

@Composable
private fun HttpTtsEmptyCard(
    cardBg: Color,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.book_tts_http_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            SettingsPillButton(
                label = stringResource(R.string.book_tts_http_add),
                primary = true,
                onClick = onAdd,
            )
        }
    }
}

@Composable
private fun HttpTtsSearchEmptyCard(cardBg: Color) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.book_tts_http_search_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun splicedItemShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(18.dp)
    index == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    else -> RoundedCornerShape(5.dp)
}
