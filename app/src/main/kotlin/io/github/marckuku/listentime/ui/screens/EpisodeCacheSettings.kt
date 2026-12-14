package io.github.marckuku.listentime.ui.screens

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.media.EpisodeMediaCache
import io.github.marckuku.listentime.ui.components.SplicedGroupScope
import io.github.marckuku.listentime.ui.components.StorageUsageSplicedCard
import kotlinx.coroutines.launch

/** 剧集缓存: how much space episodes heard lately may take, and a way to free it. */
@Composable
internal fun SplicedGroupScope.episodeCacheItem(cache: EpisodeMediaCache) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var used by rememberSaveable { mutableLongStateOf(-1L) }
    var limit by rememberSaveable { mutableLongStateOf(cache.limit) }
    LaunchedEffect(cache) { used = cache.usedBytes() }
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    item { shape ->
        StorageUsageSplicedCard(
            shape = shape,
            title = stringResource(R.string.settings_episode_cache),
            supporting = stringResource(R.string.settings_episode_cache_hint),
            dialogTitle = stringResource(R.string.settings_cache_limit_dialog_title),
            usedBytes = used,
            limitBytes = limit,
            limits = EpisodeMediaCache.Limits,
            formatSize = ::size,
            onSelectLimit = { option ->
                limit = option
                scope.launch {
                    cache.setLimit(option)
                    used = cache.usedBytes()
                }
            },
            onClear = {
                scope.launch {
                    cache.clear()
                    used = cache.usedBytes()
                }
            },
        )
    }
}
