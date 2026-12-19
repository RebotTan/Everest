package io.github.marckuku.listentime.core.speech

import io.github.marckuku.listentime.core.ai.JsonExtractors
import io.github.marckuku.listentime.core.ai.LlmClient
import io.github.marckuku.listentime.core.ai.LlmMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class WindowRefineResult(
    val cues: List<TranscriptCue>,
    val coveredRange: TimeRange,
    val changedCount: Int = 0,
)

/**
 * Refines a completed on-device ASR transcript using an LLM in full-episode context:
 * - Sends all segments together in one request (splitting only if an episode exceeds safe output length limits).
 * - Preserves strict 1-to-1 segment alignment without merging or dropping lines, keeping exact millisecond timestamps.
 * - Uses album title, episode title, album intro, and album character/term glossary to fix homophones, proper nouns,
 *   pronouns, punctuation, quotation marks, and optional dialogue speaker tags.
 * - Surfaces high-confidence proper-noun corrections that can feed back into [AlbumGlossaryStore].
 */
object TranscriptRefiner {
    const val MaxCuesPerRequest = 180
    const val MaxCharsPerRequest = 8_000
    const val ContextOverlap = 5

    /**
     * Groups all sorted cues into as few requests as possible: normal episodes fit into a single request, while
     * unusually long episodes split cleanly at [MaxCuesPerRequest] / [MaxCharsPerRequest] boundaries.
     */
    fun splitBatches(cues: List<TranscriptCue>): List<List<TranscriptCue>> {
        if (cues.isEmpty()) return emptyList()
        val sorted = cues.sortedBy { it.startMs }
        val totalChars = sorted.sumOf { it.text.length }
        if (sorted.size <= MaxCuesPerRequest && totalChars <= MaxCharsPerRequest) {
            return listOf(sorted)
        }
        val batches = ArrayList<List<TranscriptCue>>()
        var current = ArrayList<TranscriptCue>()
        var currentChars = 0
        for (cue in sorted) {
            val len = cue.text.length
            if (current.isNotEmpty() && (current.size >= MaxCuesPerRequest || currentChars + len > MaxCharsPerRequest)) {
                batches += current
                current = ArrayList()
                currentChars = 0
            }
            current += cue
            currentChars += len
        }
        if (current.isNotEmpty()) batches += current
        return batches
    }

