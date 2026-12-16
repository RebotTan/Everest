package io.github.marckuku.listentime.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.book.*
import io.github.marckuku.listentime.core.book.model.*
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.ui.components.*
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.*

private enum class FeedView { SOURCES, FAVORITES, HISTORY }

@Composable
internal fun Subscriptions(manager: BookManager) {
    val store = manager.subscriptions
    val feeds by store.feeds.collectAsStateWithLifecycle()
    val records by store.reading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val errorMessage = stringResource(R.string.library_action_failed)
    fun save(block: () -> Unit) {
        scope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { snackbar?.showSnackbar(errorMessage) }
        }
    }
    val context = LocalContext.current
    var view by rememberSaveable { mutableStateOf(FeedView.SOURCES) }
    var openUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val source = feeds.find { it.sourceUrl == openUrl && it.enabled }
    var article by remember { mutableStateOf<RssArticle?>(null) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<RssSource?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<ImportRequest?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            adding = false
            request = ImportRequest {
                val raw = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                SourceLink.parse(raw.trim()) ?: SourceLink(SourceKind.RSS, raw)
            }
        }
    }
    fun read(item: RssArticle) {
        val link = SourceLink.parse(item.link)
        when {
            link != null -> request = ImportRequest(link)
            item.body.isEmpty() && item.link.startsWith("http") &&
                android.net.Uri.parse(item.link).path?.endsWith(".json", true) == true ->
                request = ImportRequest(SourceLink(SourceKind.AUTO, item.link))
            else -> article = item
        }
    }
    val bottom = LocalDockHeight.current + 16.dp
    BackHandler(source != null || view != FeedView.SOURCES) {
        if (source != null) openUrl = null else view = FeedView.SOURCES
    }
    Column(Modifier.fillMaxSize()) {
        if (source != null) {
            key(source) { FeedArticles(source, bottom, records.history, ::read) { openUrl = null } }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (view != FeedView.SOURCES) IconButton({ view = FeedView.SOURCES }) {
                    Icon(XmIcons.Outlined.ArrowBack, stringResource(R.string.action_back))
                }
                Text(stringResource(when (view) {
                    FeedView.SOURCES -> R.string.rss_sources
                    FeedView.FAVORITES -> R.string.player_favorite
                    FeedView.HISTORY -> R.string.rss_history
                }), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                if (view == FeedView.SOURCES) {
                    IconButton({ view = FeedView.FAVORITES }) {
                        Icon(XmIcons.Outlined.Star, stringResource(R.string.player_favorite))
                    }
                    IconButton({ view = FeedView.HISTORY }) {
                        Icon(XmIcons.Outlined.History, stringResource(R.string.rss_history))
                    }
                    IconButton({ adding = true }) { Icon(XmIcons.Outlined.Add, stringResource(R.string.rss_import)) }
                }
            }
            if (view != FeedView.SOURCES) {
                val rows = if (view == FeedView.FAVORITES) records.favorites else records.history
                if (rows.isEmpty()) FeedMessage(R.string.rss_empty)
                else LazyColumn(contentPadding = PaddingValues(bottom = bottom)) {
                    items(rows, key = { it.id }) { ArticleRow(it, false, ::read) }
                }
            } else if (feeds.isEmpty()) {
                EmptyState(text = stringResource(R.string.rss_no_sources), icon = XmIcons.Outlined.Link,
                    actionLabel = stringResource(R.string.rss_import), onAction = { adding = true }, modifier = Modifier.weight(1f))
            } else {
                val groups = remember(feeds) { feeds.flatMap { it.groups() }.distinct() }
                LaunchedEffect(groups) { if (group !in groups) group = null }
                XmTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = stringResource(R.string.rss_search_sources), leadingIcon = XmIcons.Outlined.Search)
                if (groups.isNotEmpty()) LazyRow(contentPadding = PaddingValues(16.dp, 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { BrowsePillChip(stringResource(R.string.book_sources_all_groups), group == null, { group = null }) }
                    items(groups) { label -> BrowsePillChip(label, group == label, { group = label }) }
                }
                val filtered = feeds.filter { (group == null || group in it.groups()) &&
                    (it.sourceName.contains(query.trim(), true) || it.sourceUrl.contains(query.trim(), true)) }
                if (filtered.isEmpty()) FeedMessage(R.string.rss_empty)
                LazyColumn(contentPadding = PaddingValues(bottom = bottom)) {
                    items(filtered, key = { it.sourceUrl }) { feed ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = feed.enabled) { openUrl = feed.sourceUrl }
                            .padding(start = 16.dp, end = 4.dp).heightIn(min = 66.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(feed.sourceName, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(feed.sourceGroup?.takeIf { it.isNotBlank() } ?: feed.sourceUrl,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            XmSwitch(feed.enabled, { enabled ->
                                save { store.edit(feed.sourceUrl) { it.copy(enabled = enabled) } }
                            })
                            IconButton({ editing = feed }) { Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.action_more)) }
                        }
                    }
                }
            }
        }
    }
    if (adding) BookPanelSheet({ adding = false }, scrollable = true) {
        BookSheetHeader(stringResource(R.string.rss_import))
        XmTextField(draft, { draft = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.rss_hint),
            minLines = 2, maxLines = 5, autoCorrect = false)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsPillButton(stringResource(R.string.book_sources_import_file), { picker.launch(arrayOf("*/*")) }, Modifier.weight(1f))
            SettingsPillButton(stringResource(R.string.library_sheet_import), {
                adding = false
                request = ImportRequest(draft, SourceKind.RSS)
            }, Modifier.weight(1f), enabled = draft.isNotBlank(), primary = true)
        }
    }
    editing?.let { feed ->
        var name by remember { mutableStateOf(feed.sourceName) }
        var groups by remember { mutableStateOf(feed.sourceGroup.orEmpty()) }
        var deleting by remember { mutableStateOf(false) }
        BookPanelSheet({ editing = null }, scrollable = true) {
            BookSheetHeader(stringResource(R.string.rss_sources))
            XmTextField(name, { name = it }, Modifier.fillMaxWidth(), label = stringResource(R.string.book_sources_edit_name))
            XmTextField(groups, { groups = it }, Modifier.fillMaxWidth(), label = stringResource(R.string.book_sources_edit_group))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SettingsPillButton(stringResource(R.string.book_sources_delete), { deleting = true }, danger = true)
                SettingsPillButton(stringResource(R.string.bookmark_save), {
                    save {
                        store.edit(feed.sourceUrl) { it.copy(sourceName = name.trim(), sourceGroup = groups.trim()) }
                    }
                    editing = null
                }, enabled = name.isNotBlank(), primary = true)
            }
        }
        if (deleting) XmAlertDialog(onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.book_sources_delete_confirm, feed.sourceName)) },
            confirmButton = {
                SettingsPillButton(stringResource(R.string.book_sources_delete), {
                    save { store.edit(feed.sourceUrl) { null } }
                    editing = null
                }, danger = true)
            }, dismissButton = { SettingsPillButton(stringResource(R.string.action_cancel), { deleting = false }) })
    }
    article?.let { item ->
        val origin = feeds.find { it.sourceUrl == item.origin } ?: RssSource(item.origin, item.title, enableJs = false)
        RssWebReader(origin, item, records.favorites.any { it.id == item.id },
            onRead = { save { store.record(item) } },
            onFavorite = { save { store.record(item, true) } },
            onImport = { request = ImportRequest(it) }, onExit = { article = null })
    }
    request?.let { SourceImportSheet(manager, it) { request = null } }
}

