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
    val suggestions: List<GlossarySuggestion>,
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
    const val ContextOverlap = 2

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
        val system = listOf( // ui-text: data
            "你是中文有声书文稿精修编辑。输入是一整段离线语音识别按时间切分好的带编号文稿，请通读全文并结合专辑简介和角色词表，逐段精修：", // ui-text: data
            "1. 严格保持原有分段数量和编号顺序（0..N-1 一一对应），绝对不要合并相邻段、不要拆分、不要遗漏或打乱编号。", // ui-text: data
            "2. 结合全文上下文、专辑简介和词表，修正同音错字、人名地名、专有名词、成语及“他/她/它”，去掉无意义口误重复，补全书面标点，使每段通顺贴合剧情。", // ui-text: data
            "3. 为人物说的话补全标准中文引号（“...”）。若该段主要是某位角色说的话，填写 \"speaker\":\"角色名\"；若为旁白或无法确定，填 \"speaker\":null。", // ui-text: data
            "4. 若修正了词表中尚未收录的高置信度人名/专有名词错别字，列在 \"glossary\" 数组中（无则 []），pronoun 可选 \"He\"、\"She\"、\"It\"、\"None\"。", // ui-text: data
            "5. 仅输出合法 JSON 对象，格式严格如下：", // ui-text: data
            "{\"items\":[{\"index\":0,\"speaker\":null,\"text\":\"精修后的第0段文本\"}],\"glossary\":[{\"wrong\":\"错词\",\"right\":\"正词\",\"pronoun\":\"He\"}]}", // ui-text: data
        ).joinToString("\n")

        val user = buildString {
            if (albumTitle.isNotBlank()) appendLine("专辑：$albumTitle") // ui-text: data
            if (episodeTitle.isNotBlank()) appendLine("本集：$episodeTitle") // ui-text: data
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
            if (contextPrefix.isNotEmpty()) {
                appendLine("上文衔接参考（勿重复输出）：") // ui-text: data
                contextPrefix.takeLast(ContextOverlap).forEach { prev ->
                    val prefix = prev.speaker?.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
                    appendLine("- $prefix${prev.text}")
                }
            }
            appendLine("待精修文稿（共 ${batchCues.size} 段，编号 0..${batchCues.lastIndex}，请逐段一一对应输出，不要合并）：") // ui-text: data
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
        val suggestions = parseSuggestions(root?.get("glossary") as? JsonArray, glossary)
        return Result.success(
            WindowRefineResult(
                cues = cues,
                coveredRange = range,
                suggestions = suggestions,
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
        // Fallback: first non-glossary array or map inside the JSON object.
        for ((key, value) in root) {
            if (key.equals("glossary", ignoreCase = true)) continue
            when (value) {
                is JsonArray -> parseAlignedCues(value, batchCues)?.let { return it }
                is JsonObject -> parseAlignedCuesFromMap(value, batchCues)?.let { return it }
                else -> Unit
            }
        }
        return parseAlignedCuesFromMap(root, batchCues)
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

    private fun parseSuggestions(arr: JsonArray?, existing: List<GlossaryEntry>): List<GlossarySuggestion> {
        if (arr == null || arr.isEmpty()) return emptyList()
        val existingTerms = existing.mapTo(HashSet()) { it.term }
        val existingAliases = existing.flatMapTo(HashSet()) { it.aliases }
        val seen = HashSet<Pair<String, String>>()
        val out = ArrayList<GlossarySuggestion>()
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val wrong = (obj["wrong"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val right = (obj["right"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (right.length !in 2..16 || wrong.length !in 1..16 || wrong == right) continue
            if (right in existingTerms && wrong in existingAliases) continue
            if (!seen.add(wrong to right)) continue
            val pronounStr = (obj["pronoun"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            val pronoun = when (pronounStr) {
                "he", "他", "male" -> GlossaryPronoun.He // ui-text: data
                "she", "她", "female" -> GlossaryPronoun.She // ui-text: data
                "it", "它" -> GlossaryPronoun.It // ui-text: data
                else -> GlossaryPronoun.None
            }
            out += GlossarySuggestion(wrong = wrong, right = right, pronoun = pronoun)
            if (out.size >= 12) break
        }
        return out
    }
}
