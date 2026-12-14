@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.components.PlayingMarkSize
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.core.designsystem.XmLayout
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.ReadAloudPhase
import io.github.marckuku.listentime.book.ReadAloudState
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.core.media.NowPlaying
import io.github.marckuku.listentime.core.media.SleepTimerState
import io.github.marckuku.listentime.ui.components.DetailArtworkBackdrop
import io.github.marckuku.listentime.ui.components.PlayingBars
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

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
    val timer = controller.sleepTimer
    val sleep by timer.state.collectAsStateWithLifecycle()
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
                    trailing = if (pager.currentPage == 1) ({
                        IconButton(onClick = { tool = NarrationTool.Reading }) {
                            Icon(XmIcons.Outlined.Tune, stringResource(R.string.narration_options))
                        }
                    }) else null,
                )
                val controls: @Composable () -> Unit = {
                    NarrationControls(state, now, settings.ttsSpeechRate, sleep, controller, { tool = it }) {
                        close {
                            val current = controller.state.value
                            onRead(book.copy(durChapterIndex = current.chapterIndex, durChapterPos = current.charOffset))
                        }
                    }
                }
                SettlingPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    if (page == 0) {
                        PlayerLayout(
                            cover = {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    val scale by animateFloatAsState(
                                        if (now.wantsToPlay) 1f else PausedCoverScale,
                                        if (animated) MaterialTheme.motionScheme.defaultSpatialSpec() else snap(),
                                        label = "narrationCover",
                                    )
                                    BookCover(book.name, book.coverUrl,
                                        Modifier.fillMaxHeight().aspectRatio(.75f).graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        },
                                        cornerRadius = 16.dp, elevation = CoverElevation, author = book.author)
                                }
                            },
                            controls = controls,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else PlayerPageFrame {
                        Column(Modifier.fillMaxSize().padding(horizontal = PlayerPagePadding)) {
                            NarrationText(state, controller, Modifier.weight(1f))
                            NarrationTransport(now, controller, state)
                            Spacer(Modifier.height(PlayerBottomPadding))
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
            NarrationTool.Speed -> PlayerSpeedSheet(
                speed = settings.ttsSpeechRate, scope = null, narration = true, onDismiss = dismiss,
                onSpeed = { rate ->
                    manager.updateReaderSettings { it.copy(ttsSpeechRate = rate) }
                    controller.applySettingsChanged()
                },
            )
            NarrationTool.Timer -> PlayerSleepSheet(
                timer = sleep, initialMinutes = timer.lastMinutes(),
                onMinutes = timer::start, onEpisodeEnd = timer::stopAtEpisodeEnd,
                onOff = timer::cancel, onDismiss = dismiss, onAddMinutes = { timer.extend(it) },
                endPreset = R.string.book_tts_sleep_chapter, endStatus = R.string.narration_chapter_end,
            )
            NarrationTool.More -> NarrationMoreSheet(controller, now.canSeek, { tool = it }, dismiss)
            else -> NarrationToolSheet(selected, manager, controller, { tool = NarrationTool.Manager }, dismiss)
        }
    }
}

@Composable
private fun NarrationControls(
    state: ReadAloudState,
    now: NowPlaying,
    speed: Float,
    sleep: SleepTimerState,
    controller: BookReadAloudController,
    onTool: (NarrationTool) -> Unit,
    onRead: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        PlayerHeading(state.chapterTitle, state.bookName, R.string.narration_read, onRead)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            PlayerAction(XmIcons.Outlined.MenuBook, R.string.narration_read, onRead)
            PlayerAction(XmIcons.Outlined.RecordVoiceOver, R.string.narration_voice, { onTool(NarrationTool.Voice) })
            PlayerAction(XmIcons.Outlined.Close, R.string.book_tts_stop, controller::stop)
            PlayerAction(XmIcons.Outlined.MoreHoriz, R.string.player_more, { onTool(NarrationTool.More) })
        }
        NarrationTransport(now, controller, state)
        if (state.phase == ReadAloudPhase.Error) {
            Text(stringResource(R.string.book_tts_error), color = MaterialTheme.colorScheme.error)
        }
        ListeningTools(
            hasQueue = state.totalChapters > 0, speed = speed, sleep = sleep,
            onOpenQueue = { onTool(NarrationTool.Contents) },
            onOpenSpeed = { onTool(NarrationTool.Speed) },
            onOpenSleep = { onTool(NarrationTool.Timer) },
            modifier = Modifier.padding(top = 16.dp),
            queueLabel = R.string.book_reader_toc, queueIcon = XmIcons.Outlined.Toc,
            speedLabelRes = R.string.book_tts_speed, endLabel = R.string.narration_chapter_short,
        )
    }
}

