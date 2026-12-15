package io.github.marckuku.listentime.ui.screens

import io.github.marckuku.listentime.ui.components.softScrollEdges
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.SearchProgress
import io.github.marckuku.listentime.core.book.model.AggregatedSearchBook
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.LocalDockHeight
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.ListSkeleton
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keep streaming results while a detail page covers the search entry. */
internal class BookSearchViewModel : ViewModel() {
    var progress by mutableStateOf<SearchProgress?>(null)
        private set
    private var searchJob: Job? = null

    fun clear() {
        searchJob?.cancel()
        progress = null
    }

    fun search(manager: BookManager, keyword: String) {
        clear()
        searchJob = viewModelScope.launch {
            manager.searchBooks(keyword).collect { progress = it }
        }
    }
}

@Composable
internal fun BookSearchScreen(
    bookManager: BookManager,
    results: BookSearchViewModel,
    onBack: () -> Unit,
    onOpenBook: (Book, List<SearchBook>) -> Unit,
) {
    val sources by bookManager.sources.collectAsStateWithLifecycle()
    val enabledCount = remember(sources) { sources.count { it.enabled && it.isTextSource() } }
    val history by bookManager.searchHistory.collectAsStateWithLifecycle()
    var submittedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    val query = rememberTextFieldState(submittedQuery.orEmpty())
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    fun clearSearch() {
        submittedQuery = null
        results.clear()
    }

    fun submit(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        submittedQuery = trimmed
        focus.clearFocus()
        results.search(bookManager, trimmed)
    }

    LaunchedEffect(Unit) {
        val saved = submittedQuery
        if (saved != null && results.progress == null) {
            results.search(bookManager, saved)
        } else if (saved == null && query.text.isEmpty()) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        SearchFieldRow(
            query = query,
            focusRequester = focusRequester,
            invalid = false,
            hint = R.string.book_search_hint,
            onBack = onBack,
            onClear = ::clearSearch,
            submit = ::submit,
        )

        val current = results.progress
        val isStreaming = current != null && !current.done && current.totalSources > 0
        val animatedRatio by animateFloatAsState(
            targetValue = if (current == null || current.totalSources == 0) 0f
            else (current.completedSources.toFloat() / current.totalSources).coerceIn(0.08f, 1f),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "bookSearchProgress",
        )
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isStreaming,
                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                LinearProgressIndicator(
                    progress = { animatedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                )
            }
        }

        when {
            submittedQuery == null && history.isEmpty() -> {
                EmptyState(
                    icon = XmIcons.Outlined.MenuBook,
                    text = stringResource(R.string.book_search_hint),
                    detail = stringResource(R.string.book_search_ready, enabledCount),
                    modifier = Modifier.weight(1f),
                )
            }

            submittedQuery == null -> {
                Suggestions(
                    history = history,
                    hotWords = emptyList(),
                    hotLoading = false,
                    onPick = {
                        query.setTextAndPlaceCursorAtEnd(it)
                        submit(it)
                    },
                    onRemove = { bookManager.searchHistoryStore.remove(it) },
                    onClear = { bookManager.searchHistoryStore.clear() },
                )
            }

            current == null || (!current.done && current.results.isEmpty()) -> {
                if (current != null) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.book_search_progress, current.completedSources, current.totalSources),
                            Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxWidth()
                                .padding(horizontal = XmLayout.PagePadding, vertical = 10.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                ListSkeleton(Modifier.weight(1f))
            }

            current.done && current.results.isEmpty() -> {
                EmptyState(
                    text = stringResource(R.string.book_search_empty),
                    icon = XmIcons.Outlined.Search,
                    modifier = Modifier.weight(1f),
                )
            }

            else -> {
                val dockHeight = LocalDockHeight.current
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    val edgeState = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = XmLayout.ContentWidth)
                            .fillMaxSize().softScrollEdges(edgeState), state = edgeState,
                        contentPadding = PaddingValues(bottom = 24.dp + dockHeight),
                    ) {
                        item(key = "count") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = XmLayout.PagePadding, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.book_search_results_count, current.results.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!current.done) {
                                    Text(
                                        stringResource(R.string.book_search_progress, current.completedSources, current.totalSources),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        items(
                            items = current.results,
                            key = { "${it.primary.origin}|${it.primary.bookUrl}" },
                        ) { aggregated ->
                            SearchBookRow(
                                item = aggregated,
                                keyword = submittedQuery.orEmpty(),
                                onClick = {
                                    val existing = bookManager.shelfStore.find(aggregated.primary.bookUrl)
                                    onOpenBook(existing ?: aggregated.primary.toBook(), aggregated.origins)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBookRow(
    item: AggregatedSearchBook,
    keyword: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onClick)
            .padding(horizontal = XmLayout.PagePadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            title = item.name,
            coverUrl = item.coverUrl,
            author = item.author,
            modifier = Modifier.size(width = 80.dp, height = 112.dp),
            cornerRadius = 8.dp,
            elevation = 2.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = highlighted(item.name, keyword),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                item.author.takeIf { it.isNotBlank() },
                item.kind?.takeIf { it.isNotBlank() },
                item.wordCount?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = highlighted(meta, keyword),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val intro = item.intro?.trim()?.replace('\n', ' ')?.takeIf { it.isNotEmpty() }
            if (intro != null) {
                Text(
                    text = intro,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val sourceLabel = if (item.origins.size > 1) {
                stringResource(R.string.book_search_source_count, item.origins.size)
            } else {
                item.primary.originName
            }
            val latest = item.latestChapterTitle?.takeIf { it.isNotBlank() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (latest != null) {
                    Text(
                        text = latest,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = sourceLabel,
                    modifier = Modifier.widthIn(max = 120.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun highlighted(text: String, keyword: String) = buildAnnotatedString {
    append(text)
    val start = text.indexOf(keyword, ignoreCase = true)
    if (start >= 0 && keyword.isNotEmpty()) {
        addStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold), start, start + keyword.length)
    }
}
