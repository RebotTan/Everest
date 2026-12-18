package io.github.marckuku.listentime.core.book.narration

import io.github.marckuku.listentime.core.ai.JsonExtractors
import io.github.marckuku.listentime.core.ai.LlmClient
import io.github.marckuku.listentime.core.ai.LlmMessage
import io.github.marckuku.listentime.core.book.engine.ReadAloudUtterance
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class WindowRoleAssignment(
    val discoveredCharacters: List<BookCharacter>,
    val lineRoles: Map<Int, ScriptLineRole>,
)

/**
 * Assigns character speakers & emotions to quote-split dialogue utterances.
 * - [heuristicAssign] runs in <1 ms locally as a zero-stall fallback.
 * - [assignWindow] sends compact indexed slices to the LLM (never asking the LLM to rewrite chapter text).
 */
object MultiRoleAssigner {

    /** Short chapters finish in one shot; longer chapters start with a quick lead window then big whole-chapter chunks. */
    const val SingleShotMaxUtterances = 45
    const val FirstWindowSize = 25
    const val ChunkWindowSize = 220
    const val MaxCharsPerChunk = 10_000

    /**
     * Splits [startIdx..endIdx] into large coherent ranges capped by both [ChunkWindowSize] and [MaxCharsPerChunk].
     */
    fun buildLargeChunks(
        utterances: List<ReadAloudUtterance>,
        startIdx: Int,
        endIdx: Int,
    ): List<IntRange> {
        if (utterances.isEmpty() || startIdx > endIdx) return emptyList()
        val clampedStart = startIdx.coerceIn(0, utterances.lastIndex)
        val clampedEnd = endIdx.coerceIn(clampedStart, utterances.lastIndex)
        val ranges = ArrayList<IntRange>()
        var cursor = clampedStart
        while (cursor <= clampedEnd) {
            var end = cursor
            var chars = utterances[cursor].text.length
            while (end < clampedEnd && (end - cursor + 1) < ChunkWindowSize) {
                val nextLen = utterances[end + 1].text.length
                if (chars + nextLen > MaxCharsPerChunk) break
                end++
                chars += nextLen
            }
            ranges += cursor..end
            cursor = end + 1
        }
        return ranges
    }

    private val SpeechVerbSuffix = Regex("""([说道路问笑喝喊答喃低冷轻沉惊怒叹叫回哼骂斥劝催插接口道])""") // ui-text: data
    private val HtmlTagRegex = Regex("""<[^>]+>""")
    private val WhitespaceRegex = Regex("""\s+""")

    /**
     * Fast local rule fallback when the LLM has not returned yet or is offline.
     * Scans adjacent narration for known character names from [cast].
     */
    fun heuristicAssign(
        utterances: List<ReadAloudUtterance>,
        range: IntRange,
        cast: BookCast,
    ): Map<Int, ScriptLineRole> {
        if (utterances.isEmpty() || cast.characters.isEmpty()) return emptyMap()
        val names = cast.characters
            .flatMap { c -> (listOf(c.name) + c.aliases).map { it to c.name } }
            .filter { it.first.length >= 2 }
            .sortedByDescending { it.first.length }
        if (names.isEmpty()) return emptyMap()

        val out = LinkedHashMap<Int, ScriptLineRole>()
        var lastMatched: String? = null
        val start = range.first.coerceIn(0, utterances.lastIndex)
        val end = range.last.coerceIn(start, utterances.lastIndex)
        for (i in start..end) {
            val u = utterances[i]
            if (u.kind != SegmentKind.Dialogue) continue
            val prevText = utterances.getOrNull(i - 1)?.takeIf { it.kind == SegmentKind.Narration }?.text.orEmpty()
            val nextText = utterances.getOrNull(i + 1)?.takeIf { it.kind == SegmentKind.Narration }?.text.orEmpty()
            val matched = findSpeakerNearVerb(prevText, names)
                ?: findSpeakerNearVerb(nextText, names)
                ?: findAnyName(prevText, names)
                ?: lastMatched
            if (matched != null) {
                lastMatched = matched
                out[u.index] = ScriptLineRole(segmentIndex = u.index, speaker = matched)
            }
        }
        return out
    }

