package io.github.marckuku.listentime.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.ui.components.pressable
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BookCoverSheet(book: Book, manager: BookManager, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasSources = remember(manager) { manager.sourceStore.enabledTextSources().isNotEmpty() }
    var candidates by remember { mutableStateOf(emptyList<SearchBook>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(book.bookUrl, refresh) {
        searching = true
        try {
            manager.coverOptions(book, refresh > 0).collect { candidates = it }
        } finally {
            searching = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        failed = false
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val request = ImageRequest.Builder(context).data(uri).size(1200, 1600).allowHardware(false).build()
                    val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching false
                    ensureActive()
                    manager.shelfStore.importCover(book.bookUrl, result.image.toBitmap())
                }.getOrDefault(false)
            }
            importing = false
            if (saved) onDismiss() else failed = true
        }
    }

    BookPanelSheet(onDismiss = onDismiss, scrollable = true) {
        BookSheetHeader(stringResource(R.string.book_cover_change), book.name) {
            if (hasSources) {
                IconButton(onClick = { refresh++ }, enabled = !searching && !importing) {
                    Icon(XmIcons.Outlined.Refresh, stringResource(R.string.book_cover_search))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCover(book.name, book.displayCoverUrl, Modifier.size(78.dp, 104.dp), author = book.author)
            Column(Modifier.weight(1f)) {
                FilledTonalButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !importing) {
                    Text(stringResource(R.string.book_cover_pick))
                }
                if (book.customCoverUrl != null) {
                    TextButton(onClick = {
                        manager.shelfStore.setCover(book.bookUrl, null)
                        onDismiss()
                    }, enabled = !importing) { Text(stringResource(R.string.book_cover_reset)) }
                }
            }
        }
        if (failed) Text(stringResource(R.string.book_cover_error), color = MaterialTheme.colorScheme.error)
        if (importing || searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!searching && candidates.isEmpty() && hasSources) {
            Text(stringResource(R.string.book_cover_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (candidates.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(88.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(candidates, key = { requireNotNull(it.coverUrl) }) { option ->
                    var loaded by remember(refresh) { mutableStateOf(false) }
                    var error by remember(refresh) { mutableStateOf(false) }
                    Column(Modifier.pressable(enabled = loaded && !importing, onClick = {
                        manager.shelfStore.setCover(book.bookUrl, option.coverUrl)
                        onDismiss()
                    })) {
                        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f), contentAlignment = Alignment.Center) {
                            key(refresh) {
                                AsyncImage(
                                    option.coverUrl, null, Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop,
                                    onSuccess = { loaded = true },
                                    onError = { error = true },
                                )
                            }
                            if (error) Icon(XmIcons.Outlined.ErrorOutline, stringResource(R.string.book_cover_error))
                        }
                        Text(option.originName, Modifier.padding(top = 4.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
