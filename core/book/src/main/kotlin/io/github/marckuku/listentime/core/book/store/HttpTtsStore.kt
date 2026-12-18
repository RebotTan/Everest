package io.github.marckuku.listentime.core.book.store

import io.github.marckuku.listentime.core.book.model.BookJson
import io.github.marckuku.listentime.core.book.model.BookSourceImportResult
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Local JSON store for Legado-compatible HTTP TTS engines (`books/http_tts.json`).
 */
class HttpTtsStore(dir: File) {
    private val file = File(dir, "http_tts.json")
    private val lock = Any()
    private val _sources = MutableStateFlow<List<HttpTtsSource>>(loadFromDisk())
    val sources: StateFlow<List<HttpTtsSource>> = _sources.asStateFlow()

    fun get(id: Long): HttpTtsSource? = _sources.value.firstOrNull { it.id == id }

    fun importJson(rawJson: String): BookSourceImportResult {
        val parsed = HttpTtsSource.parseList(rawJson)
        if (parsed.isEmpty()) return BookSourceImportResult(0, 0, 0)
        return upsertAll(parsed)
    }

    fun upsert(source: HttpTtsSource): HttpTtsSource {
        val normalized = source.copy(
            name = source.name.trim(),
            url = source.url.trim(),
            lastUpdateTime = System.currentTimeMillis(),
        )
        synchronized(lock) {
            val map = LinkedHashMap<Long, HttpTtsSource>()
            _sources.value.forEach { map[it.id] = it }
            map[normalized.id] = normalized
            val next = map.values.toList()
            _sources.value = next
            persist(next)
        }
        return normalized
    }

    fun upsertAll(incoming: List<HttpTtsSource>): BookSourceImportResult {
        var added = 0
        var updated = 0
        var skipped = 0
        synchronized(lock) {
            val list = _sources.value.toMutableList()
            val claimedIndices = HashSet<Int>()
            for (raw in incoming) {
                val name = raw.name.trim()
                val url = raw.url.trim()
                if (name.isEmpty() || url.isEmpty()) {
                    skipped++
                    continue
                }
                val item = raw.copy(name = name, url = url)
                val byId = if (item.id != 0L) {
                    list.indexOfFirst { it.id == item.id }.takeIf { it >= 0 && it !in claimedIndices } ?: -1
                } else {
                    -1
                }
                val existingIdx = if (byId >= 0) {
                    byId
                } else {
                    list.indexOfFirst { it.name == item.name && it.url == item.url }
                }
                if (existingIdx >= 0) {
                    val keepId = list[existingIdx].id
                    list[existingIdx] = item.copy(id = keepId)
                    claimedIndices.add(existingIdx)
                    updated++
                } else {
                    // Guard against duplicate or zero IDs inside community packs.
                    var uniqueId = if (item.id != 0L) item.id else System.currentTimeMillis()
                    while (uniqueId == 0L || list.any { it.id == uniqueId }) uniqueId++
                    list.add(item.copy(id = uniqueId))
                    claimedIndices.add(list.lastIndex)
                    added++
                }
            }
            _sources.value = list
            persist(list)
        }
        return BookSourceImportResult(added, updated, skipped)
    }

    fun remove(id: Long) = removeAll(setOf(id))

    fun removeAll(ids: Set<Long>) {
        synchronized(lock) {
            val next = _sources.value.filterNot { it.id in ids }
            _sources.value = next
            persist(next)
        }
    }

    fun clear() {
        synchronized(lock) {
            _sources.value = emptyList()
            persist(emptyList())
        }
    }

    fun replaceAll(list: List<HttpTtsSource>) {
        synchronized(lock) {
            _sources.value = list
            persist(list)
        }
    }

    fun exportJson(items: List<HttpTtsSource> = _sources.value): String =
        BookJson.encodeToString(ListSerializer(HttpTtsSource.serializer()), items)

    private fun loadFromDisk(): List<HttpTtsSource> {
        if (!file.exists()) return emptyList()
        return runCatching {
            BookJson.decodeFromString(ListSerializer(HttpTtsSource.serializer()), file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<HttpTtsSource>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(BookJson.encodeToString(ListSerializer(HttpTtsSource.serializer()), list))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}
