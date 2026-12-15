@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.download.DownloadTask
import io.github.marckuku.listentime.core.media.MusicQuality
import io.github.marckuku.listentime.core.model.ContentKind
import io.github.marckuku.listentime.core.model.MusicItem
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.ui.screens.label
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Song downloads behind the song menu and the player: every task, the quality songs download in, and the ways to change
 * them. Null where there is nowhere to download to, as in previews.
 */
class SongDownloads(
    val tasks: StateFlow<List<DownloadTask>>,
    val quality: StateFlow<MusicQuality>,
    /** Queues [MusicItem] at a quality, or at the download quality setting when it is null. */
    val download: suspend (MusicItem, MusicQuality?) -> Boolean,
    val pause: suspend (String) -> Unit,
    val resume: suspend (String) -> Unit,
)

val LocalSongDownloads = staticCompositionLocalOf<SongDownloads?> { null }
private val DownloadEnqueueScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** [song]'s download, whatever its state; null when it was never queued. */
fun List<DownloadTask>.songDownload(song: MusicItem): DownloadTask? =
    firstOrNull { it.trackId == song.key && it.kind == ContentKind.Song }

/**
 * 下载 for one song: the qualities it can be downloaded in, the download-quality setting marked 默认. Picking one queues
 * the song at that quality and says so; the same sheet retries a failed download.
 */
@Composable
internal fun SongDownloadSheet(song: MusicItem, onDismiss: () -> Unit) {
    val downloads = LocalSongDownloads.current ?: return
    val preferred by downloads.quality.collectAsStateWithLifecycle()
    val showMessage = rememberShowMessage()
    val queued = stringResource(R.string.downloads_queued)
    val scheme = MaterialTheme.colorScheme

    FloatingSheet(onDismiss = onDismiss, verticalSpacing = 12.dp) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.music_download_quality),
            supporting = song.title,
            onDismiss = dismiss,
        )
        Surface(shape = RoundedCornerShape(18.dp), color = sheetRaisedSurfaceColor()) {
            Column(Modifier.fillMaxWidth()) {
                MusicQuality.entries.forEachIndexed { index, quality ->
                    if (index > 0) MediaHairlineDivider(startIndent = 14.dp, endIndent = 14.dp)
                    val isDefault = quality == preferred
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .quietClickable(role = Role.RadioButton) {
                                dismiss()
                                DownloadEnqueueScope.launch {
                                    if (downloads.download(song, quality)) showMessage(queued)
                                }
                            }
                            .heightIn(min = 50.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(quality.label),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isDefault) scheme.primary else scheme.onSurface,
                        )
                        if (isDefault) {
                            Text(
                                text = stringResource(R.string.music_tag_default),
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            XmIcons.Outlined.Download,
                            contentDescription = null,
                            tint = if (isDefault) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
