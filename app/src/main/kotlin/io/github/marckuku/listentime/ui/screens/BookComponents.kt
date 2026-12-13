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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    var candidates by remember(book.bookUrl) { mutableStateOf(initialOrigins) }
    var searching by remember(book.bookUrl) { mutableStateOf(true) }

    LaunchedEffect(book.bookUrl, book.name) {
        searching = true
        val merged = LinkedHashMap<String, SearchBook>()
        initialOrigins.forEach { merged["${it.origin}|${it.bookUrl}"] = it }
        runCatching {
            bookManager.findSwitchSources(book).collect { list ->
                list.forEach { merged["${it.origin}|${it.bookUrl}"] = it }
                candidates = merged.values.toList()
            }
        }
        searching = false
    }

    XmSheet(onDismissRequest = onDismiss) {
        BookSheetHeader(
            title = stringResource(R.string.book_switch_source),
            supporting = book.name,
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
internal fun ChapterRow(chapter: BookChapter, current: Boolean, onClick: () -> Unit) {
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
        )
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

internal data class BookOpenTransition(
    val book: Book,
    val fallbackRect: Rect,
    val opening: Boolean,
    val chapterIndex: Int = -1,
)

/**
 * 3D book-open / book-close overlay: expands from the tapped cover rect to full screen while swinging
 * the front cover open along its left spine hinge (and reverses smoothly when closing the reader).
 */
@Composable
internal fun BookOpenOverlay(
    transition: BookOpenTransition,
    palette: ReaderPalette,
    coverRegistry: Map<String, Rect>,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
    val progress = remember(transition) { Animatable(if (transition.opening) 0f else 1f) }

    LaunchedEffect(transition) {
        if (!animationsEnabled) {
            onFinished()
            return@LaunchedEffect
        }
        val target = if (transition.opening) 1f else 0f
        val duration = if (transition.opening) 460 else 420
        progress.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
        onFinished()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {},
    ) {
        val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val anchor = coverRegistry[transition.book.bookUrl] ?: transition.fallbackRect
        val p = progress.value.coerceIn(0f, 1f)

        val curLeft = lerp(anchor.left, 0f, p)
        val curTop = lerp(anchor.top, 0f, p)
        val curW = lerp(anchor.width, fullW, p).coerceAtLeast(1f)
        val curH = lerp(anchor.height, fullH, p).coerceAtLeast(1f)
        val curCorner = (8f * (1f - p)).dp

        val widthDp = with(density) { curW.toDp() }
        val heightDp = with(density) { curH.toDp() }
        val shape = RoundedCornerShape(curCorner)

        // Subtle scrim dimming the bookshelf behind the opening/closing book.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.30f * p)),
        )

        // Inner reader page expanding cleanly to full screen (exact paper color / background image).
        Box(
            modifier = Modifier
                .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                .size(widthDp, heightDp)
                .shadow(elevation = (12f * (1f - p * 0.65f)).dp, shape = shape)
                .clip(shape),
        ) {
            ReaderPageBackground(palette = palette, modifier = Modifier.fillMaxSize())
            // Spine crease shadow on the inner page that lifts smoothly as the cover swings open.
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(28.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.26f * (1f - p)), Color.Transparent),
                        ),
                    ),
            )
        }

        // 3D hardcover front cover hinged on the left spine edge, swinging open on entry and shut on exit.
        val coverAlpha = (1f - ((p - 0.68f) / 0.26f)).coerceIn(0f, 1f)
        if (coverAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                    .size(widthDp, heightDp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -98f * p
                        cameraDistance = 16f * density.density
                        alpha = coverAlpha
                    },
            ) {
                BookCover(
                    title = transition.book.name,
                    coverUrl = transition.book.coverUrl,
                    author = transition.book.author,
                    cornerRadius = curCorner,
                    elevation = 0.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
