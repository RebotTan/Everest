package io.github.marckuku.listentime.core.media

import android.content.Context
import android.media.MediaDataSource
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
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
     * Opens a strictly local [MediaDataSource] backed only by committed disk spans in this cache (zero upstream network
     * requests and zero lock contention with ExoPlayer's writer).
     *
     * When [followBuffer] is true and the reader reaches an uncached frontier, it waits quietly with 0% CPU until
     * playback commits more spans (via [Cache.Listener]), [shouldAbort] becomes true (e.g. seek-jump or cancellation),
     * or [MediaDataSource.close] is called.
     */
    fun openCacheOnlyDataSource(
        cacheKey: String,
        followBuffer: Boolean,
        shouldAbort: () -> Boolean = { false },
        onWaitingChanged: (Boolean) -> Unit = {},
    ): MediaDataSource = CacheOnlyMediaDataSource(cache, cacheKey, followBuffer, shouldAbort, onWaitingChanged)

    private class CacheOnlyMediaDataSource(
        private val cache: SimpleCache,
        private val cacheKey: String,
        private val followBuffer: Boolean,
        private val shouldAbort: () -> Boolean,
        private val onWaitingChanged: (Boolean) -> Unit,
    ) : MediaDataSource() {
        private val lock = ReentrantLock()
        private val spanAvailable = lock.newCondition()
        private var openSpan: CacheSpan? = null
        private var openFile: RandomAccessFile? = null
        private var knownSize: Long = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
        private var closed = false
        private var waiting = false

        private val spanListener = object : Cache.Listener {
            override fun onSpanAdded(cache: Cache, span: CacheSpan) {
                lock.withLock { spanAvailable.signalAll() }
            }

            override fun onSpanRemoved(cache: Cache, span: CacheSpan) = Unit

            override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) = Unit
        }

        init {
            if (followBuffer) {
                runCatching { cache.addListener(cacheKey, spanListener) }
            }
        }

        override fun getSize(): Long = lock.withLock {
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
                    spanAvailable.await(WaitSliceMs, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    setWaitingLocked(false)
                    return -1L
                }
            }
            setWaitingLocked(false)
            -1L
        }

        override fun readAt(pos: Long, buffer: ByteArray, offset: Int, size: Int): Int = lock.withLock {
            if (closed || pos < 0L) return -1
            if (size == 0) return 0
            refreshKnownSizeLocked()
            val total = knownSize
            if (total > 0L && pos >= total) return -1

            while (!closed) {
                if (shouldAbort()) {
                    closeCurrentLocked()
                    setWaitingLocked(false)
                    return -1
                }
                refreshKnownSizeLocked()
                val curTotal = knownSize
                if (curTotal > 0L && pos >= curTotal) {
                    setWaitingLocked(false)
                    return -1
                }

                val span = findSpanLocked(pos)
                if (span != null) {
                    val read = readFromSpanLocked(span, pos, buffer, offset, size, curTotal)
                    if (read > 0) {
                        setWaitingLocked(false)
                        return read
                    }
                    // Span file vanished (e.g. evicted mid-read); re-check cache on next pass.
                    closeCurrentLocked()
                    if (!followBuffer) return -1
                    continue
                }

                if (!followBuffer) {
                    closeCurrentLocked()
                    return -1
                }
                closeCurrentLocked()
                setWaitingLocked(true)
                try {
                    spanAvailable.await(WaitSliceMs, TimeUnit.MILLISECONDS)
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
            lock.withLock {
                if (closed) return
                closed = true
                setWaitingLocked(false)
                closeCurrentLocked()
                spanAvailable.signalAll()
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

        private fun findSpanLocked(pos: Long): CacheSpan? {
            val current = openSpan
            if (current != null &&
                current.isCached &&
                pos >= current.position &&
                pos < current.position + current.length
            ) {
                return current
            }
            val spans = runCatching { cache.getCachedSpans(cacheKey) }.getOrNull() ?: return null
            for (span in spans) {
                if (!span.isCached || span.file == null || span.length <= 0L) continue
                if (pos < span.position) break
                if (pos < span.position + span.length) return span
            }
            return null
        }

        private fun readFromSpanLocked(
            span: CacheSpan,
            pos: Long,
            buffer: ByteArray,
            offset: Int,
            size: Int,
            totalSize: Long,
        ): Int {
            val file = span.file ?: return -1
            val offsetInSpan = pos - span.position
            val availableInSpan = span.length - offsetInSpan
            if (availableInSpan <= 0L) return -1
            val boundedByTotal = if (totalSize > 0L) minOf(size.toLong(), totalSize - pos) else size.toLong()
            val toRead = minOf(boundedByTotal, availableInSpan).toInt()
            if (toRead <= 0) return -1

            return try {
                val raf = if (openSpan === span && openFile != null) {
                    openFile!!
                } else {
                    closeCurrentLocked()
                    RandomAccessFile(file, "r").also {
                        openSpan = span
                        openFile = it
                    }
                }
                raf.seek(offsetInSpan)
                raf.read(buffer, offset, toRead)
            } catch (_: IOException) {
                -1
            }
        }

        private fun closeCurrentLocked() {
            val raf = openFile
            openFile = null
            openSpan = null
            if (raf != null) {
                runCatching { raf.close() }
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
