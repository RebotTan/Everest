@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookJson
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlin.math.abs

private val BookCoverPalettes = listOf(
    Color(0xFF4A6272) to Color(0xFF283842),
    Color(0xFF77564B) to Color(0xFF422D27),
    Color(0xFF4D644B) to Color(0xFF283626),
    Color(0xFF59506C) to Color(0xFF302A3E),
    Color(0xFF816346) to Color(0xFF4B3725),
    Color(0xFF465E73) to Color(0xFF243340),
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
        BookCoverPalettes[abs(title.hashCode()) % BookCoverPalettes.size]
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
        // Subtle vertical spine groove so fallback covers read like bound paperbacks.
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
                .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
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
                    color = Color.White.copy(alpha = 0.66f),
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
        SheetHeader(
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
                        modifier = Modifier.clickable(enabled = !switching && !isCurrent) { onSelect(item) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = {
                            Text(
                                text = item.originName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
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
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
