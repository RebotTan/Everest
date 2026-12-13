@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SearchEntry
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

/**
 * The 读书 tab: clean editorial bookshelf matching Listen Time's typography and motion.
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
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }

    var gridMode by rememberSaveable { mutableStateOf(true) }
    val recent = remember(books) { books.maxByOrNull { it.durChapterTime }?.takeIf { it.durChapterTime > 0 } }
    val remaining = remember(books, recent) { books.filterNot { it.bookUrl == recent?.bookUrl } }
    var menuBook by remember { mutableStateOf<Book?>(null) }
    var switchBook by remember { mutableStateOf<Book?>(null) }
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
            if (remaining.isNotEmpty()) {
                IconButton(onClick = { gridMode = !gridMode }) {
                    Icon(
                        if (gridMode) XmIcons.Outlined.ViewList else XmIcons.Outlined.GridView,
                        stringResource(if (gridMode) R.string.book_layout_list else R.string.book_layout_grid),
                    )
                }
            }
            IconButton(onClick = onOpenSources) {
                Icon(XmIcons.Outlined.LibraryBooks, stringResource(R.string.book_sources_title))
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
            if (enabledCount > 0) {
                SearchEntry(emptyList(), onOpenSearch, hint = stringResource(R.string.book_search_hint))
            }
            BookshelfItems(
                books = remaining,
                recent = recent,
                gridMode = gridMode,
                onClick = onOpenReader,
                onMore = { menuBook = it },
                modifier = Modifier.weight(1f),
            )
        }
    }

    menuBook?.let { target ->
        XmSheet(onDismissRequest = { menuBook = null }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BookCover(
                    title = target.name,
                    coverUrl = target.coverUrl,
                    author = target.author,
                    modifier = Modifier.size(width = 48.dp, height = 66.dp),
                    cornerRadius = 8.dp,
                    elevation = 2.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        target.author.takeIf { it.isNotBlank() },
                        target.originName.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            SheetActionRow(
                icon = XmIcons.Outlined.Info,
                label = stringResource(R.string.book_detail_view_info),
                onClick = {
                    menuBook = null
                    onOpenDetail(target)
                },
            )
            SheetActionRow(
                icon = XmIcons.Outlined.SwapHoriz,
                label = stringResource(R.string.book_switch_source),
                onClick = {
                    menuBook = null
                    switchBook = target
                },
            )
            SheetActionRow(
                icon = XmIcons.Outlined.Delete,
                label = stringResource(R.string.book_detail_remove_shelf),
                tint = MaterialTheme.colorScheme.error,
                onClick = {
                    menuBook = null
                    bookManager.removeFromShelf(target.bookUrl)
                    scope.launch {
                        snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                    }
                },
            )
            Spacer(Modifier.height(16.dp))
        }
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
}

@Composable
private fun BookshelfItems(
    books: List<Book>,
    recent: Book?,
    gridMode: Boolean,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = if (gridMode) GridCells.Adaptive(94.dp) else GridCells.Fixed(1),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(if (gridMode) 20.dp else 4.dp),
    ) {
        if (recent != null) {
            item(key = recent.bookUrl, span = { GridItemSpan(maxLineSpan) }) {
                ContinueReading(recent, onClick, onMore)
            }
        }
        items(books, key = { it.bookUrl }) { book ->
            if (gridMode) ShelfTile(book, onClick, onMore) else ShelfRow(book, onClick, onMore)
        }
    }
}

@Composable
private fun ContinueReading(book: Book, onClick: (Book) -> Unit, onMore: (Book) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val progress = progressPercent(book)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(
                onClick = { onClick(book) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMore(book)
                },
            ).padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(book.name, book.coverUrl, Modifier.size(80.dp, 112.dp), 8.dp, 3.dp, book.author)
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(XmIcons.Outlined.MenuBook, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.book_detail_continue_reading), style = MaterialTheme.typography.labelMedium)
                }
                Text(book.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(book.durChapterTitle?.takeIf { it.isNotBlank() } ?: book.author,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (progress != null && book.totalChapterNum > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.weight(1f).height(4.dp).clip(CircleShape),
                            color = scheme.onSecondaryContainer,
                            trackColor = scheme.onSecondaryContainer.copy(alpha = 0.15f),
                        )
                        Text(stringResource(R.string.book_progress_percent, progress), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            IconButton({ onMore(book) }) { Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.action_more)) }
        }
    }
}

@Composable
private fun ShelfTile(book: Book, onClick: (Book) -> Unit, onMore: (Book) -> Unit) {
    val haptic = LocalHapticFeedback.current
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
        BookCover(
            title = book.name,
            coverUrl = book.coverUrl,
            author = book.author,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f),
            cornerRadius = 8.dp,
            elevation = 3.dp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = book.name,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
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
private fun ShelfRow(book: Book, onClick: (Book) -> Unit, onMore: (Book) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val progressPct = progressPercent(book)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onClick(book) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMore(book)
                },
            )
            .padding(start = 0.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            title = book.name,
            coverUrl = book.coverUrl,
            author = book.author,
            modifier = Modifier.size(width = 60.dp, height = 84.dp),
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
            val chapterLine = book.durChapterTitle?.takeIf { it.isNotBlank() }
                ?: book.latestChapterTitle?.takeIf { it.isNotBlank() }
            if (chapterLine != null) {
                Text(
                    text = chapterLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progressPct != null && progressPct > 0) {
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { progressPct / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(CircleShape),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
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

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        onClick = onClick,
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(label, color = tint) }
}

private fun progressPercent(book: Book): Int? {
    if (book.durChapterTime <= 0L && book.durChapterIndex == 0 && book.durChapterPos == 0) return null
    if (book.totalChapterNum <= 0) return 0
    return (((book.durChapterIndex + 1).toFloat() / book.totalChapterNum) * 100f).toInt().coerceIn(0, 100)
}