    suspend fun refineBatch(
        client: LlmClient,
        albumTitle: String,
        episodeTitle: String,
        albumIntro: String?,
        glossary: List<GlossaryEntry>,
        contextPrefix: List<TranscriptCue>,
        batchCues: List<TranscriptCue>,
    ): Result<WindowRefineResult> {
        if (batchCues.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty transcript batch"))
        }
        val range = TimeRange(
            startMs = batchCues.first().startMs,
            endMs = batchCues.maxOf { it.endMs }.coerceAtLeast(batchCues.first().startMs + 1L),
        )
        // Place stable per-album instructions, intro, and glossary in the system prefix so repeated requests
        // across segments and episodes hit the provider's prompt cache.
        val system = buildString {
            appendLine("你是中文有声书文稿精修编辑。输入是离线语音识别按停顿时间切分好的带编号口语片段，请通读全文并结合专辑简介与词表逐段精修：") // ui-text: data
            appendLine("1. 严格保持原分段数量与编号（0..N-1 一一对应），绝不合并、拆分、遗漏或改写原意。") // ui-text: data
            appendLine("2. 修正同音错字、人名地名、专有名词、成语及“他/她/它”，去掉无意义口误重复，补全书面标点。") // ui-text: data
            appendLine("3. 对话与跨段引号规范（标准中文跨段引号）：") // ui-text: data
            appendLine("   - 同一人物一句话或一段长发言被切跨多个连续编号时，每一段都保持标注同一位说话人；按中文标准跨段引号排版，每段段首加左引号“，仅在整段对话真正结束的最后一段段尾加右引号”，中间自然用逗号/分号过渡，不强行切句号。") // ui-text: data
            appendLine("   - 单段内同时包含旁白与说话时，规范断句加引号（如：陈着笑了笑说：“你先回去吧。”）并标注说话人；纯旁白、动作或不确定说话人则不标说话人。") // ui-text: data
            appendLine("4. 仅输出紧凑合法 JSON 对象，以段号字符串为键：旁白直接写文本字符串，人物对话写二元数组 [\"角色名\",\"文本\"]。") // ui-text: data
            appendLine("示例：{\"0\":\"门轻轻推开。\",\"1\":[\"陈着\",\"“你先别急，\"],\"2\":[\"陈着\",\"“坐下来慢慢说。”\"]}") // ui-text: data
            if (albumTitle.isNotBlank()) appendLine("专辑：$albumTitle") // ui-text: data
            val intro = AlbumGlossaryExtractor.stripHtml(albumIntro).take(600)
            if (intro.isNotEmpty()) appendLine("专辑简介：$intro") // ui-text: data
            if (glossary.isNotEmpty()) {
                fun formatGlossaryEntry(entry: GlossaryEntry): String {
                    val base = when (entry.pronoun) {
                        GlossaryPronoun.He -> "${entry.term}(他)" // ui-text: data
                        GlossaryPronoun.She -> "${entry.term}(她)" // ui-text: data
                        GlossaryPronoun.It -> "${entry.term}(它)" // ui-text: data
                        GlossaryPronoun.None -> entry.term
                    }
                    return if (entry.aliases.isNotEmpty()) {
                        "$base[常见误识别:${entry.aliases.take(3).joinToString("/")}]" // ui-text: data
                    } else {
                        base
                    }
                }
                val protagonists = glossary.filter { it.protagonist }
                val others = glossary.filterNot { it.protagonist }.take((80 - protagonists.size).coerceAtLeast(0))
                if (protagonists.isNotEmpty()) {
                    val proText = protagonists.joinToString("、", transform = ::formatGlossaryEntry) // ui-text: data
                    appendLine("核心主角（高频出现，请重点核对同音错字）：$proText") // ui-text: data
                }
                if (others.isNotEmpty()) {
                    val terms = others.joinToString("、", transform = ::formatGlossaryEntry) // ui-text: data
                    appendLine("专辑角色与词表：$terms") // ui-text: data
                }
            }
        }.trimEnd()

        val user = buildString {
            if (episodeTitle.isNotBlank()) appendLine("本集：$episodeTitle") // ui-text: data
            if (contextPrefix.isNotEmpty()) {
                appendLine("上文衔接参考（勿重复输出）：") // ui-text: data
                contextPrefix.takeLast(ContextOverlap).forEach { prev ->
                    val prefix = prev.speaker?.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
                    appendLine("- $prefix${prev.text}")
                }
            }
            appendLine("待精修文稿（共 ${batchCues.size} 段，编号 0..${batchCues.lastIndex}，请按编号逐段输出）：") // ui-text: data
            batchCues.forEachIndexed { idx, cue ->
                appendLine("[$idx] ${cue.text}")
            }
        }

        val raw = client.chat(
            messages = listOf(LlmMessage("system", system), LlmMessage("user", user)),
            jsonMode = true,
            maxTokens = null,
            temperature = 0.15,
        ).getOrElse { return Result.failure(it) }

        val root = JsonExtractors.parseObject(raw)
        val (cues, changedCount) = when {
            root != null -> parseAlignedCuesFromObject(root, batchCues)
            else -> JsonExtractors.parseArray(raw)?.let { parseAlignedCues(it, batchCues) }
        } ?: return Result.failure(IllegalStateException("Empty refined items"))
        return Result.success(
            WindowRefineResult(
                cues = cues,
                coveredRange = range,
                changedCount = changedCount,
            ),
        )
    }

    private fun parseAlignedCuesFromObject(
        root: JsonObject,
        batchCues: List<TranscriptCue>,
    ): Pair<List<TranscriptCue>, Int>? {
        val preferredKeys = listOf("items", "segments", "lines", "cues", "data", "result", "transcript")
        for (key in preferredKeys) {
            val elem = root[key] ?: continue
            when (elem) {
                is JsonArray -> parseAlignedCues(elem, batchCues)?.let { return it }
                is JsonObject -> parseAlignedCuesFromMap(elem, batchCues)?.let { return it }
                else -> Unit
            }
        }
        // Check direct indexed map (`{"0":"...", "1":["角色","..."]}`) BEFORE scanning nested containers,
        // so tuple arrays under numeric keys are never mistaken for a top-level cue list.
        parseAlignedCuesFromMap(root, batchCues)?.let { return it }
        // Fallback: first non-numeric, non-glossary array or map inside the JSON object.
        for ((key, value) in root) {
            if (key.equals("glossary", ignoreCase = true) || parseIndexToken(key) != null) continue
            when (value) {
                is JsonArray -> parseAlignedCues(value, batchCues)?.let { return it }
                is JsonObject -> parseAlignedCuesFromMap(value, batchCues)?.let { return it }
                else -> Unit
            }
        }
        return null
    }

