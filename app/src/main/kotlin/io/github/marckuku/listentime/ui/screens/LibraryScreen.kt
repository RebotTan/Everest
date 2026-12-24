package io.github.marckuku.listentime.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.LocalWindowSpec
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.media.ListenRecord
import io.github.marckuku.listentime.library.LibraryViewModel
import io.github.marckuku.listentime.ui.Destination
import io.github.marckuku.listentime.ui.components.Cover
import io.github.marckuku.listentime.ui.components.DefaultClickDebounceMs
import io.github.marckuku.listentime.ui.components.LocalDockHeight
import io.github.marckuku.listentime.ui.components.PlayingBars
import io.github.marckuku.listentime.ui.components.SectionHeader
import io.github.marckuku.listentime.ui.components.TopGlassIconButton
import io.github.marckuku.listentime.ui.components.pressable
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.components.softScrollEdges
import io.github.marckuku.listentime.ui.icons.XmIcons

/** How many items 继续听 shows. */
private const val ContinueCount = 10

/** What is playing now, so 继续听 and 最近播放 can highlight it. */
data class NowPlaying(val trackId: String? = null) {
    fun matches(record: ListenRecord): Boolean = trackId != null && record.trackId == trackId
}

/** Where the 听过 overview leads. Null hooks hide what they would open until it exists. */
class LibraryLinks(
    val onOpenAlbum: (String) -> Unit,
    val onPlay: (String, String, Long) -> Unit,
    val onOpenRecent: () -> Unit,
    val onOpenSection: (LibrarySection) -> Unit,
    val onSearch: (() -> Unit)? = null,
    /** Opens account sign-in, as 我的 does. */
    val onLogin: (() -> Unit)? = null,
)

private class Tile(@StringRes val label: Int, val icon: ImageVector, val onClick: () -> Unit)

/**
 * 听过: 继续听 with the latest audiobook episodes, followed by the audiobook account collections
 * (or 书签 and a sign-in prompt when signed out).
 */
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    signedIn: Boolean,
    nowPlaying: NowPlaying,
    links: LibraryLinks,
) {
    val history by viewModel.listenHistory.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val opened = remember { OpenedKeys() }
    // 继续听 holds the order it was opened with: starting one of them must not pull that card to the front under the
    // finger. The cards themselves stay live, because each one is read back by key from the newest history.
    val now = history.orEmpty()
    val openedKeys = if (now.isEmpty()) null else opened.of(now.map(::recordKey))
    val latest = now.associateBy(::recordKey)
    val recent = openedKeys.orEmpty().mapNotNull(latest::get).take(ContinueCount)
    val bookmarksTile = Tile(R.string.listen_tab_bookmarks, XmIcons.Outlined.BookmarkBorder) {
        links.onOpenSection(LibrarySection.Bookmarks)
    }
    val tiles = listOf(
        Tile(R.string.listen_tab_subscriptions, XmIcons.Outlined.CollectionsBookmark) { links.onOpenSection(LibrarySection.Subscriptions) },
        Tile(R.string.library_favorites, XmIcons.Outlined.Star) { links.onOpenSection(LibrarySection.Favorites) },
        Tile(R.string.listen_tab_updates, XmIcons.Outlined.AutoAwesome) { links.onOpenSection(LibrarySection.Updates) },
        bookmarksTile,
        Tile(R.string.library_following, XmIcons.Outlined.Person) { links.onOpenSection(LibrarySection.Anchors) },
        Tile(R.string.listen_tab_cloud, XmIcons.Outlined.Sync) { links.onOpenSection(LibrarySection.Cloud) },
    )
    fun LazyListScope.booksSection() {
        item(key = "books") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(stringResource(R.string.tab_discover))
                if (signedIn) TileGrid(tiles) else SignedOutBooks(bookmarksTile, links.onLogin)
            }
        }
    }
    TabScaffold(
        Destination.Library.label,
        titleStyle = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold),
        actions = {
            links.onSearch?.let { search ->
                TopGlassIconButton(XmIcons.Outlined.Search, stringResource(R.string.library_search), search)
            }
            Spacer(Modifier.width(8.dp))
        },
    ) { padding ->
        val dockHeight = LocalDockHeight.current
        val windowSpec = LocalWindowSpec.current
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = windowSpec.browseMaxWidth.coerceAtMost(960.dp)).fillMaxSize().softScrollEdges(list),
                list,
                contentPadding = PaddingValues(top = 4.dp, bottom = dockHeight + XmLayout.ItemGap),
            ) {
                if (recent.isNotEmpty()) {
                    item(key = "continue") {
                        ContinueRow(recent, nowPlaying, links.onOpenRecent) { record ->
                            viewModel.resume(record, links.onPlay)
                        }
                    }
                    item(key = "continueGap") { Spacer(Modifier.height(18.dp)) }
                }
                booksSection()
            }
        }
    }
}

