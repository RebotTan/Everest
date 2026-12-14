@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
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
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CacheRangeMode { All, FromCurrent, Custom }

/**
 * Modal bottom sheet for offline chapter caching (full book, from current chapter, or custom range)
 * with live progress, pause/resume, cancel and failed-chapter retry.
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

    XmSheet(onDismissRequest = onDismiss) {
        BookSheetHeader(
            title = stringResource(R.string.book_cache_title),
            supporting = book.name,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                loadingChapters -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }
                }

                loadError || chapters.isEmpty() -> {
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

                else -> {
                    // Overall cached summary card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.book_cache_status_summary, cachedIndices.size, readableCount),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                val pct = if (readableCount > 0) ((cachedIndices.size * 100f) / readableCount).toInt().coerceIn(0, 100) else 0
                                Text(
                                    text = stringResource(R.string.book_progress_percent, pct),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = {
                                    if (readableCount > 0) (cachedIndices.size.toFloat() / readableCount).coerceIn(0f, 1f) else 0f
                                },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            )
                        }
                    }

                    // Active or finished task status card
                    if (task != null && (task.isActive || task.failedIndices.isNotEmpty() || task.status == BookCacheStatus.Failed)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val statusText = when (task.status) {
                                    BookCacheStatus.Running -> stringResource(
                                        R.string.book_cache_running,
                                        task.completed,
                                        task.totalTarget,
                                    )
                                    BookCacheStatus.Paused -> stringResource(
                                        R.string.book_cache_paused,
                                        task.completed,
                                        task.totalTarget,
                                    )
                                    BookCacheStatus.Completed -> stringResource(
                                        R.string.book_cache_done_with_failures,
                                        task.completed,
                                        task.failedIndices.size,
                                    )
                                    BookCacheStatus.Failed -> stringResource(R.string.book_cache_failed)
                                    BookCacheStatus.Cancelled -> stringResource(
                                        R.string.book_cache_paused,
                                        task.completed,
                                        task.totalTarget,
                                    )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (task.isActive) {
                                    LinearProgressIndicator(
                                        progress = { task.progress },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                if (task.status == BookCacheStatus.Running) {
                                                    bookManager.cacheDownloader.pause(book.bookUrl)
                                                } else {
                                                    bookManager.cacheDownloader.resume(book.bookUrl)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                if (task.status == BookCacheStatus.Running) XmIcons.Outlined.Pause else XmIcons.Outlined.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                stringResource(
                                                    if (task.status == BookCacheStatus.Running) R.string.action_pause else R.string.action_resume,
                                                ),
                                            )
                                        }
                                        TextButton(
                                            onClick = { bookManager.cacheDownloader.cancel(book.bookUrl) },
                                        ) {
                                            Text(stringResource(R.string.action_cancel))
                                        }
                                    }
                                } else if (task.failedIndices.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        FilledTonalButton(
                                            onClick = { bookManager.cacheDownloader.retryFailed(book, chapters) },
                                        ) {
                                            Text(stringResource(R.string.book_cache_retry_failed, task.failedIndices.size))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Range picker & start button when no active download is running
                    if (task == null || !task.isActive) {
                        val modes = buildList {
                            add(CacheRangeMode.All)
                            if (hasFromCurrent) add(CacheRangeMode.FromCurrent)
                            add(CacheRangeMode.Custom)
                        }
                        if (rangeMode !in modes) rangeMode = CacheRangeMode.All

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = rangeMode == mode,
                                    onClick = { rangeMode = mode },
                                    shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                                    icon = {},
                                ) {
                                    Text(
                                        text = stringResource(
                                            when (mode) {
                                                CacheRangeMode.All -> R.string.book_cache_range_all
                                                CacheRangeMode.FromCurrent -> R.string.book_cache_range_from_current
                                                CacheRangeMode.Custom -> R.string.book_cache_range_custom
                                            },
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = rangeMode == CacheRangeMode.Custom) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                            modifier = Modifier.fillMaxWidth(),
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
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Modal bottom sheet for exporting cached book chapters to standard EPUB 3 or UTF-8 TXT via Android SAF.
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

    XmSheet(onDismissRequest = { if (!exporting) onDismiss() }) {
        BookSheetHeader(
            title = stringResource(R.string.book_export_title),
            supporting = book.name,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (loadingChapters) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
                }
            } else {
                // Cached coverage banner
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.book_cache_status_summary, cachedIndices.size, readableCount),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (cachedIndices.size < readableCount) {
                                Text(
                                    text = stringResource(R.string.book_export_partial_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (cachedIndices.size < readableCount && !exporting) {
                            TextButton(
                                onClick = {
                                    onDismiss()
                                    onOpenCache()
                                },
                            ) {
                                Text(stringResource(R.string.book_export_go_cache))
                            }
                        }
                    }
                }

                // Format selector
                val formats = listOf(BookExportFormat.Epub, BookExportFormat.Txt)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    formats.forEachIndexed { idx, fmt ->
                        SegmentedButton(
                            selected = format == fmt,
                            onClick = { if (!exporting) format = fmt },
                            shape = SegmentedButtonDefaults.itemShape(idx, formats.size),
                            icon = {},
                        ) {
                            Text(
                                text = stringResource(
                                    if (fmt == BookExportFormat.Epub) R.string.book_export_format_epub
                                    else R.string.book_export_format_txt,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(
                        if (format == BookExportFormat.Epub) R.string.book_export_epub_desc
                        else R.string.book_export_txt_desc,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (exporting) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = {
                                if (progressTotal > 0) (progressDone.toFloat() / progressTotal).coerceIn(0f, 1f) else 0f
                            },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        )
                        Text(
                            text = stringResource(R.string.book_export_progress, progressDone, progressTotal),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                    modifier = Modifier.fillMaxWidth(),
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
            Spacer(Modifier.height(12.dp))
        }
    }
}
