package io.github.marckuku.listentime.core.book

import io.github.marckuku.listentime.core.book.engine.BookHttpClient
import io.github.marckuku.listentime.core.book.engine.BookNetworkUtils
import io.github.marckuku.listentime.core.book.engine.BookRateLimiter
import io.github.marckuku.listentime.core.book.engine.DEFAULT_BOOK_USER_AGENT
import io.github.marckuku.listentime.core.book.engine.SourceJsScopeCache
import io.github.marckuku.listentime.core.book.engine.WebBook
import io.github.marckuku.listentime.core.book.model.AggregatedSearchBook
import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import io.github.marckuku.listentime.core.book.model.BookSource
import io.github.marckuku.listentime.core.book.model.BookSourceImportResult
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.ReaderSettings
import io.github.marckuku.listentime.core.book.model.SearchBook
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.core.book.model.normalizeBookKey
import io.github.marckuku.listentime.core.book.store.BookCoverStore
import io.github.marckuku.listentime.core.book.store.CoverScope
import io.github.marckuku.listentime.core.book.store.BookSearchHistoryStore
import io.github.marckuku.listentime.core.book.store.BookSourceStore
import io.github.marckuku.listentime.core.book.store.BookshelfStore
import io.github.marckuku.listentime.core.book.store.ChapterCache
import io.github.marckuku.listentime.core.book.store.HttpTtsStore
import io.github.marckuku.listentime.core.book.store.ReaderSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class SearchProgress(
    val results: List<AggregatedSearchBook>,
    val completedSources: Int,
    val totalSources: Int,
    val done: Boolean,
)

data class SourceTestResult(
    val ok: Boolean,
    val hitCount: Int = 0,
    val sampleTitle: String? = null,
    val error: String? = null,
)

/**
 * High-level coordinator for book sources, bookshelf, search, chapter loading and source switching.
 */
class BookManager(rootDir: File) {
    private val bookDir = File(rootDir, "books").apply {
        mkdirs()
        io.github.marckuku.listentime.core.book.store.SourceStateStore.init(this)
        io.github.marckuku.listentime.core.book.engine.BookMemoryCache.init(this)
    }
    val subscriptions by lazy { RssStore(bookDir) }
    val sourceStore = BookSourceStore(bookDir)
    val shelfStore = BookshelfStore(bookDir)
    val covers = BookCoverStore(bookDir)
    val chapterCache = ChapterCache(bookDir)
    val replaceRules = io.github.marckuku.listentime.core.book.store.ReplaceRuleStore(bookDir)
    val contentProcessor = BookContentProcessor(replaceRules)
    val readerSettingsStore = ReaderSettingsStore(bookDir)
    val httpTtsStore = HttpTtsStore(bookDir)
    val cacheDownloader = BookCacheDownloader(
        sourceStore = sourceStore,
        chapterCache = chapterCache,
        concurrencyProvider = { readerSettingsStore.settings.value.cacheConcurrency },
    )
    val searchHistoryStore = BookSearchHistoryStore(bookDir)

    val sources: StateFlow<List<BookSource>> = sourceStore.sources
    val httpTtsSources: StateFlow<List<HttpTtsSource>> = httpTtsStore.sources
    val shelf: StateFlow<List<Book>> = shelfStore.books
    val readerSettings: StateFlow<ReaderSettings> = readerSettingsStore.settings
    val searchHistory: StateFlow<List<String>> = searchHistoryStore.history
    val chapterCacheVersion: StateFlow<Int> = chapterCache.version
    val cacheTasks: StateFlow<Map<String, BookCacheTask>> = cacheDownloader.tasks

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchSemaphore = Semaphore(MAX_PREFETCH_CONCURRENCY)
    private val inFlightPrefetch = ConcurrentHashMap.newKeySet<String>()

    /** Fast synchronous lookup for instant first-frame reader rendering during 3D book open. */
    fun peekChapters(bookUrl: String): List<BookChapter> = shelfStore.peekChapters(bookUrl)

    fun peekChapterContent(bookUrl: String, chapter: BookChapter): String? =
        chapterCache.peekMemory(bookUrl, chapter)

