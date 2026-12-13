@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.BookJson
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlin.math.roundToInt

private val BookCoverPalettes = listOf(
    Color(0xFF4A6272) to Color(0xFF283842),
    Color(0xFF77564B) to Color(0xFF422D27),
    Color(0xFF4D644B) to Color(0xFF283626),
    Color(0xFF59506C) to Color(0xFF302A3E),
    Color(0xFF816346) to Color(0xFF4B3725),
    Color(0xFF386F73) to Color(0xFF183E45),
)

/**
 * Editorial portrait book cover with soft elevation and refined typographic fallback when no cover image is available.
 */
@Composable
internal fun BookCover(
    title: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    elevation: Dp = 2.dp,
    author: String? = null,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val palette = remember(title) {
        BookCoverPalettes[title.hashCode().mod(BookCoverPalettes.size)]
    }
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)

    Box(
        modifier = modifier
            .then(
                if (elevation > 0.dp) {
                    Modifier.shadow(
                        elevation = elevation,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.22f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.first, palette.second)))
            .border(BorderStroke(0.5.dp, borderColor), shape),
    ) {
        // Fine arcs along the lower edge suggest the contours of a landscape.
        Box(Modifier.matchParentSize().drawBehind {
            val stroke = Stroke(width = 0.8.dp.toPx())
            repeat(7) { index ->
                drawCircle(
                    Color.White.copy(alpha = 0.13f),
                    radius = size.width * (0.68f + index * 0.055f),
                    center = Offset(size.width * 0.18f, size.height * 1.48f),
                    style = stroke,
                )
            }
        })
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(5.dp)
                .background(Color.Black.copy(alpha = 0.14f)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 5.dp)
                .fillMaxHeight()
                .width(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(lineHeight = 1.3.em),
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp),
                modifier = Modifier.weight(1f, fill = false),
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Serif,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (!author.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = author,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

internal fun encodeBookRoute(book: Book): String =
    BookJson.encodeToString(Book.serializer(), book.snapshot())

internal fun decodeBookRoute(raw: String): Book? =
    runCatching { BookJson.decodeFromString(Book.serializer(), raw) }.getOrNull()

/**
 * Reusable modal sheet for switching a book to another matching book source.
 * Persists the discovered source list per book until the user explicitly taps refresh.
 */
@Composable
internal fun BookSwitchSourceSheet(
    book: Book,
    bookManager: BookManager,
    switching: Boolean,
    initialOrigins: List<SearchBook> = emptyList(),
    onSelect: (SearchBook) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMerged = remember(book.bookUrl, book.name, book.author, initialOrigins) {
        val merged = LinkedHashMap<String, SearchBook>()
        bookManager.getSavedSwitchSources(book).forEach { merged["${it.origin}|${it.bookUrl}"] = it }
        initialOrigins.forEach { merged["${it.origin}|${it.bookUrl}"] = it }
        val list = merged.values.toList()
        if (initialOrigins.isNotEmpty() && list.isNotEmpty()) {
            bookManager.saveSwitchSources(book, list)
        }
        list
    }
    var candidates by remember(book.bookUrl, book.name, book.author) { mutableStateOf(initialMerged) }
    var searching by remember(book.bookUrl, book.name, book.author) { mutableStateOf(initialMerged.isEmpty()) }
    var refreshNonce by remember(book.bookUrl, book.name, book.author) { mutableIntStateOf(0) }

    LaunchedEffect(book.bookUrl, book.name, book.author, refreshNonce) {
        val isManualRefresh = refreshNonce > 0
        if (!isManualRefresh && candidates.isNotEmpty()) {
            searching = false
            return@LaunchedEffect
        }
        searching = true
        val previous = candidates
        val currentEntry = previous.firstOrNull { it.origin == book.origin && it.bookUrl == book.bookUrl }
        val fresh = LinkedHashMap<String, SearchBook>()
        try {
            runCatching {
                bookManager.findSwitchSources(book).collect { list ->
                    var changed = false
                    for (item in list) {
                        val key = "${item.origin}|${item.bookUrl}"
                        if (fresh.put(key, item) != item) changed = true
                    }
                    if (changed && fresh.isNotEmpty()) {
                        val snap = buildList(fresh.size + 1) {
                            addAll(fresh.values)
                            if (currentEntry != null && fresh.values.none { it.origin == book.origin && it.bookUrl == book.bookUrl }) {
                                add(currentEntry)
                            }
                        }
                        candidates = snap
                        // Persist incrementally as matches arrive so closing early never loses discovered sources.
                        bookManager.saveSwitchSources(book, snap)
                    }
                }
            }
        } finally {
            if (fresh.isNotEmpty()) {
                val finalList = buildList(fresh.size + 1) {
                    addAll(fresh.values)
                    if (currentEntry != null && fresh.values.none { it.origin == book.origin && it.bookUrl == book.bookUrl }) {
                        add(currentEntry)
                    }
                }
                candidates = finalList
                bookManager.saveSwitchSources(book, finalList)
            } else if (isManualRefresh && previous.isNotEmpty()) {
                // Keep existing saved list if a manual refresh returned nothing (e.g. temporary network issue).
                candidates = previous
            }
            searching = false
        }
    }

    XmSheet(onDismissRequest = onDismiss) {
        val supporting = if (candidates.isNotEmpty()) {
            "${book.name} · ${stringResource(R.string.book_search_source_count, candidates.size)}"
        } else {
            book.name
        }
        BookSheetHeader(
            title = stringResource(R.string.book_switch_source),
            supporting = supporting,
            action = {
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = !searching && !switching,
                ) {
                    Icon(
                        XmIcons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.book_switch_source_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
        if (searching || switching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
        if (!searching && candidates.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 44.dp, horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.book_switch_source_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(candidates, key = { "${it.origin}|${it.bookUrl}" }) { item ->
                    val isCurrent = item.origin == book.origin && item.bookUrl == book.bookUrl
                    val sub = item.latestChapterTitle?.takeIf { it.isNotBlank() }
                        ?: item.author.takeIf { it.isNotBlank() }
                    ListItem(
                        modifier = Modifier.padding(horizontal = 12.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .clickable(enabled = !switching && !isCurrent) { onSelect(item) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        supportingContent = sub?.let {
                            {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        trailingContent = {
                            when {
                                isCurrent -> Icon(
                                    XmIcons.Outlined.Check,
                                    contentDescription = stringResource(R.string.book_switch_source_current),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                switching -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else -> Icon(
                                    XmIcons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    ) {
                        Text(
                            text = item.originName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ChapterRow(
    chapter: BookChapter,
    current: Boolean,
    cached: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (current) colors.secondaryContainer else Color.Transparent)
            .clickable(enabled = !chapter.isVolume, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current) {
            Icon(XmIcons.Outlined.MenuBook, null, Modifier.size(20.dp), tint = colors.onSecondaryContainer)
        }
        Text(
            chapter.title,
            style = if (chapter.isVolume) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
            fontWeight = if (current || chapter.isVolume) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                current -> colors.onSecondaryContainer
                chapter.isVolume -> colors.primary
                else -> colors.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (cached && !chapter.isVolume) {
            Icon(
                XmIcons.Outlined.DownloadDone,
                contentDescription = stringResource(R.string.book_toc_cached),
                modifier = Modifier.size(16.dp),
                tint = if (current) colors.onSecondaryContainer.copy(alpha = 0.78f)
                else colors.primary.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
internal fun BookSheetHeader(
    title: String,
    supporting: String? = null,
    action: @Composable () -> Unit = {},
) {
    Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        SheetHeader(title, supporting, action)
    }
}

/** Shared live registry of book cover root bounds so reader open/close can animate from/to the cover. */
internal val LocalBookCoverRegistry = staticCompositionLocalOf<MutableMap<String, Rect>?> { null }

/**
 * Full-screen host for [BookReaderScreen] that animates the live reader directly out of the tapped
 * book cover with a 3D spine-hinged hardcover opening/closing transition, keeping the underlying
 * bookshelf/detail page untouched so there is zero layout jump, zero reflow, and zero double animation.
 */
@Composable
internal fun BookReaderOverlayHost(
    book: Book,
    fallbackRect: Rect?,
    coverRegistry: Map<String, Rect>,
    closing: Boolean,
    onClosed: () -> Unit,
    content: @Composable (openSettled: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
    // Lock the opening anchor so the book expands from its exact original shelf slot before any reordering.
    val openAnchor = remember(book.bookUrl, fallbackRect) {
        (fallbackRect ?: coverRegistry[book.bookUrl])?.takeIf { it.width > 1f && it.height > 1f }
    }
    val willAnimateOpen = openAnchor != null && animationsEnabled
    val progress = remember(book.bookUrl) {
        Animatable(if (willAnimateOpen) 0f else 1f)
    }
    var openSettled by remember(book.bookUrl) { mutableStateOf(!willAnimateOpen) }
    val readerSnackbar = remember { SnackbarHostState() }

    LaunchedEffect(book.bookUrl) {
        if (progress.value < 1f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
        }
        openSettled = true
    }

    LaunchedEffect(closing) {
        if (!closing) return@LaunchedEffect
        val closeAnchor = (coverRegistry[book.bookUrl] ?: openAnchor)?.takeIf { it.width > 1f && it.height > 1f }
        if (animationsEnabled && closeAnchor != null) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
            )
        }
        onClosed()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        // Opening uses the locked original shelf slot; closing follows the book's updated shelf slot.
        val anchor = (if (closing) coverRegistry[book.bookUrl] ?: openAnchor else openAnchor)
            ?.takeIf { it.width > 1f && it.height > 1f }
        val p = progress.value.coerceIn(0f, 1f)
        val animating = (p < 0.999f || closing) && anchor != null

        if (animating) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.34f * p)),
            )
        }

        val curLeft = if (animating) lerp(anchor.left, 0f, p) else 0f
        val curTop = if (animating) lerp(anchor.top, 0f, p) else 0f
        val curW = if (animating) lerp(anchor.width, fullW, p).coerceAtLeast(1f) else fullW
        val curH = if (animating) lerp(anchor.height, fullH, p).coerceAtLeast(1f) else fullH
        val sx = (curW / fullW).coerceIn(0.05f, 1f)
        val sy = (curH / fullH).coerceIn(0.05f, 1f)
        val curCorner = (8f * (1f - p)).dp

        // Always keep the live reader composable mounted at full screen size so pagination never reflows.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (animating) {
                        Modifier.graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = curLeft
                            translationY = curTop
                            scaleX = sx
                            scaleY = sy
                            clip = true
                            shape = RoundedCornerShape((curCorner.toPx() / sx.coerceAtLeast(0.15f)).coerceAtLeast(0f))
                            shadowElevation = 14.dp.toPx() * (1f - p * 0.65f)
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            CompositionLocalProvider(LocalAppSnackbar provides readerSnackbar) {
                content(openSettled)
            }
            if (animating) {
                // Soft inner spine crease shadow that lifts away as the cover opens.
                Box(
                    Modifier
                        .fillMaxHeight()
                        .width(32.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.24f * (1f - p)), Color.Transparent),
                            ),
                        ),
                )
                // Swallow stray taps while opening/closing.
                Box(Modifier.fillMaxSize().pointerInput(Unit) {})
            }
            SnackbarHost(
                hostState = readerSnackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(WindowInsets.safeDrawing.asPaddingValues()),
            )
        }

        // 3D hardcover hinged along the left spine edge: swings open on entry and shuts cleanly on exit.
        if (animating) {
            val coverAlpha = (1f - ((p - 0.66f) / 0.24f)).coerceIn(0f, 1f)
            if (coverAlpha > 0.01f) {
                val widthDp = with(density) { curW.toDp() }
                val heightDp = with(density) { curH.toDp() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                        .size(widthDp, heightDp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            rotationY = -112f * p
                            cameraDistance = 28f * density.density
                            alpha = coverAlpha
                        },
                ) {
                    BookCover(
                        title = book.name,
                        coverUrl = book.coverUrl,
                        author = book.author,
                        cornerRadius = curCorner,
                        elevation = 0.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Subtle dynamic cover darkening as it turns away from the light.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(curCorner))
                            .background(Color.Black.copy(alpha = 0.22f * p)),
                    )
                }
            }
        }
    }
}
