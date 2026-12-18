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
)

/**
 * Refines a sliding window of raw on-device ASR [TranscriptCue]s using an LLM:
 * - Merges choppy VAD fragments into fluent prose while keeping exact millisecond `[startMs, endMs]` anchors.
 * - Restores quotation marks and optional character speaker tags for spoken dialogue.
 * - Fixes homophones, proper nouns and Chinese third-person pronouns without inventing or dropping content.
 * - Surfaces high-confidence proper-noun corrections that can feed back into [AlbumGlossaryStore].
 */
object TranscriptRefiner {
    const val WindowSize = 20
    const val ContextOverlap = 2

    suspend fun refineWindow(
        client: LlmClient,
        albumTitle: String,
        episodeTitle: String,
        albumIntro: String?,
        glossary: List<GlossaryEntry>,
        contextPrefix: List<TranscriptCue>,
        windowCues: List<TranscriptCue>,
    ): Result<WindowRefineResult> {
        if (windowCues.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty window"))
        }
        val range = TimeRange(
            startMs = windowCues.first().startMs,
            endMs = windowCues.maxOf { it.endMs }.coerceAtLeast(windowCues.first().startMs + 1L),
        )
        val system = listOf( // ui-text: data
            "你是中文有声书文稿精修编辑。输入是一段离线语音识别按停顿切碎的带编号短句，请在不改变原意、不增删剧情的前提下，将其整理成通顺、贴合小说的文稿：", // ui-text: data
            "1. 合并因停顿被拆碎的相邻短句（如把 [0] 和 [1] 合并为一条，标明 \"from\":0,\"to\":1），每个编号 [0..N-1] 必须按递增顺序完整覆盖，不可遗漏或乱序。", // ui-text: data
            "2. 结合专辑背景和词表，修正明显同音错字、专有名词、成语及“他/她/它”，去掉无意义口误重复，补全书面标点。", // ui-text: data
            "3. 为人物说的话补全标准中文引号（“...”）。如果能从上下文明确判断该条主要是某位角色说的话，填写 \"speaker\":\"角色名\"；如果是旁白或不确定说话人，填 \"speaker\":null。", // ui-text: data
            "4. 如果你修正了词表中尚未收录的高置信度人名/专有名词错别字，列在 \"glossary\" 数组中（没有则留空数组 []），pronoun 可选 \"He\"、\"She\"、\"It\"、\"None\"。", // ui-text: data
            "5. 仅输出 JSON 对象，格式严格如下：", // ui-text: data
            "{\"items\":[{\"from\":0,\"to\":1,\"speaker\":null,\"text\":\"精修后的完整句子。\"}],\"glossary\":[{\"wrong\":\"错词\",\"right\":\"正词\",\"pronoun\":\"He\"}]}", // ui-text: data
        ).joinToString("\n")

        val user = buildString {
            if (albumTitle.isNotBlank()) appendLine("专辑：$albumTitle") // ui-text: data
            if (episodeTitle.isNotBlank()) appendLine("本集：$episodeTitle") // ui-text: data
            val intro = albumIntro?.trim()?.take(280).orEmpty()
            if (intro.isNotEmpty()) appendLine("简介：$intro") // ui-text: data
            if (glossary.isNotEmpty()) {
                val terms = glossary.take(40).joinToString("、") { entry -> // ui-text: data
                    when (entry.pronoun) {
                        GlossaryPronoun.He -> "${entry.term}(他)" // ui-text: data
                        GlossaryPronoun.She -> "${entry.term}(她)" // ui-text: data
                        GlossaryPronoun.It -> "${entry.term}(它)" // ui-text: data
                        GlossaryPronoun.None -> entry.term
                    }
                }
                appendLine("已知角色与词表：$terms") // ui-text: data
            }
            if (contextPrefix.isNotEmpty()) {
                appendLine("上文参考（仅供衔接，勿输出）：") // ui-text: data
                contextPrefix.takeLast(ContextOverlap).forEach { prev ->
                    val prefix = prev.speaker?.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
                    appendLine("- $prefix${prev.text}")
                }
            }
            appendLine("待精修语音识别短句（共 ${windowCues.size} 条，编号 0..${windowCues.lastIndex}）：") // ui-text: data
            windowCues.forEachIndexed { idx, cue ->
                appendLine("[$idx] ${cue.text}")
            }
        }

        val raw = client.chat(
            messages = listOf(LlmMessage("system", system), LlmMessage("user", user)),
            jsonMode = true,
            maxTokens = 2_400,
            temperature = 0.15,
        ).getOrElse { return Result.failure(it) }

        val root = JsonExtractors.parseObject(raw)
            ?: return Result.failure(IllegalStateException("Invalid refine JSON"))
        val cues = parseRefinedCues(root["items"] as? JsonArray, windowCues)
            ?: return Result.failure(IllegalStateException("Empty refined items"))
        val suggestions = parseSuggestions(root["glossary"] as? JsonArray, glossary)
        return Result.success(WindowRefineResult(cues = cues, coveredRange = range, suggestions = suggestions))
    }

    internal fun parseRefinedCues(items: JsonArray?, windowCues: List<TranscriptCue>): List<TranscriptCue>? {
        if (items == null || items.isEmpty()) return null
        val out = ArrayList<TranscriptCue>(items.size)
        val lastIdx = windowCues.lastIndex
        var cursor = 0
        for (elem in items) {
            val obj = elem as? JsonObject ?: continue
            val text = (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (text.isEmpty()) continue
            val rawFrom = (obj["from"] as? JsonPrimitive)?.intOrNull
                ?: (obj["index"] as? JsonPrimitive)?.intOrNull
                ?: cursor
            val rawTo = (obj["to"] as? JsonPrimitive)?.intOrNull ?: rawFrom
            val from = rawFrom.coerceIn(0, lastIdx)
            val to = rawTo.coerceIn(from, lastIdx)
            // Backfill any raw cue skipped by the model so no spoken audio disappears.
            if (from > cursor) {
                for (gap in cursor until from) {
                    out += windowCues[gap]
                }
            }
            val startMs = windowCues[from].startMs
            val endMs = windowCues[to].endMs.coerceAtLeast(startMs)
            val speakerPrim = obj["speaker"] as? JsonPrimitive
            val speaker = if (speakerPrim == null || speakerPrim is JsonNull) {
                null
            } else {
                speakerPrim.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && it != "旁白" && it != "叙述" } // ui-text: data
                    ?.take(16)
            }
            out += TranscriptCue(startMs = startMs, endMs = endMs, text = text, speaker = speaker)
            cursor = maxOf(cursor, to + 1)
        }
        if (out.isEmpty()) return null
        if (cursor <= lastIdx) {
            for (tail in cursor..lastIdx) {
                out += windowCues[tail]
            }
        }
        return out.sortedBy { it.startMs }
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
            if (out.size >= 8) break
        }
        return out
    }
}
