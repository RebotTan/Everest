@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.app.Activity
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.PageAnimMode
import io.github.marckuku.listentime.core.book.model.ReaderFontWeight
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.ReaderTheme
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ReaderPalette(
    val background: Color,
    val text: Color,
    val muted: Color,
    val chromeBackground: Color,
    val isDark: Boolean,
)

@Composable
internal fun resolveReaderPalette(theme: ReaderTheme): ReaderPalette {
    val sysDark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    return when (theme) {
        ReaderTheme.System -> ReaderPalette(
            background = scheme.surface,
            text = scheme.onSurface,
            muted = scheme.onSurfaceVariant,
            chromeBackground = scheme.surfaceContainerHigh,
            isDark = sysDark,
        )
        ReaderTheme.Paper -> ReaderPalette(
            background = Color(0xFFF8F4EC),
            text = Color(0xFF2B2620),
            muted = Color(0xFF7B7266),
            chromeBackground = Color(0xFFEFE9DD),
            isDark = false,
        )
        ReaderTheme.Warm -> ReaderPalette(
            background = Color(0xFFEEE2CA),
            text = Color(0xFF3A2E1E),
            muted = Color(0xFF7E6E56),
            chromeBackground = Color(0xFFE5D5B8),
            isDark = false,
        )
        ReaderTheme.Cream -> ReaderPalette(
            background = Color(0xFFF6F1D8),
            text = Color(0xFF352F21),
            muted = Color(0xFF7A735D),
            chromeBackground = Color(0xFFECE5C7),
            isDark = false,
        )
        ReaderTheme.Green -> ReaderPalette(
            background = Color(0xFFE1EFE3),
            text = Color(0xFF203324),
            muted = Color(0xFF5D7661),
            chromeBackground = Color(0xFFD4E6D7),
            isDark = false,
        )
        ReaderTheme.Mist -> ReaderPalette(
            background = Color(0xFFECEFF1),
            text = Color(0xFF242B30),
            muted = Color(0xFF667078),
            chromeBackground = Color(0xFFE0E5E9),
            isDark = false,
        )
        ReaderTheme.Dark -> ReaderPalette(
            background = Color(0xFF1C1D20),
            text = Color(0xFFC9CDD3),
            muted = Color(0xFF838993),
            chromeBackground = Color(0xFF26282D),
            isDark = true,
        )
        ReaderTheme.Amoled -> ReaderPalette(
            background = Color(0xFF000000),
            text = Color(0xFFA8AEB8),
            muted = Color(0xFF6B717C),
            chromeBackground = Color(0xFF141518),
            isDark = true,
        )
    }
}

private fun ReaderFontWeight.toComposeWeight(): FontWeight = when (this) {
    ReaderFontWeight.Light -> FontWeight.Light
    ReaderFontWeight.Normal -> FontWeight.Normal
    ReaderFontWeight.Medium -> FontWeight.Medium
    ReaderFontWeight.Bold -> FontWeight.Bold
}

private data class ReaderPageSlice(
    val showTitle: Boolean,
    val paragraphs: List<String>,
    val startCharOffset: Int,
)

