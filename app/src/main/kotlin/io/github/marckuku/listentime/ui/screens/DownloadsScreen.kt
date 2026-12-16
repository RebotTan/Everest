package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.lazy.rememberLazyListState
import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.material3.Surface
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import io.github.marckuku.listentime.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.download.DownloadState
import io.github.marckuku.listentime.core.download.DownloadTask
import io.github.marckuku.listentime.core.download.song
import io.github.marckuku.listentime.core.model.ContentKind
import io.github.marckuku.listentime.core.model.MusicItem
import io.github.marckuku.listentime.download.DownloadsViewModel
import io.github.marckuku.listentime.download.downloadErrorMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface DownloadEntry {
    val createdAt: Long
}

private class DownloadedSong(val task: DownloadTask) : DownloadEntry {
    override val createdAt = task.createdAt
}

/** Sort an album by its newest download, keeping episodes in playback order inside it. */
private class DownloadedAlbum(val id: String, val episodes: List<DownloadTask>) : DownloadEntry {
    override val createdAt = episodes.maxOf { it.createdAt }
    val title: String get() = episodes.first().albumTitle
    val coverUrl: String? get() = episodes.firstNotNullOfOrNull { it.coverUrl }
    val bytes: Long get() = episodes.sumOf { it.bytes }
}

/** What 已下载 shows: the episodes by album, or the songs. */
private enum class DoneFilter(@StringRes val label: Int) {
    All(R.string.browse_category_all),
    Books(R.string.tab_discover),
    Music(R.string.tab_music),
}

/** A removal waiting for the listener to agree, with the audio it frees. */
private sealed interface PendingRemoval {
    data class Episode(val task: DownloadTask) : PendingRemoval
    data class Album(val album: DownloadedAlbum) : PendingRemoval
    data class Song(val task: DownloadTask) : PendingRemoval
    /** An unfinished episode that was already charged: cancelling it gives up that listening time. */
    data class Charged(val task: DownloadTask) : PendingRemoval
    data class Selected(val tasks: List<DownloadTask>, val completed: Boolean) : PendingRemoval
}

