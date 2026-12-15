@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.marckuku.listentime.ui.screens

import io.github.marckuku.listentime.ui.components.softScrollEdges
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.ReadAloudPhase
import io.github.marckuku.listentime.book.ReadAloudState
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.core.media.NowPlaying
import io.github.marckuku.listentime.core.media.SleepTimerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.marckuku.listentime.ui.components.DetailArtworkBackdrop
import io.github.marckuku.listentime.ui.components.PlayerGlassIconButton
import io.github.marckuku.listentime.ui.components.PlayerMetaHeader
import io.github.marckuku.listentime.ui.components.PlayerStageLayout
import io.github.marckuku.listentime.ui.components.SettlingPager
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.components.TopGlassIconButton
import io.github.marckuku.listentime.ui.components.pressable
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

@Composable
internal fun ReaderSettings.narrationEmphasis(): Color =
    ttsHighlightColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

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
    val emphasis = settings.narrationEmphasis()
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
                        TopGlassIconButton(
                            icon = XmIcons.Outlined.Tune,
                            contentDescription = stringResource(R.string.narration_options),
                            onClick = { tool = NarrationTool.Reading },
                        )
                    }) else null,
                )
                val read = {
                    close {
                        val current = controller.state.value
                        onRead(book.copy(durChapterIndex = current.chapterIndex, durChapterPos = controller.sourceOffset(current.charOffset)))
                    }
                }
                SettlingPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    if (page == 0) {
                        PlayerStageLayout(
                            portraitCover = true,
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
                            meta = {
                                val preview = if (state.paraIndex < 0) state.paragraphs.firstOrNull() else state.spokenText
                                PlayerMetaHeader(
                                    title = state.chapterTitle,
                                    subtitle = state.bookName,
                                    onOpenSubtitle = read,
                                    subtitleAction = R.string.narration_read,
                                    trailing = {
                                        PlayerGlassIconButton(
                                            icon = XmIcons.Outlined.MenuBook,
                                            contentDescription = stringResource(R.string.narration_read),
                                            onClick = read,
                                        )
                                    },
                                    showPreviewSlot = state.paragraphs.isNotEmpty() || !preview.isNullOrBlank(),
                                    previewLine = preview,
                                    onOpenPreview = { scope.launch { if (animated) pager.animateScrollToPage(1) else pager.scrollToPage(1) } },
                                    previewAction = R.string.narration_text,
                                    emphasis = emphasis,
                                )
                            },
                            controls = {
                                NarrationControls(state, now, settings.ttsSpeechRate, sleep, controller) { tool = it }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else PlayerPageFrame {
                        Column(Modifier.fillMaxSize().padding(horizontal = PlayerPagePadding)) {
                            NarrationText(state, controller, emphasis, Modifier.weight(1f))
                            NarrationTransport(now, controller, state)
                            Spacer(Modifier.height(PlayerBottomPadding))
                        }
                    }
                }
            }
        }
        val dismiss = { tool = null }
        when (tool) {
            null -> Unit
            NarrationTool.Contents -> NarrationQueue(controller, manager, dismiss)
            NarrationTool.Manager -> BookTtsManagerSheet(manager, controller, dismiss)
            NarrationTool.Speed -> PlayerSpeedSheet(
                speed = settings.ttsSpeechRate, scope = null, narration = true, onDismiss = dismiss,
                onSpeed = { rate ->
                    manager.updateReaderSettings { it.copy(ttsSpeechRate = rate) }
                    controller.applySettingsChanged(speedOnly = true)
                },
            )
            NarrationTool.Timer -> PlayerSleepSheet(
                timer = sleep, initialMinutes = timer.lastMinutes(),
                onMinutes = timer::start, onEpisodeEnd = timer::stopAtEpisodeEnd,
                onOff = timer::cancel, onDismiss = dismiss, onAddMinutes = { timer.extend(it) },
                endPreset = R.string.book_tts_sleep_chapter, endStatus = R.string.narration_chapter_end,
            )
            NarrationTool.Reading -> NarrationToolSheet(manager, { tool = NarrationTool.Purify }, dismiss)
            NarrationTool.Purify -> PurificationSheet(
                manager, controller.currentBook, controller.currentChapters.getOrNull(state.chapterIndex), state.processed,
            ) { tool = NarrationTool.Reading }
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
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlayerAction(XmIcons.Outlined.Tune, R.string.narration_options, { onTool(NarrationTool.Reading) })
            PlayerAction(XmIcons.Outlined.RecordVoiceOver, R.string.book_tts_manage_engines, { onTool(NarrationTool.Manager) })
            PlayerAction(XmIcons.Filled.Replay, R.string.player_go_to_start, controller::restartChapter, enabled = now.canSeek)
        }
        NarrationTransport(now, controller, state)
        if (state.phase == ReadAloudPhase.Error) {
            Text(stringResource(R.string.book_tts_error), color = MaterialTheme.colorScheme.error)
        }
        ListeningTools(
            hasQueue = state.totalChapters > 0, speed = speed, sleep = sleep,
            onOpenQueue = { onTool(NarrationTool.Contents) },
            onOpenSpeed = { onTool(NarrationTool.Speed) },
            onStop = controller::stop,
            onOpenSleep = { onTool(NarrationTool.Timer) },
            modifier = Modifier.padding(top = 18.dp),
            queueLabel = R.string.book_reader_toc, queueIcon = XmIcons.Outlined.Toc,
            speedLabelRes = R.string.book_tts_speed, endLabel = R.string.narration_chapter_short,
        )
    }
}

