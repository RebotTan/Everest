@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.DetailHero
import io.github.marckuku.listentime.ui.components.DetailPage
import io.github.marckuku.listentime.ui.components.DetailTabs
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

private object BookDetailTab {
    const val Intro = 0
    const val Chapters = 1
}

private val BookDetailTabs = listOf(R.string.book_detail_tab_intro, R.string.book_detail_tab_toc)

/**
 * Book detail page built on Listen Time's native DetailPage + collapsible blurred artwork hero + DetailTabs,
 * matching AlbumScreen's typography, motion and spacing rhythm.
 */
@Composable
fun BookDetailScreen(
    initialBook: Book,
    bookManager: BookManager,
    initialOrigins: List<SearchBook> = emptyList(),
    onBack: () -> Unit,
    onRead: (Book, Int) -> Unit,
) {
    val shelfBooks by bookManager.shelf.collectAsStateWithLifecycle()
    var book by remember(initialBook.bookUrl) {
        mutableStateOf(bookManager.shelfStore.find(initialBook.bookUrl) ?: initialBook)
    }
    val onShelf = remember(shelfBooks, book.bookUrl) {
        shelfBooks.any { it.bookUrl == book.bookUrl }
    }
    val shelfSynced = remember(shelfBooks, book.bookUrl) {
        shelfBooks.firstOrNull { it.bookUrl == book.bookUrl }
    }
    val displayBook = shelfSynced ?: book

    var chapters by remember(book.bookUrl) { mutableStateOf<List<BookChapter>>(emptyList()) }
    var loadingChapters by remember(book.bookUrl) { mutableStateOf(true) }
    var loadError by remember(book.bookUrl) { mutableStateOf(false) }
    var reversed by remember { mutableStateOf(false) }
    var showSwitchSheet by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }

    val pager = rememberPagerState { BookDetailTabs.size }
    val introList = rememberLazyListState()
    val tocList = rememberLazyListState()

    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    fun refresh(force: Boolean) {
        scope.launch {
            loadingChapters = true
            loadError = false
            val detailed = bookManager.loadBookInfo(displayBook).getOrDefault(displayBook)
            book = detailed
            val chRes = bookManager.loadChapters(detailed, forceRefresh = force)
            chRes.onSuccess { list ->
                chapters = list
                loadingChapters = false
            }.onFailure {
                loadError = true
                loadingChapters = false
            }
        }
    }

    LaunchedEffect(book.bookUrl) {
        refresh(force = false)
    }

    val shownChapters = remember(chapters, reversed) {
        if (reversed) chapters.asReversed() else chapters
    }

    DetailPage(
        onBack = onBack,
        title = displayBook.name,
        header = {
            BookDetailHero(
                book = displayBook,
                onShelf = onShelf,
                onRead = { onRead(displayBook, displayBook.durChapterIndex) },
                onToggleShelf = {
                    if (onShelf) {
                        bookManager.removeFromShelf(displayBook.bookUrl)
                        scope.launch {
                            snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                        }
                    } else {
                        bookManager.addToShelf(
                            displayBook.copy(
                                totalChapterNum = maxOf(displayBook.totalChapterNum, chapters.size),
                            ),
                        )
                        scope.launch {
                            snackbar?.showSnackbar(resources.getString(R.string.book_detail_added_shelf))
                        }
                    }
                },
                onSwitchSource = { showSwitchSheet = true },
            )
        },
        actions = {
            IconButton(onClick = { showSwitchSheet = true }) {
                Icon(
                    XmIcons.Outlined.SwapHoriz,
                    contentDescription = stringResource(R.string.book_switch_source),
                )
            }
            IconButton(onClick = { refresh(force = true) }, enabled = !loadingChapters) {
                Icon(XmIcons.Outlined.Refresh, contentDescription = stringResource(R.string.action_retry))
            }
        },
    ) {
        DetailTabs(pager, BookDetailTabs)
        SettlingPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            when (page) {
                BookDetailTab.Intro -> BookIntroPage(
                    book = displayBook,
                    chapterCount = chapters.size,
                    list = introList,
                )

                else -> BookTocPage(
                    book = displayBook,
                    chapters = shownChapters,
                    totalCount = chapters.size,
                    loading = loadingChapters,
                    error = loadError,
                    reversed = reversed,
                    list = tocList,
                    onToggleOrder = { reversed = !reversed },
                    onRetry = { refresh(force = true) },
                    onSelectChapter = { onRead(displayBook, it.index) },
                )
            }
        }
    }

    if (showSwitchSheet) {
        BookSwitchSourceSheet(
            book = displayBook,
            bookManager = bookManager,
            switching = switching,
            initialOrigins = initialOrigins,
            onSelect = { candidate ->
                switching = true
                scope.launch {
                    val res = bookManager.switchSource(displayBook, candidate, displayBook.durChapterTitle)
                    switching = false
                    showSwitchSheet = false
                    res.onSuccess { (newBook, newChapters) ->
                        book = newBook
                        chapters = newChapters
                        snackbar?.showSnackbar(resources.getString(R.string.book_switch_source_done, candidate.originName))
                    }.onFailure {
                        snackbar?.showSnackbar(resources.getString(R.string.book_switch_source_failed))
                    }
                }
            },
            onDismiss = { if (!switching) showSwitchSheet = false },
        )
    }
}