/**
 * 下载: how much the downloads take and what is left, then 已下载 and 下载中, which swipe. 已下载 lists albums that open
 * into their episodes, or the downloaded songs; 下载中 shows each download's progress and speed, episodes and songs
 * alike. The top bar's icons act on everything in 下载中, and its back arrow returns to 我的.
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onOpenAlbum: (String) -> Unit,
    onPlay: (albumId: String, trackId: String) -> Unit,
    onPlaySongs: (List<MusicItem>, Int) -> Unit,
    onBack: (() -> Unit)? = null,
    nowPlaying: NowPlaying = NowPlaying(),
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val free by viewModel.freeBytes.collectAsStateWithLifecycle()
    val active = remember(tasks) { tasks.filter { it.state != DownloadState.Completed } }
    val done = remember(tasks) { tasks.filter { it.state == DownloadState.Completed } }
    val albums = remember(done) {
        done.filter { it.kind == ContentKind.Episode }.groupBy { it.albumId }
            .map { (id, episodes) -> DownloadedAlbum(id, episodes.sortedBy { it.index ?: Int.MAX_VALUE }) }
            .sortedByDescending { it.createdAt }
    }
    val songs = remember(done) { done.filter { it.kind == ContentKind.Song }.sortedByDescending { it.createdAt } }
    fun playSongs(start: DownloadTask? = null) {
        val queue = songs.mapNotNull { task -> task.song()?.let { task.taskId to it } }
        val index = if (start == null) 0 else queue.indexOfFirst { it.first == start.taskId }
        if (index in queue.indices) onPlaySongs(queue.map { it.second }, index)
    }
    // 听书 and 音乐 split the songs from the albums, and are worth showing only when both are there.
    val bothKinds = albums.isNotEmpty() && songs.isNotEmpty()
    val pager = rememberPagerState(initialPage = if (albums.isEmpty() && songs.isEmpty() && active.isNotEmpty()) ActiveTab else DoneTab) { 2 }
    var filter by rememberSaveable { mutableStateOf(DoneFilter.All) }
    var removal by remember { mutableStateOf<PendingRemoval?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deleted = stringResource(R.string.downloads_deleted)
    val running = active.any { it.state == DownloadState.Queued || it.state == DownloadState.Running }
    val shown = if (bothKinds) filter else if (songs.isEmpty()) DoneFilter.Books else DoneFilter.Music
    val completed = pager.currentPage == DoneTab
    val visible = when {
        !completed -> active
        shown == DoneFilter.All -> done
        shown == DoneFilter.Music -> songs
        else -> done.filter { it.kind == ContentKind.Episode }
    }
    val ids = visible.mapTo(linkedSetOf()) { it.taskId }
    val batch = rememberBatchSelection(ids, if (completed) shown else null)
    val chosen = visible.filter { it.taskId in batch.keys }
    BrowsePage(
        title = if (batch.active) stringResource(R.string.history_selected, chosen.size) else stringResource(R.string.downloads_title),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = LocalDockHeight.current)) },
        onBack = { if (batch.active) batch.close() else onBack?.invoke() },
        navigation = batch.active || onBack != null,
        selecting = batch.active,
        actions = {
            BatchButton(batch, ids)
            if (!batch.active && !completed && active.isNotEmpty()) {
                if (running) {
                    IconButton(onClick = viewModel::pauseAll) { Icon(XmIcons.Outlined.PauseCircle, stringResource(R.string.downloads_pause_all)) }
                } else {
                    IconButton(onClick = viewModel::resumeAll) { Icon(XmIcons.Outlined.PlayCircle, stringResource(R.string.downloads_resume_all)) }
                }
                IconButton(onClick = { removal = PendingRemoval.Selected(active, false) }) {
                    Icon(XmIcons.Outlined.Cancel, stringResource(R.string.downloads_cancel_all))
                }
            }
        },
    ) {
        StorageBar(done.sumOf { it.bytes }, free, done.size, active.size)
        PagerTabs(pager, listOf(tabLabel(R.string.downloads_tab_done, done.size), tabLabel(R.string.downloads_tab_active, active.size)))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SettlingPager(pager, Modifier.fillMaxSize()) { page ->
                if (page == DoneTab) {
                    DonePage(
                        albums, songs, filter.takeIf { bothKinds }, { filter = it }, batch, nowPlaying,
                        onPlay = { task ->
                            if (task.kind == ContentKind.Song) {
                                playSongs(task)
                            } else onPlay(task.albumId, task.trackId)
                        },
                        onPlayAllSongs = { playSongs() },
                        onOpenAlbum = onOpenAlbum,
                        onDeleteEpisode = { removal = PendingRemoval.Episode(it) },
                        onDeleteAlbum = { removal = PendingRemoval.Album(it) },
                        onDeleteSong = { removal = PendingRemoval.Song(it) },
                    )
                } else {
                    ActivePage(active, viewModel, batch) { task ->
                        if (task.receiptId != null) removal = PendingRemoval.Charged(task) else viewModel.cancel(task.trackId)
                    }
                }
            }
            SelectionToolbar(batch.active) {
                if (completed) {
                    ToolbarAction(R.string.downloads_delete, XmIcons.Outlined.Delete, chosen.isNotEmpty(), inlineLabel = true) {
                        removal = PendingRemoval.Selected(chosen, true)
                    }
                } else {
                    ToolbarAction(R.string.downloads_pause, XmIcons.Outlined.Pause, chosen.any {
                        it.state == DownloadState.Queued || it.state == DownloadState.Running
                    }) {
                        viewModel.pauseSelected(batch.keys)
                        batch.close()
                    }
                    val paused = chosen.any { it.state == DownloadState.Paused }
                    val failed = chosen.any { it.state == DownloadState.Failed }
                    ToolbarAction(if (failed && !paused) R.string.downloads_retry else R.string.downloads_resume,
                        if (failed && !paused) XmIcons.Outlined.Refresh else XmIcons.Outlined.PlayArrow, paused || failed) {
                        viewModel.resumeSelected(batch.keys)
                        batch.close()
                    }
                    ToolbarAction(R.string.downloads_cancel, XmIcons.Outlined.Close, chosen.isNotEmpty()) {
                        removal = PendingRemoval.Selected(chosen, false)
                    }
                }
            }
        }
    }
    removal?.let { pending ->
        RemovalDialog(
            pending,
            onConfirm = {
                removal = null
                val removed = when (pending) {
                    is PendingRemoval.Selected -> {
                        val targets = pending.tasks.mapTo(hashSetOf()) { it.taskId }
                        if (pending.completed) viewModel.deleteSelected(targets) else viewModel.cancelSelected(targets)
                        batch.close()
                        pending.completed
                    }
                    is PendingRemoval.Episode -> { viewModel.delete(pending.task.trackId); true }
                    is PendingRemoval.Album -> { viewModel.deleteAlbum(pending.album.id); true }
                    is PendingRemoval.Song -> { viewModel.delete(pending.task.trackId); true }
                    is PendingRemoval.Charged -> { viewModel.cancel(pending.task.trackId); false }
                }
                // Every way of removing a download says so, not only the songs.
                if (removed) scope.launch { snackbar.showSnackbar(deleted, duration = SnackbarDuration.Short) }
            },
            onDismiss = { removal = null },
        )
    }
}

@Composable
private fun tabLabel(label: Int, count: Int): String =
    stringResource(R.string.downloads_tab_count, stringResource(label), count)

@Composable
private fun StorageBar(used: Long, free: Long?, done: Int, active: Int) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        color = rememberSettingsSplicedPalette().cardSurface,
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsToneBadge(XmIcons.Outlined.Storage, SettingsTone.Listen)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.downloads_storage_title), Modifier.padding(end = 8.dp),
                        style = MaterialTheme.typography.titleSmall)
                    Text(Formatter.formatShortFileSize(context, used), style = MaterialTheme.typography.titleSmall.tabular())
                }
                val counts = stringResource(R.string.downloads_storage_summary, done, active)
                val remaining = free?.let { stringResource(R.string.downloads_storage_free, Formatter.formatShortFileSize(context, it)) }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(counts, style = MaterialTheme.typography.bodySmall.tabular(), color = scheme.onSurfaceVariant)
                    if (remaining != null) {
                        Text(remaining, style = MaterialTheme.typography.bodySmall.tabular(), color = scheme.onSurfaceVariant)
                    }
                }
                if (free != null && used + free > 0) {
                    LinearProgressIndicator(
                        progress = { used.toFloat() / (used + free) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        trackColor = scheme.onSurface.copy(alpha = 0.09f), gapSize = 0.dp, drawStopIndicator = {},
                    )
                }
            }
        }
    }
}

@Composable
private fun downloadPadding(batch: BatchSelection<String>) =
    PaddingValues(top = 4.dp, bottom = rememberBottomBarClearance(if (batch.active) SelectionToolbarSpace else XmLayout.ItemGap))

@Composable
private fun DonePage(
    albums: List<DownloadedAlbum>,
    songs: List<DownloadTask>,
    filter: DoneFilter?,
    onFilter: (DoneFilter) -> Unit,
    batch: BatchSelection<String>,
    nowPlaying: NowPlaying,
    onPlay: (DownloadTask) -> Unit,
    onPlayAllSongs: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onDeleteEpisode: (DownloadTask) -> Unit,
    onDeleteAlbum: (DownloadedAlbum) -> Unit,
    onDeleteSong: (DownloadTask) -> Unit,
) {
    if (albums.isEmpty() && songs.isEmpty()) {
        EmptyPage(XmIcons.Outlined.DownloadDone, R.string.downloads_empty_done)
        return
    }
    val shown = filter ?: if (songs.isEmpty()) DoneFilter.Books else DoneFilter.Music
    Column(Modifier.fillMaxSize()) {
        if (filter != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = XmLayout.PagePadding).padding(top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DoneFilter.entries.forEach { option ->
                    BrowsePillChip(stringResource(option.label), option == shown, { onFilter(option) },
                        Modifier.semantics { selected = option == shown })
                }
            }
        }
        when (shown) {
            DoneFilter.All, DoneFilter.Books -> {
                val entries = remember(albums, songs, shown) {
                    if (shown == DoneFilter.Books) albums
                    else (albums + songs.map(::DownloadedSong)).sortedByDescending { it.createdAt }
                }
                AlbumList(entries, batch, nowPlaying, onPlay, onOpenAlbum, onDeleteEpisode, onDeleteAlbum, onDeleteSong)
            }
            DoneFilter.Music -> SongList(songs, batch, nowPlaying, onPlayAll = onPlayAllSongs, onPlay = onPlay, onDelete = onDeleteSong)
        }
    }
}

/** Albums, each opening in place into its episodes. Tapping an episode plays it from the downloaded file. */
@Composable
private fun AlbumList(
    entries: List<DownloadEntry>,
    batch: BatchSelection<String>,
    nowPlaying: NowPlaying,
    onPlay: (DownloadTask) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onDeleteEpisode: (DownloadTask) -> Unit,
    onDeleteAlbum: (DownloadedAlbum) -> Unit,
    onDeleteSong: (DownloadTask) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().softScrollEdges(list), state = list, contentPadding = downloadPadding(batch)) {
        for (entry in entries) {
            val album = when (entry) {
                is DownloadedAlbum -> entry
                is DownloadedSong -> {
                    val task = entry.task
                    item(key = "song-${task.taskId}") {
                        DoneMediaRow(
                            task, batch, task.trackId == nowPlaying.songKey,
                            onPlay = { onPlay(task) }, onDelete = { onDeleteSong(task) }, mixed = true,
                        )
                    }
                    continue
                }
            }
            val open = album.id in expanded
            item(key = "album-${album.id}") {
                AlbumRow(
                    album, open, batch,
                    onToggle = { expanded = if (open) expanded - album.id else expanded + album.id },
                    onOpenAlbum = { onOpenAlbum(album.id) },
                    onDelete = { onDeleteAlbum(album) },
                )
                MediaHairlineDivider(startIndent = XmLayout.PagePadding + CoverSize + 12.dp)
            }
            if (open) {
                items(album.episodes, key = { "episode-${it.trackId}" }) { task ->
                    DoneMediaRow(task, batch, task.trackId == nowPlaying.trackId, onPlay = { onPlay(task) }, onDelete = { onDeleteEpisode(task) })
                }
            }
        }
    }
}

