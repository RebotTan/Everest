package io.github.marckuku.listentime.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.media.ListenRecord
import io.github.marckuku.listentime.library.LibraryViewModel
import io.github.marckuku.listentime.ui.components.rememberBottomBarClearance
import io.github.marckuku.listentime.ui.components.softScrollEdges
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** How long typing has to rest before the list is searched, so a word is not looked up letter by letter. */
private const val SearchDelayMs = 180L

/** What local audiobook history holds for one keyword: episodes and albums heard on this device. */
private class Found(
    val episodes: List<ListenRecord>,
    val albums: List<ListenRecord>,
) {
    val empty get() = episodes.isEmpty() && albums.isEmpty()
}

private fun String.matches(keyword: String) = contains(keyword, ignoreCase = true)

private fun search(keyword: String, history: List<ListenRecord>): Found {
    if (keyword.isBlank()) return Found(emptyList(), emptyList())
    val episodes = history.filter { it.trackTitle.matches(keyword) || it.albumTitle.matches(keyword) }
    // One row per album: the newest episode heard from it stands for the album.
    val albums = history.filter { it.albumTitle.matches(keyword) || it.anchor.matches(keyword) }.distinctBy { it.albumId }
    return Found(episodes, albums)
}

/**
 * 资料库搜索: searches episodes and albums heard on this device, grouped with counts.
 * Everything is local, so each keystroke searches at once; a tap opens or plays the item.
 */
@Composable
internal fun LibrarySearchScreen(
    viewModel: LibraryViewModel,
    nowPlaying: NowPlaying,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onPlayEpisode: (String, String, Long) -> Unit,
) {
    val history by viewModel.listenHistory.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    var keyword by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString().trim() }.collectLatest { text ->
            delay(SearchDelayMs)
            keyword = text
        }
    }
    val found = remember(keyword, history) {
        search(keyword, history.orEmpty())
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        SearchFieldRow(query, focusRequester, invalid = false, R.string.library_search, onBack, { keyword = "" }) { focus.clearFocus() }
        if (keyword.isEmpty()) return@Column
        if (found.empty) {
            Note(stringResource(R.string.search_empty))
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize().softScrollEdges(list), list,
            contentPadding = PaddingValues(bottom = rememberBottomBarClearance()),
        ) {
            if (found.episodes.isNotEmpty()) {
                item(key = "episodes-head") { SectionHead(R.string.tab_discover, found.episodes.size) }
                items(found.episodes, key = { "episode:${it.albumId}" }) { record ->
                    ListingRow(
                        record.coverUrl, record.trackTitle.ifEmpty { record.albumTitle }, record.albumTitle, record.anchor,
                        onOpen = { viewModel.resume(record, onPlayEpisode) },
                        highlighted = nowPlaying.trackId == record.trackId,
                    )
                }
            }
            if (found.albums.isNotEmpty()) {
                item(key = "albums-head") { SectionHead(R.string.search_kind_album, found.albums.size) }
                items(found.albums, key = { "album:${it.albumId}" }) { record ->
                    ListingRow(record.coverUrl, record.albumTitle, record.anchor, "", onOpen = { onOpenAlbum(record.albumId) }, large = true)
                }
            }
        }
    }
}

/** A group's name and how many it found, quiet above its rows. */
@Composable
private fun SectionHead(@StringRes title: Int, count: Int) {
    Text(
        stringResource(R.string.library_search_section, stringResource(title), count),
        Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding).padding(top = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
