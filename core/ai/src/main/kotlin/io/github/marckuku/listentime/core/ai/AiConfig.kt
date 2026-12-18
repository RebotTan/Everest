package io.github.marckuku.listentime.core.ai

import kotlinx.serialization.Serializable

/**
 * Built-in OpenAI-compatible provider presets. No API keys or accounts are bundled.
 */
@Serializable
enum class AiProviderPreset(
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val requiresApiKey: Boolean = true,
) {
    DeepSeek(
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
    ),
    Qwen(
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-plus",
        suggestedModels = listOf("qwen-plus", "qwen-turbo", "qwen-max"),
    ),
    SiliconFlow(
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "Qwen/Qwen2.5-14B-Instruct",
        suggestedModels = listOf("Qwen/Qwen2.5-14B-Instruct", "deepseek-ai/DeepSeek-V3"),
    ),
    Ollama(
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5:7b",
        suggestedModels = listOf("qwen2.5:7b", "qwen2.5:14b"),
        requiresApiKey = false,
    ),
    Custom(
        defaultBaseUrl = "",
        defaultModel = "",
        suggestedModels = emptyList(),
    ),
    ;

    val showsEditableBaseUrl: Boolean
        get() = this == Ollama || this == Custom
}

/**
 * Persisted LLM service configuration and feature switches.
 */
@Serializable
data class AiConfig(
    val provider: AiProviderPreset = AiProviderPreset.DeepSeek,
    val baseUrl: String = AiProviderPreset.DeepSeek.defaultBaseUrl,
    val apiKey: String = "",
    val model: String = AiProviderPreset.DeepSeek.defaultModel,
    val smartPurifyEnabled: Boolean = true,
    val asrRefineAutoEnabled: Boolean = false,
    val multiRoleEnabled: Boolean = false,
    val lastTestLatencyMs: Long? = null,
) {
    val effectiveBaseUrl: String
        get() = baseUrl.trim().trimEnd('/').ifEmpty { provider.defaultBaseUrl }

    val effectiveModel: String
        get() = model.trim().ifEmpty { provider.defaultModel }

    val isConfigured: Boolean
        get() = effectiveBaseUrl.isNotEmpty() &&
            effectiveModel.isNotEmpty() &&
            (!provider.requiresApiKey || apiKey.trim().isNotEmpty())

    fun withProvider(next: AiProviderPreset): AiConfig {
        if (next == provider) return this
        val nextUrl = if (next == AiProviderPreset.Custom) {
            if (provider.defaultBaseUrl == baseUrl) "" else baseUrl
        } else {
            next.defaultBaseUrl
        }
        val nextModel = if (next == AiProviderPreset.Custom) {
            if (provider.defaultModel == model) "" else model
        } else {
            next.defaultModel
        }
        return copy(
            provider = next,
            baseUrl = nextUrl,
            model = nextModel,
            lastTestLatencyMs = null,
        )
    }

    fun maskedKey(): String {
        val raw = apiKey.trim()
        if (raw.isEmpty()) return ""
        return when {
            raw.length <= 8 -> "••••••••"
            else -> "${raw.take(6)}••••••••${raw.takeLast(4)}"
        }
    }
}
