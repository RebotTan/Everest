package io.github.marckuku.listentime.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.SearchProgress
import io.github.marckuku.listentime.core.book.model.AggregatedSearchBook
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.ListSkeleton
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Multi-source concurrent book search aligned with 听书 & 音乐 search:
 * shares SearchFieldRow, Suggestions, ListSkeleton and clean open editorial result rows.
 */
@Composable
fun BookSearchScreen(
    bookManager: BookManager,
    onBack: () -> Unit,
    onOpenBook: (Book, List<SearchBook>) -> Unit,
) {
    val history by bookManager.searchHistory.collectAsStateWithLifecycle()
    var submittedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    val query = rememberTextFieldState(submittedQuery.orEmpty())
    var progress by remember { mutableStateOf<SearchProgress?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    fun clearSearch() {
        submittedQuery = null
        searchJob?.cancel()
        progress = null
    }

    fun submit(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        submittedQuery = trimmed
        focus.clearFocus()
        searchJob?.cancel()
        searchJob = scope.launch {
            bookManager.searchBooks(trimmed).collect { update ->
                progress = update
            }
        }
    }

    LaunchedEffect(Unit) {
        if (submittedQuery == null && query.text.isEmpty()) {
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

        val current = progress
        val isStreaming = current != null && !current.done && current.totalSources > 0
        val animatedRatio by animateFloatAsState(
            targetValue = if (current == null || current.totalSources == 0) 0f
            else (current.completedSources.toFloat() / current.totalSources).coerceIn(0.08f, 1f),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "bookSearchProgress",
        )
        AnimatedVisibility(
            visible = isStreaming && current.results.isNotEmpty(),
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

        when {
            submittedQuery == null || current == null -> {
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

            !current.done && current.results.isEmpty() -> {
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
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = XmLayout.ContentWidth)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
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
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.5.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        itemsIndexed(
                            items = current.results,
                            key = { _, it -> "${it.primary.origin}|${it.primary.bookUrl}" },
                        ) { index, aggregated ->
                            SearchBookRow(
                                item = aggregated,
                                onClick = {
                                    val existing = bookManager.shelfStore.find(aggregated.primary.bookUrl)
                                    onOpenBook(existing ?: aggregated.primary.toBook(), aggregated.origins)
                                },
                            )
                            if (index < current.results.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = XmLayout.PagePadding + 78.dp, end = XmLayout.PagePadding),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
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
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = XmLayout.PagePadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        BookCover(
            title = item.name,
            coverUrl = item.coverUrl,
            author = item.author,
            modifier = Modifier.size(width = 64.dp, height = 88.dp),
            cornerRadius = 8.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                val badge = if (item.origins.size > 1) {
                    stringResource(R.string.book_search_source_count, item.origins.size)
                } else {
                    item.primary.originName
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            val meta = listOfNotNull(
                item.author.takeIf { it.isNotBlank() },
                item.kind?.takeIf { it.isNotBlank() },
                item.wordCount?.takeIf { it.isNotBlank() },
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
            val intro = item.intro?.takeIf { it.isNotBlank() }
            if (intro != null) {
                Text(
                    text = intro,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val latest = item.latestChapterTitle?.takeIf { it.isNotBlank() }
            if (latest != null) {
                Text(
                    text = latest,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
