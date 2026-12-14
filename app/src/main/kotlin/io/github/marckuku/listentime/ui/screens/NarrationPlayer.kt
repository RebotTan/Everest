@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.*
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.core.media.NowPlaying
import io.github.marckuku.listentime.ui.components.DetailArtworkBackdrop
import io.github.marckuku.listentime.ui.components.PlayingBars
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun NarrationPlayer(
    controller: BookReadAloudController,
    manager: BookManager,
    now: NowPlaying,
    initialPage: Int,
    onPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    onRead: (Book) -> Unit,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by manager.readerSettings.collectAsStateWithLifecycle()
    val book = controller.currentBook ?: return
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val animated = rememberAnimationsEnabled()
    val pager = rememberPagerState(initialPage) { 2 }
    LaunchedEffect(pager.currentPage) { onPage(pager.currentPage) }
    var tool by remember(book.bookUrl) { mutableStateOf<NarrationTool?>(null) }
    fun close(next: () -> Unit = onDismiss) {
        scope.launch {
            sheet.hide()
            if (!sheet.isVisible) next()
        }
    }
    XmSheet(
        onDismissRequest = onDismiss, sheetState = sheet, sheetMaxWidth = Dp.Unspecified,
        shape = RectangleShape, containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface, scrimColor = Color.Transparent,
        dragHandle = null, contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            book.coverUrl?.let {
                DetailArtworkBackdrop(it, Modifier.fillMaxWidth().height((maxHeight * .68f).coerceAtMost(540.dp)))
            }
            Column(Modifier.fillMaxSize().padding(WindowInsets.safeDrawing.asPaddingValues())) {
                PlayerTopBar(
                    pages = listOf(0, 1), page = pager.currentPage,
                    label = { stringResource(if (it == 0) R.string.player_page_playing else R.string.narration_text) },
                    onMinimize = { close() },
                    onPage = { scope.launch { if (animated) pager.animateScrollToPage(it) else pager.scrollToPage(it) } },
                    trailing = {
                        IconButton(onClick = { tool = NarrationTool.Reading }) {
                            Icon(XmIcons.Outlined.MoreHoriz, stringResource(R.string.player_more))
                        }
                    },
                )
                val controls: @Composable () -> Unit = {
                    NarrationControls(state, now, settings.ttsSpeechRate, controller, { tool = it }) {
                        close {
                            val current = controller.state.value
                            onRead(book.copy(durChapterIndex = current.chapterIndex, durChapterPos = current.charOffset))
                        }
                    }
                }
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    if (page == 0) {
                        PlayerLayout(
                            cover = {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    BookCover(book.name, book.coverUrl, Modifier.fillMaxHeight().aspectRatio(.75f),
                                        cornerRadius = 16.dp, elevation = 6.dp, author = book.author)
                                }
                            },
                            controls = controls,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else PlayerPageFrame {
                        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            NarrationText(state, controller, Modifier.weight(1f))
                            NarrationTransport(now, controller, state)
                        }
                    }
                }
            }
        }
        val dismiss = { tool = null }
        when (val selected = tool) {
            null -> Unit
            NarrationTool.Contents -> NarrationQueue(controller, dismiss)
            NarrationTool.Manager -> BookTtsManagerSheet(manager, controller, dismiss)
            else -> NarrationToolSheet(selected, manager, controller, { tool = NarrationTool.Manager }, dismiss)
        }
    }
}

@Composable
private fun NarrationControls(
    state: ReadAloudState,
    now: NowPlaying,
    speed: Float,
    controller: BookReadAloudController,
    onTool: (NarrationTool) -> Unit,
    onRead: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(state.chapterTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(state.bookName, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onRead) {
                Icon(XmIcons.Outlined.MenuBook, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.narration_read))
            }
            TextButton(onClick = controller::stop) {
                Icon(XmIcons.Outlined.Close, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.book_tts_stop))
            }
        }
        if (state.phase == ReadAloudPhase.Error) {
            Text(stringResource(R.string.book_tts_error), color = colors.error)
        } else if (state.paraIndex >= 0) {
            Text(stringResource(R.string.narration_paragraph, state.paraIndex + 1, state.paragraphs.size),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
        PlayerSeekBar(
            state.charOffset.toLong(), state.textLength.toLong(), state.textLength > 0,
            now.item?.key, { controller.seekToFraction(it.toFloat() / state.textLength.coerceAtLeast(1)) },
            progressLabel = { stringResource(R.string.narration_percent, (it * 100).roundToInt()) },
        )
        NarrationTransport(now, controller, state)
        val timer = when (state.sleepMode) {
            ReadAloudSleepMode.Off -> stringResource(R.string.narration_timer)
            ReadAloudSleepMode.EndOfChapter -> stringResource(R.string.book_tts_sleep_chapter)
            ReadAloudSleepMode.Minutes -> stringResource(R.string.book_tts_sleep_minutes, (state.sleepRemainingMs + 59999) / 60000)
        }
        Row(Modifier.fillMaxWidth()) {
            ToolButton(XmIcons.Outlined.Toc, stringResource(R.string.book_reader_toc), { onTool(NarrationTool.Contents) })
            ToolButton(XmIcons.Outlined.Speed, stringResource(R.string.player_speed_value, speedLabel(speed)),
                { onTool(NarrationTool.Speed) }, speed != 1f)
            ToolButton(XmIcons.Outlined.VolumeUp, stringResource(R.string.narration_voice), { onTool(NarrationTool.Voice) })
            ToolButton(XmIcons.Outlined.Timer, timer, { onTool(NarrationTool.Timer) }, state.sleepMode != ReadAloudSleepMode.Off)
        }
    }
}

