package io.github.marckuku.listentime.ui.screens

import io.github.marckuku.listentime.settings.ContentModules
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.marckuku.listentime.ui.components.softScrollEdges
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.ui.components.BrowsePillChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.media.ListenRecord
import io.github.marckuku.listentime.core.media.SongResume
import io.github.marckuku.listentime.core.model.ContentKind
import io.github.marckuku.listentime.library.LibraryViewModel
import io.github.marckuku.listentime.ui.components.LocalDockHeight
import io.github.marckuku.listentime.ui.components.rememberBottomBarClearance
import io.github.marckuku.listentime.ui.components.ListSkeleton
import io.github.marckuku.listentime.ui.components.PlayingBars
import io.github.marckuku.listentime.ui.components.PlayingMarkSize
import io.github.marckuku.listentime.ui.components.SelectAllButton
import io.github.marckuku.listentime.ui.components.SelectionToolbar
import io.github.marckuku.listentime.ui.components.SelectionToolbarSpace
import io.github.marckuku.listentime.ui.components.ToolbarAction
import io.github.marckuku.listentime.ui.components.XmSwap
import io.github.marckuku.listentime.ui.components.formatDate
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

private enum class RecentFilter(val kind: ContentKind?) { All(null), Books(ContentKind.Episode), Music(ContentKind.Song), Novels(ContentKind.Narration) }

/**
 * Keeps the order the page first showed, so starting a row does not move it out from under the finger. A row met for
 * the first time still comes to the front; the saved history order is only picked up again on the next visit.
 */
private class RecentOrder {
    private val shown = ArrayList<String>()

    fun of(keys: List<String>): List<String> {
        val fresh = keys.filterNot { it in shown }
        if (fresh.isNotEmpty()) shown.addAll(0, fresh)
        return shown.filter { it in keys }
    }
}

