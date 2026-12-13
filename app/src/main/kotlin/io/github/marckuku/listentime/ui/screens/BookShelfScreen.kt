@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

/**
 * The 读书 tab: clean editorial bookshelf with grid/list toggle, quick search and book-source management.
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
                .padding(start = XmLayout.PagePadding, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_shelf_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (books.isNotEmpty()) {
                IconButton(onClick = { gridMode = !gridMode }) {
                    Icon(
                        if (gridMode) XmIcons.Outlined.ViewList else XmIcons.Outlined.GridView,
                        contentDescription = stringResource(
                            if (gridMode) R.string.book_layout_list else R.string.book_layout_grid,
                        ),
                    )
                }
            }
            IconButton(onClick = onOpenSources) {
                Icon(XmIcons.Outlined.Tune, contentDescription = stringResource(R.string.book_sources_title))
            }
            if (enabledCount > 0) {
                IconButton(onClick = onOpenSearch) {
                    Icon(XmIcons.Filled.Search, contentDescription = stringResource(R.string.book_go_search))
                }
            }
        }

        when {
            enabledCount == 0 && books.isEmpty() -> BookEmptyPane(
                message = stringResource(R.string.book_empty_no_sources),
                primaryLabel = stringResource(R.string.book_import_sources),
                onPrimary = onOpenSources,
            )

            books.isEmpty() -> BookEmptyPane(
                message = stringResource(R.string.book_empty_shelf),
                primaryLabel = stringResource(R.string.book_go_search),
                onPrimary = onOpenSearch,
                secondaryLabel = stringResource(R.string.book_sources_title),
                onSecondary = onOpenSources,
            )

            gridMode -> BookshelfGrid(
                books = books,
                onClick = onOpenReader,
                onLongClick = { menuBook = it },
                modifier = Modifier.weight(1f),
            )

            else -> BookshelfList(
                books = books,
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
                icon = XmIcons.Outlined.DeleteOutline,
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
private fun BookEmptyPane(
    message: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        XmIcons.Outlined.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (secondaryLabel != null && onSecondary != null) {
                    FilledTonalButton(onClick = onSecondary) {
                        Text(secondaryLabel)
                    }
                }
                Button(onClick = onPrimary) {
                    Text(primaryLabel)
                }
            }
        }
    }
}

@Composable
private fun BookshelfGrid(
    books: List<Book>,
    onClick: (Book) -> Unit,
    onLongClick: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(books, key = { it.bookUrl }) { book ->
            val progressPct = progressPercent(book)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = { onClick(book) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick(book)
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
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 10.dp,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.56f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = if (progressPct == null) {
                                stringResource(R.string.book_unread)
                            } else {
                                stringResource(R.string.book_progress_percent, progressPct)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = book.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = book.durChapterTitle?.takeIf { it.isNotBlank() } ?: book.author
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookshelfList(
    books: List<Book>,
    onClick: (Book) -> Unit,
    onMore: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(books, key = { it.bookUrl }) { book ->
            val progressPct = progressPercent(book)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onClick(book) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onMore(book)
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BookCover(
                        title = book.name,
                        coverUrl = book.coverUrl,
                        author = book.author,
                        modifier = Modifier.size(width = 56.dp, height = 76.dp),
                        cornerRadius = 8.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = book.name,
                            style = MaterialTheme.typography.titleMedium,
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val chapterLine = book.durChapterTitle?.takeIf { it.isNotBlank() }
                            ?: book.latestChapterTitle?.takeIf { it.isNotBlank() }
                        if (chapterLine != null) {
                            Text(
                                text = chapterLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (progressPct != null) {
                            Spacer(Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { progressPct / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape),
                            )
                        }
                    }
                    IconButton(onClick = { onMore(book) }) {
                        Icon(
                            XmIcons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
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
        headlineContent = { Text(label, color = tint) },
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick),
    )
}

private fun progressPercent(book: Book): Int? {
    if (book.durChapterTime <= 0L && book.durChapterIndex == 0 && book.durChapterPos == 0) return null
    if (book.totalChapterNum <= 0) return 0
    return (((book.durChapterIndex + 1).toFloat() / book.totalChapterNum) * 100f).toInt().coerceIn(0, 100)
}