/**
 * Full-screen immersive book reader supporting 5 page-turn modes (Cover / Slide / Fade / Scroll / None),
 * full typography & 4-side margin controls, independent brightness, volume-key turning, TOC and source switching.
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
    val palette = resolveReaderPalette(settings.theme)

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

    // Callbacks wired by the active reading surface so hardware volume keys can turn pages seamlessly.
    var volumeTurnNext by remember { mutableStateOf<(() -> Unit)?>(null) }
    var volumeTurnPrev by remember { mutableStateOf<(() -> Unit)?>(null) }

    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()

    // Live clock string for footer status bar.
    var clockText by remember { mutableStateOf(currentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = currentClock()
            delay(30_000L)
        }
    }

    // Keep screen on while enabled.
    DisposableEffect(view, settings.keepScreenOn) {
        val prev = view.keepScreenOn
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = prev }
    }

    // Independent screen brightness, restored cleanly on exit.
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

    // Match system bar contrast and optional immersive hiding.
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

    // Volume key page turning (API 28+ OnUnhandledKeyEventListener).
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

    // Load chapter directory on open or after source switch.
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

    // Load active chapter content.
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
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
                        onToggleChrome = { showChrome = !showChrome },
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
                        onToggleChrome = { showChrome = !showChrome },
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
                        Icon(XmIcons.Outlined.ArrowBack, contentDescription = null, tint = palette.text)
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
                    val next = if (palette.isDark) ReaderTheme.Paper else ReaderTheme.Dark
                    bookManager.updateReaderSettings { it.copy(theme = next) }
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
    onToggleChrome: () -> Unit,
    onBindVolumeKeys: (prev: () -> Unit, next: () -> Unit) -> Unit,
    onPageChanged: (Int) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bodyStyle = remember(
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.letterSpacingEm,
        settings.fontWeight,
        settings.justifyText,
        palette.text,
    ) {
        TextStyle(
            fontSize = settings.fontSizeSp.sp,
            lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
            letterSpacing = settings.letterSpacingEm.em,
            fontWeight = settings.fontWeight.toComposeWeight(),
            textAlign = if (settings.justifyText) TextAlign.Justify else TextAlign.Start,
            color = palette.text,
        )
    }
    val titleStyle = remember(settings.fontSizeSp, settings.titleSizeOffsetSp, settings.titleCenter, palette.text) {
        TextStyle(
            fontSize = (settings.fontSizeSp + settings.titleSizeOffsetSp).sp,
            lineHeight = ((settings.fontSizeSp + settings.titleSizeOffsetSp) * 1.38f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (settings.titleCenter) TextAlign.Center else TextAlign.Start,
            color = palette.text,
        )
    }

    val safeInsetsMod = if (settings.immersiveStatusBar) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    }

    BoxWithConstraints(modifier = safeInsetsMod) {
        val hPad = settings.horizontalPaddingDp.dp
        val topBarH = if (settings.showHeaderInfo) 26.dp else 0.dp
        val footerH = if (settings.showFooterInfo) 28.dp else 0.dp
        val topPad = settings.topPaddingDp.dp
        val bottomPad = settings.bottomPaddingDp.dp

        val availWidthPx = with(density) { (maxWidth - hPad * 2).toPx().roundToInt().coerceAtLeast(100) }
        val availHeightPx = with(density) {
            (maxHeight - topBarH - footerH - topPad - bottomPad).toPx().roundToInt().coerceAtLeast(120)
        }
        val paraGapPx = with(density) { settings.paragraphSpacingDp.dp.toPx().roundToInt() }

        val pages = remember(
            title,
            body,
            availWidthPx,
            availHeightPx,
            bodyStyle,
            titleStyle,
            paraGapPx,
            settings.paragraphIndent,
        ) {
            paginateChapter(
                measurer = measurer,
                title = title,
                body = body,
                indentSpaces = settings.paragraphIndent,
                titleStyle = titleStyle,
                bodyStyle = bodyStyle,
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

        fun turnPrev() {
            val cur = pagerState.currentPage
            if (cur > prevOffset) {
                scope.launch {
                    if (settings.pageAnim == PageAnimMode.None) pagerState.scrollToPage(cur - 1)
                    else pagerState.animateScrollToPage(cur - 1)
                }
            } else {
                onPrevChapter()
            }
        }

        fun turnNext() {
            val cur = pagerState.currentPage
            if (cur < prevOffset + pages.lastIndex) {
                scope.launch {
                    if (settings.pageAnim == PageAnimMode.None) pagerState.scrollToPage(cur + 1)
                    else pagerState.animateScrollToPage(cur + 1)
                }
            } else {
                onNextChapter()
            }
        }

        LaunchedEffect(pagerState, pages.size, prevOffset, settings.pageAnim) {
            onBindVolumeKeys(::turnPrev, ::turnNext)
        }

        LaunchedEffect(title, pages.size, startAtLastPage) {
            val dest = (targetRealPage + prevOffset).coerceIn(0, (totalPagerPages - 1).coerceAtLeast(0))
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

        val currentRealIdx = (pagerState.currentPage - prevOffset).coerceIn(0, pages.lastIndex)
        val overallPct = if (totalChapters <= 0) 0f else {
            val chFrac = (currentRealIdx + 1).toFloat() / pages.size.coerceAtLeast(1)
            ((chapterIndex + chFrac) / totalChapters * 100f).coerceIn(0f, 100f)
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(pagerState, pages.size, prevOffset, hasPrev, hasNext, settings.pageAnim) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat()
                        when {
                            offset.x < width * 0.30f -> turnPrev()
                            offset.x > width * 0.70f -> turnNext()
                            else -> onToggleChrome()
                        }
                    }
                },
        ) { pageIdx ->
            val pageOffset = (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
            // Apply Cover / Fade / Slide / None visual transforms cleanly per page.
            val pageModifier = when (settings.pageAnim) {
                PageAnimMode.Cover -> {
                    val isUnder = pageOffset < 0f
                    Modifier
                        .fillMaxSize()
                        .zIndex(if (isUnder) 0f else 1f)
                        .graphicsLayer {
                            if (isUnder) {
                                // Incoming next page stays pinned underneath while the top page slides away.
                                translationX = pageOffset * size.width
                                alpha = (1f + pageOffset * 0.12f).coerceIn(0.85f, 1f)
                            } else {
                                shadowElevation = if (pageOffset > 0.005f) 18f else 0f
                            }
                        }
                        .background(palette.background)
                }
                PageAnimMode.Fade -> {
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = pageOffset * size.width
                            alpha = (1f - abs(pageOffset)).coerceIn(0f, 1f)
                        }
                        .background(palette.background)
                }
                else -> Modifier.fillMaxSize().background(palette.background)
            }

            val isPrevSentinel = hasPrev && pageIdx == 0
            val isNextSentinel = hasNext && pageIdx == prevOffset + pages.size
            Box(pageModifier) {
                if (isPrevSentinel || isNextSentinel) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = palette.muted)
                    }
                } else {
                    val slice = pages[(pageIdx - prevOffset).coerceIn(0, pages.lastIndex)]
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = hPad,
                                end = hPad,
                                top = topBarH + topPad,
                                bottom = footerH + bottomPad,
                            ),
                    ) {
                        if (slice.showTitle) {
                            Text(
                                text = title,
                                style = titleStyle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 18.dp),
                            )
                        }
                        slice.paragraphs.forEachIndexed { idx, para ->
                            if (idx > 0) Spacer(Modifier.height(settings.paragraphSpacingDp.dp))
                            Text(text = para, style = bodyStyle, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        // Optional minimal header bar (chapter title)
        if (settings.showHeaderInfo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(topBarH)
                    .padding(horizontal = hPad),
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

        // Optional minimal footer bar (clock + page + overall %)
        if (settings.showFooterInfo) {
            ReaderStatusFooter(
                leftLabel = clockText,
                rightLabel = "${stringResource(R.string.book_reader_page_indicator, currentRealIdx + 1, pages.size)} · ${"%.1f%%".format(overallPct)}",
                color = palette.muted.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(footerH)
                    .padding(horizontal = hPad),
            )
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
    onToggleChrome: () -> Unit,
    onBindVolumeKeys: (prev: () -> Unit, next: () -> Unit) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val paragraphs = remember(body, settings.paragraphIndent) {
        formatParagraphs(body, settings.paragraphIndent)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(chapterIndex, title) { listState.scrollToItem(0) }

    LaunchedEffect(listState) {
        onBindVolumeKeys(
            {
                scope.launch {
                    val prevIdx = (listState.firstVisibleItemIndex - 2).coerceAtLeast(0)
                    listState.animateScrollToItem(prevIdx)
                }
            },
            {
                scope.launch {
                    val nextIdx = (listState.firstVisibleItemIndex + 2).coerceAtMost(paragraphs.size)
                    listState.animateScrollToItem(nextIdx)
                }
            },
        )
    }

    val bodyStyle = remember(
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.letterSpacingEm,
        settings.fontWeight,
        settings.justifyText,
        palette.text,
    ) {
        TextStyle(
            fontSize = settings.fontSizeSp.sp,
            lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
            letterSpacing = settings.letterSpacingEm.em,
            fontWeight = settings.fontWeight.toComposeWeight(),
            textAlign = if (settings.justifyText) TextAlign.Justify else TextAlign.Start,
            color = palette.text,
        )
    }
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
    val safeMod = if (settings.immersiveStatusBar) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    }

    Box(modifier = safeMod) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onToggleChrome() } },
            contentPadding = PaddingValues(
                start = hPad,
                end = hPad,
                top = settings.topPaddingDp.dp + if (settings.showHeaderInfo) 26.dp else 0.dp,
                bottom = settings.bottomPaddingDp.dp + if (settings.showFooterInfo) 36.dp else 16.dp,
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
                Text(text = paragraphs[idx], style = bodyStyle, modifier = Modifier.fillMaxWidth())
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
                    .height(26.dp)
                    .background(palette.background.copy(alpha = 0.92f))
                    .padding(horizontal = hPad),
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
            ReaderStatusFooter(
                leftLabel = clockText,
                rightLabel = "%.1f%%".format(chapterProgressPct),
                color = palette.muted.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(palette.background.copy(alpha = 0.92f))
                    .padding(horizontal = hPad),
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
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.chromeBackground,
                shadowElevation = 4.dp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                Text(
                    text = previewChapter.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        Surface(
            color = palette.chromeBackground.copy(alpha = 0.96f),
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
                        TextButton(
                            onClick = { onSelectChapter(chapterIndex - 1) },
                            enabled = chapterIndex > 0,
                        ) {
                            Text(stringResource(R.string.book_reader_prev_chapter), color = palette.text)
                        }
                        Slider(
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
                        TextButton(
                            onClick = { onSelectChapter(chapterIndex + 1) },
                            enabled = chapterIndex < chapters.lastIndex,
                        ) {
                            Text(stringResource(R.string.book_reader_next_chapter), color = palette.text)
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
                        label = stringResource(R.string.book_reader_theme),
                        color = palette.text,
                        onClick = onToggleQuickTheme,
                    )
                    ReaderBarAction(
                        icon = XmIcons.Outlined.Tune,
                        label = stringResource(R.string.book_reader_settings),
                        color = palette.text,
                        onClick = onOpenSettings,
                    )
                    ReaderBarAction(
                        icon = if (onShelf) XmIcons.Filled.LibraryAddCheck else XmIcons.Outlined.LibraryAdd,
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
private fun ReaderBarAction(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(22.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = color)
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
    val initialScroll = remember(displayList, currentIndex) {
        displayList.indexOfFirst { it.index == currentIndex }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialScroll - 3).coerceAtLeast(0))

    XmSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_detail_toc_title, chapters.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { reversed = !reversed }) {
                Icon(XmIcons.Outlined.SwapVert, contentDescription = null)
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            items(displayList, key = { "${it.index}:${it.url}" }) { ch ->
                val isCurrent = ch.index == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !ch.isVolume) { onSelect(ch.index) }
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ch.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.primary
                            ch.isVolume -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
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
    titleStyle: TextStyle,
    bodyStyle: TextStyle,
    widthPx: Int,
    heightPx: Int,
    paragraphGapPx: Int,
): List<ReaderPageSlice> {
    val constraints = Constraints(maxWidth = widthPx)
    val rawParagraphs = formatParagraphs(body, indentSpaces)
    if (rawParagraphs.isEmpty()) {
        return listOf(ReaderPageSlice(showTitle = true, paragraphs = emptyList(), startCharOffset = 0))
    }

    val titleHeight = measurer.measure(title, titleStyle, constraints = constraints).size.height +
        (paragraphGapPx * 2) + 22

    val pages = ArrayList<ReaderPageSlice>()
    var curParagraphs = ArrayList<String>()
    var curShowTitle = true
    var curHeight = titleHeight.coerceAtMost(heightPx / 2)
    var curPageStartOffset = 0
    var runningOffset = 0

    fun flushPage(nextStartOffset: Int) {
        if (curParagraphs.isNotEmpty() || curShowTitle) {
            pages.add(ReaderPageSlice(curShowTitle, curParagraphs, curPageStartOffset))
        }
        curParagraphs = ArrayList()
        curShowTitle = false
        curHeight = 0
        curPageStartOffset = nextStartOffset
    }

    for (para in rawParagraphs) {
        val layout = measurer.measure(para, bodyStyle, constraints = constraints)
        val lineCount = layout.lineCount
        var lineIdx = 0
        var paraStartInPage = true

        while (lineIdx < lineCount) {
            val gap = if (curParagraphs.isNotEmpty() && paraStartInPage) paragraphGapPx else 0
            val firstLineH = (layout.getLineBottom(lineIdx) - layout.getLineTop(lineIdx)).roundToInt()

            if (curHeight + gap + firstLineH > heightPx && (curParagraphs.isNotEmpty() || curShowTitle)) {
                val sliceStart = layout.getLineStart(lineIdx)
                flushPage(runningOffset + sliceStart)
                continue
            }

            val startLine = lineIdx
            var blockHeight = gap
            while (lineIdx < lineCount) {
                val lineH = (layout.getLineBottom(lineIdx) - layout.getLineTop(lineIdx)).roundToInt()
                if (curHeight + blockHeight + lineH > heightPx && lineIdx > startLine) break
                blockHeight += lineH
                lineIdx++
            }
            val startChar = layout.getLineStart(startLine)
            val endChar = layout.getLineEnd(lineIdx - 1, visibleEnd = true).coerceIn(startChar, para.length)
            val chunk = para.substring(startChar, endChar)
            if (chunk.isNotEmpty()) {
                curParagraphs.add(chunk)
                curHeight += blockHeight
                paraStartInPage = false
            }
            if (lineIdx < lineCount) {
                val nextChar = layout.getLineStart(lineIdx)
                flushPage(runningOffset + nextChar)
            }
        }
        runningOffset += para.length + 1
    }

    if (curParagraphs.isNotEmpty() || pages.isEmpty()) {
        pages.add(ReaderPageSlice(curShowTitle, curParagraphs, curPageStartOffset))
    }
    return pages
}