    /** Reads cached chapter text from memory or local disk without network I/O so cached chapters never show a spinner. */
    fun readCachedChapterContent(bookUrl: String, chapter: BookChapter): String? =
        chapterCache.read(bookUrl, chapter)

    /** Reads TOC + current and adjacent cached chapters into memory so opening and turning chapters are instant. */
    fun warmCacheSync(book: Book, chapterIndex: Int = -1) {
        val chapters = shelfStore.readChapters(book.bookUrl)
        if (chapters.isEmpty()) return
        val idx = (if (chapterIndex >= 0) chapterIndex else book.durChapterIndex).coerceIn(0, chapters.lastIndex)
        chapterCache.read(book.bookUrl, chapters[idx])
        // Also warm previous and next readable chapters from disk so cross-chapter turns animate with zero spinner.
        var prev = idx - 1
        while (prev >= 0 && chapters[prev].isVolume) prev--
        if (prev >= 0) chapterCache.read(book.bookUrl, chapters[prev])
        var next = idx + 1
        while (next <= chapters.lastIndex && chapters[next].isVolume) next++
        if (next <= chapters.lastIndex) chapterCache.read(book.bookUrl, chapters[next])
    }

    fun cachedChapterIndices(bookUrl: String, chapters: List<BookChapter>): Set<Int> =
        chapterCache.cachedIndices(bookUrl, chapters)

    fun triggerPrefetch(book: Book, currentIndex: Int, chapters: List<BookChapter>) {
        prefetchAhead(book, currentIndex, chapters)
    }

    fun importSourcesFromText(rawJson: String): BookSourceImportResult {
        val result = sourceStore.importJson(rawJson)
        return result
    }