/** The downloaded songs, newest first, behind 播放全部. */
@Composable
private fun SongList(songs: List<DownloadTask>, batch: BatchSelection<String>, nowPlaying: NowPlaying, onPlayAll: () -> Unit, onPlay: (DownloadTask) -> Unit, onDelete: (DownloadTask) -> Unit) {
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().softScrollEdges(list), state = list, contentPadding = downloadPadding(batch)) {
        if (!batch.active) item(key = "play-all") { PlayAllRow(songs.size, onPlayAll) }
        items(songs, key = { "song-${it.trackId}" }) { task ->
            DoneMediaRow(task, batch, task.trackId == nowPlaying.songKey, onPlay = { onPlay(task) }, onDelete = { onDelete(task) })
        }
    }
}

@Composable
private fun TaskMenu(label: Int, icon: ImageVector, action: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.player_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        XmMenu(menu, onDismissRequest = { menu = false }) {
            XmMenuItem(stringResource(label), { menu = false; action() }, 0, 1, icon)
        }
    }
}

@Composable
private fun DoneMediaRow(task: DownloadTask, batch: BatchSelection<String>, playing: Boolean, onPlay: () -> Unit, onDelete: () -> Unit, mixed: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val checked = task.taskId in batch.keys
    val toggle = { batch.toggle(task.taskId) }
    val song = task.kind == ContentKind.Song
    val click = if (batch.active) Modifier.batchCheck(checked, toggle) else
        Modifier.quietClickable(role = Role.Button, onClickLabel = stringResource(R.string.action_play), onLongClick = toggle, onClick = onPlay)
    Column {
        Row(Modifier.fillMaxWidth().then(click).padding(start = XmLayout.PagePadding, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (song) MusicCover(task.coverUrl, Modifier.size(CoverSize))
            else Text(task.index?.toString().orEmpty(), Modifier.width(CoverSize), style = MaterialTheme.typography.labelLarge.tabular(),
                color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(task.title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    color = if (playing) scheme.primary else scheme.onSurface,
                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = if (song) 1 else 2, overflow = TextOverflow.Ellipsis)
                val detail = if (song) task.albumTitle.takeIf { it.isNotBlank() }
                    else task.durationSeconds.takeIf { it > 0 }?.let { formatDuration(it) }
                val kind = if (mixed) stringResource(R.string.tab_music) else null
                Text(listOfNotNull(kind, detail, Formatter.formatShortFileSize(LocalContext.current, task.bytes)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabular(), color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (playing) PlayingBars(Modifier.size(PlayingMarkSize))
            if (batch.active) Checkbox(checked, null, Modifier.padding(12.dp))
            else TaskMenu(R.string.downloads_delete, XmIcons.Outlined.Delete, onDelete)
        }
        MediaHairlineDivider(startIndent = XmLayout.PagePadding + CoverSize + 12.dp)
    }
}

@Composable
private fun AlbumRow(album: DownloadedAlbum, open: Boolean, batch: BatchSelection<String>, onToggle: () -> Unit, onOpenAlbum: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val turn = animateUiFloat(if (open) 180f else 0f, "albumChevron")
    var menu by remember { mutableStateOf(false) }
    val ids = remember(album) { album.episodes.mapTo(hashSetOf()) { it.taskId } }
    val selected = ids.count { it in batch.keys }
    val toggle = { batch.toggleGroup(ids) }
    val expandLabel = stringResource(if (open) R.string.downloads_hide_episodes else R.string.downloads_show_episodes)
    Row(
        Modifier.fillMaxWidth()
            .quietClickable(role = Role.Button, onLongClick = if (batch.active) null else toggle,
                onClick = if (batch.active) toggle else onToggle)
            .padding(start = XmLayout.PagePadding, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(album.coverUrl, Modifier.size(CoverSize), RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(album.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val count = album.episodes.size
            Text(
                pluralStringResource(R.plurals.downloads_album_meta, count, count, Formatter.formatShortFileSize(context, album.bytes)),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggle) {
            Icon(XmIcons.Filled.KeyboardArrowDown, expandLabel, Modifier.graphicsLayer { rotationZ = turn }, tint = scheme.onSurfaceVariant)
        }
        if (batch.active) {
            TriStateCheckbox(when (selected) {
                0 -> ToggleableState.Off
                ids.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }, toggle)
        } else Box {
            IconButton(onClick = { menu = true }) { Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.player_more), tint = scheme.onSurfaceVariant) }
            XmMenu(menu, onDismissRequest = { menu = false }) {
                XmMenuItem(stringResource(R.string.downloads_open_album), { menu = false; onOpenAlbum() }, 0, 2, XmIcons.Outlined.Album)
                XmMenuItem(stringResource(R.string.downloads_delete_album), { menu = false; onDelete() }, 1, 2, XmIcons.Outlined.Delete)
            }
        }
    }
}

@Composable
private fun ActivePage(active: List<DownloadTask>, viewModel: DownloadsViewModel, batch: BatchSelection<String>, onCancel: (DownloadTask) -> Unit) {
    if (active.isEmpty()) {
        EmptyPage(XmIcons.Outlined.Downloading, R.string.downloads_empty_active)
        return
    }
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().softScrollEdges(list), state = list, contentPadding = downloadPadding(batch)) {
        items(active, key = { it.trackId }) { task ->
            ActiveRow(
                task, batch,
                onPause = { viewModel.pause(task.trackId) },
                onResume = { viewModel.resume(task.trackId) },
                onCancel = { onCancel(task) },
            )
            MediaHairlineDivider(startIndent = XmLayout.PagePadding + CoverSize + 12.dp)
        }
    }
}

/** Cover, title and album, then the bar with how much has arrived and how fast; pause or resume, and remove. */
@Composable
private fun ActiveRow(task: DownloadTask, batch: BatchSelection<String>, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val running = task.state == DownloadState.Running
    val waiting = task.state == DownloadState.Queued
    val total = task.totalBytes?.takeIf { it > 0 }
    val speed = rememberSpeed(task.bytes, running)
    val checked = task.taskId in batch.keys
    val toggle = { batch.toggle(task.taskId) }
    Row(
        Modifier.fillMaxWidth().then(if (batch.active) Modifier.batchCheck(checked, toggle)
            else Modifier.quietClickable(onLongClick = toggle, onClick = toggle)).padding(start = XmLayout.PagePadding, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (task.kind == ContentKind.Song) MusicCover(task.coverUrl, Modifier.size(CoverSize), RoundedCornerShape(10.dp))
        else Cover(task.coverUrl, Modifier.size(CoverSize), RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(task.title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                task.albumTitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val bar = Modifier.fillMaxWidth().padding(top = 8.dp).height(3.dp)
            when {
                running && total == null -> LinearProgressIndicator(bar, trackColor = scheme.surfaceContainerHighest, gapSize = 0.dp)
                total != null -> LinearProgressIndicator(
                    progress = { (task.bytes.toFloat() / total).coerceIn(0f, 1f) }, modifier = bar,
                    color = if (running) scheme.primary else scheme.outline,
                    trackColor = scheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {},
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                val status = when (task.state) {
                    DownloadState.Failed -> stringResource(downloadErrorMessage(task.error))
                    DownloadState.Queued -> stringResource(R.string.downloads_waiting)
                    DownloadState.Paused -> stringResource(R.string.downloads_paused)
                    else -> total?.let {
                        stringResource(
                            R.string.downloads_progress_size,
                            Formatter.formatShortFileSize(context, task.bytes), Formatter.formatShortFileSize(context, it),
                        )
                    } ?: stringResource(R.string.downloads_running)
                }
                Text(
                    status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.tabular(),
                    color = if (task.state == DownloadState.Failed) scheme.error else scheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (running && speed != null) {
                    Text(
                        stringResource(R.string.downloads_speed, Formatter.formatShortFileSize(context, speed)),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
        val (icon, label, action) = when {
            running || waiting -> Triple(XmIcons.Outlined.Pause, R.string.downloads_pause, onPause)
            task.state == DownloadState.Failed -> Triple(XmIcons.Outlined.Refresh, R.string.downloads_retry, onResume)
            else -> Triple(XmIcons.Outlined.PlayArrow, R.string.downloads_resume, onResume)
        }
        if (batch.active) Checkbox(checked, null, Modifier.padding(12.dp))
        else {
            IconButton(onClick = action) { Icon(icon, stringResource(label), tint = scheme.primary) }
            TaskMenu(R.string.downloads_cancel, XmIcons.Outlined.Close, onCancel)
        }
    }
}

/** Bytes per second over the last second while [running]; null until the first second has passed. */
@Composable
private fun rememberSpeed(bytes: Long, running: Boolean): Long? {
    var speed by remember { mutableStateOf<Long?>(null) }
    val latest by rememberUpdatedState(bytes)
    LaunchedEffect(running) {
        speed = null
        if (!running) return@LaunchedEffect
        var lastBytes = latest
        var lastAt = SystemClock.elapsedRealtime()
        while (true) {
            delay(SpeedSampleMs)
            val now = SystemClock.elapsedRealtime()
            val current = latest
            speed = ((current - lastBytes).coerceAtLeast(0) * 1000 / (now - lastAt).coerceAtLeast(1))
            lastBytes = current
            lastAt = now
        }
    }
    return speed
}

@Composable
private fun EmptyPage(icon: ImageVector, text: Int) {
    EmptyState(text = stringResource(text), icon = icon)
}

/** Removing audio always says how much goes with it; cancelling everything says what is lost. */
@Composable
private fun RemovalDialog(removal: PendingRemoval, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val (title, body, action) = when (removal) {
        is PendingRemoval.Selected -> if (removal.completed) Triple(
            stringResource(R.string.batch_delete_downloads, removal.tasks.size),
            stringResource(R.string.downloads_delete_body, Formatter.formatShortFileSize(context, removal.tasks.sumOf { it.bytes })),
            stringResource(R.string.downloads_delete),
        ) else Triple(
            stringResource(R.string.batch_cancel_downloads, removal.tasks.size),
            stringResource(if (removal.tasks.any { it.kind == ContentKind.Episode }) R.string.batch_cancel_audio_body else R.string.batch_cancel_music_body),
            stringResource(R.string.batch_stop_downloads),
        )
        is PendingRemoval.Episode -> Triple(
            stringResource(R.string.downloads_delete_title),
            stringResource(R.string.downloads_delete_body, Formatter.formatShortFileSize(context, removal.task.bytes)),
            stringResource(R.string.downloads_delete),
        )
        is PendingRemoval.Album -> Triple(
            stringResource(R.string.downloads_delete_album_title),
            stringResource(R.string.downloads_delete_body, Formatter.formatShortFileSize(context, removal.album.bytes)),
            stringResource(R.string.downloads_delete),
        )
        is PendingRemoval.Song -> Triple(
            stringResource(R.string.downloads_delete_song_title, removal.task.title),
            stringResource(R.string.downloads_delete_body, Formatter.formatShortFileSize(context, removal.task.bytes)),
            stringResource(R.string.downloads_delete),
        )
        is PendingRemoval.Charged -> Triple(
            stringResource(R.string.downloads_cancel_title),
            stringResource(R.string.downloads_cancel_charged_body),
            stringResource(R.string.downloads_cancel),
        )
    }
    BatchConfirmation(title, body, action, onDismiss, onConfirm)
}

private const val DoneTab = 0
private const val ActiveTab = 1
private val CoverSize = 46.dp
private const val SpeedSampleMs = 1_000L
