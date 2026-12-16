@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import io.github.marckuku.listentime.ui.components.softScrollEdges
import androidx.compose.foundation.LocalOverscrollFactory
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.LocalDockHeight
import io.github.marckuku.listentime.ui.components.DetailHero
import io.github.marckuku.listentime.ui.components.DetailPage
import io.github.marckuku.listentime.ui.components.DetailTabs
import io.github.marckuku.listentime.ui.components.ListSkeleton
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.components.XmMenu
import io.github.marckuku.listentime.ui.components.XmMenuItem
import io.github.marckuku.listentime.ui.components.pressable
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
    val cacheVersion by bookManager.chapterCacheVersion.collectAsStateWithLifecycle()
    val cacheTasks by bookManager.cacheTasks.collectAsStateWithLifecycle()
    var book by remember(initialBook.bookUrl) {
        mutableStateOf(bookManager.shelfStore.find(initialBook.bookUrl) ?: initialBook)
    }
    val onShelf = remember(shelfBooks, book.bookUrl) {
        shelfBooks.any { it.bookUrl == book.bookUrl }
    }
    val shelfSynced = remember(shelfBooks, book.bookUrl) {
        shelfBooks.firstOrNull { it.bookUrl == book.bookUrl }
    }
    // A selection made before adding the book is a draft, including an explicit reset to null.
    var draftCover by rememberSaveable(book.bookUrl) { mutableStateOf(book.customCoverUrl) }
    val displayBook = shelfSynced ?: remember(book, draftCover) { book.copy(customCoverUrl = draftCover) }

    var chapters by remember(book.bookUrl) { mutableStateOf<List<BookChapter>>(emptyList()) }
    var loadingChapters by remember(book.bookUrl) { mutableStateOf(true) }
    var loadError by remember(book.bookUrl) { mutableStateOf(false) }
    var reversed by remember { mutableStateOf(false) }
    var showCover by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
    var showSwitchSheet by remember { mutableStateOf(false) }
    var showResplitSheet by remember { mutableStateOf(false) }
    var showCacheSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var confirmRemoveLocal by remember { mutableStateOf(false) }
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

    val displayChapters = rememberDisplayChapters(bookManager, displayBook, chapters)
    val shownChapters = remember(displayChapters, reversed) {
        if (reversed) displayChapters.asReversed() else displayChapters
    }
    val cachedIndices = remember(displayBook.bookUrl, chapters, cacheVersion) {
        bookManager.cachedChapterIndices(displayBook.bookUrl, chapters)
    }

    DetailPage(
        onBack = onBack,
        title = displayBook.name,
        header = {
            BookDetailHero(
                book = displayBook,
                onShelf = onShelf,
                onChangeCover = { showCover = true },
                onRead = { onRead(displayBook, displayBook.durChapterIndex) },
                onToggleShelf = {
                    if (onShelf) {
                        if (displayBook.isLocal) {
                            confirmRemoveLocal = true
                        } else {
                            draftCover = null
                            bookManager.removeFromShelf(displayBook.bookUrl)
                            scope.launch {
                                snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                            }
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
                onSwitchSource = if (displayBook.isLocal) null else ({ showSwitchSheet = true }),
            )
        },
        actions = {
            if (!displayBook.isLocal) {
                val isCaching = cacheTasks[displayBook.bookUrl]?.isActive == true
                IconButton(onClick = { showCacheSheet = true }) {
                    Icon(
                        if (isCaching) XmIcons.Outlined.Downloading else XmIcons.Outlined.Download,
                        contentDescription = stringResource(R.string.book_cache_title),
                        tint = if (isCaching) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else if (displayBook.localFormat == Book.LOCAL_FORMAT_TXT) {
                IconButton(onClick = { showResplitSheet = true }) {
                    Icon(
                        XmIcons.Outlined.FormatListNumbered,
                        contentDescription = stringResource(R.string.book_local_resplit_title),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Box {
                IconButton(onClick = { showMoreMenu = true }) {
                    Icon(XmIcons.Outlined.MoreVert, contentDescription = stringResource(R.string.action_more))
                }
                XmMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    XmMenuItem(
                        text = stringResource(R.string.book_export_title),
                        onClick = {
                            showMoreMenu = false
                            showExportSheet = true
                        },
                        index = 0,
                        count = 2,
                        icon = XmIcons.Outlined.FileOpen,
                    )
                    val secondLabel = when {
                        displayBook.isLocal && displayBook.localFormat == Book.LOCAL_FORMAT_TXT ->
                            R.string.book_local_resplit_title
                        else -> R.string.book_toc_refresh
                    }
                    XmMenuItem(
                        text = stringResource(secondLabel),
                        onClick = {
                            showMoreMenu = false
                            if (displayBook.isLocal && displayBook.localFormat == Book.LOCAL_FORMAT_TXT) {
                                showResplitSheet = true
                            } else {
                                refresh(force = true)
                            }
                        },
                        index = 1,
                        count = 2,
                        icon = if (displayBook.isLocal && displayBook.localFormat == Book.LOCAL_FORMAT_TXT) {
                            XmIcons.Outlined.FormatListNumbered
                        } else {
                            XmIcons.Outlined.Refresh
                        },
                        enabled = !loadingChapters,
                    )
                }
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
                    onOpenToc = { scope.launch { pager.animateScrollToPage(BookDetailTab.Chapters) } },
                )

                else -> BookTocPage(
                    book = displayBook,
                    chapters = shownChapters,
                    totalCount = chapters.size,
                    cachedIndices = cachedIndices,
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

    if (showCover) {
        BookCoverSheet(displayBook, bookManager, onSelect = { path ->
            val saved = !onShelf || bookManager.shelfStore.setCover(displayBook.bookUrl, path)
            if (saved) draftCover = path
            saved
        }) { showCover = false }
    }

    if (confirmRemoveLocal) {
        LocalBookRemoveDialog(
            bookName = displayBook.name,
            onDismiss = { confirmRemoveLocal = false },
            onConfirm = {
                confirmRemoveLocal = false
                draftCover = null
                bookManager.removeFromShelf(displayBook.bookUrl)
                scope.launch {
                    snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                }
                onBack()
            },
        )
    }

    if (showResplitSheet) {
        LocalBookResplitSheet(
            book = displayBook,
            bookManager = bookManager,
            onApplied = { updatedBook, newChapters ->
                book = updatedBook
                chapters = newChapters
                showResplitSheet = false
                scope.launch {
                    snackbar?.showSnackbar(resources.getString(R.string.book_local_resplit_done, newChapters.size))
                }
            },
            onDismiss = { showResplitSheet = false },
        )
    }

    if (showSwitchSheet && !displayBook.isLocal) {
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

    if (showCacheSheet) {
        BookCacheSheet(
            book = displayBook,
            initialChapters = chapters,
            currentChapterIndex = displayBook.durChapterIndex,
            bookManager = bookManager,
            onDismiss = { showCacheSheet = false },
        )
    }

    if (showExportSheet) {
        BookExportSheet(
            book = displayBook,
            initialChapters = chapters,
            bookManager = bookManager,
            onOpenCache = { if (!displayBook.isLocal) showCacheSheet = true },
            onDismiss = { showExportSheet = false },
        )
    }
}

@Composable
private fun BookDetailHero(
    book: Book,
    onShelf: Boolean,
    onRead: () -> Unit,
    onChangeCover: () -> Unit,
    onToggleShelf: () -> Unit,
    onSwitchSource: (() -> Unit)?,
) {
    DetailHero(book.displayCoverUrl) {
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(
                    title = book.name,
                    coverUrl = book.displayCoverUrl,
                    author = book.author,
                    formatTag = book.localFormat,
                    modifier = Modifier.size(width = 108.dp, height = 150.dp)
                        .pressable(onClick = onChangeCover, onClickLabel = stringResource(R.string.book_cover_change)),
                    cornerRadius = 8.dp,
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
                    val originLabel = book.localizedOriginLabel()
                    if (onSwitchSource != null) {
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
                                    text = originLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    XmIcons.Outlined.ChangeCircle,
                                    contentDescription = stringResource(R.string.book_switch_source),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.heightIn(min = 28.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    XmIcons.Outlined.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = originLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                    modifier = Modifier.weight(1.15f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(
                        if (onShelf) XmIcons.Filled.CollectionsBookmark else XmIcons.Outlined.CollectionsBookmark,
                        null,
                        Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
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
    val dockHeight = LocalDockHeight.current
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxSize().softScrollEdges(list),
                state = list,
                contentPadding = PaddingValues(bottom = XmLayout.SectionGap + dockHeight),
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
    onOpenToc: () -> Unit,
) {
    val introText = book.intro?.trim()?.takeIf { it.isNotEmpty() }
    val latest = book.latestChapterTitle?.takeIf { it.isNotBlank() }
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
            if (chapterCount > 0 || latest != null) {
                item(key = "meta") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 4.dp)
                            .pressable(onClick = onOpenToc),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                XmIcons.Outlined.Toc,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (chapterCount > 0) {
                                    Text(
                                        text = stringResource(R.string.book_detail_toc_title, chapterCount),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (latest != null) {
                                    Text(
                                        text = latest,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                XmIcons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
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
    cachedIndices: Set<Int>,
    loading: Boolean,
    error: Boolean,
    reversed: Boolean,
    list: LazyListState,
    onToggleOrder: () -> Unit,
    onRetry: () -> Unit,
    onSelectChapter: (BookChapter) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hasProgress = book.durChapterTime > 0L || book.durChapterIndex > 0
    val currentPos = remember(chapters, book.durChapterIndex) {
        chapters.indexOfFirst { it.index == book.durChapterIndex }
    }
    var autoScrolled by remember(book.bookUrl) { mutableStateOf(false) }
    LaunchedEffect(chapters.size, currentPos) {
        if (!autoScrolled && hasProgress && currentPos > 3) {
            autoScrolled = true
            list.scrollToItem((currentPos - 2).coerceAtLeast(0))
        }
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .widthIn(max = XmLayout.ContentWidth)
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = XmLayout.PagePadding, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (cachedIndices.isNotEmpty()) {
                    stringResource(R.string.book_toc_summary_cached, totalCount, cachedIndices.size)
                } else {
                    stringResource(R.string.book_detail_toc_title, totalCount)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasProgress && currentPos >= 0) {
                IconButton(onClick = {
                    scope.launch { list.animateScrollToItem((currentPos - 2).coerceAtLeast(0)) }
                }) {
                    Icon(
                        XmIcons.Outlined.MenuBook,
                        contentDescription = stringResource(R.string.book_toc_locate_current),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onToggleOrder) {
                Icon(
                    XmIcons.Outlined.Sort,
                    contentDescription = stringResource(R.string.book_toc_reverse),
                    tint = if (reversed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (loading && chapters.isEmpty()) {
            ListSkeleton(Modifier.weight(1f))
        } else {
            BookDetailListPage(list) {
                when {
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
                            val isCurrent = chapter.index == book.durChapterIndex && hasProgress
                            ChapterRow(
                                chapter = chapter,
                                current = isCurrent,
                                cached = chapter.index in cachedIndices,
                            ) { onSelectChapter(chapter) }
                        }
                    }
                }
            }
        }
    }
}