@Composable
private fun BookDetailHero(
    book: Book,
    onShelf: Boolean,
    onRead: () -> Unit,
    onToggleShelf: () -> Unit,
    onSwitchSource: () -> Unit,
) {
    DetailHero(book.coverUrl) {
        Column(
            modifier = Modifier
                .widthIn(max = XmLayout.ContentWidth)
                .fillMaxWidth()
                .padding(horizontal = XmLayout.PagePadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                BookCover(
                    title = book.name,
                    coverUrl = book.coverUrl,
                    author = book.author,
                    modifier = Modifier.size(width = 92.dp, height = 128.dp),
                    cornerRadius = 12.dp,
                    elevation = 4.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = book.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        book.author.takeIf { it.isNotBlank() },
                        book.wordCount?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    book.kind?.takeIf { it.isNotBlank() }?.let { kind ->
                        Text(
                            text = kind,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        onClick = onSwitchSource,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.heightIn(min = 30.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = book.originName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp),
                            )
                            Icon(
                                XmIcons.Outlined.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val hasProgress = book.durChapterTime > 0L || book.durChapterIndex > 0
                Button(
                    onClick = onRead,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(
                            if (hasProgress) R.string.book_detail_continue_reading
                            else R.string.book_detail_start_reading,
                        ),
                    )
                }
                FilledTonalButton(
                    onClick = onToggleShelf,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(
                            if (onShelf) R.string.book_detail_in_shelf else R.string.book_detail_add_shelf,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.BookDetailListPage(list: LazyListState, content: LazyListScope.() -> Unit) {
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(bottom = XmLayout.SectionGap),
                content = content,
            )
        }
    }
}

@Composable
private fun BookIntroPage(
    book: Book,
    chapterCount: Int,
    list: LazyListState,
) {
    val introText = book.intro?.trim()?.takeIf { it.isNotEmpty() }
    val latest = book.latestChapterTitle?.takeIf { it.isNotBlank() }
    val extraMeta = listOfNotNull(
        book.originName.takeIf { it.isNotBlank() }?.let {
            stringResource(R.string.book_detail_source_label, it)
        },
        chapterCount.takeIf { it > 0 }?.let {
            stringResource(R.string.book_detail_toc_title, it)
        },
        latest,
    )
    Column(Modifier.fillMaxSize()) {
        BookDetailListPage(list) {
            item(key = "intro") {
                Text(
                    text = introText ?: stringResource(R.string.book_detail_intro_empty),
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
                    color = if (introText != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = XmLayout.PagePadding, vertical = 16.dp),
                )
            }
            if (extraMeta.isNotEmpty()) {
                item(key = "meta") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        extraMeta.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookTocPage(
    book: Book,
    chapters: List<BookChapter>,
    totalCount: Int,
    loading: Boolean,
    error: Boolean,
    reversed: Boolean,
    list: LazyListState,
    onToggleOrder: () -> Unit,
    onRetry: () -> Unit,
    onSelectChapter: (BookChapter) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .widthIn(max = XmLayout.ContentWidth)
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = XmLayout.PagePadding, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_detail_toc_title, totalCount),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleOrder) {
                Icon(
                    XmIcons.Outlined.SwapVert,
                    contentDescription = null,
                    tint = if (reversed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BookDetailListPage(list) {
            when {
                loading && chapters.isEmpty() -> item(key = "loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.book_detail_toc_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                error && chapters.isEmpty() -> item(key = "error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.book_detail_toc_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = onRetry) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }

                else -> {
                    items(chapters, key = { "${it.index}:${it.url}" }) { chapter ->
                        val isCurrent = chapter.index == book.durChapterIndex &&
                            (book.durChapterTime > 0L || book.durChapterIndex > 0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !chapter.isVolume) { onSelectChapter(chapter) }
                                .padding(
                                    start = XmLayout.PagePadding,
                                    end = XmLayout.PagePadding,
                                    top = if (chapter.isVolume) 16.dp else 13.dp,
                                    bottom = if (chapter.isVolume) 8.dp else 13.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!chapter.isVolume) {
                                Text(
                                    text = (chapter.index + 1).toString(),
                                    modifier = Modifier.width(42.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    textAlign = TextAlign.Start,
                                )
                            }
                            Text(
                                text = chapter.title,
                                style = if (chapter.isVolume) {
                                    MaterialTheme.typography.titleSmall
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                                fontWeight = when {
                                    isCurrent -> FontWeight.SemiBold
                                    chapter.isVolume -> FontWeight.Medium
                                    else -> FontWeight.Normal
                                },
                                color = when {
                                    isCurrent -> MaterialTheme.colorScheme.primary
                                    chapter.isVolume -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
