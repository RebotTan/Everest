package io.github.marckuku.listentime.core.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic local JSON store for [AiConfig] (`ai/config.json`).
 */
class AiSettingsStore(rootDir: File) {
    private val file = File(File(rootDir, "ai"), "config.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val mutable = MutableStateFlow(load())
    val config: StateFlow<AiConfig> = mutable.asStateFlow()

    fun update(transform: (AiConfig) -> AiConfig) {
        synchronized(lock) {
            val next = transform(mutable.value)
            if (next == mutable.value) return
            mutable.value = next
            saveLocked(next)
        }
    }

    /** Exports [AiConfig] for backup archives; strips [AiConfig.apiKey] unless [includeApiKey] is true. */
    fun exportForBackup(includeApiKey: Boolean = false): AiConfig {
        val current = mutable.value
        return if (includeApiKey) current.copy(lastTestLatencyMs = null)
        else current.copy(apiKey = "", lastTestLatencyMs = null)
    }

    /** Restores [AiConfig] from backup; preserves the local API key when the backup omitted it. */
    fun restoreFromBackup(incoming: AiConfig) {
        synchronized(lock) {
            val current = mutable.value
            val restored = if (incoming.apiKey.isBlank() && incoming.provider == current.provider && incoming.effectiveBaseUrl == current.effectiveBaseUrl) {
                incoming.copy(apiKey = current.apiKey, lastTestLatencyMs = null)
            } else {
                incoming.copy(lastTestLatencyMs = null)
            }
            mutable.value = restored
            saveLocked(restored)
        }
    }

    private fun load(): AiConfig {
        if (!file.exists()) return AiConfig()
        return runCatching { json.decodeFromString<AiConfig>(file.readText()) }.getOrDefault(AiConfig())
    }

    private fun saveLocked(cfg: AiConfig) {
        runCatching {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(AiConfig.serializer(), cfg)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(file)) {
                file.writeText(payload)
                tmp.delete()
            }
        }
    }
}