@Composable
private fun NarrationTransport(now: NowPlaying, controller: BookReadAloudController, state: ReadAloudState) {
    PlayerSeekBar(
        positionMs = now.positionMs, durationMs = now.durationMs, enabled = now.canSeek,
        trackId = now.item?.key, onSeek = controller::seekTo, modifier = Modifier.padding(top = 4.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = controller::previousParagraph, modifier = Modifier.size(48.dp),
            enabled = state.totalUtterances > 0 && (now.previous != null || state.paraIndex >= 0)) {
            Icon(XmIcons.Filled.KeyboardArrowUp, stringResource(R.string.book_tts_prev_para), Modifier.size(32.dp))
        }
        PlayerSkipButton(false, now.previous != null, controller::previousChapter, R.string.book_reader_prev_chapter)
        PlayerPlayButton(now.phase, now.wantsToPlay, false, controller::togglePlayPause)
        PlayerSkipButton(true, now.next != null, controller::nextChapter, R.string.book_reader_next_chapter)
        IconButton(onClick = controller::nextParagraph, modifier = Modifier.size(48.dp),
            enabled = state.totalUtterances > 0 && (now.next != null || state.paraIndex < state.paragraphs.lastIndex)) {
            Icon(XmIcons.Filled.KeyboardArrowDown, stringResource(R.string.book_tts_next_para), Modifier.size(32.dp))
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
            item {
                Column(Modifier.padding(bottom = 16.dp)) {
                    Text(state.chapterTitle, style = MaterialTheme.typography.headlineSmall)
                    if (state.phase == ReadAloudPhase.Error) {
                        Text(stringResource(R.string.book_tts_error), color = MaterialTheme.colorScheme.error)
                    } else if (state.paraIndex in state.paragraphs.indices) {
                        Text(stringResource(R.string.narration_paragraph, state.paraIndex + 1, state.paragraphs.size),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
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
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.chapterIndex)
    val scope = rememberCoroutineScope()
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    XmSheet(
        onDismissRequest = onDismiss, sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets.safeDrawing },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(horizontal = XmLayout.PagePadding)) {
                SheetHeader(stringResource(R.string.book_reader_toc)) {
                    IconButton(onClick = { scope.launch { list.scrollToItem(state.chapterIndex) } }) {
                        Icon(XmIcons.Outlined.MyLocation, stringResource(R.string.player_queue_locate))
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().fillMaxHeight(.6f), state = list,
                contentPadding = PaddingValues(bottom = XmLayout.ItemGap),
            ) {
                items(chapters.size) { index ->
                    val chapter = chapters[index]
                    val current = index == state.chapterIndex
                    ListItem(
                        onClick = { controller.jumpToChapter(index); onDismiss() },
                        enabled = !chapter.isVolume,
                        modifier = Modifier.fillMaxWidth().semantics { selected = current },
                        leadingContent = {
                            when {
                                current && state.isSpeaking -> PlayingBars(Modifier.size(PlayingMarkSize))
                                current -> Icon(XmIcons.Filled.Pause, stringResource(R.string.book_tts_paused), Modifier.size(PlayingMarkSize))
                                !chapter.isVolume -> Text((index + 1).toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(chapter.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (current) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            fontWeight = if (current || chapter.isVolume) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}
