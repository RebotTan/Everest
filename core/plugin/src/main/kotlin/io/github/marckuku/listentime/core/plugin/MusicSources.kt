package io.github.marckuku.listentime.core.plugin

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.AtomicFile
import io.github.marckuku.listentime.core.model.MusicItem
import java.io.File
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Infers the standard LX/Ceru platform key (`wy`, `tx`, `kg`, `kw`, `mg`, `qs`) from a song or its catalog plugin,
 * so resolver plugins can automatically match songs across MusicFree and Ceru without manual per-plugin wiring.
 */
fun inferMusicPlatformKey(song: MusicItem, plugin: InstalledPlugin? = null): String? {
    val explicit = song.raw.string("_lxSource")
        ?: song.raw.string("source")
        ?: song.raw.string("_ceruProviderId")
    normalizePlatformKey(explicit)?.let { return it }
    normalizePlatformKey(plugin?.platform)?.let { return it }
    normalizePlatformKey(plugin?.displayName)?.let { return it }
    normalizePlatformKey(song.platform)?.let { return it }
    return null
}

internal fun normalizePlatformKey(raw: String?): String? {
    val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    val clean = s.removePrefix("ceru.").removePrefix("lx:")
    return when {
        clean == "wy" || "netease" in clean || "cloudmusic" in clean || "网易" in clean -> "wy" // ui-text: data
        clean == "tx" || clean == "qq" || "qq音乐" in clean || "qqmusic" in clean || "腾讯" in clean -> "tx" // ui-text: data
        clean == "kg" || "kugou" in clean || "酷狗" in clean -> "kg" // ui-text: data
        clean == "kw" || "kuwo" in clean || "酷我" in clean -> "kw" // ui-text: data
        clean == "mg" || "migu" in clean || "咪咕" in clean -> "mg" // ui-text: data
        clean == "qs" || "qishui" in clean || "soda" in clean || "汽水" in clean -> "qs" // ui-text: data
        clean in KnownShortKeys -> clean
        else -> null
    }
}

private val KnownShortKeys = setOf("wy", "tx", "kg", "kw", "mg", "qs")

/**
 * Where a song plays from: downloaded file → resolver-isolated media cache → session resolver override / explicit
 * alternative / automatic LX/Ceru resolver chain → song's own plugin (when fallback is allowed).
 * Media cache keys include the actual resolver ID so switching resolvers never returns stale URLs.
 */