@Composable
private fun NarrationTransport(now: NowPlaying, controller: BookReadAloudController, state: ReadAloudState) {
    val scheme = MaterialTheme.colorScheme
    PlayerSeekBar(
        positionMs = now.positionMs, durationMs = now.durationMs, enabled = now.canSeek,
        trackId = now.item?.key, onSeek = controller::seekTo, modifier = Modifier.padding(top = 6.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val prevParaEnabled = state.totalUtterances > 0 && (now.previous != null || state.paraIndex >= 0)
        val prevParaLabel = stringResource(R.string.book_tts_prev_para)
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .pressable(onClick = controller::previousParagraph, enabled = prevParaEnabled, role = Role.Button, onClickLabel = prevParaLabel),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                XmIcons.Filled.KeyboardArrowUp,
                prevParaLabel,
                Modifier.size(28.dp),
                tint = if (prevParaEnabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.36f),
            )
        }
        PlayerSkipButton(false, now.previous != null, controller::previousChapter, R.string.book_reader_prev_chapter)
        PlayerPlayButton(now.phase, now.wantsToPlay, false, controller::togglePlayPause)
        PlayerSkipButton(true, now.next != null, controller::nextChapter, R.string.book_reader_next_chapter)
        val nextParaEnabled = state.totalUtterances > 0 && (now.next != null || state.paraIndex < state.paragraphs.lastIndex)
        val nextParaLabel = stringResource(R.string.book_tts_next_para)
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .pressable(onClick = controller::nextParagraph, enabled = nextParaEnabled, role = Role.Button, onClickLabel = nextParaLabel),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                XmIcons.Filled.KeyboardArrowDown,
                nextParaLabel,
                Modifier.size(28.dp),
                tint = if (nextParaEnabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.36f),
            )
        }
    }
}

@Composable
private fun NarrationText(state: ReadAloudState, controller: BookReadAloudController, emphasis: Color, modifier: Modifier) {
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
        LazyColumn(Modifier.fillMaxSize().softScrollEdges(list, overArtwork = true), state = list, contentPadding = PaddingValues(vertical = 24.dp)) {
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
                val motion = MaterialTheme.motionScheme
                val targetAlpha = if (current || state.paraIndex < 0) 1f else 0.62f
                val textAlpha by animateFloatAsState(
                    targetAlpha,
                    if (animated) motion.defaultEffectsSpec() else snap(),
                    label = "narrationAlpha",
                )
                val textScale by animateFloatAsState(
                    if (current) 1.02f else 1f,
                    if (animated) motion.defaultSpatialSpec() else snap(),
                    label = "narrationScale",
                )
                val textColor by animateColorAsState(
                    if (current) emphasis else MaterialTheme.colorScheme.onSurface,
                    if (animated) motion.defaultEffectsSpec() else snap(),
                    label = "narrationColor",
                )
                // Match ASR transcript typography (18sp / 30sp, uniform weight with subtle graphicsLayer scale).
                Text(
                    text = state.paragraphs[index],
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { selected = current }
                        .quietClickable {
                            controller.jumpToParagraph(index)
                            follow = true
                        }
                        .padding(vertical = 8.dp)
                        .graphicsLayer {
                            scaleX = textScale
                            scaleY = textScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            alpha = textAlpha
                        },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 18.sp,
                        lineHeight = 30.sp,
                    ),
                    color = textColor,
                )
            }
        }
        if (!follow) {
            TopGlassIconButton(
                icon = XmIcons.Outlined.MyLocation,
                contentDescription = stringResource(R.string.narration_locate),
                onClick = { follow = true },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
internal fun NarrationQueue(controller: BookReadAloudController, manager: BookManager, onDismiss: () -> Unit) {
    val settings by manager.readerSettings.collectAsStateWithLifecycle()
    val emphasis = settings.narrationEmphasis()
    val state by controller.state.collectAsStateWithLifecycle()
    val chapters = rememberDisplayChapters(manager, controller.currentBook, controller.currentChapters)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.chapterIndex)
    val scope = rememberCoroutineScope()
    QueuePanel(onDismiss, list, header = {
        SheetHeader(stringResource(R.string.book_reader_toc)) {
            IconButton(onClick = { scope.launch { list.scrollToItem(state.chapterIndex) } }) {
                Icon(XmIcons.Outlined.MyLocation, stringResource(R.string.player_queue_locate))
            }
        }
    }) {
        items(chapters.size) { index ->
            val chapter = chapters[index]
            val current = index == state.chapterIndex
            ListItem(
                modifier = Modifier
                    .fillMaxWidth()
                    .quietClickable(enabled = !chapter.isVolume) {
                        controller.jumpToChapter(index)
                        onDismiss()
                    }
                    .queueDivider(index < chapters.lastIndex)
                    .semantics { selected = current },
                leadingContent = {
                    QueueNumber(if (chapter.isVolume) null else (index + 1).toString(), current,
                        paused = !state.isSpeaking, emphasis = emphasis)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) {
                Text(chapter.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (current) emphasis else LocalContentColor.current,
                    fontWeight = if (current || chapter.isVolume) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}