@Composable
private fun FeedMessage(label: Int) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ArticleRow(item: RssArticle, read: Boolean, open: (RssArticle) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { open(item) }.padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Text(item.date.ifBlank { item.link }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (item.image.startsWith("http")) AsyncImage(item.image, null,
            Modifier.padding(start = 12.dp).size(58.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun FeedArticles(
    source: RssSource,
    bottom: androidx.compose.ui.unit.Dp,
    history: List<RssArticle>,
    read: (RssArticle) -> Unit,
    back: () -> Unit,
) {
    var categories by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var category by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val direct = source.singleUrl || !source.startHtml.isNullOrBlank()
    LaunchedEffect(refresh) {
        failed = false
        try {
            val options = if (direct && !source.singleUrl) emptyList()
                else withContext(Dispatchers.IO) { RssReader.categories(source) }
            if (direct) {
                val start = !source.singleUrl
                read(RssArticle(source.sourceUrl, source.sourceName,
                    if (start) source.sourceUrl else options.first().second,
                    start = start))
                back()
            } else {
                category = category.coerceAtMost(options.lastIndex)
                categories = options
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(XmIcons.Outlined.ArrowBack, stringResource(R.string.action_back)) }
        Text(source.sourceName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge)
        IconButton({ refresh++ }) { Icon(XmIcons.Outlined.Refresh, stringResource(R.string.rss_refresh)) }
    }
    if (failed) { FeedMessage(R.string.rss_error); return }
    if (categories.isEmpty()) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    if (categories.size > 1) LazyRow(contentPadding = PaddingValues(16.dp, 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(categories) { index, pair ->
            BrowsePillChip(pair.first.ifBlank { source.sourceName }, category == index, {
                category = index
                search = ""
                query = ""
            })
        }
    }
    val url = categories[category].second
    XmTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        placeholder = stringResource(R.string.rss_search), trailingIcon = {
            IconButton({ search = query.trim() }) { Icon(XmIcons.Outlined.Search, stringResource(R.string.search_submit)) }
        }, imeAction = androidx.compose.ui.text.input.ImeAction.Search, onImeAction = { search = query.trim() })
    val remote = url.contains("{{key") || url.contains("searchKey") || url.contains("@js:") || url.contains("<js>")
    key(category, url, refresh, if (remote) search else "") {
        var page by remember { mutableIntStateOf(1) }
        var next by remember { mutableStateOf<String?>(url) }
        var rows by remember { mutableStateOf(emptyList<RssArticle>()) }
        var retry by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(true) }
        var error by remember { mutableStateOf(false) }
        LaunchedEffect(page, retry) {
            val target = next ?: return@LaunchedEffect
            loading = true
            error = false
            try {
                val result = withContext(Dispatchers.IO) { RssReader.page(source, target, page, if (remote) search else "") }
                val combined = (rows + result.items).distinctBy { it.id }
                next = result.next.takeIf { combined.size > rows.size }
                rows = combined
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { loading = false }
        }
        val shown = if (remote || query.isBlank()) rows else rows.filter { it.title.contains(query.trim(), true) }
        val readIds = remember(history) { history.mapTo(hashSetOf()) { it.id } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
            items(shown, key = { it.id }) { ArticleRow(it, it.id in readIds, read) }
            item {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                else {
                    if (error) FeedMessage(R.string.rss_error)
                    else if (shown.isEmpty()) FeedMessage(R.string.rss_empty)
                    if (next != null) Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        SettingsPillButton(stringResource(if (error) R.string.action_retry else R.string.rss_more),
                            { if (error) retry++ else page++ })
                    }
                }
            }
        }
    }
}
