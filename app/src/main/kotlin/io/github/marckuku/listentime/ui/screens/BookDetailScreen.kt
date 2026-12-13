@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.DetailArtworkBackdrop
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

/**
 * Book detail page matching Listen Time's blurred artwork hero style, with source switching and chapter directory.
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
    var introExpanded by remember { mutableStateOf(false) }
    var showSwitchSheet by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }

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

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        DetailArtworkBackdrop(
            artwork = displayBook.coverUrl,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
        )

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            // Minimal transparent top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(XmIcons.Outlined.ArrowBack, contentDescription = null)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showSwitchSheet = true }) {
                    Icon(
                        XmIcons.Outlined.SwapHoriz,
                        contentDescription = stringResource(R.string.book_switch_source),
                    )
                }
                IconButton(onClick = { refresh(force = true) }, enabled = !loadingChapters) {
                    Icon(XmIcons.Outlined.Refresh, contentDescription = stringResource(R.string.action_retry))
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // Hero header
                item(key = "hero") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        BookCover(
                            title = displayBook.name,
                            coverUrl = displayBook.coverUrl,
                            author = displayBook.author,
                            modifier = Modifier.size(width = 98.dp, height = 136.dp),
                            cornerRadius = 12.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = displayBook.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(
                                displayBook.author.takeIf { it.isNotBlank() },
                                displayBook.wordCount?.takeIf { it.isNotBlank() },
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
                            displayBook.kind?.takeIf { it.isNotBlank() }?.let { kind ->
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
                                onClick = { showSwitchSheet = true },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.book_detail_source_label, displayBook.originName),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        XmIcons.Outlined.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }

                // Primary action row
                item(key = "actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val hasProgress = displayBook.durChapterTime > 0L || displayBook.durChapterIndex > 0
                        Button(
                            onClick = { onRead(displayBook, displayBook.durChapterIndex) },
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
                            onClick = {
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

                // Expandable synopsis
                item(key = "intro") {
                    val introText = displayBook.intro?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.book_detail_intro_empty)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XmLayout.PagePadding, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { introExpanded = !introExpanded },
                    ) {
                        Text(
                            text = introText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (introExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(14.dp)
                                .animateContentSize(),
                        )
                    }
                }

                // TOC header
                item(key = "tocHeader") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = XmLayout.PagePadding, end = 8.dp, top = 16.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.book_detail_toc_title, chapters.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { reversed = !reversed }) {
                            Icon(
                                XmIcons.Outlined.SwapVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                when {
                    loadingChapters && chapters.isEmpty() -> item(key = "tocLoading") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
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

                    loadError && chapters.isEmpty() -> item(key = "tocError") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.book_detail_toc_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { refresh(force = true) }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }

                    else -> {
                        items(shownChapters, key = { "${it.index}:${it.url}" }) { chapter ->
                            val isCurrent = chapter.index == displayBook.durChapterIndex &&
                                (displayBook.durChapterTime > 0L || displayBook.durChapterIndex > 0)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !chapter.isVolume) {
                                        onRead(displayBook, chapter.index)
                                    }
                                    .padding(horizontal = XmLayout.PagePadding),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = chapter.title,
                                        style = if (chapter.isVolume) {
                                            MaterialTheme.typography.labelLarge
                                        } else {
                                            MaterialTheme.typography.bodyMedium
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
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }
                }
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
