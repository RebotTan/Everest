package io.github.marckuku.listentime.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class LlmMessage(
    val role: String,
    val content: String,
)

/**
 * Minimal OpenAI-compatible LLM interface shared by smart purification, ASR refinement, and multi-role narration.
 */
interface LlmClient {
    suspend fun chat(
        messages: List<LlmMessage>,
        jsonMode: Boolean = true,
        maxTokens: Int? = null,
        temperature: Double = 0.2,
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
        .readTimeout(65, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun chat(
        messages: List<LlmMessage>,
        jsonMode: Boolean,
        maxTokens: Int?,
        temperature: Double,
        configOverride: AiConfig?,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = configOverride ?: settings.config.value
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("AI service is not configured"))
        }
        try {
            val first = executeChat(cfg, messages, jsonMode, maxTokens, temperature)
            if (first.isSuccess) return@withContext first
            val err = first.exceptionOrNull()
            // Some OpenAI-compatible gateways reject response_format=json_object with HTTP 400. Retry once without it.
            if (jsonMode && err is HttpStatusException && err.code == 400) {
                executeChat(cfg, messages, jsonMode = false, maxTokens = maxTokens, temperature = temperature)
            } else {
                first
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
            val url = buildEndpoint(baseUrl, "models")
            val req = Request.Builder()
                .url(url)
                .get()
                .applyAuth(cfg)
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}"))
                }
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"] as? JsonArray ?: return@withContext Result.success(emptyList())
                val ids = data.mapNotNull { elem ->
                    (elem as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }.distinct().sorted()
                Result.success(ids)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    override suspend fun testConnection(configOverride: AiConfig?): Result<Long> = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        val result = chat(
            messages = listOf(LlmMessage("user", "Reply with OK.")),
            jsonMode = false,
            maxTokens = 8,
            temperature = 0.0,
            configOverride = configOverride,
        )
        result.map {
            ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
        }
    }

    private fun executeChat(
        cfg: AiConfig,
        messages: List<LlmMessage>,
        jsonMode: Boolean,
        maxTokens: Int?,
        temperature: Double,
    ): Result<String> {
        val url = buildEndpoint(cfg.effectiveBaseUrl, "chat/completions")
        val payload = buildJsonObject {
            put("model", cfg.effectiveModel)
            put("temperature", temperature)
            if (maxTokens != null && maxTokens > 0) {
                put("max_tokens", maxTokens)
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
                                put("content", m.content)
                            },
                        )
                    }
                },
            )
        }.toString()

        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JsonMediaType))
            .applyAuth(cfg)
            .build()

        http.newCall(req).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) {
                return Result.failure(HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}"))
            }
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return Result.failure(IOException("Invalid response JSON"))
            val choices = root["choices"] as? JsonArray
            val first = choices?.firstOrNull() as? JsonObject
            val msg = first?.get("message") as? JsonObject
            val content = extractContentText(msg?.get("content"))
                ?: return Result.failure(IOException("Empty model response"))
            return Result.success(content)
        }
    }

    private fun extractContentText(elem: kotlinx.serialization.json.JsonElement?): String? {
        return when (elem) {
            is JsonPrimitive -> elem.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> elem.mapNotNull { part ->
                (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("").takeIf { it.isNotBlank() }
            else -> null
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

    private fun Request.Builder.applyAuth(cfg: AiConfig): Request.Builder {
        header("Accept", "application/json")
        val key = cfg.apiKey.trim()
        if (key.isNotEmpty()) {
            header("Authorization", "Bearer $key")
        }
        return this
    }

    companion object {
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()

        internal fun buildEndpoint(baseUrl: String, path: String): String {
            val clean = baseUrl.trim().trimEnd('/')
            val cleanPath = path.trimStart('/')
            return if (clean.endsWith("/$cleanPath")) clean else "$clean/$cleanPath"
        }
    }
}

class HttpStatusException(val code: Int, message: String) : IOException(message)
