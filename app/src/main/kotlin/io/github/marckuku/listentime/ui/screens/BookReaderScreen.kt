@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.app.Activity
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.DefaultReaderPresets
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReaderFontWeight
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.ReaderThemePreset
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ReaderPalette(
    val background: Color,
    val text: Color,
    val muted: Color,
    val chromeBackground: Color,
    val isDark: Boolean,
    val bgImagePath: String? = null,
    val bgDimAlpha: Float = 0.12f,
)

@Composable
internal fun resolveActivePalette(settings: ReaderSettings): ReaderPalette {
    val preset = settings.activePreset()
    if (preset != null) return paletteFromPreset(preset)
    val sysDark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    return ReaderPalette(
        background = scheme.surface,
        text = scheme.onSurface,
        muted = scheme.onSurfaceVariant,
        chromeBackground = scheme.surfaceContainerHigh,
        isDark = sysDark,
    )
}

internal fun paletteFromPreset(preset: ReaderThemePreset): ReaderPalette {
    val bg = Color(preset.bgColor)
    val text = Color(preset.textColor)
    val imagePath = preset.bgImagePath?.takeIf { File(it).exists() }
    val chrome = when {
        imagePath != null && preset.isDark -> Color(0xFF1F2126)
        imagePath != null -> Color(0xFFF6F5F2)
        preset.isDark -> lerp(bg, Color.White, 0.08f)
        else -> lerp(bg, Color.Black, 0.05f)
    }
    val muted = lerp(text, chrome, 0.38f)
    return ReaderPalette(
        background = bg,
        text = text,
        muted = muted,
        chromeBackground = chrome,
        isDark = preset.isDark,
        bgImagePath = imagePath,
        bgDimAlpha = preset.bgDimAlpha,
    )
}

internal fun ReaderFontWeight.toComposeWeight(): FontWeight = when (this) {
    ReaderFontWeight.Light -> FontWeight.Light
    ReaderFontWeight.Normal -> FontWeight.Normal
    ReaderFontWeight.Medium -> FontWeight.Medium
    ReaderFontWeight.Bold -> FontWeight.Bold
}

/**
 * One exact positioned line on a rendered page.
 * When [justify] is true, the Canvas renderer distributes remaining horizontal slack evenly across glyphs
 * so left and right margins are pixel-perfectly symmetrical for CJK prose.
 */
private data class RenderedLine(
    val text: String,
    val yPx: Float,
    val isTitle: Boolean,
    val justify: Boolean,
)

private data class ReaderPageSlice(
    val lines: List<RenderedLine>,
    val startCharOffset: Int,
)

/**
 * Full-screen edge-to-edge book reader:
 * - Cover / Slide / Fade / Scroll / None page-turn animations extending cleanly behind status & navigation bars
 * - Symmetrical CJK justified Canvas rendering with zero left/right margin imbalance
 * - Custom theme presets (text color, background color or image, save & reorder)
 * - Independent window brightness, volume-key page turning, TOC drawer & live source switching
 */