    private fun parseAlignedCuesFromMap(
        map: JsonObject,
        batchCues: List<TranscriptCue>,
    ): Pair<List<TranscriptCue>, Int>? {
        val byIndex = HashMap<Int, Pair<String, String?>>()
        for ((rawKey, value) in map) {
            val idx = parseIndexToken(rawKey) ?: continue
            if (idx !in batchCues.indices) continue
            when (value) {
                is JsonPrimitive -> {
                    val text = value.contentOrNull?.trim().orEmpty()
                    if (text.isNotEmpty()) byIndex[idx] = text to null
                }
                is JsonArray -> parseTupleEntry(value)?.let { (text, speaker) ->
                    byIndex[idx] = text to speaker
                }
                is JsonObject -> {
                    val text = extractItemText(value)
                    if (text.isNotEmpty()) byIndex[idx] = text to extractItemSpeaker(value)
                }
                else -> Unit
            }
        }
        if (byIndex.isEmpty()) return null
        return materializeAligned(byIndex, batchCues)
    }

    internal fun parseAlignedCues(
        items: JsonArray?,
        batchCues: List<TranscriptCue>,
    ): Pair<List<TranscriptCue>, Int>? {
        if (items == null || items.isEmpty()) return null
        val byIndex = HashMap<Int, Pair<String, String?>>(items.size)
        var positional = 0
        for (elem in items) {
            when (elem) {
                is JsonPrimitive -> {
                    val text = elem.contentOrNull?.trim().orEmpty()
                    if (text.isNotEmpty() && positional in batchCues.indices) {
                        byIndex[positional] = text to null
                    }
                    positional++
                }
                is JsonArray -> {
                    val tuple = parseTupleEntry(elem)
                    if (tuple != null && positional in batchCues.indices) {
                        byIndex[positional] = tuple
                    }
                    positional++
                }
                is JsonObject -> {
                    val text = extractItemText(elem)
                    if (text.isEmpty()) {
                        positional++
                        continue
                    }
                    val idx = extractItemIndex(elem) ?: positional
                    positional = idx + 1
                    if (idx !in batchCues.indices) continue
                    byIndex[idx] = text to extractItemSpeaker(elem)
                }
                else -> positional++
            }
        }
        if (byIndex.isEmpty()) return null
        return materializeAligned(byIndex, batchCues)
    }

    private fun parseTupleEntry(arr: JsonArray): Pair<String, String?>? {
        if (arr.isEmpty()) return null
        if (arr.size == 1) {
            val text = (arr[0] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            return if (text.isNotEmpty()) text to null else null
        }
        // Compact format: ["角色名", "文本"] (also gracefully accepts [null, "文本"] or [index, "角色名", "文本"]).
        val (rawSpeaker, rawText) = if (arr.size >= 3 && (arr[0] as? JsonPrimitive)?.intOrNull != null) {
            (arr[1] as? JsonPrimitive) to (arr[2] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        } else {
            (arr[0] as? JsonPrimitive) to (arr[1] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        }
        if (rawText.isEmpty()) return null
        val speaker = if (rawSpeaker == null || rawSpeaker is JsonNull || rawSpeaker.intOrNull != null) {
            null
        } else {
            sanitizeSpeaker(rawSpeaker.contentOrNull)
        }
        return rawText to speaker
    }

    private fun sanitizeSpeaker(raw: String?): String? =
        raw?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && it != "旁白" && it != "叙述" } // ui-text: data
            ?.take(16)

    private fun extractItemText(obj: JsonObject): String =
        (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: (obj["t"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: (obj["content"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: (obj["refined"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: (obj["sentence"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: ""

    private fun extractItemIndex(obj: JsonObject): Int? {
        for (key in listOf("index", "i", "id", "from", "idx")) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            prim.intOrNull?.let { return it }
            parseIndexToken(prim.contentOrNull)?.let { return it }
        }
        return null
    }

    private fun parseIndexToken(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("[").removeSuffix("]").trim()
        return clean.toIntOrNull()
    }

    private fun extractItemSpeaker(obj: JsonObject): String? {
        val speakerPrim = (obj["speaker"] ?: obj["s"] ?: obj["role"]) as? JsonPrimitive
        if (speakerPrim == null || speakerPrim is JsonNull) return null
        return speakerPrim.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && it != "旁白" && it != "叙述" } // ui-text: data
            ?.take(16)
    }

    private fun materializeAligned(
        byIndex: Map<Int, Pair<String, String?>>,
        batchCues: List<TranscriptCue>,
    ): Pair<List<TranscriptCue>, Int> {
        var changed = 0
        val out = batchCues.mapIndexed { idx, original ->
            val refined = byIndex[idx]
            if (refined == null) {
                original
            } else {
                val (newText, newSpeaker) = refined
                if (newText != original.text || newSpeaker != original.speaker) changed++
                original.copy(text = newText, speaker = newSpeaker)
            }
        }
        return out to changed
    }
}
