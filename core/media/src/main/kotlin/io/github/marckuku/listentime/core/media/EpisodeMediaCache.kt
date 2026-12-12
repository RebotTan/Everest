package io.github.marckuku.listentime.core.media

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Episodes heard lately, kept on disk so hearing them again and seeking in them do not ask the network. The oldest go
 * first once the cache passes its limit. 听书 only: songs have a cache of their own, since they come from plugins.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class EpisodeMediaCache(context: Context) {
    private val context = context.applicationContext
    private val preferences = this.context.getSharedPreferences("episode-cache", Context.MODE_PRIVATE)
    private val evictor = LimitEvictor(preferences.getLong(LimitKey, DefaultLimit))

    internal val cache: SimpleCache by lazy {
        SimpleCache(File(this.context.cacheDir, "episode-media"), evictor, StandaloneDatabaseProvider(this.context))
    }

    /** How large the cache may grow, in bytes. */
    val limit: Long get() = evictor.limit

    suspend fun setLimit(bytes: Long) {
        evictor.limit = bytes
        preferences.edit().putLong(LimitKey, bytes).apply()
        withContext(Dispatchers.IO) {
            val cache = cache
            synchronized(cache) { evictor.trim(cache) }
        }
    }

    suspend fun usedBytes(): Long = withContext(Dispatchers.IO) { cache.cacheSpace }

    suspend fun clear() = withContext(Dispatchers.IO) {
        val cache = cache
        cache.keys.toList().forEach(cache::removeResource)
    }

    /** True when the episode already has a complete copy in the local disk cache. */
    fun isFullyCached(cacheKey: String): Boolean {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
        if (length == C.LENGTH_UNSET.toLong() || length <= 0L) return false
        return cache.isCached(cacheKey, 0L, length)
    }

    /** True when at least one span of [cacheKey] is currently on disk in the local cache. */
    fun hasCachedData(cacheKey: String): Boolean = cache.getCachedSpans(cacheKey).isNotEmpty()

    /**
     * Opens a strictly local [MediaDataSource] backed only by this disk cache (zero upstream network requests).
     *
     * When [followBuffer] is true and the reader reaches an uncached frontier, it waits quietly with 0% CPU until
     * playback caches more bytes (via [Cache.Listener]), [shouldAbort] becomes true (e.g. seek-jump or cancellation),
     * or [MediaDataSource.close] is called.
     */
    fun openCacheOnlyDataSource(
        cacheKey: String,
        followBuffer: Boolean,
        shouldAbort: () -> Boolean = { false },
        onWaitingChanged: (Boolean) -> Unit = {},
    ): MediaDataSource {
        val factory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(null)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
        return CacheOnlyMediaDataSource(cache, factory, cacheKey, followBuffer, shouldAbort, onWaitingChanged)
    }

    private class CacheOnlyMediaDataSource(
        private val cache: SimpleCache,
        private val factory: CacheDataSource.Factory,
        private val cacheKey: String,
        private val followBuffer: Boolean,
        private val shouldAbort: () -> Boolean,
        private val onWaitingChanged: (Boolean) -> Unit,
    ) : MediaDataSource() {
        private val monitor = Object()
        private var source: CacheDataSource? = null
        private var position: Long = -1L
        private var knownSize: Long = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
        private var closed = false
        private var waiting = false

        private val spanListener = object : Cache.Listener {
            override fun onSpanAdded(cache: Cache, span: CacheSpan) {
                synchronized(monitor) { monitor.notifyAll() }
            }

            override fun onSpanRemoved(cache: Cache, span: CacheSpan) = Unit

            override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) = Unit
        }

        init {
            if (followBuffer) {
                runCatching { cache.addListener(cacheKey, spanListener) }
            }
        }

        override fun getSize(): Long = synchronized(monitor) {
            while (!closed && !shouldAbort()) {
                val metaLen = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
                if (metaLen > 0L) {
                    knownSize = metaLen
                    setWaitingLocked(false)
                    return knownSize
                }
                if (!followBuffer) return -1L
                setWaitingLocked(true)
                try {
                    monitor.wait(WaitSliceMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return -1L
                }
            }
            -1L
        }

        override fun readAt(pos: Long, buffer: ByteArray, offset: Int, size: Int): Int = synchronized(monitor) {
            if (closed) return -1
            if (size == 0) return 0
            refreshKnownSizeLocked()
            val total = knownSize
            if (total > 0L && pos >= total) return -1

            while (!closed) {
                if (shouldAbort()) {
                    setWaitingLocked(false)
                    throw InterruptedIOException("ASR cache read aborted")
                }
                refreshKnownSizeLocked()
                val curTotal = knownSize
                if (curTotal > 0L && pos >= curTotal) {
                    setWaitingLocked(false)
                    return -1
                }
                val maxWanted = if (curTotal > 0L) minOf(size.toLong(), curTotal - pos) else size.toLong()
                val cachedLen = cache.getCachedLength(cacheKey, pos, maxWanted)
                if (cachedLen > 0L) {
                    setWaitingLocked(false)
                    val toRead = minOf(maxWanted, cachedLen).toInt()
                    if (source == null || position != pos) {
                        openAtLocked(pos)
                    }
                    val active = source ?: return -1
                    var totalRead = 0
                    while (totalRead < toRead) {
                        val read = active.read(buffer, offset + totalRead, toRead - totalRead)
                        if (read == C.RESULT_END_OF_INPUT || read < 0) break
                        totalRead += read
                        position += read
                    }
                    if (totalRead > 0) return totalRead
                    // Re-open cleanly on next iteration if span boundary closed the underlying cache reader.
                    closeCurrentLocked()
                    continue
                }
                if (!followBuffer) return -1
                closeCurrentLocked()
                setWaitingLocked(true)
                try {
                    monitor.wait(WaitSliceMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    setWaitingLocked(false)
                    return -1
                }
            }
            setWaitingLocked(false)
            -1
        }

        override fun close() {
            synchronized(monitor) {
                if (closed) return
                closed = true
                setWaitingLocked(false)
                closeCurrentLocked()
                monitor.notifyAll()
            }
            if (followBuffer) {
                runCatching { cache.removeListener(cacheKey, spanListener) }
            }
        }

        private fun refreshKnownSizeLocked() {
            if (knownSize <= 0L) {
                val metaLen = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
                if (metaLen > 0L) knownSize = metaLen
            }
        }

        private fun setWaitingLocked(next: Boolean) {
            if (waiting == next) return
            waiting = next
            onWaitingChanged(next)
        }

        private fun openAtLocked(pos: Long) {
            closeCurrentLocked()
            val uri = Uri.parse("cache://$cacheKey")
            val dataSource = factory.createDataSource()
            val spec = DataSpec.Builder()
                .setUri(uri)
                .setPosition(pos)
                .setKey(cacheKey)
                .build()
            val length = dataSource.open(spec)
            if (length != C.LENGTH_UNSET.toLong() && length >= 0L) {
                knownSize = pos + length
            }
            source = dataSource
            position = pos
        }

        private fun closeCurrentLocked() {
            val active = source
            source = null
            position = -1L
            if (active != null) {
                runCatching { active.close() }
            }
        }

        private companion object {
            const val WaitSliceMs = 250L
        }
    }

    companion object {
        /** The limits offered, the same as the songs' cache. */
        val Limits = listOf(256_000_000L, 512_000_000L, 1_000_000_000L, 2_000_000_000L, 4_000_000_000L)
        const val DefaultLimit = 512_000_000L
        private const val LimitKey = "limit"
    }
}
