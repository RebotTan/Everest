package io.github.marckuku.listentime.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.TimeUnit

@Serializable
data class LlmMessage(
    val role: String,
    val content: String,
    val imageUrls: List<String> = emptyList(),
)

/**
 * Minimal protocol-agnostic LLM interface supporting OpenAI-compatible and Anthropic Messages APIs.
 */
interface LlmClient {
    suspend fun chat(
        messages: List<LlmMessage>,
        jsonMode: Boolean = true,
        maxTokens: Int? = null,
        temperature: Double? = 0.2,
        configOverride: AiConfig? = null,
    ): Result<String>

    suspend fun listModels(configOverride: AiConfig? = null): Result<List<String>>

    suspend fun testConnection(configOverride: AiConfig? = null): Result<Long>
}

class OpenAiCompatClient(
    private val settings: AiSettingsStore,
    baseHttpClient: OkHttpClient = OkHttpClient(),
) : LlmClient {
    private val http = baseHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun chat(
        messages: List<LlmMessage>,
        jsonMode: Boolean,
        maxTokens: Int?,
        temperature: Double?,
        configOverride: AiConfig?,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = configOverride ?: settings.config.value
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("AI service is not configured"))
        }
        try {
            when (cfg.provider) {
                AiProviderType.OpenAI -> executeOpenAiChatWithFallback(cfg, messages, jsonMode, maxTokens, temperature)
                AiProviderType.Anthropic -> executeAnthropicChatWithFallback(cfg, messages, maxTokens, temperature)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    override suspend fun listModels(configOverride: AiConfig?): Result<List<String>> = withContext(Dispatchers.IO) {
        val cfg = configOverride ?: settings.config.value
        val baseUrl = cfg.effectiveBaseUrl
        if (baseUrl.isEmpty()) return@withContext Result.failure(IllegalStateException("Base URL is empty"))
        try {
            val url = when (cfg.provider) {
                AiProviderType.OpenAI -> buildOpenAiEndpoint(baseUrl, "models")
                AiProviderType.Anthropic -> buildAnthropicEndpoint(baseUrl, "models")
            }
            val req = Request.Builder()
                .url(url)
                .get()
                .applyHeaders(cfg)
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}"))
                }
                Result.success(parseModelIds(body))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    override suspend fun testConnection(configOverride: AiConfig?): Result<Long> = withContext(Dispatchers.IO) {
        val cfg = configOverride ?: settings.config.value
        val started = System.nanoTime()
        // Omit temperature and avoid tiny max_tokens caps on OpenAI so reasoning/thinking models succeed cleanly.
        val result = chat(
            messages = listOf(LlmMessage("user", "Hi")),
            jsonMode = false,
            maxTokens = if (cfg.provider == AiProviderType.Anthropic) 64 else null,
            temperature = null,
            configOverride = cfg,
        )
        result.map {
            ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
        }
    }

    // -------------------------------------------------------------------------
    // OpenAI Chat Completions protocol
    // -------------------------------------------------------------------------

    private fun executeOpenAiChatWithFallback(
        cfg: AiConfig,
        messages: List<LlmMessage>,
        jsonMode: Boolean,
        maxTokens: Int?,
        temperature: Double?,
    ): Result<String> {
        val hasImages = messages.any { it.imageUrls.isNotEmpty() }
        val first = executeOpenAiChat(cfg, messages, jsonMode, maxTokens, useMaxCompletionTokens = false, temperature = temperature)
        if (first.isSuccess) return first
        val rawErr = first.exceptionOrNull()
        val httpErr = rawErr as? HttpStatusException

        // Vision requests can time out on slow gateways or be rejected by non-vision / size-limited endpoints;
        // retry with text-only if the user prompt still carries text.
        if (hasImages && shouldFallbackFromImages(rawErr) && messages.any { it.role != "system" && it.content.isNotBlank() }) {
            val msg = httpErr?.message.orEmpty().lowercase()
            val wantsMaxCompletion = "max_completion_tokens" in msg
            val rejectsTemp = "temperature" in msg
            val textOnly = messages.map { it.copy(imageUrls = emptyList()) }
            return executeOpenAiChat(
                cfg = cfg,
                messages = textOnly,
                jsonMode = if (httpErr != null && (httpErr.code == 400 || httpErr.code == 422)) false else jsonMode,
                maxTokens = maxTokens,
                useMaxCompletionTokens = wantsMaxCompletion,
                temperature = if (rejectsTemp) null else temperature,
            )
        }

        if (httpErr == null || (httpErr.code != 400 && httpErr.code != 422)) return first

        val msg = httpErr.message.orEmpty().lowercase()
        val wantsMaxCompletion = "max_completion_tokens" in msg
        val rejectsTemp = "temperature" in msg
        val canRetry = jsonMode || wantsMaxCompletion || (rejectsTemp && temperature != null)
        if (!canRetry) return first

        return executeOpenAiChat(
            cfg = cfg,
            messages = messages,
            jsonMode = false,
            maxTokens = maxTokens,
            useMaxCompletionTokens = wantsMaxCompletion,
            temperature = if (rejectsTemp) null else temperature,
        )
    }

    private fun executeOpenAiChat(
        cfg: AiConfig,
        messages: List<LlmMessage>,
        jsonMode: Boolean,
        maxTokens: Int?,
        useMaxCompletionTokens: Boolean,
        temperature: Double?,
    ): Result<String> {
        val url = buildOpenAiEndpoint(cfg.effectiveBaseUrl, "chat/completions")
        val payload = buildJsonObject {
            put("model", cfg.effectiveModel)
            if (temperature != null) {
                put("temperature", temperature)
            }
            if (maxTokens != null && maxTokens > 0) {
                put(if (useMaxCompletionTokens) "max_completion_tokens" else "max_tokens", maxTokens)
            }
            if (jsonMode) {
                put(
                    "response_format",
                    buildJsonObject { put("type", "json_object") },
                )
            }
            put(
                "messages",
                buildJsonArray {
                    for (m in messages) {
                        add(
                            buildJsonObject {
                                put("role", m.role)
                                if (m.imageUrls.isEmpty()) {
                                    put("content", m.content)
                                } else {
                                    put(
                                        "content",
                                        buildJsonArray {
                                            if (m.content.isNotBlank()) {
                                                add(
                                                    buildJsonObject {
                                                        put("type", "text")
                                                        put("text", m.content)
                                                    },
                                                )
                                            }
                                            for (imgUrl in m.imageUrls) {
                                                add(
                                                    buildJsonObject {
                                                        put("type", "image_url")
                                                        put(
                                                            "image_url",
                                                            buildJsonObject { put("url", imgUrl) },
                                                        )
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
        }.toString()

        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JsonMediaType))
            .applyHeaders(cfg)
            .build()

        http.newCall(req).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) {
                return Result.failure(HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}"))
            }
            val content = parseOpenAiResponseText(body)
                ?: return Result.failure(IOException(describeEmptyOpenAiResponse(body)))
            return Result.success(content)
        }
    }

    // -------------------------------------------------------------------------
    // Anthropic Messages API protocol
    // -------------------------------------------------------------------------

    private fun executeAnthropicChatWithFallback(
        cfg: AiConfig,
        messages: List<LlmMessage>,
        maxTokens: Int?,
        temperature: Double?,
    ): Result<String> {
        val hasImages = messages.any { it.imageUrls.isNotEmpty() }
        val first = executeAnthropicChat(cfg, messages, maxTokens, temperature)
        if (first.isSuccess || !hasImages) return first
        if (!shouldFallbackFromImages(first.exceptionOrNull())) return first
        if (messages.none { it.role != "system" && it.content.isNotBlank() }) return first
        return executeAnthropicChat(
            cfg = cfg,
            messages = messages.map { it.copy(imageUrls = emptyList()) },
            maxTokens = maxTokens,
            temperature = temperature,
        )
    }

    private fun shouldFallbackFromImages(err: Throwable?): Boolean = when (err) {
        is SocketTimeoutException, is InterruptedIOException -> true
        is HttpStatusException -> err.code in ImageFallbackStatusCodes
        else -> false
    }

    private fun executeAnthropicChat(
        cfg: AiConfig,
        messages: List<LlmMessage>,
        maxTokens: Int?,
        temperature: Double?,
    ): Result<String> {
        val url = buildAnthropicEndpoint(cfg.effectiveBaseUrl, "messages")
        val payload = buildAnthropicPayload(
            model = cfg.effectiveModel,
            messages = messages,
            maxTokens = maxTokens,
            temperature = temperature,
        )
        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JsonMediaType))
            .applyHeaders(cfg)
            .build()

        http.newCall(req).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) {
                return Result.failure(HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}"))
            }
            val content = parseAnthropicResponseText(body)
                ?: return Result.failure(IOException(describeEmptyAnthropicResponse(body)))
            return Result.success(content)
        }
    }

    private fun extractErrorMessage(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val root = json.parseToJsonElement(trimmed).jsonObject
            val errObj = root["error"] as? JsonObject
            errObj?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.take(180)
    }

    private fun Request.Builder.applyHeaders(cfg: AiConfig): Request.Builder {
        header("Accept", "application/json")
        val key = cfg.apiKey.trim()
        when (cfg.provider) {
            AiProviderType.OpenAI -> {
                if (key.isNotEmpty()) {
                    header("Authorization", "Bearer $key")
                }
            }
            AiProviderType.Anthropic -> {
                header("anthropic-version", AnthropicApiVersion)
                if (key.isNotEmpty()) {
                    header("x-api-key", key)
                }
            }
        }
        return this
    }

    companion object {
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private const val AnthropicApiVersion = "2023-06-01"
        private const val DefaultAnthropicMaxTokens = 8_192
        private val ImageFallbackStatusCodes = setOf(400, 408, 413, 415, 422, 500, 502, 504)
        private val parser = Json { ignoreUnknownKeys = true }

        private fun parseDataUrl(url: String): Pair<String, String>? {
            if (!url.startsWith("data:", ignoreCase = true)) return null
            val comma = url.indexOf(',')
            if (comma <= 5 || comma >= url.lastIndex) return null
            val meta = url.substring(5, comma)
            if (!meta.endsWith(";base64", ignoreCase = true)) return null
            val mediaType = meta.substringBefore(';').trim().ifEmpty { "image/jpeg" }
            val data = url.substring(comma + 1).trim()
            if (data.isEmpty()) return null
            return mediaType to data
        }

        private fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty() || "://" in trimmed) return trimmed
            val lower = trimmed.lowercase()
            val local = lower.startsWith("localhost") ||
                lower.startsWith("127.0.0.1") ||
                lower.startsWith("10.") ||
                lower.startsWith("192.168.")
            return if (local) "http://$trimmed" else "https://$trimmed"
        }

        fun buildOpenAiEndpoint(baseUrl: String, path: String): String {
            val clean = normalizeBaseUrl(baseUrl)
            val cleanPath = path.trimStart('/')
            if (cleanPath == "chat/completions" && clean.endsWith("/chat/completions")) return clean
            val stripped = clean.removeSuffix("/chat/completions")
            val uriPath = runCatching { URI(stripped).path.orEmpty().trimEnd('/') }.getOrDefault("")
            val baseWithVersion = if (uriPath.isEmpty()) "$stripped/v1" else stripped
            return if (baseWithVersion.endsWith("/$cleanPath")) baseWithVersion else "$baseWithVersion/$cleanPath"
        }

        fun buildAnthropicEndpoint(baseUrl: String, path: String): String {
            val clean = normalizeBaseUrl(baseUrl)
            val cleanPath = path.trimStart('/')
            if (cleanPath == "messages" && clean.endsWith("/messages")) return clean
            val stripped = clean.removeSuffix("/messages")
            val uriPath = runCatching { URI(stripped).path.orEmpty().trimEnd('/') }.getOrDefault("")
            val baseWithVersion = if (uriPath.isEmpty()) "$stripped/v1" else stripped
            return if (baseWithVersion.endsWith("/$cleanPath")) baseWithVersion else "$baseWithVersion/$cleanPath"
        }

        fun buildAnthropicPayload(
            model: String,
            messages: List<LlmMessage>,
            maxTokens: Int?,
            temperature: Double?,
        ): String {
            val systemText = messages
                .filter { it.role.equals("system", ignoreCase = true) }
                .map { it.content.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n\n")
            val conversation = messages
                .filterNot { it.role.equals("system", ignoreCase = true) }
                .map { m ->
                    val role = if (m.role.equals("assistant", ignoreCase = true)) "assistant" else "user"
                    LlmMessage(role = role, content = m.content, imageUrls = m.imageUrls)
                }
                .ifEmpty { listOf(LlmMessage("user", "OK")) }

            return buildJsonObject {
                put("model", model)
                put("max_tokens", (maxTokens ?: DefaultAnthropicMaxTokens).coerceAtLeast(16))
                if (temperature != null) {
                    put("temperature", temperature.coerceIn(0.0, 1.0))
                }
                if (systemText.isNotEmpty()) {
                    put("system", systemText)
                }
                put(
                    "messages",
                    buildJsonArray {
                        for (m in conversation) {
                            add(
                                buildJsonObject {
                                    put("role", m.role)
                                    if (m.imageUrls.isEmpty()) {
                                        put("content", m.content)
                                    } else {
                                        put(
                                            "content",
                                            buildJsonArray {
                                                if (m.content.isNotBlank()) {
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "text")
                                                            put("text", m.content)
                                                        },
                                                    )
                                                }
                                                for (imgUrl in m.imageUrls) {
                                                    val dataUrl = parseDataUrl(imgUrl)
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "image")
                                                            put(
                                                                "source",
                                                                buildJsonObject {
                                                                    if (dataUrl != null) {
                                                                        put("type", "base64")
                                                                        put("media_type", dataUrl.first)
                                                                        put("data", dataUrl.second)
                                                                    } else {
                                                                        put("type", "url")
                                                                        put("url", imgUrl)
                                                                    }
                                                                },
                                                            )
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }.toString()
        }

        fun parseModelIds(body: String): List<String> {
            val parsed = runCatching { parser.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
            val array = when (parsed) {
                is JsonArray -> parsed
                is JsonObject -> (parsed["data"] as? JsonArray) ?: (parsed["models"] as? JsonArray)
                else -> null
            } ?: return emptyList()
            return array.mapNotNull { elem ->
                when (elem) {
                    is JsonPrimitive -> elem.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    is JsonObject -> {
                        val raw = elem["id"]?.jsonPrimitive?.contentOrNull
                            ?: elem["name"]?.jsonPrimitive?.contentOrNull
                        raw?.trim()?.removePrefix("models/")?.takeIf { it.isNotEmpty() }
                    }
                    else -> null
                }
            }.distinct().sorted()
        }

        fun parseOpenAiResponseText(body: String): String? {
            val root = runCatching { parser.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
            val choices = root["choices"] as? JsonArray
            val first = choices?.firstOrNull() as? JsonObject
            val msg = first?.get("message") as? JsonObject
            return extractOpenAiContent(msg?.get("content"))
                ?: extractOpenAiContent(msg?.get("reasoning_content"))
        }

        private fun describeEmptyOpenAiResponse(body: String): String {
            val root = runCatching { parser.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return "Empty model response"
            val errObj = root["error"] as? JsonObject
            val errMsg = errObj?.get("message")?.jsonPrimitive?.contentOrNull?.take(80)
            if (!errMsg.isNullOrBlank()) return errMsg
            val first = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            val finishReason = first?.get("finish_reason")?.jsonPrimitive?.contentOrNull
            return if (!finishReason.isNullOrBlank()) "Empty model response ($finishReason)" else "Empty model response"
        }

        private fun describeEmptyAnthropicResponse(body: String): String {
            val root = runCatching { parser.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return "Empty model response"
            val stopReason = root["stop_reason"]?.jsonPrimitive?.contentOrNull
            return if (!stopReason.isNullOrBlank()) "Empty model response ($stopReason)" else "Empty model response"
        }

        fun parseAnthropicResponseText(body: String): String? {
            val root = runCatching { parser.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
            val content = root["content"] as? JsonArray ?: return null
            val textParts = content.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull
                if (type == null || type == "text") {
                    obj["text"]?.jsonPrimitive?.contentOrNull
                } else {
                    null
                }
            }
            return textParts.joinToString("").takeIf { it.isNotBlank() }
        }

        private fun extractOpenAiContent(elem: JsonElement?): String? = when (elem) {
            is JsonPrimitive -> elem.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> elem.mapNotNull { part ->
                (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("").takeIf { it.isNotBlank() }
            else -> null
        }
    }
}

class HttpStatusException(val code: Int, message: String) : IOException(message)