    suspend fun importSourcesFromUrl(url: String): Result<BookSourceImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = url.trim()
            require(BookNetworkUtils.isAbsUrl(trimmed)) { "Invalid URL" }
            val req = Request.Builder()
                .url(trimmed)
                .header("User-Agent", DEFAULT_BOOK_USER_AGENT)
                .get()
                .build()
            val body = BookHttpClient.defaultClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                BookNetworkUtils.decodeResponse(resp, "UTF-8")
            }
            sourceStore.importJson(body)
        }
    }

    fun setSourcesEnabled(urls: Set<String>, enabled: Boolean) = sourceStore.setAllEnabled(urls, enabled)

    fun removeSources(urls: Set<String>) {
        urls.forEach { url ->
            SourceJsScopeCache.clear(url)
            BookRateLimiter.clear(url)
        }
        sourceStore.removeAll(urls)
    }

    fun removeSource(sourceUrl: String) = removeSources(setOf(sourceUrl))

    fun importHttpTtsFromText(rawJson: String): BookSourceImportResult =
        httpTtsStore.importJson(rawJson)

    suspend fun importHttpTtsFromUrl(url: String): Result<BookSourceImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = url.trim()
            require(BookNetworkUtils.isAbsUrl(trimmed)) { "Invalid URL" }
            val req = Request.Builder()
                .url(trimmed)
                .header("User-Agent", DEFAULT_BOOK_USER_AGENT)
                .get()
                .build()
            val body = BookHttpClient.defaultClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                BookNetworkUtils.decodeResponse(resp, "UTF-8")
            }
            httpTtsStore.importJson(body)
        }
    }

    fun saveHttpTts(source: HttpTtsSource): HttpTtsSource {
        SourceJsScopeCache.clear(source.getKey())
        BookRateLimiter.clear(source.getKey())
        return httpTtsStore.upsert(source)
    }

    fun removeHttpTts(id: Long) = removeHttpTts(setOf(id))

    fun removeHttpTts(ids: Set<Long>) {
        ids.forEach { id ->
            val key = "httpTts:$id"
            SourceJsScopeCache.clear(key)
            BookRateLimiter.clear(key)
            io.github.marckuku.listentime.core.book.store.SourceStateStore.removeAll(key)
        }
        httpTtsStore.removeAll(ids)
        if (readerSettingsStore.settings.value.ttsHttpSourceId in ids) {
            val nextId = httpTtsStore.sources.value.firstOrNull()?.id
            readerSettingsStore.update { cur ->
                cur.copy(
                    ttsHttpSourceId = nextId,
                    ttsEngineType = if (nextId == null) TtsEngineType.System else cur.ttsEngineType,
                )
            }
        }
    }

    fun clearHttpTts() {
        val existing = httpTtsStore.sources.value
        existing.forEach { src ->
            val key = src.getKey()
            SourceJsScopeCache.clear(key)
            BookRateLimiter.clear(key)
            io.github.marckuku.listentime.core.book.store.SourceStateStore.removeAll(key)
        }
        httpTtsStore.clear()
        readerSettingsStore.update { cur ->
            cur.copy(
                ttsHttpSourceId = null,
                ttsEngineType = if (cur.ttsEngineType == TtsEngineType.Http) TtsEngineType.System else cur.ttsEngineType,
            )
        }
    }

    fun setSourceEnabled(sourceUrl: String, enabled: Boolean) {
        sourceStore.setEnabled(sourceUrl, enabled)
    }

    fun updateSourceDetails(sourceUrl: String, name: String, group: String?, comment: String?) {
        sourceStore.updateDetails(sourceUrl, name, group, comment)
    }

    suspend fun testSource(source: BookSource, keyword: String? = null): SourceTestResult = withContext(Dispatchers.IO) {
        val query = keyword?.takeIf { it.isNotBlank() }
            ?: source.ruleSearch?.checkKeyWord?.takeIf { it.isNotBlank() }
            ?: "我的" // ui-text: data
        try {
            val hits = withTimeoutOrNull(15_000L) {
                WebBook.searchBook(source, query, page = 1)
            } ?: return@withContext SourceTestResult(ok = false, error = "timeout")
            if (hits.isEmpty()) {
                SourceTestResult(ok = false, hitCount = 0)
            } else {
                SourceTestResult(ok = true, hitCount = hits.size, sampleTitle = hits.first().name)
            }
        } catch (e: Exception) {
            SourceTestResult(ok = false, error = e.message)
        }
    }

    /**
     * Concurrently searches enabled text sources and streams progressively aggregated results.
     */
    fun searchBooks(keyword: String): Flow<SearchProgress> = channelFlow {
        val trimmed = keyword.trim()
        val enabled = sourceStore.enabledTextSources()
        if (trimmed.isEmpty() || enabled.isEmpty()) {
            send(SearchProgress(emptyList(), 0, enabled.size, done = true))
            return@channelFlow
        }
        searchHistoryStore.record(trimmed)
        send(SearchProgress(emptyList(), 0, enabled.size, done = false))

        val semaphore = Semaphore(MAX_SEARCH_CONCURRENCY)
        val mutex = Mutex()
        val grouped = LinkedHashMap<String, MutableList<SearchBook>>()
        var completed = 0

        coroutineScope {
            enabled.map { src ->
                async(Dispatchers.IO) {
                    val items = semaphore.withPermit {
                        runCatching {
                            withTimeoutOrNull(12_000L) {
                                WebBook.searchBook(src, trimmed, page = 1)
                            }.orEmpty()
                        }.getOrDefault(emptyList())
                    }
                    val snapshot = mutex.withLock {
                        completed++
                        for (item in items) {
                            val key = normalizeBookKey(item.name, item.author)
                            val bucket = grouped.getOrPut(key) { ArrayList() }
                            if (bucket.none { it.origin == item.origin && it.bookUrl == item.bookUrl }) {
                                bucket.add(item)
                            }
                        }
                        val sorted = grouped.values
                            .map { list -> AggregatedSearchBook(primary = list.first(), origins = list.toList()) }
                            .sortedWith(
                                compareByDescending<AggregatedSearchBook> { relevanceScore(it.name, it.author, trimmed) }
                                    .thenByDescending { it.origins.size },
                            )
                        SearchProgress(sorted, completed, enabled.size, done = completed >= enabled.size)
                    }
                    send(snapshot)
                }
            }.awaitAll()
        }
    }

    suspend fun loadBookInfo(book: Book): Result<Book> = withContext(Dispatchers.IO) {
        val source = sourceStore.get(book.origin)
            ?: return@withContext Result.failure(IllegalStateException("Book source not found"))
        runCatching {
            val updated = WebBook.getBookInfo(source, book)
            if (shelfStore.isOnShelf(updated.bookUrl)) {
                shelfStore.save(updated)
            }
            updated
        }
    }

    suspend fun loadChapters(book: Book, forceRefresh: Boolean = false): Result<List<BookChapter>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                val cached = shelfStore.readChapters(book.bookUrl)
                if (cached.isNotEmpty()) return@withContext Result.success(cached)
            }
            val source = sourceStore.get(book.origin)
                ?: return@withContext Result.failure(IllegalStateException("Book source not found"))
            runCatching {
                var target = book
                if (target.tocUrl.isBlank() && source.ruleBookInfo?.tocUrl?.isNotBlank() == true) {
                    target = WebBook.getBookInfo(source, target)
                }
                val chapters = WebBook.getChapterList(source, target)
                if (chapters.isNotEmpty()) {
                    shelfStore.writeChapters(book.bookUrl, chapters)
                    if (shelfStore.isOnShelf(book.bookUrl)) {
                        shelfStore.save(
                            target.copy(
                                totalChapterNum = chapters.size,
                                latestChapterTitle = chapters.lastOrNull()?.title ?: target.latestChapterTitle,
                            ),
                        )
                    }
                }
                chapters
            }
        }

    suspend fun loadChapterContent(
        book: Book,
        chapter: BookChapter,
        chapters: List<BookChapter>,
        forceRefresh: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            chapterCache.read(book.bookUrl, chapter)?.let { cached ->
                prefetchAhead(book, chapter.index, chapters)
                return@withContext Result.success(cached)
            }
        }
        val source = sourceStore.get(book.origin)
            ?: return@withContext Result.failure(IllegalStateException("Book source not found"))
        val nextUrl = chapters.getOrNull(chapter.index + 1)?.url
        runCatching {
            val content = WebBook.getChapterContent(source, book, chapter, nextUrl)
            if (content.isNotBlank()) {
                chapterCache.write(book.bookUrl, chapter, content)
            }
            prefetchAhead(book, chapter.index, chapters)
            content
        }
    }

    private fun prefetchAhead(book: Book, currentIndex: Int, chapters: List<BookChapter>) {
        val count = readerSettings.value.prefetchChapterCount.coerceIn(0, 50)
        if (count <= 0) return
        val source = sourceStore.get(book.origin) ?: return
        val targets = ArrayList<BookChapter>(count)
        var cursor = currentIndex + 1
        var seenReadable = 0
        while (cursor <= chapters.lastIndex && seenReadable < count) {
            val ch = chapters[cursor]
            cursor++
            if (ch.isVolume) continue
            seenReadable++
            if (!chapterCache.has(book.bookUrl, ch)) {
                targets.add(ch)
            }
        }
        if (targets.isEmpty()) return
        for (ch in targets) {
            val key = "${book.bookUrl}|${ch.index}|${ch.url}"
            if (!inFlightPrefetch.add(key)) continue
            prefetchScope.launch {
                try {
                    prefetchSemaphore.withPermit {
                        if (chapterCache.has(book.bookUrl, ch)) return@withPermit
                        val nextUrl = chapters.getOrNull(ch.index + 1)?.url
                        runCatching {
                            val text = WebBook.getChapterContent(source, book, ch, nextUrl)
                            if (text.isNotBlank()) chapterCache.write(book.bookUrl, ch, text)
                        }
                    }
                } finally {
                    inFlightPrefetch.remove(key)
                }
            }
        }
    }

    /** Reads persisted switch-source candidates for [book], filtering out deleted book sources. */
    fun getSavedSwitchSources(book: Book): List<SearchBook> {
        val saved = shelfStore.readOrigins(book.name, book.author)
        if (saved.isEmpty()) return emptyList()
        return saved.filter { sourceStore.get(it.origin) != null }
    }

    /** Saves [origins] as the persisted switch-source list for [book] until the next manual refresh. */
    fun saveSwitchSources(book: Book, origins: List<SearchBook>) {
        if (origins.isEmpty()) return
        shelfStore.writeOrigins(book.name, book.author, origins)
    }

    fun coverSources() = sourceStore.enabledTextSources()
        .filter { !it.ruleSearch?.coverUrl.isNullOrBlank() && !it.searchUrl.isNullOrBlank() }
        .sortedBy { it.customOrder }

    /** Cache and search scope are independent of source switching and normal search history. */
    fun coverOptions(book: Book, scope: CoverScope, refresh: Boolean): Flow<List<SearchBook>> = channelFlow {
        val sources = coverSources().filter(scope::includes)
        val names = sources.associate { it.bookSourceUrl to it.bookSourceName }
        val hits = covers.cached(book).mapNotNull { hit ->
            names[hit.origin]?.let { hit.copy(originName = it) }
        }.associateBy { it.origin }.toMutableMap()
        fun visible() = sources.mapNotNull { source ->
            hits[source.bookSourceUrl]
        }.filterNot { it.coverUrl.isNullOrBlank() }.distinctBy { it.coverUrl }

        val cached = visible()
        send(cached)
        if (!refresh && cached.size > 1) return@channelFlow
        val semaphore = Semaphore(MAX_SEARCH_CONCURRENCY)
        val mutex = Mutex()
        val key = normalizeBookKey(book.name, book.author)
        val fresh = mutableListOf<SearchBook>()
        try {
            coroutineScope {
                for (source in sources) launch {
                    val result = semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        try {
                            withTimeoutOrNull(60_000L) {
                                WebBook.searchBook(source, book.name, coverLookup = true).firstOrNull()
                            }
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            null
                        }
                    } ?: return@launch
                    if (result.coverUrl.isNullOrBlank() || normalizeBookKey(result.name, result.author) != key) return@launch
                    mutex.withLock {
                        if (refresh && fresh.isEmpty()) hits.clear()
                        val cover = result.copy(intro = null, variable = null)
                        hits[source.bookSourceUrl] = cover
                        fresh.add(cover)
                        send(visible())
                    }
                }
            }
        } finally {
            runCatching { covers.save(book, fresh) }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Searches other enabled text sources for matching books to enable one-tap source switching.
     */
    fun findSwitchSources(book: Book): Flow<List<SearchBook>> = channelFlow {
        val enabled = sourceStore.enabledTextSources()
        val targetKey = normalizeBookKey(book.name, book.author)
        val targetNameKey = normalizeBookKey(book.name, "")
        val semaphore = Semaphore(MAX_SEARCH_CONCURRENCY)
        val mutex = Mutex()
        val found = ArrayList<SearchBook>()

        coroutineScope {
            enabled.map { src ->
                async(Dispatchers.IO) {
                    val items = semaphore.withPermit {
                        runCatching {
                            withTimeoutOrNull(10_000L) {
                                WebBook.searchBook(src, book.name, page = 1)
                            }.orEmpty()
                        }.getOrDefault(emptyList())
                    }
                    val exact = items.firstOrNull {
                        normalizeBookKey(it.name, it.author) == targetKey
                    }
                    val match = exact
                        ?: items.firstOrNull { normalizeBookKey(it.name, "") == targetNameKey }
                    if (match != null) {
                        val snapshot = mutex.withLock {
                            if (found.none { it.origin == match.origin && it.bookUrl == match.bookUrl }) {
                                found.add(match)
                            }
                            found.toList()
                        }
                        send(snapshot)
                    }
                }
            }.awaitAll()
        }
    }

    /**
     * Switches [currentBook] to [target] source and maps the reader to the best matching chapter.
     */
    suspend fun switchSource(
        currentBook: Book,
        target: SearchBook,
        currentChapterTitle: String?,
    ): Result<Pair<Book, List<BookChapter>>> = withContext(Dispatchers.IO) {
        val targetSource = sourceStore.get(target.origin)
            ?: return@withContext Result.failure(IllegalStateException("Target book source not found"))
        runCatching {
            val baseBook = target.toBook().copy(
                author = target.author.ifBlank { currentBook.author },
                addedAt = currentBook.addedAt,
                customCoverUrl = currentBook.customCoverUrl,
                durChapterTime = System.currentTimeMillis(),
                durChapterPos = 0,
            )
            val detailed = runCatching { WebBook.getBookInfo(targetSource, baseBook) }.getOrDefault(baseBook)
            val chapters = WebBook.getChapterList(targetSource, detailed)
            val matchedIndex = matchChapterIndex(chapters, currentChapterTitle, currentBook.durChapterIndex)
            val finalBook = detailed.copy(
                author = detailed.author.ifBlank { currentBook.author },
                totalChapterNum = chapters.size,
                durChapterIndex = matchedIndex,
                durChapterPos = 0,
                durChapterTitle = chapters.getOrNull(matchedIndex)?.title,
                latestChapterTitle = chapters.lastOrNull()?.title ?: detailed.latestChapterTitle,
            )
            val prevOrigins = shelfStore.readOrigins(currentBook.name, currentBook.author)
            if (prevOrigins.isNotEmpty() &&
                normalizeBookKey(currentBook.name, currentBook.author) != normalizeBookKey(finalBook.name, finalBook.author)
            ) {
                shelfStore.writeOrigins(finalBook.name, finalBook.author, prevOrigins)
            }
            if (shelfStore.isOnShelf(currentBook.bookUrl)) {
                cacheDownloader.clear(currentBook.bookUrl)
                chapterCache.clearBook(currentBook.bookUrl)
                shelfStore.replace(currentBook.bookUrl, finalBook)
            }
            if (chapters.isNotEmpty()) {
                shelfStore.writeChapters(finalBook.bookUrl, chapters)
            }
            finalBook to chapters
        }
    }

    fun addToShelf(book: Book) {
        val now = System.currentTimeMillis()
        shelfStore.save(book.copy(addedAt = now, lastOpenedAt = now))
    }

    fun markBookOpened(bookUrl: String) = shelfStore.markOpened(bookUrl)

    fun removeFromShelf(bookUrl: String) = removeFromShelf(setOf(bookUrl))

    fun removeFromShelf(urls: Set<String>) {
        val removed = shelfStore.books.value.filter { it.bookUrl in urls }
        urls.forEach(cacheDownloader::clear)
        shelfStore.removeAll(urls)
        urls.forEach(chapterCache::clearBook)
        val remaining = shelfStore.books.value.mapTo(hashSetOf()) { normalizeBookKey(it.name, it.author) }
        removed.forEach { book ->
            if (normalizeBookKey(book.name, book.author) !in remaining) {
                shelfStore.clearOrigins(book.name, book.author)
            }
        }
    }

    fun updateReadingProgress(
        bookUrl: String,
        chapterIndex: Int,
        chapterPos: Int,
        chapterTitle: String?,
        totalChapters: Int,
    ) {
        shelfStore.updateProgress(bookUrl, chapterIndex, chapterPos, chapterTitle, totalChapters)
    }

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        readerSettingsStore.update(transform)
    }

    private fun matchChapterIndex(
        chapters: List<BookChapter>,
        currentTitle: String?,
        fallbackIndex: Int,
    ): Int {
        if (chapters.isEmpty()) return 0
        val cleanTarget = normalizeChapterTitle(currentTitle)
        if (cleanTarget.isNotEmpty()) {
            val exact = chapters.indexOfFirst { normalizeChapterTitle(it.title) == cleanTarget }
            if (exact >= 0) return exact
            val partial = chapters.indexOfFirst {
                val c = normalizeChapterTitle(it.title)
                c.contains(cleanTarget) || cleanTarget.contains(c)
            }
            if (partial >= 0) return partial
        }
        return fallbackIndex.coerceIn(0, chapters.lastIndex)
    }

    private fun normalizeChapterTitle(title: String?): String =
        title.orEmpty().trim().lowercase().replace(Regex("[\\s\\p{Punct}：:，,。.！？!?（）()【】]"), "")

    private fun relevanceScore(name: String, author: String, query: String): Int {
        val n = name.lowercase()
        val a = author.lowercase()
        val q = query.lowercase()
        return when {
            n == q -> 100
            n.startsWith(q) -> 80
            n.contains(q) -> 60
            a == q -> 50
            a.contains(q) -> 40
            else -> 10
        }
    }

    private companion object {
        const val MAX_SEARCH_CONCURRENCY = 6
        const val MAX_PREFETCH_CONCURRENCY = 2
    }
}
