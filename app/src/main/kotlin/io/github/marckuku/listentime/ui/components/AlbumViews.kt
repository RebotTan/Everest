package io.github.marckuku.listentime.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.model.Album
import io.github.marckuku.listentime.core.model.AlbumStats
import io.github.marckuku.listentime.ui.icons.XmIcons

/** Text-start indent matching [RankRow]'s title column on full-bleed canvas and inside rounded chart cards. */
internal val RankRowDividerIndent = 112.dp
internal val RankRowCardDividerIndent = 104.dp

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = XmLayout.PagePadding, end = if (onAction != null) 4.dp else XmLayout.PagePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (actionLabel != null && onAction != null) {
            Row(
                Modifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .quietClickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Icon(
                    XmIcons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Play count in a compact translucent corner pill so cover artwork stays bright and legible. */
@Composable
fun PlayCountBadge(playCount: Long, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(6.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.56f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(XmIcons.Filled.Headphones, contentDescription = null, Modifier.size(10.dp), tint = Color.White)
        Text(
            formatCount(playCount),
            style = MaterialTheme.typography.labelSmall.tabular().copy(fontSize = 10.5.sp, lineHeight = 13.sp),
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** A cover with its title and anchor beneath, sized for high-density horizontal shelves and grids. */
@Composable
fun AlbumCard(album: Album, stats: AlbumStats?, modifier: Modifier = Modifier.width(110.dp), onClick: () -> Unit = {}) {
    Column(modifier.pressable(onClick), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Cover(album.coverUrl, Modifier.matchParentSize(), shape = RoundedCornerShape(12.dp))
            stats?.playCount?.let { PlayCountBadge(it, Modifier.align(Alignment.BottomEnd)) }
        }
        // Two title lines and one artist line are always reserved, so cards in a shelf or grid line up whatever their text.
        Text(
            album.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.5.sp),
            fontWeight = FontWeight.Medium,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            album.artist,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A numbered chart row on a clean neutral canvas or inside a rounded chart card. */
@Composable
fun RankRow(
    position: Int,
    album: Album,
    stats: AlbumStats?,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = XmLayout.PagePadding,
    onClick: () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val rankColor = when (position) {
            1 -> Color(0xFFD47B14)
            2, 3 -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Text(
            position.toString(),
            Modifier.width(22.dp),
            style = MaterialTheme.typography.titleMedium.tabular().copy(fontSize = 15.sp),
            fontWeight = FontWeight.Bold,
            color = rankColor,
            textAlign = TextAlign.Center,
        )
        Cover(album.coverUrl, Modifier.size(46.dp), RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                album.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp, lineHeight = 19.sp),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (album.artist.isNotEmpty()) {
                Text(
                    album.artist,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        stats?.playCount?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    XmIcons.Filled.Headphones,
                    contentDescription = stringResource(R.string.play_count),
                    Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatCount(it),
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            XmIcons.Outlined.ChevronRight,
            contentDescription = null,
            Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        )
    }
}