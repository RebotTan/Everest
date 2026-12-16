@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookCacheStatus
import io.github.marckuku.listentime.core.book.BookExportFormat
import io.github.marckuku.listentime.core.book.BookExporter
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CacheRangeMode { All, FromCurrent, Custom }

/**
 * Modal bottom sheet for offline chapter caching (full book, from current chapter, or custom range)
 * aligned with [BookReaderSettingsSheet]'s layered card aesthetic and a single unified progress bar.
 */
@Composable
internal fun BookCacheSheet(
    book: Book,
    initialChapters: List<BookChapter>,
    currentChapterIndex: Int,
    bookManager: BookManager,
    onDismiss: () -> Unit,
) {
    val cacheVersion by bookManager.chapterCacheVersion.collectAsStateWithLifecycle()
    val allTasks by bookManager.cacheTasks.collectAsStateWithLifecycle()
    val task = allTasks[book.bookUrl]

    var chapters by remember(book.bookUrl, initialChapters) { mutableStateOf(initialChapters) }
    var loadingChapters by remember(book.bookUrl) { mutableStateOf(initialChapters.isEmpty()) }
    var loadError by remember(book.bookUrl) { mutableStateOf(false) }

    LaunchedEffect(book.bookUrl, initialChapters.size) {
        if (chapters.isEmpty()) {
            loadingChapters = true
            loadError = false
            val res = bookManager.loadChapters(book, forceRefresh = false)
            res.onSuccess { list ->
                chapters = list
                loadingChapters = false
                loadError = list.isEmpty()
            }.onFailure {
                loadingChapters = false
                loadError = true
            }
        } else {
            loadingChapters = false
        }
    }

    val readableCount = remember(chapters) { chapters.count { !it.isVolume } }
    val cachedIndices = remember(book.bookUrl, chapters, cacheVersion) {
        bookManager.cachedChapterIndices(book.bookUrl, chapters)
    }

    val safeCurrent = currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    val hasFromCurrent = safeCurrent > 0 && chapters.isNotEmpty()
    var rangeMode by remember(book.bookUrl) { mutableStateOf(CacheRangeMode.All) }
    var startInput by remember(book.bookUrl, chapters.size) {
        mutableStateOf((safeCurrent + 1).coerceAtLeast(1).toString())
    }
    var endInput by remember(book.bookUrl, chapters.size) {
        mutableStateOf(chapters.size.coerceAtLeast(1).toString())
    }

    BookPanelSheet(onDismiss = onDismiss) {
        BookCompactHeader(
            title = stringResource(R.string.book_cache_title),
            supporting = book.name,
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                loadingChapters -> {
                    BookPanelCard {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        }
                    }
                }

                loadError || chapters.isEmpty() -> {
                    BookPanelCard {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.book_detail_toc_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                else -> {
                    val activeTask = task?.takeIf { it.isActive }
                    val overallFraction = if (readableCount > 0) {
                        (cachedIndices.size.toFloat() / readableCount).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val displayFraction = activeTask?.progress ?: overallFraction
                    val displayPct = (displayFraction * 100f).toInt().coerceIn(0, 100)

                    // Single unified progress & status card (never stacks two duplicate progress bars).
                    BookPanelCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val titleText = when {
                                    activeTask != null && activeTask.status == BookCacheStatus.Running ->
                                        stringResource(R.string.book_cache_running, activeTask.completed, activeTask.totalTarget)
                                    activeTask != null ->
                                        stringResource(R.string.book_cache_paused, activeTask.completed, activeTask.totalTarget)
                                    else ->
                                        stringResource(R.string.book_cache_status_summary, cachedIndices.size, readableCount)
                                }
                                Text(
                                    text = titleText,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.book_progress_percent, displayPct),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            BookPillProgress(
                                progress = displayFraction,
                                height = 6.dp,
                            )

                            if (activeTask != null) {
                                if (activeTask.totalTarget < readableCount) {
                                    Text(
                                        text = stringResource(R.string.book_cache_status_summary, cachedIndices.size, readableCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            if (activeTask.status == BookCacheStatus.Running) {
                                                bookManager.cacheDownloader.pause(book.bookUrl)
                                            } else {
                                                bookManager.cacheDownloader.resume(book.bookUrl)
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            if (activeTask.status == BookCacheStatus.Running) XmIcons.Outlined.Pause else XmIcons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            stringResource(
                                                if (activeTask.status == BookCacheStatus.Running) R.string.action_pause else R.string.action_resume,
                                            ),
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { bookManager.cacheDownloader.cancel(book.bookUrl) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                    ) {
                                        Text(stringResource(R.string.action_cancel))
                                    }
                                }
                            } else if (task != null && (task.failedIndices.isNotEmpty() || task.status == BookCacheStatus.Failed)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val issueText = if (task.failedIndices.isNotEmpty()) {
                                        stringResource(R.string.book_cache_done_with_failures, task.completed, task.failedIndices.size)
                                    } else {
                                        stringResource(R.string.book_cache_failed)
                                    }
                                    Text(
                                        text = issueText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (task.failedIndices.isNotEmpty()) {
                                        FilledTonalButton(
                                            onClick = { bookManager.cacheDownloader.retryFailed(book, chapters) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                            modifier = Modifier.height(34.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.book_cache_retry_failed, task.failedIndices.size),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Range picker & start action when idle.
                    if (activeTask == null) {
                        val modes = buildList {
                            add(CacheRangeMode.All)
                            if (hasFromCurrent) add(CacheRangeMode.FromCurrent)
                            add(CacheRangeMode.Custom)
                        }
                        if (rangeMode !in modes) rangeMode = CacheRangeMode.All

                        val motion = MaterialTheme.motionScheme
                        BookPanelCard {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                BookChoiceTiles(
                                    options = modes,
                                    selected = rangeMode,
                                    icon = { mode ->
                                        when (mode) {
                                            CacheRangeMode.All -> XmIcons.Outlined.LibraryBooks
                                            CacheRangeMode.FromCurrent -> XmIcons.Outlined.PlayArrow
                                            CacheRangeMode.Custom -> XmIcons.Outlined.Tune
                                        }
                                    },
                                    label = { mode ->
                                        stringResource(
                                            when (mode) {
                                                CacheRangeMode.All -> R.string.book_cache_range_all
                                                CacheRangeMode.FromCurrent -> R.string.book_cache_range_from_current
                                                CacheRangeMode.Custom -> R.string.book_cache_range_custom
                                            },
                                        )
                                    },
                                    onSelect = { rangeMode = it },
                                )

                                AnimatedVisibility(
                                    visible = rangeMode == CacheRangeMode.Custom,
                                    enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                                    exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        XmTextField(
                                            value = startInput,
                                            onValueChange = { s -> startInput = s.filter { it.isDigit() }.take(5) },
                                            label = stringResource(R.string.book_cache_range_start),
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f),
                                        )
                                        XmTextField(
                                            value = endInput,
                                            onValueChange = { s -> endInput = s.filter { it.isDigit() }.take(5) },
                                            label = stringResource(R.string.book_cache_range_end),
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        val (resolvedStart, resolvedEnd) = when (rangeMode) {
                            CacheRangeMode.All -> 0 to chapters.lastIndex
                            CacheRangeMode.FromCurrent -> safeCurrent to chapters.lastIndex
                            CacheRangeMode.Custom -> {
                                val s = ((startInput.toIntOrNull() ?: 1) - 1).coerceIn(0, chapters.lastIndex)
                                val e = ((endInput.toIntOrNull() ?: chapters.size) - 1).coerceIn(s, chapters.lastIndex)
                                s to e
                            }
                        }
                        val missingInSelection = remember(chapters, cachedIndices, resolvedStart, resolvedEnd) {
                            chapters.subList(resolvedStart, resolvedEnd + 1)
                                .count { !it.isVolume && it.index !in cachedIndices }
                        }

                        Button(
                            onClick = {
                                bookManager.cacheDownloader.start(
                                    book = book,
                                    chapters = chapters,
                                    startIndex = resolvedStart,
                                    endIndex = resolvedEnd,
                                )
                            },
                            enabled = missingInSelection > 0,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(XmIcons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (missingInSelection > 0) {
                                    stringResource(R.string.book_cache_start_count, missingInSelection)
                                } else {
                                    stringResource(R.string.book_cache_already_done)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Modal bottom sheet for exporting cached book chapters to standard EPUB 3 or UTF-8 TXT via Android SAF,
 * matching [BookReaderSettingsSheet]'s layered card aesthetic.
 */
@Composable
internal fun BookExportSheet(
    book: Book,
    initialChapters: List<BookChapter>,
    bookManager: BookManager,
    onOpenCache: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val cacheVersion by bookManager.chapterCacheVersion.collectAsStateWithLifecycle()

    var chapters by remember(book.bookUrl, initialChapters) { mutableStateOf(initialChapters) }
    var loadingChapters by remember(book.bookUrl) { mutableStateOf(initialChapters.isEmpty()) }
    val purification by bookManager.replaceRules.state.collectAsStateWithLifecycle()
    var purify by remember(book.bookUrl) { mutableStateOf(false) }
    var format by remember { mutableStateOf(BookExportFormat.Epub) }
    var exporting by remember { mutableStateOf(false) }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }

    LaunchedEffect(book.bookUrl, initialChapters.size) {
        if (chapters.isEmpty()) {
            loadingChapters = true
            bookManager.loadChapters(book, forceRefresh = false).onSuccess { list ->
                chapters = list
            }
            loadingChapters = false
        } else {
            loadingChapters = false
        }
    }

    val readableCount = remember(chapters) { chapters.count { !it.isVolume } }
    val cachedIndices = remember(book.bookUrl, chapters, cacheVersion) {
        bookManager.cachedChapterIndices(book.bookUrl, chapters)
    }

    fun runExport(uri: Uri?, chosenFormat: BookExportFormat) {
        if (uri == null || exporting) return
        val exportConfig = purification.forBook(book, true)
        exporting = true
        progressDone = 0
        progressTotal = readableCount
        scope.launch {
            val result = runCatching {
                val stream = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)
                } ?: error("Cannot open output stream")
                stream.use { out ->
                    BookExporter.export(
                        book = book,
                        chapters = chapters,
                        chapterCache = bookManager.chapterCache,
                        format = chosenFormat,
                        chapterReader = { ch -> bookManager.readCachedChapterContent(book.bookUrl, ch) },
                        transform = if (!purify) null else { chapter, raw ->
                            bookManager.contentProcessor.process(book, chapter, raw, exportConfig)
                        },
                        outputStream = out,
                        onProgress = { done, total ->
                            progressDone = done
                            progressTotal = total
                        },
                    )
                }
            }
            exporting = false
            result.onSuccess { res ->
                onDismiss()
                snackbar?.showSnackbar(
                    resources.getString(R.string.book_export_done, res.exportedChapters),
                )
            }.onFailure {
                snackbar?.showSnackbar(resources.getString(R.string.book_export_failed))
            }
        }
    }

    val epubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BookExportFormat.Epub.mimeType),
    ) { uri -> runExport(uri, BookExportFormat.Epub) }

    val txtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BookExportFormat.Txt.mimeType),
    ) { uri -> runExport(uri, BookExportFormat.Txt) }

    BookPanelSheet(onDismiss = { if (!exporting) onDismiss() }) {
        BookCompactHeader(
            title = stringResource(R.string.book_export_title),
            supporting = book.name,
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loadingChapters) {
                BookPanelCard {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    }
                }
            } else {
                val coverageFraction = if (readableCount > 0) {
                    (cachedIndices.size.toFloat() / readableCount).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val coveragePct = (coverageFraction * 100f).toInt().coerceIn(0, 100)

                // Cached coverage card
                BookPanelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.book_cache_status_summary, cachedIndices.size, readableCount),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.book_progress_percent, coveragePct),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        BookPillProgress(progress = coverageFraction, height = 5.dp)
                        if (cachedIndices.size < readableCount) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.book_export_partial_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!exporting) {
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenCache()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.height(32.dp),
                                    ) {
                                        Text(stringResource(R.string.book_export_go_cache))
                                    }
                                }
                            }
                        }
                    }
                }

                // Format selection card
                BookPanelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BookChoiceTiles(
                            options = listOf(BookExportFormat.Epub, BookExportFormat.Txt),
                            selected = format,
                            icon = { fmt ->
                                if (fmt == BookExportFormat.Epub) XmIcons.Outlined.MenuBook else XmIcons.Outlined.FileOpen
                            },
                            label = { fmt ->
                                stringResource(
                                    if (fmt == BookExportFormat.Epub) R.string.book_export_format_epub
                                    else R.string.book_export_format_txt,
                                )
                            },
                            enabled = !exporting,
                            onSelect = { format = it },
                        )
                        Text(
                            text = stringResource(
                                if (format == BookExportFormat.Epub) R.string.book_export_epub_desc
                                else R.string.book_export_txt_desc,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RuleToggle(stringResource(R.string.purify_export), purify, enabled = !exporting) { purify = it }
                        if (exporting) {
                            val exportFraction = if (progressTotal > 0) {
                                (progressDone.toFloat() / progressTotal).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            BookPillProgress(progress = exportFraction, height = 5.dp)
                            Text(
                                text = stringResource(R.string.book_export_progress, progressDone, progressTotal),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        val fileName = BookExporter.suggestedFileName(book, format)
                        if (format == BookExportFormat.Epub) {
                            epubLauncher.launch(fileName)
                        } else {
                            txtLauncher.launch(fileName)
                        }
                    },
                    enabled = !exporting && cachedIndices.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (cachedIndices.isEmpty()) {
                            stringResource(R.string.book_export_need_cache)
                        } else {
                            stringResource(R.string.book_export_action)
                        },
                    )
                }
            }
        }
    }
}