/** One 继续听 card per album. */
private fun recordKey(record: ListenRecord) = record.albumId

/**
 * The 继续听 cards in the order they were first shown. A record already on screen keeps its place when it is played
 * again, so a card never moves out from under the finger that started it; one met for the first time comes to the front,
 * which is how a newly started book gets there. [of] answers the same list for the same history, so redrawing is safe.
 */
private class OpenedKeys {
    private val shown = ArrayList<String>()

    fun of(keys: List<String>): List<String> {
        val fresh = keys.filterNot { it in shown }
        shown.retainAll(keys.toSet())
        if (fresh.isNotEmpty()) shown.addAll(0, fresh)
        return shown
    }
}

/** 继续听: the latest episodes; its title opens 最近播放. */
@Composable
private fun ContinueRow(records: List<ListenRecord>, nowPlaying: NowPlaying, onOpenRecent: () -> Unit, onResume: (ListenRecord) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(stringResource(R.string.library_continue), actionLabel = stringResource(R.string.library_continue_all), onAction = onOpenRecent)
        LazyRow(
            contentPadding = PaddingValues(horizontal = XmLayout.PagePadding),
            horizontalArrangement = Arrangement.spacedBy(XmLayout.ItemGap),
        ) {
            items(records, key = ::recordKey) { record ->
                ContinueCard(record, nowPlaying.matches(record)) { onResume(record) }
            }
        }
    }
}

@Composable
private fun ContinueCard(record: ListenRecord, playing: Boolean, onClick: () -> Unit) {
    val title = record.albumTitle.ifBlank { record.trackTitle }
    val detail = record.trackTitle
    Column(Modifier.width(112.dp).pressable(onClick, debounceMs = DefaultClickDebounceMs)) {
        Box(Modifier.fillMaxWidth().height(112.dp).clip(MaterialTheme.shapes.medium)) {
            Cover(record.coverUrl, Modifier.matchParentSize())
            if (record.durationMs > 0) {
                val progress = (record.positionMs.toFloat() / record.durationMs).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 7.dp).fillMaxWidth().height(3.dp),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    color = Color.White, trackColor = Color.Black.copy(alpha = 0.42f),
                )
            }
            if (playing) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayingBars(Modifier.size(12.dp), MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        Text(
            title, modifier = Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (detail.isNotBlank() && detail != title) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SignedOutBooks(bookmarks: Tile, onLogin: (() -> Unit)?) {
    Column(Modifier.padding(horizontal = XmLayout.PagePadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ShortcutTile(bookmarks, Modifier.fillMaxWidth())
        if (onLogin != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.library_sign_in_hint), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton(onClick = onLogin) { Text(stringResource(R.string.library_sign_in)) }
            }
        }
    }
}

@Composable
private fun TileGrid(tiles: List<Tile>) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding)) {
        val columns = when {
            maxWidth >= 520.dp && LocalDensity.current.fontScale <= 1.2f -> 3
            maxWidth < 300.dp || LocalDensity.current.fontScale > 1.4f -> 1
            else -> 2
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { tile -> ShortcutTile(tile, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ShortcutTile(tile: Tile, modifier: Modifier = Modifier) {
    val palette = rememberSettingsSplicedPalette()
    Row(
        modifier.pressable(tile.onClick).background(palette.cardSurface, RoundedCornerShape(16.dp))
            .heightIn(min = 54.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(36.dp).background(palette.listenBg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(tile.icon, contentDescription = null, Modifier.size(20.dp), tint = palette.listenFg)
        }
        Text(stringResource(tile.label), style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