@Composable
fun BookReaderScreen(
    initialBook: Book,
    startChapterIndex: Int = -1,
    bookManager: BookManager,
    onBack: () -> Unit,
) {
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val shelfBooks by bookManager.shelf.collectAsStateWithLifecycle()
    val palette = resolveActivePalette(settings)

    var book by remember(initialBook.bookUrl) {
        mutableStateOf(bookManager.shelfStore.find(initialBook.bookUrl) ?: initialBook)
    }
    val onShelf = remember(shelfBooks, book.bookUrl) { shelfBooks.any { it.bookUrl == book.bookUrl } }

    var chapters by remember(book.bookUrl) { mutableStateOf<List<BookChapter>>(emptyList()) }
    var chapterIndex by remember(book.bookUrl) {
        mutableIntStateOf(
            if (startChapterIndex >= 0) startChapterIndex else book.durChapterIndex.coerceAtLeast(0),
        )
    }
    var targetCharPos by remember(book.bookUrl) {
        mutableIntStateOf(if (startChapterIndex >= 0 && startChapterIndex != book.durChapterIndex) 0 else book.durChapterPos)
    }
    var jumpToLastPage by remember { mutableStateOf(false) }

    var chapterText by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var showChrome by remember { mutableStateOf(false) }
    var showToc by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSwitchSource by remember { mutableStateOf(false) }
    var switchingSource by remember { mutableStateOf(false) }

    var volumeTurnNext by remember { mutableStateOf<(() -> Unit)?>(null) }
    var volumeTurnPrev by remember { mutableStateOf<(() -> Unit)?>(null) }

    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()

    var clockText by remember { mutableStateOf(currentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = currentClock()
            delay(30_000L)
        }
    }

    DisposableEffect(view, settings.keepScreenOn) {
        val prev = view.keepScreenOn
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = prev }
    }

    DisposableEffect(view, settings.followSystemBrightness, settings.brightness) {
        val window = (view.context as? Activity)?.window
        val orig = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = if (settings.followSystemBrightness) -1f else settings.brightness.coerceIn(0.02f, 1f)
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = orig
                window.attributes = lp
            }
        }
    }

    DisposableEffect(view, palette.isDark, systemDark, settings.immersiveStatusBar, showChrome) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !palette.isDark
        controller?.isAppearanceLightNavigationBars = !palette.isDark
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (settings.immersiveStatusBar && !showChrome) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.isAppearanceLightStatusBars = !systemDark
            controller?.isAppearanceLightNavigationBars = !systemDark
        }
    }

    val volEnabled by rememberUpdatedState(settings.volumeKeyTurnPage && !showChrome && !showSettings && !showToc)
    val latestNext by rememberUpdatedState(volumeTurnNext)
    val latestPrev by rememberUpdatedState(volumeTurnPrev)
    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val listener = View.OnUnhandledKeyEventListener { _, event ->
                if (!volEnabled) return@OnUnhandledKeyEventListener false
                when (event.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        if (event.action == KeyEvent.ACTION_DOWN) latestNext?.invoke()
                        true
                    }
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        if (event.action == KeyEvent.ACTION_DOWN) latestPrev?.invoke()
                        true
                    }
                    else -> false
                }
            }
            view.addOnUnhandledKeyEventListener(listener)
            onDispose { view.removeOnUnhandledKeyEventListener(listener) }
        } else {
            onDispose { }
        }
    }

    LaunchedEffect(book.bookUrl) {
        loading = true
        loadError = false
        val res = bookManager.loadChapters(book, forceRefresh = false)
        res.onSuccess { list ->
            chapters = list
            if (list.isNotEmpty()) {
                chapterIndex = chapterIndex.coerceIn(0, list.lastIndex)
            } else {
                loading = false
                loadError = true
            }
        }.onFailure {
            loading = false
            loadError = true
        }
    }

    LaunchedEffect(book.bookUrl, chapters.size, chapterIndex, reloadNonce) {
        val ch = chapters.getOrNull(chapterIndex) ?: return@LaunchedEffect
        loading = true
        loadError = false
        val force = reloadNonce > 0
        val res = bookManager.loadChapterContent(book, ch, chapters, forceRefresh = force)
        res.onSuccess { text ->
            chapterText = text
            loading = false
            bookManager.updateReadingProgress(
                bookUrl = book.bookUrl,
                chapterIndex = ch.index,
                chapterPos = targetCharPos,
                chapterTitle = ch.title,
                totalChapters = chapters.size,
            )
        }.onFailure {
            chapterText = null
            loading = false
            loadError = true
        }
    }

    fun goChapter(nextIdx: Int, endOfChapter: Boolean = false) {
        if (chapters.isEmpty()) return
        if (nextIdx < 0) {
            scope.launch { snackbar?.showSnackbar(resources.getString(R.string.book_reader_first_chapter)) }
            return
        }
        if (nextIdx > chapters.lastIndex) {
            scope.launch { snackbar?.showSnackbar(resources.getString(R.string.book_reader_last_chapter)) }
            return
        }
        jumpToLastPage = endOfChapter
        targetCharPos = 0
        reloadNonce = 0
        chapterIndex = nextIdx
    }

    val currentChapter = chapters.getOrNull(chapterIndex)
    val chapterTitle = currentChapter?.title ?: book.durChapterTitle ?: book.name
    val chapterProgressPct = if (chapters.isEmpty()) 0f else ((chapterIndex + 1).toFloat() / chapters.size) * 100f

    Box(modifier = Modifier.fillMaxSize()) {
        ReaderPageBackground(palette = palette, modifier = Modifier.fillMaxSize())

        when {
            loading && chapterText == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { showChrome = !showChrome } },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = palette.muted,
                        )
                        Text(
                            text = stringResource(R.string.book_reader_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    }
                }
            }

            loadError && chapterText == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { showChrome = !showChrome } },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.book_reader_load_failed),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onClick = { showSwitchSource = true }) {
                                Text(stringResource(R.string.book_switch_source))
                            }
                            Button(onClick = { reloadNonce++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            }

            chapterText != null -> {
                val text = chapterText!!
                if (settings.pageAnim == PageAnimMode.Scroll) {
                    ScrollChapterSurface(
                        title = chapterTitle,
                        body = text,
                        settings = settings,
                        palette = palette,
                        clockText = clockText,
                        chapterIndex = chapterIndex,
                        totalChapters = chapters.size,
                        chapterProgressPct = chapterProgressPct,
                        chromeVisible = showChrome,
                        onToggleChrome = { showChrome = !showChrome },
                        onDismissChrome = { showChrome = false },
                        onBindVolumeKeys = { prev, next ->
                            volumeTurnPrev = prev
                            volumeTurnNext = next
                        },
                        onPrevChapter = { goChapter(chapterIndex - 1, endOfChapter = false) },
                        onNextChapter = { goChapter(chapterIndex + 1, endOfChapter = false) },
                    )
                } else {
                    PagedChapterSurface(
                        title = chapterTitle,
                        body = text,
                        settings = settings,
                        palette = palette,
                        clockText = clockText,
                        chapterIndex = chapterIndex,
                        totalChapters = chapters.size,
                        initialCharPos = targetCharPos,
                        startAtLastPage = jumpToLastPage,
                        chromeVisible = showChrome,
                        onToggleChrome = { showChrome = !showChrome },
                        onDismissChrome = { showChrome = false },
                        onBindVolumeKeys = { prev, next ->
                            volumeTurnPrev = prev
                            volumeTurnNext = next
                        },
                        onPageChanged = { charOffset ->
                            targetCharPos = charOffset
                            jumpToLastPage = false
                            bookManager.updateReadingProgress(
                                bookUrl = book.bookUrl,
                                chapterIndex = chapterIndex,
                                chapterPos = charOffset,
                                chapterTitle = chapterTitle,
                                totalChapters = chapters.size,
                            )
                        },
                        onPrevChapter = { goChapter(chapterIndex - 1, endOfChapter = true) },
                        onNextChapter = { goChapter(chapterIndex + 1, endOfChapter = false) },
                    )
                }
            }
        }

        // Top overlay bar
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = showChrome,
            enter = slideInVertically(motion.fastSpatialSpec()) { -it } + fadeIn(motion.fastEffectsSpec()),
            exit = slideOutVertically(motion.fastSpatialSpec()) { -it } + fadeOut(motion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = palette.chromeBackground.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(XmIcons.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = palette.text)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = book.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = book.originName,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { showSwitchSource = true }) {
                        Icon(
                            XmIcons.Outlined.SwapHoriz,
                            contentDescription = stringResource(R.string.book_switch_source),
                            tint = palette.text,
                        )
                    }
                    IconButton(onClick = {
                        reloadNonce++
                        showChrome = false
                    }) {
                        Icon(
                            XmIcons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.action_retry),
                            tint = palette.text,
                        )
                    }
                }
            }
        }

        // Bottom overlay bar
        AnimatedVisibility(
            visible = showChrome,
            enter = slideInVertically(motion.fastSpatialSpec()) { it } + fadeIn(motion.fastEffectsSpec()),
            exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomBar(
                chapters = chapters,
                chapterIndex = chapterIndex,
                palette = palette,
                isDark = palette.isDark,
                onShelf = onShelf,
                onSelectChapter = { idx -> goChapter(idx, endOfChapter = false) },
                onOpenToc = {
                    showChrome = false
                    showToc = true
                },
                onToggleQuickTheme = {
                    bookManager.updateReaderSettings { cur ->
                        val presets = cur.resolvedPresets()
                        val target = if (palette.isDark) {
                            presets.firstOrNull { !it.isDark }
                        } else {
                            presets.firstOrNull { it.isDark }
                        }
                        cur.copy(activePresetId = target?.id ?: DefaultReaderPresets.SYSTEM_ID)
                    }
                },
                onOpenSettings = {
                    showChrome = false
                    showSettings = true
                },
                onToggleShelf = {
                    if (onShelf) {
                        bookManager.removeFromShelf(book.bookUrl)
                        scope.launch {
                            snackbar?.showSnackbar(resources.getString(R.string.book_detail_removed_shelf))
                        }
                    } else {
                        bookManager.addToShelf(
                            book.copy(
                                durChapterIndex = chapterIndex,
                                durChapterPos = targetCharPos,
                                durChapterTitle = chapterTitle,
                                durChapterTime = System.currentTimeMillis(),
                                totalChapterNum = maxOf(book.totalChapterNum, chapters.size),
                            ),
                        )
                        scope.launch {
                            snackbar?.showSnackbar(resources.getString(R.string.book_detail_added_shelf))
                        }
                    }
                },
            )
        }
    }

    if (showToc) {
        ReaderTocSheet(
            chapters = chapters,
            currentIndex = chapterIndex,
            onSelect = { idx ->
                showToc = false
                goChapter(idx, endOfChapter = false)
            },
            onDismiss = { showToc = false },
        )
    }

    if (showSettings) {
        BookReaderSettingsSheet(
            settings = settings,
            settingsStore = bookManager.readerSettingsStore,
            onUpdate = { transform -> bookManager.updateReaderSettings(transform) },
            onDismiss = { showSettings = false },
        )
    }

    if (showSwitchSource) {
        BookSwitchSourceSheet(
            book = book,
            bookManager = bookManager,
            switching = switchingSource,
            onSelect = { candidate ->
                switchingSource = true
                scope.launch {
                    val res = bookManager.switchSource(book, candidate, chapterTitle)
                    switchingSource = false
                    showSwitchSource = false
                    showChrome = false
                    res.onSuccess { (newBook, newChapters) ->
                        book = newBook
                        chapters = newChapters
                        chapterIndex = newBook.durChapterIndex.coerceIn(0, (newChapters.size - 1).coerceAtLeast(0))
                        targetCharPos = 0
                        jumpToLastPage = false
                        reloadNonce++
                        snackbar?.showSnackbar(resources.getString(R.string.book_switch_source_done, candidate.originName))
                    }.onFailure {
                        snackbar?.showSnackbar(resources.getString(R.string.book_switch_source_failed))
                    }
                }
            },
            onDismiss = { if (!switchingSource) showSwitchSource = false },
        )
    }
}

