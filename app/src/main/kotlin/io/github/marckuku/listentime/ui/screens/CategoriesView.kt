package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.browse.CategoriesState
import io.github.marckuku.listentime.browse.CategoriesViewModel
import io.github.marckuku.listentime.browse.ChannelList
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.designsystem.XmPreview
import io.github.marckuku.listentime.core.designsystem.XmPreviews
import io.github.marckuku.listentime.core.model.CategoryChannel
import io.github.marckuku.listentime.core.model.CategoryGroup
import io.github.marckuku.listentime.ui.components.*

/** Opens a category's albums: a channel of [groupId], or the group's own 精选 when [channel] is null. */
internal typealias OpenCategory = (group: CategoryGroup, channel: CategoryChannel?) -> Unit

@Composable
fun CategoriesView(viewModel: CategoriesViewModel, onOpen: OpenCategory) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.ensureLoaded() }
    CategoriesContent(state, viewModel::selectGroup, viewModel::refresh, viewModel::loadMore, viewModel::retry, onOpen)
}

@Composable
internal fun CategoriesContent(
    state: CategoriesState,
    onSelectGroup: (Int) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: OpenCategory,
) {
    Column(Modifier.fillMaxSize()) {
        val groups = state.groups
        val group = state.group
        val list = state.list
        if (!groups.isNullOrEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = XmLayout.PagePadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(groups, key = { it.id }) {
                    BrowsePillChip(
                        label = it.title,
                        selected = it.id == state.groupId,
                        onClick = { onSelectGroup(it.id) },
                        role = Role.Tab,
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.groupsError != null && groups == null -> ErrorState(state.groupsError, onRetry)
                groups == null -> ListSkeleton()
                group == null || list == null || (list.errorCode != null && !list.loaded) ->
                    if (list?.errorCode != null) ErrorState(list.errorCode, onRetry)
                    else if (group == null) EmptyMessage() else ListSkeleton()
                else -> PullToRefreshBox(state.refreshing, onRefresh) { ChannelGrid(group, list, onLoadMore, onRetry, onOpen) }
            }
        }
    }
}

@Composable
private fun EmptyMessage() {
    Box(Modifier.fillMaxSize().padding(bottom = LocalHomeDockHeight.current).padding(XmLayout.FormPadding), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.discover_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChannelGrid(group: CategoryGroup, list: ChannelList, onLoadMore: () -> Unit, onRetry: () -> Unit, onOpen: OpenCategory) {
    val grid = rememberLazyGridState()
    LoadMoreEffect({ grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index }, { grid.layoutInfo.totalItemsCount }, grid, list.page, list.loading,
        onLoadMore = onLoadMore)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.widthIn(max = 960.dp).fillMaxSize(), grid,
            contentPadding = PaddingValues(
                start = XmLayout.PagePadding, end = XmLayout.PagePadding, top = XmLayout.PagePadding,
                bottom = LocalHomeDockHeight.current + XmLayout.ItemGap,
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
                val palette = rememberSettingsSplicedPalette()
                val scheme = MaterialTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.cardSurface)
                        .pressable(onClick = { onOpen(group, null) }, role = Role.Button)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsToneBadge(icon = XmIcons.Outlined.AutoAwesome, tone = SettingsTone.Listen)
                    Text(
                        stringResource(R.string.category_featured, group.title),
                        modifier = Modifier.weight(1f),
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(XmIcons.Outlined.ChevronRight, contentDescription = null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                }
            }
            items(list.items, key = { it.channelId }) { channel -> ChannelCard(channel) { onOpen(group, channel) } }
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                PagingFooter(list.loading, list.errorCode != null, list.hasMore, onRetry)
            }
        }
    }
}

@Composable
private fun ChannelCard(channel: CategoryChannel, onClick: () -> Unit) {
    val palette = rememberSettingsSplicedPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .pressable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (channel.coverUrl != null) Cover(channel.coverUrl, Modifier.size(36.dp), RoundedCornerShape(9.dp))
        Text(
            channel.title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val sampleGroup = CategoryGroup(1, "Books", emptyList())
private val sampleChannels = (1..9).map { CategoryChannel(it, "Channel $it", it, null) }

@XmPreviews
@Composable
private fun CategoriesPreview() = XmPreview {
    CategoriesContent(
        CategoriesState(listOf(sampleGroup, CategoryGroup(2, "Music", emptyList())), groupId = 1, lists = mapOf(1 to ChannelList(sampleChannels, 1))),
        {}, {}, {}, {}, { _, _ -> },
    )
}