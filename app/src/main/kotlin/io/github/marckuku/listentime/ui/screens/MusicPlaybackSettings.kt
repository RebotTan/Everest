package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.media.MusicQuality
import io.github.marckuku.listentime.core.media.MusicQualitySettings
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.SplicedGroupScope
import io.github.marckuku.listentime.ui.components.SlidingSegments
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.icons.XmIcons

/**
 * 默认播放音质 and 下载音质: direct M3 Expressive segmented choices rendered on spliced neutral cards, adapting to 2x2
 * on narrow widths while keeping track-level override semantics separate from downloads.
 */
@Composable
internal fun SplicedGroupScope.musicPlaybackItems(settings: MusicQualitySettings) {
    val play by settings.play.collectAsStateWithLifecycle()
    val download by settings.download.collectAsStateWithLifecycle()

    item { shape ->
        QualitySegmentedCard(
            shape = shape,
            title = stringResource(R.string.music_play_quality),
            supporting = stringResource(R.string.music_play_quality_hint),
            icon = XmIcons.Outlined.GraphicEq,
            tone = SettingsTone.Music,
            selected = play,
            onSelect = settings::setPlay,
        )
    }
    item { shape ->
        QualitySegmentedCard(
            shape = shape,
            title = stringResource(R.string.music_download_quality),
            supporting = stringResource(R.string.music_download_quality_hint),
            icon = XmIcons.Outlined.Download,
            tone = SettingsTone.Listen,
            selected = download,
            onSelect = settings::setDownload,
        )
    }
}

@Composable
private fun QualitySegmentedCard(
    shape: Shape,
    title: String,
    supporting: String,
    icon: ImageVector,
    tone: SettingsTone,
    selected: MusicQuality,
    onSelect: (MusicQuality) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberSettingsSplicedPalette()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = palette.cardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsToneBadge(icon = icon, tone = tone)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = supporting,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val options = MusicQuality.entries
                val twoRows = maxWidth < 312.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                SlidingSegments(
                    labels = options.map { stringResource(it.label) },
                    selected = options.indexOf(selected),
                    columns = if (twoRows) 2 else options.size,
                ) { onSelect(options[it]) }
            }
        }
    }
}