/**
 * 最近播放: this device's history of both kinds, newest first. Tapping a row plays it from where it stopped; a long
 * press selects, and removed rows come back with 撤销. Back ends selection first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentScreen(
    viewModel: LibraryViewModel,
    nowPlaying: NowPlaying,
    onBack: () -> Unit,
    onPlay: (String, String, Long) -> Unit,
    onPlaySong: (SongResume) -> Unit,
    modules: ContentModules,
) {
    val history by viewModel.listenHistory.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    val options = RecentFilter.entries.filter { it.kind == null || modules.shows(it.kind) }
    var chosenFilter by rememberSaveable { mutableStateOf(RecentFilter.All) }
    val filter = chosenFilter.takeIf { it in options } ?: RecentFilter.All
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val removed = stringResource(R.string.history_removed)
    val undo = stringResource(R.string.history_undo)
    val order = remember { RecentOrder() }
    val current = remember(history, modules.enabled) { history.orEmpty().filter { modules.shows(it.kind) } }
    val latest = remember(current) { current.associateBy { "${it.kind.key}:${it.albumId}" } }
    val orderedKeys = remember(current) { order.of(current.map { "${it.kind.key}:${it.albumId}" }) }
    val rows = orderedKeys.mapNotNull(latest::get).filter { filter.kind == null || it.kind == filter.kind }
    val allSelected = rows.isNotEmpty() && rows.all { it.albumId in selected }
    val endSelection = {
        selecting = false
        selected = emptySet()
    }
    BackHandler(enabled = selecting, onBack = endSelection)
    // The selected rows leave together, and one Undo puts them all back.
    val deleteSelected: () -> Unit = {
        val chosen = rows.filter { it.albumId in selected }
        chosen.forEach(viewModel::removeHistory)
        endSelection()
        scope.launch {
            if (snackbar.showSnackbar(removed, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                chosen.forEach(viewModel::restoreHistory)
            }
        }
    }
    val toggle: (ListenRecord) -> Unit = { record ->
        selected = if (record.albumId in selected) selected - record.albumId else selected + record.albumId
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selecting) stringResource(R.string.history_selected, selected.size) else stringResource(R.string.library_recent),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (selecting) {
                        IconButton(onClick = endSelection) { Icon(XmIcons.Outlined.Close, stringResource(R.string.action_cancel)) }
                    } else {
                        IconButton(onClick = onBack) { Icon(XmIcons.Outlined.ArrowBack, stringResource(R.string.action_back)) }
                    }
                },
                actions = {
                    if (selecting) {
                        SelectAllButton(allSelected) {
                            selected = if (allSelected) emptySet() else rows.mapTo(HashSet()) { it.albumId }
                        }
                    } else if (rows.isNotEmpty()) {
                        IconButton(onClick = { selecting = true }) {
                            Icon(XmIcons.Outlined.Checklist, stringResource(R.string.history_select))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = LocalDockHeight.current)) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (modules.enabled.size > 1) Row(
                Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxWidth().horizontalScroll(rememberScrollState())
                    .selectableGroup().padding(horizontal = XmLayout.PagePadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { option ->
                    BrowsePillChip(
                        label = stringResource(option.label),
                        modifier = Modifier.semantics { this.selected = option == filter },
                        selected = option == filter,
                        onClick = {
                            chosenFilter = option
                            endSelection()
                        },
                    )
                }
            }
            Box(Modifier.weight(1f).widthIn(max = XmLayout.ContentWidth).fillMaxWidth()) {
            val list = rememberLazyListState()
            when {
                history == null -> ListSkeleton(Modifier.fillMaxSize())
                rows.isEmpty() -> Note(stringResource(R.string.library_recent_empty))
                else -> LazyColumn(
                    Modifier.fillMaxSize().softScrollEdges(list), state = list,
                    contentPadding = PaddingValues(bottom = rememberBottomBarClearance(if (selecting) SelectionToolbarSpace else 0.dp)),
                ) {
                    items(rows, key = { "${it.kind.key}:${it.albumId}" }) { record ->
                        RecentRow(
                            record,
                            playing = nowPlaying.matches(record),
                            showKind = modules.enabled.size > 1 && filter == RecentFilter.All,
                            selecting = selecting,
                            checked = record.albumId in selected,
                            onClick = {
                                if (selecting) toggle(record) else viewModel.resume(record, onPlay, onPlaySong)
                            },
                            onLongClick = {
                                if (!selecting) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selecting = true
                                }
                                toggle(record)
                            },
                        )
                    }
                }
            }
            SelectionToolbar(selecting) {
                ToolbarAction(R.string.history_remove, XmIcons.Outlined.Delete, selected.isNotEmpty(), inlineLabel = true, onClick = deleteSelected)
            }
            }
        }
    }
}

private val RecentFilter.label: Int
    get() = when (this) {
        RecentFilter.All -> R.string.search_kind_all
        RecentFilter.Books -> R.string.tab_discover
        RecentFilter.Novels -> R.string.recent_novels
        RecentFilter.Music -> R.string.tab_music
    }

/** An episode row shows its album, the episode and where playback stopped; a song row its artist. */
@Composable
private fun RecentRow(
    record: ListenRecord,
    playing: Boolean,
    showKind: Boolean,
    selecting: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val song = record.kind == ContentKind.Song
    ListingRow(
        cover = record.coverUrl,
        title = if (song) record.trackTitle else record.albumTitle,
        subtitle = if (song) record.anchor else record.trackTitle,
        meta = if (song) formatDate(record.playedAtMs, locale)
        else joinMeta(progressText(record.positionMs, record.durationMs), formatDate(record.playedAtMs, locale)),
        onOpen = onClick,
        modifier = if (selecting) Modifier.semantics { selected = checked } else Modifier,
        roomy = !song,
        music = song,
        novel = record.kind == ContentKind.Narration,
        highlighted = playing,
        kind = record.kind.takeIf { showKind },
        onLongClick = onLongClick,
        trailing = {
            XmSwap(selecting) { active ->
                when {
                    active -> Checkbox(checked = checked, onCheckedChange = null)
                    playing -> PlayingBars(Modifier.size(PlayingMarkSize))
                }
            }
        },
    )
}
