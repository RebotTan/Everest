@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookCacheTask
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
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
    var switchBook by remember { mutableStateOf<Book?>(null) }
    var cacheBook by remember { mutableStateOf<Book?>(null) }
    var exportBook by remember { mutableStateOf<Book?>(null) }
    var switching by remember { mutableStateOf(false) }

    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = XmLayout.PagePadding, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_shelf_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (enabledCount > 0) {
                IconButton(onClick = onOpenSearch) {
                    Icon(XmIcons.Outlined.Search, contentDescription = stringResource(R.string.book_go_search))
                }
            }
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
                onClick = onOpenReader,
                onMore = { menuBook = it },
                modifier = Modifier.weight(1f),
            )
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
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val progressPct = progressPercent(book)

    BookPanelSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Card 1: Book summary card (tapping opens detail directly).
            BookPanelCard(
                contentPadding = PaddingValues(0.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDetail)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BookCover(
                        title = book.name,
                        coverUrl = book.coverUrl,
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

            // Card 2: Quick management 4-tile tonal grid.
            BookPanelCard(contentPadding = PaddingValues(10.dp)) {
                val cachePct = activeTask?.let { (it.progress * 100f).toInt().coerceIn(0, 100) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BookActionTile(
                        icon = XmIcons.Outlined.Info,
                        label = stringResource(R.string.book_action_info),
                        onClick = onDetail,
                        modifier = Modifier.weight(1f),
                    )
                    BookActionTile(
                        icon = if (activeTask != null) XmIcons.Outlined.Downloading else XmIcons.Outlined.Download,
                        label = if (cachePct != null) {
                            stringResource(R.string.book_progress_percent, cachePct)
                        } else {
                            stringResource(R.string.book_action_cache)
                        },
                        highlighted = activeTask != null,
                        onClick = onCache,
                        modifier = Modifier.weight(1f),
                    )
                    BookActionTile(
                        icon = XmIcons.Outlined.FileOpen,
                        label = stringResource(R.string.book_action_export),
                        onClick = onExport,
                        modifier = Modifier.weight(1f),
                    )
                    BookActionTile(
                        icon = XmIcons.Outlined.SwapHoriz,
                        label = stringResource(R.string.book_action_source),
                        onClick = onSwitchSource,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Card 3: Visually separated destructive action.
            BookPanelCard(
                color = colors.errorContainer.copy(alpha = 0.42f),
                contentPadding = PaddingValues(0.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRemove)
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

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun BookActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val fg = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (highlighted) colors.primaryContainer else colors.surfaceContainer)
            .clickable(onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = fg)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BookshelfItems(
    books: List<Book>,
    cacheTasks: Map<String, BookCacheTask>,
    gridMode: Boolean,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyVerticalGrid(
        columns = if (gridMode) GridCells.Adaptive(100.dp) else GridCells.Fixed(1),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = XmLayout.PagePadding,
            end = XmLayout.PagePadding,
            top = 6.dp,
            bottom = 16.dp + navBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (gridMode) 20.dp else 6.dp),
    ) {
        items(books, key = { it.bookUrl }) { book ->
            val activeTask = cacheTasks[book.bookUrl]?.takeIf { it.isActive }
            if (gridMode) {
                ShelfTile(book, activeTask, onClick, onMore)
            } else {
                ShelfRow(book, activeTask, onClick, onMore)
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
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = { onClick(book) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMore(book)
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f),
        ) {
            BookCover(
                title = book.name,
                coverUrl = book.coverUrl,
                author = book.author,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords -> coverRegistry?.set(book.bookUrl, coords.boundsInRoot()) },
                cornerRadius = 8.dp,
                elevation = 3.dp,
            )
            if (activeTask != null) {
                val pct = (activeTask.progress * 100f).toInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.64f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        XmIcons.Outlined.Downloading,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = stringResource(R.string.book_progress_percent, pct),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = book.name,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        val subtitle = if (progressPct == null) {
            book.author.takeIf { it.isNotBlank() } ?: stringResource(R.string.book_unread)
        } else {
            stringResource(R.string.book_progress_percent, progressPct)
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
) {
    val haptic = LocalHapticFeedback.current
    val coverRegistry = LocalBookCoverRegistry.current
    val progressPct = progressPercent(book)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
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
            coverUrl = book.coverUrl,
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
            val barProgress = activeTask?.progress ?: progressPct?.takeIf { it > 0 }?.let { it / 100f }
            if (barProgress != null) {
                Spacer(Modifier.height(2.dp))
                BookPillProgress(
                    progress = barProgress,
                    height = 3.dp,
                )
            }
        }
        IconButton(onClick = { onMore(book) }) {
            Icon(
                XmIcons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.action_more),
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
