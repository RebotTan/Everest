package io.github.marckuku.listentime.core.book.model

import io.github.marckuku.listentime.core.book.store.SourceStateStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

@Serializable
enum class TtsEngineType { System, Http }

/**
 * Legado-compatible HTTP TTS source definition (`httpTTS.json`).
 * Supports Legado URL rules with `{{speakText}}`, `{{speakSpeed}}`, `<js>...</js>`, `@js:...`,
 * `loginUi` / `loginUrl` voice configuration, and `,{"method":"POST","body":...,"headers":...}`.
 */
@Serializable
data class HttpTtsSource(
    val id: Long = System.currentTimeMillis(),
    val name: String = "",
    val url: String = "",
    val contentType: String? = null,
    override val concurrentRate: String? = "0",
    override val loginUrl: String? = null,
    override val loginUi: String? = null,
    override val header: String? = null,
    override val jsLib: String? = null,
    override val enabledCookieJar: Boolean? = false,
    val loginCheckJs: String? = null,
    /** Optional Legado source-level speed override (0..80, 5 = 1.0x). */
    val speed: Int? = null,
    val lastUpdateTime: Long = System.currentTimeMillis(),
) : BaseBookSource {

    override fun getTag(): String = name
    override fun getKey(): String = "httpTts:$id"

    override fun getVariable(): String = SourceStateStore.getVariable(getKey())

    override fun setVariable(variable: String?) {
        SourceStateStore.setVariable(getKey(), variable)
    }

    override fun put(key: String, value: String): String {
        SourceStateStore.putKv(getKey(), key, value)
        return value
    }

    override fun get(key: String): String = SourceStateStore.getKv(getKey(), key)

    fun hasLoginConfig(): Boolean = !loginUi.isNullOrBlank() || !getLoginJs().isNullOrBlank()

    companion object {
        /** Parses either a single Legado HttpTTS JSON object or a JSON array. */
        fun parseList(rawJson: String): List<HttpTtsSource> {
            val trimmed = rawJson.trim().removePrefix("\uFEFF")
            if (trimmed.isEmpty()) return emptyList()
            val root = BookJson.parseToJsonElement(trimmed)
            val elements = when (root) {
                is JsonArray -> root.toList()
                is JsonObject -> listOf(root)
                else -> emptyList()
            }
            val now = System.currentTimeMillis()
            val result = ArrayList<HttpTtsSource>(elements.size)
            elements.forEachIndexed { idx, elem ->
                val obj = elem as? JsonObject ?: return@forEachIndexed
                val name = obj.optString("name")?.trim().orEmpty()
                val url = obj.optString("url")?.trim().orEmpty()
                if (name.isEmpty() || url.isEmpty()) return@forEachIndexed
                val id = (obj["id"] as? JsonPrimitive)?.longOrNull
                    ?: (obj["id"] as? JsonPrimitive)?.content?.toLongOrNull()
                    ?: (now + idx)
                val loginUiElem = obj["loginUi"]
                val loginUiStr = when (loginUiElem) {
                    null -> null
                    is JsonPrimitive -> loginUiElem.content
                    else -> loginUiElem.toString()
                }
                result.add(
                    HttpTtsSource(
                        id = id,
                        name = name,
                        url = url,
                        contentType = obj.optString("contentType")?.takeIf { it.isNotBlank() },
                        concurrentRate = obj.optString("concurrentRate") ?: "0",
                        loginUrl = obj.optString("loginUrl"),
                        loginUi = loginUiStr,
                        header = obj.optString("header"),
                        jsLib = obj.optString("jsLib"),
                        enabledCookieJar = (obj["enabledCookieJar"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        loginCheckJs = obj.optString("loginCheckJs"),
                        speed = (obj["speed"] as? JsonPrimitive)?.intOrNull,
                        lastUpdateTime = (obj["lastUpdateTime"] as? JsonPrimitive)?.longOrNull ?: now,
                    ),
                )
            }
            return result
        }
    }
}

private fun JsonObject.optString(key: String): String? {
    val prim = this[key] as? JsonPrimitive ?: return null
    return if (prim.isString) prim.content else prim.content.takeIf { it != "null" }
}