@Composable
private fun NarrationTransport(now: NowPlaying, controller: BookReadAloudController, state: ReadAloudState) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = controller::previousChapter, enabled = now.previous != null) {
            Icon(XmIcons.Filled.SkipPrevious, stringResource(R.string.book_reader_prev_chapter))
        }
        IconButton(onClick = controller::previousParagraph, enabled = state.totalUtterances > 0 &&
            (now.previous != null || state.paraIndex >= 0)) {
            Icon(XmIcons.Filled.KeyboardArrowUp, stringResource(R.string.book_tts_prev_para))
        }
        PlayerPlayButton(now.phase, now.wantsToPlay, false, controller::togglePlayPause, 64.dp)
        IconButton(onClick = controller::nextParagraph, enabled = state.totalUtterances > 0 &&
            (now.next != null || state.paraIndex < state.paragraphs.lastIndex)) {
            Icon(XmIcons.Filled.KeyboardArrowDown, stringResource(R.string.book_tts_next_para))
        }
        IconButton(onClick = controller::nextChapter, enabled = now.next != null) {
            Icon(XmIcons.Filled.SkipNext, stringResource(R.string.book_reader_next_chapter))
        }
    }
}

@Composable
private fun NarrationText(state: ReadAloudState, controller: BookReadAloudController, modifier: Modifier) {
    val list = rememberLazyListState()
    val dragging by list.interactionSource.collectIsDraggedAsState()
    var follow by remember(state.chapterIndex) { mutableStateOf(true) }
    val animated = rememberAnimationsEnabled()
    LaunchedEffect(dragging) { if (dragging) follow = false }
    LaunchedEffect(follow, state.chapterIndex, state.paraIndex, state.paragraphs.size) {
        if (follow && state.paragraphs.isNotEmpty()) {
            val target = (state.paraIndex + 1).coerceIn(0, state.paragraphs.size)
            val offset = -list.layoutInfo.viewportSize.height / 4
            if (animated) list.animateScrollToItem(target, offset) else list.scrollToItem(target, offset)
        }
    }
    Box(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 24.dp)) {
            item { Text(state.chapterTitle, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp)) }
            if (state.phase == ReadAloudPhase.Error) item { Text(stringResource(R.string.book_tts_error)) }
            items(state.paragraphs.size) { index ->
                val current = state.paraIndex == index
                Text(state.paragraphs[index],
                    Modifier.fillMaxWidth().semantics { selected = current }.clickable {
                        controller.jumpToParagraph(index)
                        follow = true
                    }.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!follow) FilledTonalIconButton(onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomEnd)) {
            Icon(XmIcons.Outlined.MyLocation, stringResource(R.string.narration_locate))
        }
    }
}

@Composable
internal fun NarrationQueue(controller: BookReadAloudController, onDismiss: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    val chapters = controller.currentChapters
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (state.chapterIndex - 2).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    BookPanelSheet(onDismiss = onDismiss) {
        BookCompactHeader(stringResource(R.string.book_reader_toc), state.bookName) {
            IconButton(onClick = { scope.launch { list.scrollToItem(state.chapterIndex) } }) {
                Icon(XmIcons.Outlined.MyLocation, stringResource(R.string.book_reader_toc))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), state = list) {
            items(chapters.size) { index ->
                val chapter = chapters[index]
                val current = index == state.chapterIndex
                Row(Modifier.fillMaxWidth().semantics { selected = current }.clickable(enabled = !chapter.isVolume) {
                    controller.jumpToChapter(index)
                    onDismiss()
                }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (current && state.isSpeaking) PlayingBars(Modifier.size(18.dp))
                    else if (current) Icon(XmIcons.Filled.Pause, null, Modifier.size(18.dp))
                    else Spacer(Modifier.width(18.dp))
                    Text(chapter.title, Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = when {
                            current -> MaterialTheme.colorScheme.primary
                            chapter.isVolume -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        }, fontWeight = if (current || chapter.isVolume) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}
