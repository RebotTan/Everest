package io.github.marckuku.listentime.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.local.LocalImportResult
import io.github.marckuku.listentime.core.book.local.LocalTxtTocRules
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.components.animateUiColor
import io.github.marckuku.listentime.ui.components.quietSelectable
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.tabular
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingLocalBook(
    val uri: Uri,
    val mimeType: String? = null,
    val token: Long = System.nanoTime(),
)

internal val LocalBookMimeTypes = arrayOf(
    "text/plain",
    "application/epub+zip",
    "application/octet-stream",
)

@Composable
internal fun Book.localizedOriginLabel(): String = when {
    !isLocal -> originName
    localFormat == Book.LOCAL_FORMAT_EPUB -> stringResource(R.string.book_local_origin_epub)
    else -> stringResource(R.string.book_local_origin_txt)
}

internal suspend fun importLocalBookUri(
    context: Context,
    bookManager: BookManager,
    uri: Uri,
    fallbackMimeType: String? = null,
): Result<LocalImportResult> = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val displayName = queryDisplayName(context, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "book.txt"
        val mimeType = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMimeType
        val preface = context.getString(R.string.book_local_preface)
        val stream = resolver.openInputStream(uri) ?: error("Unable to open selected file")
        stream.use { input ->
            bookManager.importLocalBook(
                input = input,
                displayName = displayName,
                mimeType = mimeType,
                prefaceTitle = preface,
                partTitle = { idx -> context.getString(R.string.book_local_part_title, idx) },
            ).getOrThrow()
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    if (uri.scheme.equals("file", ignoreCase = true)) {
        return uri.lastPathSegment?.substringAfterLast('/')
    }
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()
}

@Composable
internal fun LocalBookRemoveDialog(
    bookName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_local_remove_title, bookName)) },
        text = { Text(stringResource(R.string.book_local_remove_body)) },
        confirmButton = {
            SettingsPillButton(
                label = stringResource(R.string.book_detail_remove_shelf),
                danger = true,
                onClick = onConfirm,
            )
        },
        dismissButton = {
            SettingsPillButton(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

@Composable
internal fun LocalBookResplitSheet(
    book: Book,
    bookManager: BookManager,
    onApplied: (Book, List<BookChapter>) -> Unit,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val animated = rememberAnimationsEnabled()
    val motion = MaterialTheme.motionScheme

    var selectedId by remember(book.bookUrl) { mutableStateOf(book.localTocRuleId) }
    var customRegex by remember(book.bookUrl) { mutableStateOf(book.localCustomTocRegex) }
    var counts by remember(book.bookUrl) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loadingCounts by remember(book.bookUrl) { mutableStateOf(true) }
    var applying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(book.bookUrl) {
        loadingCounts = true
        counts = bookManager.previewLocalTxtRules(book)
        loadingCounts = false
    }

    val supporting = listOfNotNull(
        book.name,
        book.localCharset?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    val options = remember {
        LocalTxtTocRules.presetIds + LocalTxtTocRules.CUSTOM_ID
    }

    BookPanelSheet(
        onDismiss = { if (!applying) onDismiss() },
        scrollable = true,
    ) {
        BookSheetHeader(
            title = stringResource(R.string.book_local_resplit_title),
            supporting = supporting,
        ) {
            IconButton(
                onClick = { if (!applying) onDismiss() },
                enabled = !applying,
            ) {
                Icon(XmIcons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ruleId in options) {
                val active = selectedId == ruleId
                val (labelRes, hintRes) = when (ruleId) {
                    LocalTxtTocRules.AUTO_ID -> R.string.book_local_rule_auto to R.string.book_local_rule_auto_hint
                    LocalTxtTocRules.CN_CLASSIC_ID -> R.string.book_local_rule_cn_classic to R.string.book_local_rule_cn_classic_hint
                    LocalTxtTocRules.CN_NUMBERED_ID -> R.string.book_local_rule_cn_numbered to R.string.book_local_rule_cn_numbered_hint
                    LocalTxtTocRules.EN_CHAPTER_ID -> R.string.book_local_rule_en to R.string.book_local_rule_en_hint
                    LocalTxtTocRules.CHUNK_ID -> R.string.book_local_rule_chunk to R.string.book_local_rule_chunk_hint
                    else -> R.string.book_local_rule_custom to R.string.book_local_rule_custom_hint
                }
                val bg = animateUiColor(
                    if (active) MaterialTheme.colorScheme.primaryContainer else sheetRaisedSurfaceColor(),
                    "resplitRowBg",
                )
                val fg = animateUiColor(
                    if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    "resplitRowFg",
                )
                val count = counts[ruleId]

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(bg)
                        .quietSelectable(active, enabled = !applying, role = Role.RadioButton) {
                            selectedId = ruleId
                            errorMsg = null
                        }
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(hintRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = fg.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!loadingCounts && count != null) {
                        Text(
                            text = stringResource(R.string.book_detail_chapters_count, count),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = fg.copy(alpha = 0.76f),
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(
                                width = 2.dp,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedId == LocalTxtTocRules.CUSTOM_ID,
            enter = if (animated) expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()) else fadeIn(),
            exit = if (animated) shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()) else fadeOut(),
        ) {
            XmTextField(
                value = customRegex,
                onValueChange = {
                    customRegex = it
                    errorMsg = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.book_local_rule_custom_input),
                placeholder = stringResource(R.string.book_local_rule_custom_placeholder),
                autoCorrect = false,
            )
        }

        errorMsg?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        val customValid = selectedId != LocalTxtTocRules.CUSTOM_ID || customRegex.isNotBlank()
        Button(
            onClick = {
                if (selectedId == LocalTxtTocRules.CUSTOM_ID) {
                    val invalid = runCatching { Regex(customRegex.trim()) }.isFailure
                    if (invalid) {
                        errorMsg = resources.getString(R.string.book_local_rule_invalid)
                        return@Button
                    }
                }
                applying = true
                errorMsg = null
                scope.launch {
                    val preface = resources.getString(R.string.book_local_preface)
                    val res = bookManager.resplitLocalBook(
                        book = book,
                        ruleId = selectedId,
                        customRegex = customRegex.takeIf { selectedId == LocalTxtTocRules.CUSTOM_ID },
                        prefaceTitle = preface,
                        partTitle = { idx -> resources.getString(R.string.book_local_part_title, idx) },
                    )
                    applying = false
                    res.onSuccess { (updatedBook, newChapters) ->
                        onApplied(updatedBook, newChapters)
                    }.onFailure {
                        errorMsg = resources.getString(R.string.book_local_resplit_failed)
                    }
                }
            },
            enabled = !applying && customValid,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp),
        ) {
            if (applying) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text(stringResource(R.string.book_local_resplit_apply))
            }
        }
    }
}