/** Renders the page background (solid color or user-chosen image with readability scrim) edge-to-edge. */
@Composable
internal fun ReaderPageBackground(
    palette: ReaderPalette,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(palette.background)) {
        val imgPath = palette.bgImagePath
        if (imgPath != null) {
            AsyncImage(
                model = File(imgPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (palette.bgDimAlpha > 0.005f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            (if (palette.isDark) Color.Black else palette.background)
                                .copy(alpha = palette.bgDimAlpha.coerceIn(0f, 0.85f)),
                        ),
                )
            }
        }
    }
}

@Composable
private fun PagedChapterSurface(
    title: String,
    body: String,
    settings: ReaderSettings,
    palette: ReaderPalette,
    clockText: String,
    chapterIndex: Int,
    totalChapters: Int,
    initialCharPos: Int,
    startAtLastPage: Boolean,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onDismissChrome: () -> Unit,
    onBindVolumeKeys: (prev: () -> Unit, next: () -> Unit) -> Unit,
    onPageChanged: (Int) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // Use TextUnit.Unspecified for lineHeight when measuring/drawing individual lines so Android's
    // StaticLayout first-line/middle-line trim asymmetry cannot cause uneven line gaps in 3+ line paragraphs.
    val bodyLineStyle = remember(
        settings.fontSizeSp,
        settings.letterSpacingEm,
        settings.fontWeight,
        palette.text,
    ) {
        TextStyle(
            fontSize = settings.fontSizeSp.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = settings.letterSpacingEm.em,
            fontWeight = settings.fontWeight.toComposeWeight(),
            color = palette.text,
        )
    }
    val titleLineStyle = remember(settings.fontSizeSp, settings.titleSizeOffsetSp, settings.titleCenter, palette.text) {
        TextStyle(
            fontSize = (settings.fontSizeSp + settings.titleSizeOffsetSp).sp,
            lineHeight = TextUnit.Unspecified,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (settings.titleCenter) TextAlign.Center else TextAlign.Start,
            color = palette.text,
        )
    }
    val targetLineStepPx = with(density) { (settings.fontSizeSp * settings.lineHeightMultiplier).sp.toPx() }
    val targetTitleStepPx = with(density) { ((settings.fontSizeSp + settings.titleSizeOffsetSp) * 1.38f).sp.toPx() }

    // Edge-to-edge full-screen container so Cover/Slide/Fade pages cover status bar & nav bar seamlessly,
    // while header text stays safely below camera cutouts even in immersive mode.
    val statusTopDp = with(density) {
        val cutoutTop = WindowInsets.displayCutout.getTop(this)
        val topPx = if (settings.immersiveStatusBar) cutoutTop else maxOf(WindowInsets.statusBars.getTop(this), cutoutTop)
        topPx.toDp()
    }
    val navBottomDp = with(density) {
        if (settings.immersiveStatusBar) 0.dp else WindowInsets.navigationBars.getBottom(this).toDp()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val hPad = settings.horizontalPaddingDp.dp
        val topBarH = if (settings.showHeaderInfo) 26.dp else 0.dp
        val footerH = if (settings.showFooterInfo) 26.dp else 0.dp
        val topPad = settings.topPaddingDp.dp
        val bottomPad = settings.bottomPaddingDp.dp

        val hPadPx = with(density) { hPad.toPx() }
        val availWidthPx = with(density) { (maxWidth - hPad * 2).toPx().roundToInt().coerceAtLeast(100) }
        val availHeightPx = with(density) {
            (maxHeight - statusTopDp - navBottomDp - topBarH - footerH - topPad - bottomPad)
                .toPx().roundToInt().coerceAtLeast(120)
        }
        val paraGapPx = with(density) { settings.paragraphSpacingDp.dp.toPx() }
        val contentTopPx = with(density) { (statusTopDp + topBarH + topPad).toPx() }

        val pages = remember(
            title,
            body,
            availWidthPx,
            availHeightPx,
            bodyLineStyle,
            titleLineStyle,
            targetLineStepPx,
            targetTitleStepPx,
            paraGapPx,
            settings.paragraphIndent,
            settings.justifyText,
        ) {
            paginateChapter(
                measurer = measurer,
                title = title,
                body = body,
                indentSpaces = settings.paragraphIndent,
                justify = settings.justifyText,
                titleStyle = titleLineStyle,
                bodyStyle = bodyLineStyle,
                titleLineStepPx = targetTitleStepPx,
                bodyLineStepPx = targetLineStepPx,
                widthPx = availWidthPx,
                heightPx = availHeightPx,
                paragraphGapPx = paraGapPx,
            )
        }

        val hasPrev = chapterIndex > 0
        val hasNext = totalChapters > 0 && chapterIndex < totalChapters - 1
        val prevOffset = if (hasPrev) 1 else 0
        val totalPagerPages = pages.size + prevOffset + (if (hasNext) 1 else 0)

        val targetRealPage = remember(pages, initialCharPos, startAtLastPage) {
            if (startAtLastPage) pages.lastIndex
            else pages.indexOfLast { it.startCharOffset <= initialCharPos }.coerceIn(0, pages.lastIndex)
        }

        val pagerState = rememberPagerState(
            initialPage = (targetRealPage + prevOffset).coerceIn(0, (totalPagerPages - 1).coerceAtLeast(0)),
            pageCount = { totalPagerPages.coerceAtLeast(1) },
        )

        // Track target page independently of settledPage so rapid consecutive taps advance page-by-page smoothly
        // without waiting for the previous page animation to finish or getting swallowed by HorizontalPager.
        var targetPage by remember(title, pages.size, prevOffset) { mutableIntStateOf(pagerState.currentPage) }
        var turnJob by remember { mutableStateOf<Job?>(null) }

        LaunchedEffect(pagerState.isScrollInProgress, pagerState.settledPage) {
            if (!pagerState.isScrollInProgress) {
                targetPage = pagerState.settledPage
            }
        }

        fun turnTo(next: Int) {
            val clamped = next.coerceIn(prevOffset, prevOffset + pages.lastIndex)
            targetPage = clamped
            turnJob?.cancel()
            turnJob = scope.launch {
                if (settings.pageAnim == PageAnimMode.None) {
                    pagerState.scrollToPage(clamped)
                } else {
                    pagerState.animateScrollToPage(
                        page = clamped,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    )
                }
            }
        }

        fun turnPrev() {
            val base = if (turnJob?.isActive == true) targetPage else pagerState.currentPage
            if (base > prevOffset) {
                turnTo(base - 1)
            } else {
                turnJob?.cancel()
                onPrevChapter()
            }
        }

        fun turnNext() {
            val base = if (turnJob?.isActive == true) targetPage else pagerState.currentPage
            if (base < prevOffset + pages.lastIndex) {
                turnTo(base + 1)
            } else {
                turnJob?.cancel()
                onNextChapter()
            }
        }

        val latestChromeVisible by rememberUpdatedState(chromeVisible)
        val latestTurnPrev by rememberUpdatedState(::turnPrev)
        val latestTurnNext by rememberUpdatedState(::turnNext)
        val latestToggleChrome by rememberUpdatedState(onToggleChrome)
        val latestDismissChrome by rememberUpdatedState(onDismissChrome)

        LaunchedEffect(pagerState, pages.size, prevOffset, settings.pageAnim) {
            onBindVolumeKeys({ latestTurnPrev() }, { latestTurnNext() })
        }

        LaunchedEffect(title, pages.size, startAtLastPage) {
            val dest = (targetRealPage + prevOffset).coerceIn(0, (totalPagerPages - 1).coerceAtLeast(0))
            targetPage = dest
            if (pagerState.currentPage != dest) pagerState.scrollToPage(dest)
        }

        LaunchedEffect(pagerState.settledPage, hasPrev, hasNext, pages.size) {
            val p = pagerState.settledPage
            when {
                hasPrev && p == 0 -> onPrevChapter()
                hasNext && p == prevOffset + pages.size -> onNextChapter()
                else -> {
                    val realIdx = (p - prevOffset).coerceIn(0, pages.lastIndex)
                    onPageChanged(pages[realIdx].startCharOffset)
                }
            }
        }

        val shadowWidthPx = with(density) { 20.dp.toPx() }

        // Observe taps in PointerEventPass.Initial so rapid clicks during a page-turn animation are never
        // eaten by HorizontalPager's internal scroll-stop interceptor, while real drags still swipe normally.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val firstEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = firstEvent.changes.firstOrNull { it.pressed && !it.previousPressed }
                            ?: return@awaitEachGesture
                        if (firstEvent.changes.size != 1) return@awaitEachGesture
                        val downId = down.id
                        val downPos = down.position
                        val downTime = System.currentTimeMillis()
                        var isTap = true
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.size > 1) {
                                isTap = false
                            }
                            val change = ev.changes.firstOrNull { it.id == downId } ?: break
                            if ((change.position - downPos).getDistance() > slop) {
                                isTap = false
                            }
                            if (!change.pressed) {
                                if (isTap && System.currentTimeMillis() - downTime < 320L) {
                                    if (latestChromeVisible) {
                                        latestDismissChrome()
                                    } else {
                                        val width = size.width.toFloat()
                                        when {
                                            downPos.x < width * 0.34f -> latestTurnPrev()
                                            downPos.x > width * 0.66f -> latestTurnNext()
                                            else -> latestToggleChrome()
                                        }
                                    }
                                }
                                break
                            }
                        }
                    }
                },
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { pageIdx ->
                val pageOffset = (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                val isPrevSentinel = hasPrev && pageIdx == 0
                val isNextSentinel = hasNext && pageIdx == prevOffset + pages.size
                val realIdx = (pageIdx - prevOffset).coerceIn(0, pages.lastIndex)

                val pageModifier = when (settings.pageAnim) {
                    PageAnimMode.Cover -> {
                        val isUnder = pageOffset < 0f
                        Modifier
                            .fillMaxSize()
                            .zIndex(if (isUnder) 0f else 1f)
                            .graphicsLayer {
                                clip = false
                                if (isUnder) {
                                    // Incoming page stays anchored underneath edge-to-edge.
                                    translationX = pageOffset * size.width
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                // Subtle right-edge page cast shadow ONLY along the vertical page fold — never at top/bottom!
                                if (!isUnder && pageOffset > 0.002f && pageOffset < 0.998f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent),
                                            startX = size.width,
                                            endX = size.width + shadowWidthPx,
                                        ),
                                        topLeft = Offset(size.width, 0f),
                                        size = Size(shadowWidthPx, size.height),
                                    )
                                } else if (isUnder && pageOffset < -0.002f) {
                                    // Gentle depth dimming on the page underneath that lifts smoothly as top page moves away.
                                    val dim = (abs(pageOffset) * 0.14f).coerceIn(0f, 0.14f)
                                    drawRect(color = Color.Black.copy(alpha = dim))
                                }
                            }
                    }
                    PageAnimMode.Fade -> {
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = pageOffset * size.width
                                alpha = (1f - abs(pageOffset)).coerceIn(0f, 1f)
                            }
                    }
                    else -> Modifier.fillMaxSize()
                }

                Box(pageModifier) {
                    // Full-bleed edge-to-edge paper/image background on every individual page (covers status & nav bars!)
                    ReaderPageBackground(palette = palette, modifier = Modifier.fillMaxSize())

                    if (isPrevSentinel || isNextSentinel) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = palette.muted)
                        }
                    } else {
                        val slice = pages[realIdx]
                        // Pixel-symmetrical Canvas text renderer for true CJK full justification
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            for (line in slice.lines) {
                                val y = contentTopPx + line.yPx
                                if (line.isTitle) {
                                    val layout = measurer.measure(
                                        text = line.text,
                                        style = titleLineStyle,
                                        constraints = Constraints(maxWidth = availWidthPx),
                                    )
                                    val x = if (settings.titleCenter) {
                                        hPadPx + ((availWidthPx - layout.size.width).coerceAtLeast(0) / 2f)
                                    } else {
                                        hPadPx
                                    }
                                    drawText(layout, topLeft = Offset(x, y))
                                } else if (line.justify) {
                                    drawJustifiedLine(
                                        measurer = measurer,
                                        text = line.text,
                                        style = bodyLineStyle,
                                        startX = hPadPx,
                                        y = y,
                                        targetWidthPx = availWidthPx.toFloat(),
                                    )
                                } else {
                                    val layout = measurer.measure(text = line.text, style = bodyLineStyle)
                                    drawText(layout, topLeft = Offset(hPadPx, y))
                                }
                            }
                        }

                        // Per-page header & footer move naturally with the page during Cover/Slide turns!
                        if (settings.showHeaderInfo) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .fillMaxWidth()
                                    .padding(top = statusTopDp, start = hPad, end = hPad)
                                    .height(topBarH),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.muted.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (settings.showFooterInfo) {
                            val pagePct = formatReadingProgress(chapterIndex, realIdx, pages.size, totalChapters)
                            ReaderStatusFooter(
                                leftLabel = clockText,
                                rightLabel = "${stringResource(R.string.book_reader_page_indicator, realIdx + 1, pages.size)} · $pagePct",
                                color = palette.muted.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(bottom = navBottomDp, start = hPad, end = hPad)
                                    .height(footerH),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollChapterSurface(
    title: String,
    body: String,
    settings: ReaderSettings,
    palette: ReaderPalette,
    clockText: String,
    chapterIndex: Int,
    totalChapters: Int,
    chapterProgressPct: Float,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onDismissChrome: () -> Unit,
    onBindVolumeKeys: (prev: () -> Unit, next: () -> Unit) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val paragraphs = remember(body, settings.paragraphIndent) {
        formatParagraphs(body, settings.paragraphIndent)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    LaunchedEffect(chapterIndex, title) { listState.scrollToItem(0) }

    val bodyLineStyle = remember(
        settings.fontSizeSp,
        settings.letterSpacingEm,
        settings.fontWeight,
        palette.text,
    ) {
        TextStyle(
            fontSize = settings.fontSizeSp.sp,
            lineHeight = TextUnit.Unspecified,
            letterSpacing = settings.letterSpacingEm.em,
            fontWeight = settings.fontWeight.toComposeWeight(),
            color = palette.text,
        )
    }
    val targetLineStepPx = with(density) { (settings.fontSizeSp * settings.lineHeightMultiplier).sp.toPx() }
    val titleStyle = remember(settings.fontSizeSp, settings.titleSizeOffsetSp, settings.titleCenter, palette.text) {
        TextStyle(
            fontSize = (settings.fontSizeSp + settings.titleSizeOffsetSp).sp,
            lineHeight = ((settings.fontSizeSp + settings.titleSizeOffsetSp) * 1.38f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (settings.titleCenter) TextAlign.Center else TextAlign.Start,
            color = palette.text,
        )
    }
    val hPad = settings.horizontalPaddingDp.dp
    val statusTopDp = with(density) {
        val cutoutTop = WindowInsets.displayCutout.getTop(this)
        val topPx = if (settings.immersiveStatusBar) cutoutTop else maxOf(WindowInsets.statusBars.getTop(this), cutoutTop)
        topPx.toDp()
    }
    val navBottomDp = with(density) {
        if (settings.immersiveStatusBar) 0.dp else WindowInsets.navigationBars.getBottom(this).toDp()
    }
    val measurer = rememberTextMeasurer()
    val latestChromeVisible by rememberUpdatedState(chromeVisible)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availWidthPx = with(density) { (maxWidth - hPad * 2).toPx().roundToInt().coerceAtLeast(100) }
        val scrollStepPx = with(density) { maxHeight.toPx() * 0.80f }

        LaunchedEffect(listState, scrollStepPx) {
            onBindVolumeKeys(
                { scope.launch { listState.animateScrollBy(-scrollStepPx) } },
                { scope.launch { listState.animateScrollBy(scrollStepPx) } },
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(scrollStepPx) {
                    detectTapGestures { offset ->
                        if (latestChromeVisible) {
                            onDismissChrome()
                        } else {
                            val h = size.height.toFloat()
                            when {
                                offset.y < h * 0.30f -> scope.launch { listState.animateScrollBy(-scrollStepPx) }
                                offset.y > h * 0.70f -> scope.launch { listState.animateScrollBy(scrollStepPx) }
                                else -> onToggleChrome()
                            }
                        }
                    }
                },
            contentPadding = PaddingValues(
                start = hPad,
                end = hPad,
                top = statusTopDp + settings.topPaddingDp.dp + if (settings.showHeaderInfo) 26.dp else 0.dp,
                bottom = navBottomDp + settings.bottomPaddingDp.dp + if (settings.showFooterInfo) 32.dp else 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(settings.paragraphSpacingDp.dp),
        ) {
            item(key = "title") {
                Text(
                    text = title,
                    style = titleStyle,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            items(paragraphs.size, key = { it }) { idx ->
                UniformParagraphCanvas(
                    text = paragraphs[idx],
                    style = bodyLineStyle,
                    targetLineStepPx = targetLineStepPx,
                    justify = settings.justifyText,
                    measurer = measurer,
                    widthPx = availWidthPx,
                )
            }
            item(key = "nav") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilledTonalButton(
                        onClick = onPrevChapter,
                        enabled = chapterIndex > 0,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.book_reader_prev_chapter))
                    }
                    Button(
                        onClick = onNextChapter,
                        enabled = totalChapters > 0 && chapterIndex < totalChapters - 1,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.book_reader_next_chapter))
                    }
                }
            }
        }

        if (settings.showHeaderInfo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(palette.background.copy(alpha = if (palette.bgImagePath != null) 0f else 0.9f))
                    .padding(top = statusTopDp, start = hPad, end = hPad)
                    .height(26.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (settings.showFooterInfo) {
            val pctText = if (chapterProgressPct > 0f && chapterProgressPct < 0.1f) "0.1%"
            else String.format(Locale.US, "%.1f%%", chapterProgressPct)
            ReaderStatusFooter(
                leftLabel = clockText,
                rightLabel = pctText,
                color = palette.muted.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(palette.background.copy(alpha = if (palette.bgImagePath != null) 0f else 0.9f))
                    .padding(bottom = navBottomDp, start = hPad, end = hPad)
                    .height(26.dp),
            )
        }
    }
}

@Composable
private fun ReaderStatusFooter(
    leftLabel: String,
    rightLabel: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = leftLabel,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = rightLabel,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun ReaderBottomBar(
    chapters: List<BookChapter>,
    chapterIndex: Int,
    palette: ReaderPalette,
    isDark: Boolean,
    onShelf: Boolean,
    onSelectChapter: (Int) -> Unit,
    onOpenToc: () -> Unit,
    onToggleQuickTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleShelf: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var sliderPos by remember(chapterIndex) { mutableFloatStateOf(chapterIndex.toFloat()) }
    val previewChapter = chapters.getOrNull(sliderPos.roundToInt().coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (dragging && previewChapter != null) {
            val previewNum = sliderPos.roundToInt().coerceIn(0, chapters.lastIndex) + 1
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.chromeBackground,
                shadowElevation = 4.dp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = previewChapter.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.book_reader_page_indicator, previewNum, chapters.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.muted,
                    )
                }
            }
        }
        Surface(
            color = palette.chromeBackground.copy(alpha = 0.96f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (chapters.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onSelectChapter(chapterIndex - 1) },
                            enabled = chapterIndex > 0,
                        ) {
                            Icon(XmIcons.Filled.SkipPrevious, stringResource(R.string.book_reader_prev_chapter),
                                tint = palette.text.copy(alpha = if (chapterIndex > 0) 1f else 0.36f))
                        }
                        ReaderSlider(
                            label = stringResource(R.string.book_reader_toc),
                            tint = palette.text,
                            value = sliderPos.coerceIn(0f, chapters.lastIndex.toFloat()),
                            onValueChange = {
                                dragging = true
                                sliderPos = it
                            },
                            onValueChangeFinished = {
                                dragging = false
                                onSelectChapter(sliderPos.roundToInt())
                            },
                            valueRange = 0f..chapters.lastIndex.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onSelectChapter(chapterIndex + 1) },
                            enabled = chapterIndex < chapters.lastIndex,
                        ) {
                            Icon(XmIcons.Filled.SkipNext, stringResource(R.string.book_reader_next_chapter),
                                tint = palette.text.copy(alpha = if (chapterIndex < chapters.lastIndex) 1f else 0.36f))
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                ) {
                    ReaderBarAction(
                        icon = XmIcons.Outlined.Toc,
                        label = stringResource(R.string.book_reader_toc),
                        color = palette.text,
                        onClick = onOpenToc,
                    )
                    ReaderBarAction(
                        icon = if (isDark) XmIcons.Outlined.LightMode else XmIcons.Outlined.DarkMode,
                        label = stringResource(if (isDark) R.string.book_reader_day else R.string.book_reader_night),
                        color = palette.text,
                        onClick = onToggleQuickTheme,
                    )
                    ReaderBarAction(
                        icon = XmIcons.Outlined.TextFields,
                        label = stringResource(R.string.book_reader_settings),
                        color = palette.text,
                        onClick = onOpenSettings,
                    )
                    ReaderBarAction(
                        icon = if (onShelf) XmIcons.Filled.BookmarkAdded else XmIcons.Outlined.BookmarkAdd,
                        label = stringResource(
                            if (onShelf) R.string.book_detail_in_shelf else R.string.book_detail_add_shelf,
                        ),
                        color = palette.text,
                        onClick = onToggleShelf,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.ReaderBarAction(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ReaderTocSheet(
    chapters: List<BookChapter>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var reversed by remember { mutableStateOf(false) }
    val displayList = remember(chapters, reversed) {
        if (reversed) chapters.asReversed() else chapters
    }
    val currentPos = remember(displayList, currentIndex) {
        displayList.indexOfFirst { it.index == currentIndex }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentPos - 3).coerceAtLeast(0))
    val scope = rememberCoroutineScope()

    LaunchedEffect(reversed) {
        listState.scrollToItem((currentPos - 3).coerceAtLeast(0))
    }

    XmSheet(onDismissRequest = onDismiss) {
        BookSheetHeader(
            title = stringResource(R.string.book_detail_toc_title, chapters.size),
            action = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        scope.launch { listState.animateScrollToItem((currentPos - 3).coerceAtLeast(0)) }
                    }) {
                        Icon(
                            XmIcons.Outlined.MenuBook,
                            contentDescription = stringResource(R.string.book_toc_locate_current),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { reversed = !reversed }) {
                        Icon(
                            XmIcons.Outlined.SwapVert,
                            contentDescription = stringResource(R.string.book_toc_reverse),
                            tint = if (reversed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            items(displayList, key = { "${it.index}:${it.url}" }) { ch ->
                ChapterRow(ch, current = ch.index == currentIndex) { onSelect(ch.index) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Draws one CJK/mixed line with true symmetrical full justification from [startX] to [startX] + [targetWidthPx].
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawJustifiedLine(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    startX: Float,
    y: Float,
    targetWidthPx: Float,
) {
    val units = splitJustifyUnits(text)
    if (units.size < 2) {
        drawText(measurer.measure(text, style), topLeft = Offset(startX, y))
        return
    }
    val layouts = units.map { measurer.measure(it, style) }
    val totalAdvance = layouts.sumOf { it.getLineRight(0).toDouble() }.toFloat()
    val slack = targetWidthPx - totalAdvance
    // If line doesn't need stretching or is too short to stretch naturally, render cleanly without wide gaps.
    if (slack <= 0.5f || totalAdvance < targetWidthPx * 0.58f) {
        drawText(measurer.measure(text, style), topLeft = Offset(startX, y))
        return
    }
    val gap = slack / (units.size - 1)
    var curX = startX
    for (i in layouts.indices) {
        drawText(layouts[i], topLeft = Offset(curX, y))
        curX += layouts[i].getLineRight(0) + gap
    }
}

/** Groups consecutive ASCII word characters together while keeping each CJK character/punctuation individual. */
private fun splitJustifyUnits(line: String): List<String> {
    val out = ArrayList<String>(line.length)
    var i = 0
    while (i < line.length) {
        val c = line[i]
        if (c.code in 0x21..0x7E && (c.isLetterOrDigit() || c == '\'' || c == '-')) {
            val start = i
            while (i < line.length && line[i].code in 0x21..0x7E && (line[i].isLetterOrDigit() || line[i] == '\'' || line[i] == '-')) {
                i++
            }
            out.add(line.substring(start, i))
        } else {
            out.add(c.toString())
            i++
        }
    }
    return out
}

private fun formatReadingProgress(chapterIndex: Int, pageIdx: Int, pageCount: Int, totalChapters: Int): String {
    if (totalChapters <= 0) return "0.0%"
    val chFrac = (pageIdx + 1).toFloat() / pageCount.coerceAtLeast(1)
    val pct = ((chapterIndex + chFrac) / totalChapters * 100f).coerceIn(0f, 100f)
    return if (pct > 0f && pct < 0.1f) "0.1%" else String.format(Locale.US, "%.1f%%", pct)
}

private fun formatParagraphs(body: String, indentSpaces: Int): List<String> {
    val prefix = "\u3000".repeat(indentSpaces.coerceIn(0, 2))
    return body.split('\n')
        .map { it.trim { ch -> ch <= ' ' || ch == '\u3000' } }
        .filter { it.isNotEmpty() }
        .map { prefix + it }
}

private fun currentClock(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun paginateChapter(
    measurer: TextMeasurer,
    title: String,
    body: String,
    indentSpaces: Int,
    justify: Boolean,
    titleStyle: TextStyle,
    bodyStyle: TextStyle,
    titleLineStepPx: Float,
    bodyLineStepPx: Float,
    widthPx: Int,
    heightPx: Int,
    paragraphGapPx: Float,
): List<ReaderPageSlice> {
    val constraints = Constraints(maxWidth = widthPx)
    val rawParagraphs = formatParagraphs(body, indentSpaces)
    val pages = ArrayList<ReaderPageSlice>()
    var curLines = ArrayList<RenderedLine>()
    var curY = 0f
    var curPageStartOffset = 0

    // Measure single-line natural glyph height once so every line step is pixel-identical regardless of paragraph length.
    val sampleGlyph = "Ag" // ui-text: data
    val singleTitleH = measurer.measure(sampleGlyph, titleStyle).size.height.toFloat()
    val singleBodyH = measurer.measure(sampleGlyph, bodyStyle).size.height.toFloat()
    val titleStep = maxOf(singleTitleH, titleLineStepPx)
    val bodyStep = maxOf(singleBodyH, bodyLineStepPx)

    // Measure and place chapter title at the top of page 0.
    val titleLayout = measurer.measure(title, titleStyle, constraints = constraints)
    for (ti in 0 until titleLayout.lineCount) {
        val s = titleLayout.getLineStart(ti)
        val e = titleLayout.getLineEnd(ti, visibleEnd = true).coerceIn(s, title.length)
        val lineText = title.substring(s, e)
        curLines.add(RenderedLine(lineText, curY, isTitle = true, justify = false))
        curY += titleStep
    }
    curY += paragraphGapPx + 12f

    if (rawParagraphs.isEmpty()) {
        return listOf(ReaderPageSlice(curLines, 0))
    }

    fun flushPage(nextStartOffset: Int) {
        if (curLines.isNotEmpty()) {
            pages.add(ReaderPageSlice(curLines, curPageStartOffset))
        }
        curLines = ArrayList()
        curY = 0f
        curPageStartOffset = nextStartOffset
    }

    var runningOffset = 0
    for (para in rawParagraphs) {
        val layout = measurer.measure(para, bodyStyle, constraints = constraints)
        val lineCount = layout.lineCount
        for (lineIdx in 0 until lineCount) {
            val isFirstLineOfPara = lineIdx == 0
            val isLastLineOfPara = lineIdx == lineCount - 1
            val gapBefore = if (isFirstLineOfPara && curLines.isNotEmpty() && !curLines.last().isTitle) {
                paragraphGapPx
            } else {
                0f
            }

            if (curY + gapBefore + singleBodyH > heightPx && curLines.isNotEmpty()) {
                val sliceStart = layout.getLineStart(lineIdx)
                flushPage(runningOffset + sliceStart)
            } else {
                curY += gapBefore
            }

            val s = layout.getLineStart(lineIdx)
            val e = layout.getLineEnd(lineIdx, visibleEnd = true).coerceIn(s, para.length)
            val lineText = para.substring(s, e)
            if (lineText.isNotEmpty()) {
                curLines.add(
                    RenderedLine(
                        text = lineText,
                        yPx = curY,
                        isTitle = false,
                        justify = justify && !isLastLineOfPara,
                    ),
                )
            }
            curY += bodyStep
        }
        runningOffset += para.length + 1
    }

    if (curLines.isNotEmpty() || pages.isEmpty()) {
        pages.add(ReaderPageSlice(curLines, curPageStartOffset))
    }
    return pages
}

@Composable
private fun UniformParagraphCanvas(
    text: String,
    style: TextStyle,
    targetLineStepPx: Float,
    justify: Boolean,
    measurer: TextMeasurer,
    widthPx: Int,
) {
    val density = LocalDensity.current
    val layout = remember(text, style, widthPx) {
        measurer.measure(
            text = text,
            style = style,
            constraints = Constraints(maxWidth = widthPx),
        )
    }
    val singleLineH = remember(style) {
        measurer.measure("Ag", style).size.height.toFloat() // ui-text: data
    }
    val lineStep = maxOf(singleLineH, targetLineStepPx)
    val totalHeightPx = (layout.lineCount * lineStep).coerceAtLeast(singleLineH)
    val heightDp = with(density) { totalHeightPx.toDp() }
    Canvas(modifier = Modifier.fillMaxWidth().height(heightDp)) {
        val count = layout.lineCount
        for (i in 0 until count) {
            val s = layout.getLineStart(i)
            val e = layout.getLineEnd(i, visibleEnd = true).coerceIn(s, text.length)
            val lineText = text.substring(s, e)
            val y = i * lineStep
            if (justify && i < count - 1) {
                drawJustifiedLine(
                    measurer = measurer,
                    text = lineText,
                    style = style,
                    startX = 0f,
                    y = y,
                    targetWidthPx = widthPx.toFloat(),
                )
            } else {
                val measured = measurer.measure(text = lineText, style = style)
                drawText(measured, topLeft = Offset(0f, y))
            }
        }
    }
}