class MusicSources(
    context: Context,
    private val manager: PluginManager,
    /** A finished download of the song, which plays without asking a plugin (MP-01). */
    private val localFile: (MusicItem) -> File? = { null },
) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val cache = MediaSourceCache(File(context.applicationContext.filesDir, "music-media-cache.json"))
    /** Per-song session override set from the player ("own" or a resolver's `platform` ID). */
    private val sessionOverrides = ConcurrentHashMap<String, String>()

    fun setSongResolverOverride(songKey: String, resolverPlatform: String?) {
        if (resolverPlatform.isNullOrBlank()) sessionOverrides.remove(songKey)
        else sessionOverrides[songKey] = resolverPlatform
    }

    fun songResolverOverride(songKey: String): String? = sessionOverrides[songKey]

    /** Enabled resolver plugins that can resolve [song] (matched by inferred platform key). */
    fun availableResolversFor(song: MusicItem): List<InstalledPlugin> {
        val installed = manager.plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == song.platform }
        val platformKey = inferMusicPlatformKey(song, own) ?: return emptyList()
        return installed.filter { plugin ->
            plugin.enabled &&
                plugin.platform != song.platform &&
                GetMediaSource in plugin.info.methods &&
                plugin.matchesPlatformKey(platformKey)
        }
    }

    suspend fun mediaSource(song: MusicItem, quality: String = DefaultQuality): MediaSource? {
        localFile(song)?.takeIf { withContext(Dispatchers.IO) { it.isFile } }?.let {
            return MediaSource(Uri.fromFile(it).toString(), emptyMap(), quality, it)
        }
        val installed = manager.plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == song.platform }?.takeIf { it.enabled }
        val platformKey = inferMusicPlatformKey(song, own)
        val config = manager.resolverConfig.value
        val override = sessionOverrides[song.key]

        // Build ordered candidate chain: external resolvers first (per override / alternative / auto routing), then own.
        val candidates = buildCandidates(song, own, installed, platformKey, config, override)
        if (candidates.isEmpty()) return null

        val cacheControl = (own?.info?.declared?.get("cacheControl") as? JsonPrimitive)?.contentOrNull ?: NoCache
        for (candidate in candidates) {
            val cacheKey = "${song.key}::${candidate.platform}"
            val isExternal = candidate.platform != song.platform
            val cached = cache.get(cacheKey, quality)
            if (cached != null && (cacheControl == Cache || (cacheControl == NoCache && offline()))) {
                return cached.copy(
                    resolverPlatform = if (isExternal) candidate.platform else null,
                    resolverName = if (isExternal) candidate.displayName else null,
                )
            }
            val resolved = resolveWith(candidate, song, quality, platformKey, isExternal)
            if (resolved != null) {
                if (cacheControl != NoStore) cache.put(cacheKey, quality, resolved)
                return resolved
            }
        }
        return null
    }

    private fun buildCandidates(
        song: MusicItem,
        own: InstalledPlugin?,
        installed: List<InstalledPlugin>,
        platformKey: String?,
        config: ResolverConfig,
        override: String?,
    ): List<InstalledPlugin> {
        val list = mutableListOf<InstalledPlugin>()

        // 1. Explicit in-player per-song override wins
        if (override != null) {
            if (override == ResolverConfig.RouteOwn) {
                if (own != null) list += own
                return list
            }
            installed.firstOrNull { it.platform == override && it.enabled && GetMediaSource in it.info.methods }?.let {
                list += it
            }
            return list
        }

        // 2. Per-plugin explicit alternative (existing MusicFree feature, now also supports LX/Ceru resolvers)
        val alt = own?.meta?.alternative?.let { altId ->
            installed.firstOrNull { it.platform == altId && it.enabled && GetMediaSource in it.info.methods }
        }
        if (alt != null) {
            list += alt
            if (config.fallbackOwn) list += own
            return list
        }

        // 3. Automatic platform routing (LX / Ceru resolver plugins)
        if (config.autoResolve && platformKey != null) {
            val route = config.platformRoutes[platformKey] ?: ResolverConfig.RouteAuto
            when (route) {
                ResolverConfig.RouteOwn -> Unit // Skip external resolvers for this platform
                ResolverConfig.RouteAuto -> {
                    installed.filter { plugin ->
                        plugin.enabled &&
                            plugin.platform != song.platform &&
                            plugin.role == PluginRole.Resolver &&
                            GetMediaSource in plugin.info.methods &&
                            plugin.matchesPlatformKey(platformKey)
                    }.forEach { list += it }
                }
                else -> {
                    installed.firstOrNull {
                        it.platform == route && it.enabled && GetMediaSource in it.info.methods
                    }?.let { list += it }
                    if (config.fallbackOwn) {
                        installed.filter { plugin ->
                            plugin.enabled &&
                                plugin.platform != route &&
                                plugin.platform != song.platform &&
                                plugin.role == PluginRole.Resolver &&
                                GetMediaSource in plugin.info.methods &&
                                plugin.matchesPlatformKey(platformKey)
                        }.forEach { list += it }
                    }
                }
            }
        }

        // 4. Song's own catalog plugin (either primary when no resolver matched, or fallback when enabled)
        if (own != null && (list.isEmpty() || config.fallbackOwn) && list.none { it.platform == own.platform }) {
            list += own
        }
        return list
    }

    private suspend fun resolveWith(
        parser: InstalledPlugin,
        song: MusicItem,
        quality: String,
        platformKey: String?,
        isExternal: Boolean,
    ): MediaSource? {
        if (GetMediaSource !in parser.info.methods) {
            if (isExternal) return null
            return (song.qualityUrl(quality) ?: song.raw.string("url"))
                ?.takeIf { it.isNotEmpty() }
                ?.let { authorized(it, emptyMap(), quality, null, null) }
        }
        val args = buildList<JsonElement> {
            add(song.raw)
            add(JsonPrimitive(quality))
            if (parser.protocol == PluginProtocol.Lx && platformKey != null) {
                add(JsonPrimitive(platformKey))
            }
        }
        var attempts = if (isExternal) 1 else 2
        while (true) {
            try {
                val host = manager.host(parser.platform) ?: throw PluginCallException("unavailable")
                val root = host.call(GetMediaSource, args)?.takeUnless { it is JsonNull }
                val url = (if (root == null && !isExternal) song.qualityUrl(quality) else (root as? JsonObject)?.string("url"))
                    ?.takeIf { it.isNotEmpty() } ?: return null
                return authorized(
                    url = url,
                    headers = ((root as? JsonObject)?.get("headers") as? JsonObject).strings(),
                    quality = quality,
                    resolverPlatform = if (isExternal) parser.platform else null,
                    resolverName = if (isExternal) parser.displayName else null,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (--attempts == 0) return null
                delay(RetryDelayMs)
            }
        }
    }

    private fun InstalledPlugin.matchesPlatformKey(platformKey: String): Boolean =
        info.resolverSources.keys.any { key -> normalizePlatformKey(key) == platformKey || key.equals(platformKey, true) }

    /** MusicFree's `formatAuthUrl`: `user:pass@` in a link becomes a Basic `Authorization` header. */
    private fun authorized(
        url: String,
        headers: Map<String, String>,
        quality: String,
        resolverPlatform: String?,
        resolverName: String?,
    ): MediaSource {
        val parsed = url.toHttpUrlOrNull()
        if (parsed == null || parsed.username.isEmpty() || parsed.password.isEmpty()) {
            return MediaSource(url, headers, quality, null, resolverPlatform, resolverName)
        }
        val token = Base64.getEncoder().encodeToString("${parsed.username}:${parsed.password}".toByteArray())
        return MediaSource(
            parsed.newBuilder().username("").password("").build().toString(),
            headers + ("Authorization" to "Basic $token"),
            quality,
            null,
            resolverPlatform,
            resolverName,
        )
    }

    private fun offline(): Boolean {
        val manager = connectivity ?: return false
        return try {
            manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val DefaultQuality = "standard"
        const val GetMediaSource = "getMediaSource"
        const val Cache = "cache"
        const val NoCache = "no-cache"
        const val NoStore = "no-store"
        const val RetryDelayMs = 150L
    }
}

/**
 * MusicFree's media cache: the links plugins gave, per song+resolver and quality, kept across launches.
 * When it holds 800 entries the oldest half is dropped.
 */
private class MediaSourceCache(file: File) {
    private val file = AtomicFile(file)
    private val lock = Mutex()
    private var songs: LinkedHashMap<String, JsonObject>? = null

    suspend fun get(key: String, quality: String): MediaSource? = lock.withLock {
        val entry = load()[key]?.get(quality) as? JsonObject ?: return@withLock null
        val url = entry.string("url")?.takeIf { it.isNotEmpty() } ?: return@withLock null
        val headers = (entry["headers"] as? JsonObject).strings()
        val agent = entry.string("userAgent")?.takeIf { agent -> agent.isNotEmpty() && headers.keys.none { it.equals(UserAgent, true) } }
        MediaSource(url, if (agent == null) headers else headers + (UserAgent to agent), quality)
    }

    suspend fun put(key: String, quality: String, source: MediaSource) = lock.withLock {
        val all = load()
        if (all.size >= MaxSongs) all.keys.take(MaxSongs / 2).forEach { all.remove(it) }
        val previous = all.remove(key) ?: JsonObject(emptyMap())
        all[key] = JsonObject(previous + (quality to buildJsonObject {
            put("url", source.url)
            put("headers", JsonObject(source.headers.mapValues { JsonPrimitive(it.value) }))
            source.headers[UserAgent]?.let { put("userAgent", it) }
        }))
        withContext(Dispatchers.IO) {
            val stream = try { file.startWrite() } catch (_: Exception) { return@withContext }
            try {
                stream.write(JsonObject(all).toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (_: Exception) {
                file.failWrite(stream)
            }
        }
    }

    private suspend fun load(): LinkedHashMap<String, JsonObject> = songs ?: withContext(Dispatchers.IO) {
        val read = LinkedHashMap<String, JsonObject>()
        try {
            if (file.baseFile.exists()) Json.parseToJsonElement(file.readFully().decodeToString()).jsonObject.forEach { (key, value) ->
                if (value is JsonObject) read[key] = value
            }
        } catch (_: Exception) {
            // A damaged cache only means the links are asked again.
        }
        read
    }.also { songs = it }

    private companion object {
        const val MaxSongs = 800
        const val UserAgent = "user-agent"
    }
}

private fun MusicItem.qualityUrl(quality: String): String? = ((raw["qualities"] as? JsonObject)?.get(quality) as? JsonObject)?.string("url")

private fun JsonObject?.strings(): Map<String, String> =
    this?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.let { key to it } }?.toMap().orEmpty()

private fun JsonObject.string(name: String): String? {
    val value: JsonElement = this[name] ?: return null
    return (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull
}
