@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import io.github.marckuku.listentime.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookCacheTask
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

/**
 * The 读书 tab: clean, compact grid / list bookshelf with layered management sheets
 * matching [BookReaderSettingsSheet]'s Material 3 visual language.
 */
@Composable
fun BookShelfScreen(
    bookManager: BookManager,
    onOpenSources: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDetail: (Book) -> Unit,
    onOpenReader: (Book) -> Unit,
) {
    val sources by bookManager.sources.collectAsStateWithLifecycle()
    val books by bookManager.shelf.collectAsStateWithLifecycle()
    val cacheTasks by bookManager.cacheTasks.collectAsStateWithLifecycle()
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }

    var gridMode by rememberSaveable { mutableStateOf(true) }
    var menuBook by remember { mutableStateOf<Book?>(null) }
    var coverKey by rememberSaveable { mutableStateOf<String?>(null) }
    var switchBook by remember { mutableStateOf<Book?>(null) }
    var cacheBook by remember { mutableStateOf<Book?>(null) }
    var exportBook by remember { mutableStateOf<Book?>(null) }
    var switching by remember { mutableStateOf(false) }

    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val ids = remember(books) { books.mapTo(linkedSetOf()) { it.bookUrl } }
    val batch = rememberBatchSelection(ids)
    var removing by remember { mutableStateOf<Set<String>?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            val pager = rememberPagerState { 2 }
            if (!batch.active) {
                SlidingPagerTabs(pager, listOf(stringResource(R.string.book_shelf_title), stringResource(R.string.rss_title)),
                    Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding, vertical = 6.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !batch.active) { page ->
                if (page == 1) {
                    Subscriptions(bookManager)
                    return@HorizontalPager
                }
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(start = XmLayout.PagePadding, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (batch.active) IconButton(onClick = batch::close) {
                            Icon(XmIcons.Outlined.Close, stringResource(R.string.action_cancel))
                        }
                        Text(
                            text = if (batch.active) stringResource(R.string.history_selected, batch.keys.size)
                                else stringResource(R.string.book_shelf_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        BatchButton(batch, ids)
                        if (batch.active) return@Row
                        if (books.isNotEmpty()) {
                            IconButton(onClick = { gridMode = !gridMode }) {
                                Icon(
                                    if (gridMode) XmIcons.Outlined.ViewList else XmIcons.Outlined.GridView,
                                    contentDescription = stringResource(if (gridMode) R.string.book_layout_list else R.string.book_layout_grid),
                                )
                            }
                        }
                        IconButton(onClick = onOpenSources) {
                            Icon(XmIcons.Outlined.LibraryBooks, contentDescription = stringResource(R.string.book_sources_title))
                        }
                        if (enabledCount > 0) {
                            IconButton(onClick = onOpenSearch) {
                                Icon(XmIcons.Outlined.Search, contentDescription = stringResource(R.string.book_go_search))
                            }
                        }
                    }

                    if (books.isEmpty()) {
                        val hasSources = enabledCount > 0
                        EmptyState(
                            text = stringResource(if (hasSources) R.string.book_empty_shelf else R.string.book_empty_no_sources),
                            icon = XmIcons.Outlined.MenuBook,
                            actionLabel = stringResource(if (hasSources) R.string.book_go_search else R.string.book_import_sources),
                            onAction = if (hasSources) onOpenSearch else onOpenSources,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        BookshelfItems(
                            books = books,
                            cacheTasks = cacheTasks,
                            gridMode = gridMode,
                            batch = batch,
                            onClick = { if (batch.active) batch.toggle(it.bookUrl) else onOpenReader(it) },
                            onMore = { if (batch.active) batch.toggle(it.bookUrl) else menuBook = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        SelectionToolbar(batch.active) {
            ToolbarAction(R.string.batch_remove, XmIcons.Outlined.Delete, batch.keys.isNotEmpty(), inlineLabel = true) {
                removing = batch.keys
            }
        }
    }
    removing?.let { targets ->
        BatchConfirmation(stringResource(R.string.batch_remove_books, targets.size),
            stringResource(R.string.batch_remove_books_body), stringResource(R.string.book_detail_remove_shelf),
            onDismiss = { removing = null }) {
            removing = null
            batch.close()
            scope.applyLocalBatch(snackbar, resources.getString(R.string.library_action_failed)) { bookManager.removeFromShelf(targets) }
        }
    }

    menuBook?.let { target ->
        val activeTask = cacheTasks[target.bookUrl]?.takeIf { it.isActive }
        BookShelfActionSheet(
            book = target,
            activeTask = activeTask,
            onDetail = {
                menuBook = null
                onOpenDetail(target)
            },
            onCache = {
                menuBook = null
                cacheBook = target
            },
            onExport = {
                menuBook = null
                exportBook = target
            },
            onChangeCover = {
                menuBook = null
                coverKey = target.bookUrl
            },
            onSwitchSource = {
                menuBook = null
                switchBook = target
            },
            onRemove = {
                menuBook = null
                bookManager.removeFromShelf(target.bookUrl)
                scope.launch {
                    snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                }
            },
            onDismiss = { menuBook = null },
        )
    }

    books.firstOrNull { it.bookUrl == coverKey }?.let { target ->
        BookCoverSheet(target, bookManager, onSelect = { bookManager.shelfStore.setCover(target.bookUrl, it) }) { coverKey = null }
    }

    switchBook?.let { target ->
        BookSwitchSourceSheet(
            book = target,
            bookManager = bookManager,
            switching = switching,
            onSelect = { candidate ->
                switching = true
                scope.launch {
                    val res = bookManager.switchSource(target, candidate, target.durChapterTitle)
                    switching = false
                    switchBook = null
                    val msg = if (res.isSuccess) {
                        resources.getString(R.string.book_switch_source_done, candidate.originName)
                    } else {
                        resources.getString(R.string.book_switch_source_failed)
                    }
                    snackbar?.showSnackbar(msg)
                }
            },
            onDismiss = { if (!switching) switchBook = null },
        )
    }

    cacheBook?.let { target ->
        BookCacheSheet(
            book = target,
            initialChapters = emptyList(),
            currentChapterIndex = target.durChapterIndex,
            bookManager = bookManager,
            onDismiss = { cacheBook = null },
        )
    }

    exportBook?.let { target ->
        BookExportSheet(
            book = target,
            initialChapters = emptyList(),
            bookManager = bookManager,
            onOpenCache = { cacheBook = target },
            onDismiss = { exportBook = null },
        )
    }
}

/**
 * Layered book management panel mirroring [BookReaderSettingsSheet]'s card & tonal tile aesthetic.
 */
@Composable
private fun BookShelfActionSheet(
    book: Book,
    activeTask: BookCacheTask?,
    onDetail: () -> Unit,
    onCache: () -> Unit,
    onExport: () -> Unit,
    onSwitchSource: () -> Unit,
    onChangeCover: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val progressPct = progressPercent(book)

    BookPanelSheet(onDismiss = onDismiss, scrollable = true) {
        // Card 1: Book summary card (tapping opens detail directly).
        BookPanelCard(
            modifier = Modifier.pressable(onClick = onDetail, role = null),
            contentPadding = PaddingValues(0.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BookCover(
                    title = book.name,
                    coverUrl = book.displayCoverUrl,
                    author = book.author,
                    modifier = Modifier.size(width = 46.dp, height = 64.dp),
                    cornerRadius = 8.dp,
                    elevation = 2.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = book.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        book.author.takeIf { it.isNotBlank() },
                        book.originName.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val statusLine = when {
                        activeTask != null -> stringResource(
                            R.string.book_cache_running,
                            activeTask.completed,
                            activeTask.totalTarget,
                        )
                        progressPct != null -> stringResource(R.string.book_progress_percent, progressPct)
                        else -> stringResource(R.string.book_unread)
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeTask != null) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    XmIcons.Outlined.ChevronRight,
                    contentDescription = stringResource(R.string.book_detail_view_info),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Quick management 4-tile tonal row directly on floating sheet (matches speed/sleep sheets).
        val cachePct = activeTask?.let { (it.progress * 100f).toInt().coerceIn(0, 100) }
        BookActionRow(
            actions = listOf(
                BookSheetAction(
                    icon = XmIcons.Outlined.Info,
                    label = stringResource(R.string.book_action_info),
                    onClick = onDetail,
                ),
                BookSheetAction(
                    icon = if (activeTask != null) XmIcons.Outlined.Downloading else XmIcons.Outlined.Download,
                    label = if (cachePct != null) {
                        stringResource(R.string.book_progress_percent, cachePct)
                    } else {
                        stringResource(R.string.book_action_cache)
                    },
                    highlighted = activeTask != null,
                    onClick = onCache,
                ),
                BookSheetAction(
                    icon = XmIcons.Outlined.FileOpen,
                    label = stringResource(R.string.book_action_export),
                    onClick = onExport,
                ),
                BookSheetAction(
                    icon = XmIcons.Outlined.ChangeCircle,
                    label = stringResource(R.string.book_action_source),
                    onClick = onSwitchSource,
                ),
            ),
        )

        BookPanelCard(Modifier.pressable(onClick = onChangeCover), contentPadding = PaddingValues(0.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(XmIcons.Outlined.Palette, null, Modifier.size(18.dp))
                Text(stringResource(R.string.book_cover_change), style = MaterialTheme.typography.labelLarge)
            }
        }

        // Visually separated destructive action.
        BookPanelCard(
            modifier = Modifier.pressable(onClick = onRemove),
            color = colors.errorContainer.copy(alpha = 0.42f),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(0.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    XmIcons.Outlined.Delete,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.book_detail_remove_shelf),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                )
            }
        }
    }
}

@Composable
private fun BookshelfItems(
    books: List<Book>,
    cacheTasks: Map<String, BookCacheTask>,
    gridMode: Boolean,
    batch: BatchSelection<String>,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyGridState()
    val minimumWidth = if (LocalDensity.current.fontScale > 1.3f) 128.dp else 96.dp
    LazyVerticalGrid(
        state = list,
        columns = if (gridMode) GridCells.Adaptive(minimumWidth) else GridCells.Fixed(1),
        modifier = modifier.fillMaxWidth().softScrollEdges(list),
        contentPadding = PaddingValues(
            start = XmLayout.PagePadding,
            end = XmLayout.PagePadding,
            top = 6.dp,
            bottom = LocalDockHeight.current + if (batch.active) SelectionToolbarSpace else XmLayout.ItemGap,
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (gridMode) 20.dp else 0.dp),
    ) {
        itemsIndexed(books, key = { _, it -> it.bookUrl }) { index, book ->
            val activeTask = cacheTasks[book.bookUrl]?.takeIf { it.isActive }
            val checked = book.bookUrl in batch.keys
            if (gridMode) {
                Box(if (batch.active) Modifier.semantics { selected = checked } else Modifier) {
                    ShelfTile(book, activeTask, onClick, onMore)
                    Box(Modifier.align(Alignment.TopEnd).size(48.dp), contentAlignment = Alignment.Center) {
                        val badge = Modifier.size(28.dp).background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), RoundedCornerShape(14.dp),
                        )
                        if (batch.active) {
                            Checkbox(checked, null, badge)
                        } else {
                            IconButton(onClick = { onMore(book) }) {
                                Icon(
                                    XmIcons.Outlined.MoreHoriz,
                                    stringResource(R.string.book_cover_more, book.name),
                                    badge.padding(4.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    ShelfRow(book, activeTask, onClick, onMore, checked.takeIf { batch.active })
                    if (index < books.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTile(
    book: Book,
    activeTask: BookCacheTask?,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val coverRegistry = LocalBookCoverRegistry.current
    val progressPct = progressPercent(book)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pressable(
                onClick = { onClick(book) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMore(book)
                },
            ),
    ) {
        BookCover(
            title = book.name,
            coverUrl = book.displayCoverUrl,
            author = book.author,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .onGloballyPositioned { coords -> coverRegistry?.set(book.bookUrl, coords.boundsInRoot()) },
            cornerRadius = 8.dp,
            elevation = 3.dp,
            fallbackTopPadding = 40.dp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = book.name,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        val subtitle = when {
            activeTask != null -> stringResource(
                R.string.book_cache_running,
                activeTask.completed,
                activeTask.totalTarget,
            )
            progressPct != null -> stringResource(R.string.book_progress_percent, progressPct)
            else -> stringResource(R.string.book_unread)
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = if (activeTask != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShelfRow(
    book: Book,
    activeTask: BookCacheTask?,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
    checked: Boolean?,
) {
    val haptic = LocalHapticFeedback.current
    val coverRegistry = LocalBookCoverRegistry.current
    val progressPct = progressPercent(book)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(
                onClick = { onClick(book) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMore(book)
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            title = book.name,
            coverUrl = book.displayCoverUrl,
            author = book.author,
            modifier = Modifier
                .size(width = 58.dp, height = 80.dp)
                .onGloballyPositioned { coords -> coverRegistry?.set(book.bookUrl, coords.boundsInRoot()) },
            cornerRadius = 8.dp,
            elevation = 2.dp,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = book.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                book.author.takeIf { it.isNotBlank() },
                progressPct?.let { stringResource(R.string.book_progress_percent, it) }
                    ?: stringResource(R.string.book_unread),
            ).joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detailLine = when {
                activeTask != null -> stringResource(R.string.book_cache_running, activeTask.completed, activeTask.totalTarget)
                else -> book.durChapterTitle?.takeIf { it.isNotBlank() }
                    ?: book.latestChapterTitle?.takeIf { it.isNotBlank() }
            }
            if (detailLine != null) {
                Text(
                    text = detailLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activeTask != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (checked != null) Checkbox(checked, null, Modifier.padding(12.dp))
        else IconButton(onClick = { onMore(book) }) {
            Icon(
                XmIcons.Outlined.MoreHoriz,
                contentDescription = stringResource(R.string.book_cover_more, book.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun progressPercent(book: Book): Int? {
    if (book.durChapterTime <= 0L && book.durChapterIndex == 0 && book.durChapterPos == 0) return null
    if (book.totalChapterNum <= 0) return 1
    val raw = (((book.durChapterIndex + 1).toFloat() / book.totalChapterNum) * 100f).toInt()
    return raw.coerceIn(1, 100)
}