    suspend fun assignWindow(
        client: LlmClient,
        bookName: String,
        bookIntro: String? = null,
        utterances: List<ReadAloudUtterance>,
        range: IntRange,
        existingCast: BookCast,
        availableEmotions: List<String> = emptyList(),
    ): Result<WindowRoleAssignment> {
        if (utterances.isEmpty()) {
            return Result.success(WindowRoleAssignment(emptyList(), emptyMap()))
        }
        val start = range.first.coerceIn(0, utterances.lastIndex)
        val end = range.last.coerceIn(start, utterances.lastIndex)
        val window = utterances.subList(start, end + 1)
        val dialogueIndices = window.filter { it.kind == SegmentKind.Dialogue }.map { it.index }.toSet()
        if (dialogueIndices.isEmpty()) {
            return Result.success(WindowRoleAssignment(emptyList(), emptyMap()))
        }

        val contextStart = (start - 3).coerceAtLeast(0)
        val prefix = if (contextStart < start) utterances.subList(contextStart, start) else emptyList()

        val system = buildString {
            appendLine("你是中文有声小说多角色配音导演。输入是已切分好编号的旁白与对白片段，请只为标记了 [对白] 的编号分配说话人，绝不要重复输出正文。") // ui-text: data
            appendLine("规则：") // ui-text: data
            appendLine("1. 优先复用「已知角色表」中的标准角色名（识别别名归并到同一标准名）。") // ui-text: data
            appendLine("2. 将角色分为两档：tier=\"main\"（有名有姓的重要/常驻角色），tier=\"extra\"（无名路人、泛称称呼如店小二/护卫/侍女/众人/一次性龙套）。") // ui-text: data
            appendLine("3. gender 取值：\"M\"（男）、\"F\"（女）、\"U\"（未知）。") // ui-text: data
            if (availableEmotions.isNotEmpty()) {
                appendLine("4. emotion 可选（仅在情绪明显时填写，否则 null）：${availableEmotions.take(12).joinToString("、")}。") // ui-text: data
            } else {
                appendLine("4. emotion 填 null 即可。") // ui-text: data
            }
            appendLine("5. 仅输出紧凑 JSON 对象：") // ui-text: data
            append("{\"cast\":[{\"name\":\"角色名\",\"aliases\":[],\"gender\":\"M\",\"tier\":\"main\"}],\"lines\":{\"编号\":{\"speaker\":\"角色名\",\"emotion\":null}}}") // ui-text: data
        }

        val user = buildString {
            if (bookName.isNotBlank()) appendLine("书名：$bookName") // ui-text: data
            val cleanIntro = bookIntro?.replace(HtmlTagRegex, " ")?.replace(WhitespaceRegex, " ")?.trim()?.take(600).orEmpty()
            if (cleanIntro.isNotEmpty()) appendLine("书籍简介：$cleanIntro") // ui-text: data
            if (existingCast.characters.isNotEmpty()) {
                val roster = existingCast.characters.take(60).joinToString("、") { c -> // ui-text: data
                    val g = when (c.gender) {
                        RoleGender.Male -> "男" // ui-text: data
                        RoleGender.Female -> "女" // ui-text: data
                        RoleGender.Unknown -> "?"
                    }
                    val t = if (c.tier == RoleTier.Extra) "龙套" else "主要" // ui-text: data
                    "${c.name}($g/$t)"
                }
                appendLine("已知角色表：$roster") // ui-text: data
            }
            if (prefix.isNotEmpty()) {
                appendLine("上文参考（勿分配）：") // ui-text: data
                prefix.forEach { appendLine("- ${it.text}") }
            }
            appendLine("待分配片段：") // ui-text: data
            window.forEach { u ->
                val tag = if (u.kind == SegmentKind.Dialogue) "[对白 ${u.index}]" else "[旁白]" // ui-text: data
                appendLine("$tag ${u.text}")
            }
        }

        val raw = client.chat(
            messages = listOf(LlmMessage("system", system), LlmMessage("user", user)),
            jsonMode = true,
            maxTokens = null,
            temperature = 0.1,
        ).getOrElse { return Result.failure(it) }

        val root = JsonExtractors.parseObject(raw)
            ?: return Result.failure(IllegalStateException("Invalid role assignment JSON"))
        val discovered = parseCharacters(root["cast"] as? JsonArray)
        val lineRoles = parseLineRoles(root["lines"] as? JsonObject, dialogueIndices)
        return Result.success(WindowRoleAssignment(discovered, lineRoles))
    }

    internal fun parseCharacters(arr: JsonArray?): List<BookCharacter> {
        if (arr == null || arr.isEmpty()) return emptyList()
        val out = ArrayList<BookCharacter>(arr.size)
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (name.isEmpty() || name == "旁白" || name.length > 18) continue // ui-text: data
            val aliases = (obj["aliases"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() && s != name } }
                .orEmpty()
            val genderStr = (obj["gender"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            val gender = when (genderStr) {
                "m", "male", "男" -> RoleGender.Male // ui-text: data
                "f", "female", "女" -> RoleGender.Female // ui-text: data
                else -> RoleGender.Unknown
            }
            val tierStr = (obj["tier"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            val tier = when (tierStr) {
                "extra", "minor", "龙套", "路人" -> RoleTier.Extra // ui-text: data
                else -> RoleTier.Main
            }
            out += BookCharacter(name = name, aliases = aliases, gender = gender, tier = tier)
        }
        return out
    }

    internal fun parseLineRoles(obj: JsonObject?, allowedIndices: Set<Int>): Map<Int, ScriptLineRole> {
        if (obj == null || obj.isEmpty()) return emptyMap()
        val out = LinkedHashMap<Int, ScriptLineRole>()
        for ((key, value) in obj.entries) {
            val idx = key.trim().toIntOrNull() ?: continue
            if (idx !in allowedIndices) continue
            val item = value as? JsonObject ?: continue
            val spPrim = item["speaker"] as? JsonPrimitive
            val speaker = if (spPrim == null || spPrim is JsonNull) {
                null
            } else {
                spPrim.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && it != "旁白" } // ui-text: data
                    ?.take(18)
            } ?: continue
            val emoPrim = item["emotion"] as? JsonPrimitive
            val emotion = if (emoPrim == null || emoPrim is JsonNull) {
                null
            } else {
                emoPrim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }?.take(16)
            }
            out[idx] = ScriptLineRole(segmentIndex = idx, speaker = speaker, emotion = emotion)
        }
        return out
    }

    private fun findSpeakerNearVerb(text: String, names: List<Pair<String, String>>): String? {
        if (text.isEmpty() || !SpeechVerbSuffix.containsMatchIn(text)) return null
        return findAnyName(text, names)
    }

    private fun findAnyName(text: String, names: List<Pair<String, String>>): String? {
        if (text.isEmpty()) return null
        var bestPos = -1
        var bestCanonical: String? = null
        for ((token, canonical) in names) {
            val pos = text.lastIndexOf(token)
            if (pos > bestPos) {
                bestPos = pos
                bestCanonical = canonical
            }
        }
        return bestCanonical
    }
}
