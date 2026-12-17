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
    plugin?.let(::inferPluginPlatformKey)?.let { return it }
    normalizePlatformKey(song.platform)?.let { return it }
    return null
}

/** Infers the standard LX/Ceru platform key (`wy`, `tx`, `kg`, `kw`, `mg`, `qs`) for an installed catalog plugin. */
fun inferPluginPlatformKey(plugin: InstalledPlugin): String? =
    normalizePlatformKey(plugin.platform) ?: normalizePlatformKey(plugin.displayName)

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
 * alternative / default & per-platform LX/Ceru resolver chain → song's own plugin (when fallback is enabled).
 * Both the link cache and the player's disk audio cache are scoped by resolver ID so switching resolvers takes effect immediately.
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

    /**
     * The primary resolver scope currently expected for [song] (`"own"` or an external resolver's `platform` ID).
     * Used by [MusicPlayback] so cached audio from a previous resolver is never replayed after switching resolvers.
     */
    fun expectedResolverScope(song: MusicItem): String {
        val installed = manager.plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == song.platform }?.takeIf { it.enabled }
        val platformKey = inferMusicPlatformKey(song, own)
        val candidates = buildCandidates(song, own, installed, platformKey, manager.resolverConfig.value, sessionOverrides[song.key])
        val primary = candidates.firstOrNull() ?: return ResolverConfig.RouteOwn
        return if (primary.platform == song.platform) ResolverConfig.RouteOwn else primary.platform
    }

    /** Display name of an external resolver scope, or null for `"own"`. */
    fun resolverDisplayName(scope: String): String? {
        if (scope == ResolverConfig.RouteOwn) return null
        return manager.plugins.value.orEmpty().firstOrNull { it.platform == scope }?.displayName
    }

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

    /**
     * Resolves [song] across [qualities] in resolver-first order: the primary resolver tries all requested qualities
     * before falling back to backup resolvers or the song's own catalog plugin, so a catalog's low-bitrate trial link
     * cannot hijack a configured high-quality resolver.
     */
    suspend fun mediaSourceAcrossQualities(song: MusicItem, qualities: List<String>): Pair<String, MediaSource>? {
        localFile(song)?.takeIf { withContext(Dispatchers.IO) { it.isFile } }?.let {
            val q = qualities.firstOrNull() ?: DefaultQuality
            return q to MediaSource(Uri.fromFile(it).toString(), emptyMap(), q, it)
        }
        val installed = manager.plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == song.platform }?.takeIf { it.enabled }
        val platformKey = inferMusicPlatformKey(song, own)
        val config = manager.resolverConfig.value
        val override = sessionOverrides[song.key]
        val candidates = buildCandidates(song, own, installed, platformKey, config, override)
        if (candidates.isEmpty()) return null

        val cacheControl = (own?.info?.declared?.get("cacheControl") as? JsonPrimitive)?.contentOrNull ?: NoCache
        for (candidate in candidates) {
            val isExternal = candidate.platform != song.platform
            for (quality in qualities) {
                val resolved = resolveCandidate(candidate, song, quality, platformKey, isExternal, cacheControl)
                if (resolved != null) return quality to resolved
            }
        }
        return null
    }

    suspend fun mediaSource(song: MusicItem, quality: String = DefaultQuality): MediaSource? =
        mediaSourceAcrossQualities(song, listOf(quality))?.second

    private suspend fun resolveCandidate(
        candidate: InstalledPlugin,
        song: MusicItem,
        quality: String,
        platformKey: String?,
        isExternal: Boolean,
        cacheControl: String,
    ): MediaSource? {
        val cacheKey = "${song.key}::${candidate.platform}"
        val cached = cache.get(cacheKey, quality)
        if (cached != null && (cacheControl == Cache || (cacheControl == NoCache && offline()))) {
            return cached.copy(
                resolverPlatform = if (isExternal) candidate.platform else null,
                resolverName = if (isExternal) candidate.displayName else null,
            )
        }
        val resolved = resolveWith(candidate, song, quality, platformKey, isExternal) ?: return null
        if (cacheControl != NoStore) cache.put(cacheKey, quality, resolved)
        return resolved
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

        // 1. Explicit in-player per-song override wins (strictly single target; no silent hijack)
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

        // 2. Per-plugin explicit alternative (existing MusicFree feature, also supports LX/Ceru resolvers)
        val alt = own?.meta?.alternative?.let { altId ->
            installed.firstOrNull { it.platform == altId && it.enabled && GetMediaSource in it.info.methods }
        }
        if (alt != null) {
            list += alt
            if (config.fallbackOwn) list += own
            return list
        }

        // 3. Global default resolver & per-platform route (LX / resolver plugins)
        if (platformKey != null) {
            val perPlatform = config.platformRoutes[platformKey]
            val route = when {
                perPlatform == null || perPlatform == ResolverConfig.RouteDefault -> config.effectiveDefault
                else -> perPlatform
            }
            val matchingResolvers = installed.filter { plugin ->
                plugin.enabled &&
                    plugin.platform != song.platform &&
                    plugin.role == PluginRole.Resolver &&
                    GetMediaSource in plugin.info.methods &&
                    plugin.matchesPlatformKey(platformKey)
            }
            when (route) {
                ResolverConfig.RouteOwn -> Unit // Skip external resolvers
                ResolverConfig.RouteAuto -> {
                    matchingResolvers.forEach { list += it }
                }
                else -> {
                    // Preferred default or platform-pinned resolver first
                    installed.firstOrNull {
                        it.platform == route &&
                            it.enabled &&
                            it.platform != song.platform &&
                            GetMediaSource in it.info.methods &&
                            (it.info.resolverSources.isEmpty() || it.matchesPlatformKey(platformKey))
                    }?.let { list += it }
                    // Then backup resolvers in user sort order if fallback is enabled
                    if (config.fallbackOwn) {
                        matchingResolvers.filter { it.platform != route }.forEach { list += it }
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
