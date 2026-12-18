package io.github.marckuku.listentime.core.speech

import io.github.marckuku.listentime.core.ai.JsonExtractors
import io.github.marckuku.listentime.core.ai.LlmClient
import io.github.marckuku.listentime.core.ai.LlmMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Extracts character names (with third-person pronoun 他/她/它), aliases, and key proper nouns
 * from an audiobook album's title, plain intro, and rich HTML introduction (including poster image URLs).
 */
object AlbumGlossaryExtractor {
    private val ImgAttrRegex = Regex(
        """<img\b[^>]*?\b(?:data-src|src)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val ScriptStyleRegex = Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
    private val BreakTagRegex = Regex("""</?(?:p|div|br|li|h\d|tr)[^>]*>""", RegexOption.IGNORE_CASE)
    private val AnyTagRegex = Regex("""<[^>]+>""")
    private val MultiSpaceRegex = Regex("""[ \t]+""")
    private val MultiNewlineRegex = Regex("""\n{3,}""")

    const val MaxImages = 6

    fun stripHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(ScriptStyleRegex, " ")
            .replace(BreakTagRegex, "\n")
            .replace(AnyTagRegex, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(MultiSpaceRegex, " ")
            .replace(MultiNewlineRegex, "\n\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun extractImageUrls(html: String?): List<String> {
        if (html.isNullOrBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        for (match in ImgAttrRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (raw.isEmpty() || raw.startsWith("data:", ignoreCase = true)) continue
            val normalized = when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
                else -> continue
            }
            seen += normalized
            if (seen.size >= MaxImages) break
        }
        return seen.toList()
    }

    suspend fun extractFromAlbum(
        client: LlmClient,
        albumTitle: String,
        albumIntro: String?,
        richIntroHtml: String?,
        existing: List<GlossaryEntry> = emptyList(),
    ): Result<List<GlossaryEntry>> {
        val plainRich = stripHtml(richIntroHtml)
        val plainIntro = stripHtml(albumIntro)
        val imageUrls = extractImageUrls(richIntroHtml)
        if (albumTitle.isBlank() && plainRich.isEmpty() && plainIntro.isEmpty() && imageUrls.isEmpty()) {
            return Result.failure(IllegalArgumentException("No album introduction available"))
        }

        val system = listOf( // ui-text: data
            "你是中文有声书角色与专有名词整理助手。请根据专辑标题、文字简介以及简介海报图（如有），提取可用于语音识别纠错的角色名和核心专有名词（宗门、功法、地名、法宝等）。", // ui-text: data
            "规则：", // ui-text: data
            "1. 重点提取出场人物姓名（配音表/角色介绍图里的人物名优先），判断性别并标注 pronoun：男性填 \"He\"、女性填 \"She\"、非人/器物填 \"It\"、地名/宗门/未知填 \"None\"。", // ui-text: data
            "2. 不要提取配音演员（CV/演播）名字、主播名字、平台宣传词、普通日常词汇。", // ui-text: data
            "3. 若简介中提到角色的别名/绰号或明显易误读谐音，可填入 aliases 数组（没有则 []）。", // ui-text: data
            "4. 仅输出合法 JSON 对象，格式严格如下：", // ui-text: data
            "{\"entries\":[{\"term\":\"林动\",\"pronoun\":\"He\",\"aliases\":[\"林家少年\"]}]}", // ui-text: data
        ).joinToString("\n")

        val userText = buildString {
            if (albumTitle.isNotBlank()) appendLine("专辑标题：$albumTitle") // ui-text: data
            if (plainIntro.isNotEmpty() && plainIntro != plainRich) {
                appendLine("专辑简介：${plainIntro.take(1_200)}") // ui-text: data
            }
            if (plainRich.isNotEmpty()) {
                appendLine("专辑详情正文：${plainRich.take(2_500)}") // ui-text: data
            }
            if (imageUrls.isNotEmpty()) {
                appendLine("专辑简介图片链接（共 ${imageUrls.size} 张，如支持识图请一并读取图中的角色表与专有名词）：") // ui-text: data
                imageUrls.forEachIndexed { idx, url ->
                    appendLine("${idx + 1}. $url")
                }
            }
            if (existing.isNotEmpty()) {
                val existingText = existing.take(60).joinToString("、") { it.term } // ui-text: data
                appendLine("已有词条（如有缺失人称或新词条请补充）：$existingText") // ui-text: data
            }
        }

        val raw = client.chat(
            messages = listOf(
                LlmMessage("system", system),
                LlmMessage("user", userText, imageUrls = imageUrls),
            ),
            jsonMode = true,
            maxTokens = null,
            temperature = 0.1,
        ).getOrElse { return Result.failure(it) }

        val parsed = parseEntries(raw)
        return Result.success(parsed)
    }

    internal fun parseEntries(raw: String): List<GlossaryEntry> {
        val obj = JsonExtractors.parseObject(raw)
        val arr = when {
            obj != null -> (obj["entries"] as? JsonArray)
                ?: (obj["glossary"] as? JsonArray)
                ?: (obj["characters"] as? JsonArray)
                ?: (obj["terms"] as? JsonArray)
                ?: (obj["items"] as? JsonArray)
                ?: obj.values.firstOrNull { it is JsonArray } as? JsonArray
            else -> JsonExtractors.parseArray(raw)
        } ?: return emptyList()

        val seen = LinkedHashMap<String, GlossaryEntry>()
        for (elem in arr) {
            when (elem) {
                is JsonPrimitive -> {
                    val term = elem.contentOrNull?.trim().orEmpty()
                    if (term.length in 2..16 && term !in seen) {
                        seen[term] = GlossaryEntry(term = term)
                    }
                }
                is JsonObject -> {
                    val term = (elem["term"] as? JsonPrimitive)?.contentOrNull?.trim()
                        ?: (elem["name"] as? JsonPrimitive)?.contentOrNull?.trim()
                        ?: (elem["right"] as? JsonPrimitive)?.contentOrNull?.trim()
                        ?: ""
                    if (term.length !in 2..16) continue
                    val pronounRaw = (elem["pronoun"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
                        ?: (elem["gender"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
                    val pronoun = when (pronounRaw) {
                        "he", "他", "male", "m", "男" -> GlossaryPronoun.He // ui-text: data
                        "she", "她", "female", "f", "女" -> GlossaryPronoun.She // ui-text: data
                        "it", "它" -> GlossaryPronoun.It // ui-text: data
                        else -> GlossaryPronoun.None
                    }
                    val aliases = (elem["aliases"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                        ?.filter { it.length in 1..16 && it != term }
                        ?.distinct()
                        .orEmpty()
                    val prev = seen[term]
                    seen[term] = if (prev == null) {
                        GlossaryEntry(term = term, aliases = aliases, pronoun = pronoun)
                    } else {
                        prev.copy(
                            aliases = (prev.aliases + aliases).distinct(),
                            pronoun = if (prev.pronoun != GlossaryPronoun.None) prev.pronoun else pronoun,
                        )
                    }
                    if (seen.size >= 60) break
                }
                else -> Unit
            }
        }
        return seen.values.toList()
    }
}
