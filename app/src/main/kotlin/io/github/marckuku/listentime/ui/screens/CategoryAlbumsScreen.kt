package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.browse.CategoryAlbumsState
import io.github.marckuku.listentime.browse.CategoryAlbumsViewModel
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.designsystem.XmPreview
import io.github.marckuku.listentime.core.designsystem.XmPreviews
import io.github.marckuku.listentime.core.model.Album
import io.github.marckuku.listentime.core.model.CategoryChannel
import io.github.marckuku.listentime.core.model.CategoryChannelInfo
import io.github.marckuku.listentime.core.model.CategoryDimension
import io.github.marckuku.listentime.core.model.CategoryValue
import io.github.marckuku.listentime.ui.components.*

private val CategorySorts = listOf(
    1 to R.string.sort_default,
    2 to R.string.sort_newest,
    3 to R.string.sort_plays,
)

@Composable
fun CategoryAlbumsScreen(viewModel: CategoryAlbumsViewModel, groupId: Int, groupTitle: String, channelId: Int?, channelTitle: String?, onOpenAlbum: (String) -> Unit = {}, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(groupId, channelId) { viewModel.ensureStarted(groupId, channelId) }
    val title = channelTitle ?: stringResource(R.string.category_featured, groupTitle)
    CategoryAlbumsContent(
        state, title, onBack, viewModel::selectSort, viewModel::applyFilters, viewModel::refresh, viewModel::loadMore, viewModel::retry, viewModel::retryInfo, onOpenAlbum,
    )
}

@Composable
internal fun CategoryAlbumsContent(
    state: CategoryAlbumsState,
    title: String,
    onBack: () -> Unit,
    onSort: (Int) -> Unit,
    onFilters: (Map<Int, Int>) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRetryInfo: () -> Unit,
    onOpenAlbum: (String) -> Unit = {},
) {
    var filtering by rememberSaveable { mutableStateOf(false) }
    BrowsePage(title, onBack) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(CategorySorts, key = { it.first }) { (sort, label) ->
                BrowsePillChip(
                    label = stringResource(label),
                    selected = state.sort == sort,
                    onClick = { onSort(sort) },
                    role = Role.RadioButton,
                )
            }
            val info = state.info
            if (info != null && info.dimensions.isNotEmpty()) {
                item(key = "filter") {
                    val label = if (state.filters.isEmpty()) stringResource(R.string.category_filter)
                    else stringResource(R.string.category_filter_count, state.filters.size)
                    BrowsePillChip(
                        label = label,
                        selected = state.filters.isNotEmpty(),
                        onClick = { filtering = true },
                        role = Role.Button,
                        leadingIcon = XmIcons.Outlined.Tune,
                    )
                }
            } else if (state.infoFailed) {
                item(key = "filter") {
                    BrowsePillChip(
                        label = stringResource(R.string.category_filter_retry),
                        selected = false,
                        onClick = onRetryInfo,
                        role = Role.Button,
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !state.loaded && state.errorCode != null -> ErrorState(state.errorCode, onRetry)
                !state.loaded -> GridSkeleton()
                state.albums.isEmpty() -> Text(
                    stringResource(R.string.browse_empty), Modifier.fillMaxSize().padding(XmLayout.FormPadding).wrapContentSize(),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                else -> PullToRefreshBox(state.refreshing, onRefresh) {
                    AlbumGrid(state.albums, emptyMap(), state.page, state.loading && !state.refreshing, state.errorCode != null, state.hasMore, onLoadMore, onRetry, onOpenAlbum)
                }
            }
        }
    }
    val info = state.info
    if (filtering && info != null) FilterSheet(info, state.filters, { filtering = false; onFilters(it) }, { filtering = false })
}

/** The channel's filter rows. A row under a chosen value appears only while that value is chosen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(info: CategoryChannelInfo, applied: Map<Int, Int>, onApply: (Map<Int, Int>) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(applied) }
    FloatingSheet(onDismiss = onDismiss) { dismiss ->
        FloatingSheetHeader(title = stringResource(R.string.category_filter), onDismiss = dismiss)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(XmLayout.ItemGap),
        ) {
            for (dimension in info.reachableDimensions(draft)) {
                Text(dimension.title, style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrowsePillChip(
                        label = stringResource(R.string.browse_category_all),
                        selected = dimension.id !in draft,
                        onClick = { draft = info.selectValue(draft, dimension.id, null) },
                        role = Role.RadioButton,
                    )
                    for (value in dimension.values) {
                        BrowsePillChip(
                            label = value.title,
                            selected = draft[dimension.id] == value.id,
                            onClick = { draft = info.selectValue(draft, dimension.id, value.id) },
                            role = Role.RadioButton,
                        )
                    }
                }
            }
        }
        SheetActions(
            secondary = stringResource(R.string.filter_reset),
            secondaryEnabled = draft.isNotEmpty(),
            onSecondary = { draft = emptyMap() },
            primary = stringResource(R.string.filter_apply),
            onPrimary = { onApply(info.pruneSelections(draft)) },
        )
    }
}

private val sampleInfo = CategoryChannelInfo(
    CategoryChannel(1, "Channel", 1, null),
    listOf(CategoryDimension(1, "Region", listOf(CategoryValue(1, "All regions", emptyList())))),
)

@XmPreviews
@Composable
private fun CategoryAlbumsPreview() = XmPreview {
    CategoryAlbumsContent(
        CategoryAlbumsState(info = sampleInfo, albums = (1..12).map { Album("$it", "Album number $it", "Anchor", "", null, 10) }, page = 1, hasMore = true),
        "Books", {}, {}, {}, {}, {}, {}, {},
    )
}