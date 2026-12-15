package io.github.marckuku.listentime.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.model.MusicAlbum
import io.github.marckuku.listentime.core.model.MusicArtist
import io.github.marckuku.listentime.core.model.MusicItem
import io.github.marckuku.listentime.core.model.MusicSheet
import io.github.marckuku.listentime.core.model.PluginMedia
import io.github.marckuku.listentime.core.plugin.InstalledPlugin
import io.github.marckuku.listentime.core.plugin.SearchType
import io.github.marckuku.listentime.music.MusicSearchViewModel
import io.github.marckuku.listentime.music.Paged
import io.github.marckuku.listentime.music.searchTypes
import io.github.marckuku.listentime.ui.components.MediaHairlineDivider
import io.github.marckuku.listentime.ui.components.MusicAlbumRow
import io.github.marckuku.listentime.ui.components.MusicArtistRow
import io.github.marckuku.listentime.ui.components.MusicSheetRow
import io.github.marckuku.listentime.ui.components.MusicSquareRowDividerIndent
import io.github.marckuku.listentime.ui.components.ScrollingDetailTabs
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.components.SongRow
import io.github.marckuku.listentime.ui.components.SongRowDividerIndent
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.components.rememberBottomBarClearance
import io.github.marckuku.listentime.ui.components.tabular
import kotlinx.coroutines.launch

@StringRes
private fun SearchType.label(): Int = when (this) {
    SearchType.Music -> R.string.music_tab_songs
    SearchType.Album -> R.string.music_tab_albums
    SearchType.Artist -> R.string.music_type_artist
    SearchType.Sheet -> R.string.music_type_sheet
    SearchType.Lyric -> R.string.music_type_lyric
}

/**
 * 音乐's search: full-width result type tabs above a crisp context strip (wide source picker on the left, tabular
 * result count on the right), avoiding tab cramping on 360dp phones while preserving instant source switching.
 */
@Composable
internal fun MusicSearchScreen(
    viewModel: MusicSearchViewModel,
    plugins: List<InstalledPlugin>,
    onBack: () -> Unit,
    onOpen: (PluginMedia) -> Unit,
    onPlay: (MusicItem) -> Unit,
    onPlayNext: (MusicItem) -> Unit = {},
    playingKey: String? = null,
    source: String? = null,
    onSource: (String) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sources = plugins.filter { it.enabled && "search" in it.info.methods }
    val query = rememberTextFieldState(state.keyword.orEmpty())
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val animated = rememberAnimationsEnabled()
    fun submit(text: String) {
        if (viewModel.submit(text)) focus.clearFocus()
    }
    LaunchedEffect(Unit) { if (state.keyword == null && query.text.isEmpty()) focusRequester.requestFocus() }
    LaunchedEffect(state.keyword) {
        val keyword = state.keyword
        if (keyword != null && query.text.toString() != keyword) query.setTextAndPlaceCursorAtEnd(keyword)
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        SearchFieldRow(query, focusRequester, invalid = false, R.string.music_search_hint, onBack, viewModel::clear, ::submit)
        val keyword = state.keyword
        if (keyword == null || sources.isEmpty()) {
            Suggestions(
                state.history, emptyList(), hotLoading = false,
                onPick = {
                    query.setTextAndPlaceCursorAtEnd(it)
                    submit(it)
                },
                onRemove = viewModel::removeHistory, onClear = viewModel::clearHistory,
            )
            return@Column
        }
        val pinned = state.pinned
        val current = sources.firstOrNull { it.platform == (pinned?.first ?: source) } ?: sources.first()
        key(current.platform) {
            val types = current.searchTypes()
            val start = pinned?.takeIf { it.first == current.platform }?.second?.let(types::indexOf)?.coerceAtLeast(0) ?: 0
            val pager = key(keyword, start) { rememberPagerState(initialPage = start) { types.size } }
            val scope = rememberCoroutineScope()
            val type = types[pager.currentPage.coerceIn(0, types.lastIndex)]
            val currentPaged = state.results[current.platform to type]
            ScrollingDetailTabs(
                selected = pager.currentPage,
                labels = types.map { stringResource(it.label()) },
                onSelect = { index ->
                    scope.launch {
                        if (animated) pager.animateScrollToPage(index) else pager.scrollToPage(index)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            MediaHairlineDivider(startIndent = 0.dp, endIndent = 0.dp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourcePicker(sources, current.platform, maxWidth = 176.dp) {
                    viewModel.unpin()
                    onSource(it)
                }
                if (currentPaged != null && currentPaged.page > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.music_search_result_count, currentPaged.items.size, currentPaged.items.size),
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LaunchedEffect(keyword, current.platform, type) { viewModel.open(current.platform, type) }
            SettlingPager(pager, Modifier.weight(1f), key = { types[it].key }) { page ->
                val pageType = types[page]
                key(keyword) {
                    Column(Modifier.fillMaxSize()) {
                        val paged = state.results[current.platform to pageType] ?: Paged(loading = true)
                        SearchResults(
                            paged,
                            { viewModel.loadMore(current.platform, pageType) },
                            { viewModel.retry(current.platform, pageType) },
                            onOpen,
                            onPlay,
                            onPlayNext,
                            playingKey,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchResults(
    paged: Paged<PluginMedia>,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (PluginMedia) -> Unit,
    onPlay: (MusicItem) -> Unit,
    onPlayNext: (MusicItem) -> Unit = {},
    playingKey: String?,
) {
    val list = rememberLazyListState()
    val bottomClearance = rememberBottomBarClearance()
    PagedList(paged, list, onLoadMore, onRetry, bottomSpace = bottomClearance) {
        itemsIndexed(paged.items, key = { index, item -> "$index:${item.id}" }) { index, item ->
            Column(Modifier.fillMaxWidth()) {
                when (item) {
                    is MusicItem -> SongRow(item, playing = item.key == playingKey, onPlayNext = { onPlayNext(item) }) { onPlay(item) }
                    is MusicAlbum -> MusicAlbumRow(item) { onOpen(item) }
                    is MusicArtist -> MusicArtistRow(item) { onOpen(item) }
                    is MusicSheet -> MusicSheetRow(item) { onOpen(item) }
                }
                if (index < paged.items.lastIndex) {
                    val indent = when (item) {
                        is MusicAlbum, is MusicSheet -> MusicSquareRowDividerIndent
                        else -> SongRowDividerIndent
                    }
                    MediaHairlineDivider(startIndent = indent)
                }
            }
        }
    }
}
