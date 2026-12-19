package io.github.marckuku.listentime.core.book.engine

import io.github.marckuku.listentime.core.book.model.HttpTtsEmotion
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.HttpTtsSpeaker
import io.github.marckuku.listentime.core.book.narration.SegmentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Result of synthesizing one speech utterance over an HTTP TTS endpoint.
 */
data class HttpTtsAudioResult(
    val bytes: ByteArray,
    val contentType: String?,
)

/**
 * Executes a Legado-compatible [HttpTtsSource] rule via [AnalyzeUrl] and validates the audio payload.
 */
object HttpTtsSynthesizer {

    private const val DEFAULT_TIMEOUT_MS = 30_000L

    /**
     * Converts a playback rate multiplier (`0.5f..3.0f`) to Legado's `speakSpeed` scale (`5..85`, where `10 = 1.0x`).
     * When a source defines a baseline `speed` override (`0..80`, where `5 = 1.0x`), scales `(speed + 5)` by [rateMultiplier].
     */
    fun toLegadoSpeakSpeed(rateMultiplier: Float, sourceSpeedOverride: Int? = null): Int {
        val base = ((sourceSpeedOverride ?: 5) + 5).coerceIn(5, 85)
        return (base * rateMultiplier).roundToInt().coerceIn(5, 85)
    }

    suspend fun synthesize(
        source: HttpTtsSource,
        text: String,
        rateMultiplier: Float = 1.0f,
        speakerOverride: HttpTtsSpeaker? = null,
        emotionOverride: HttpTtsEmotion? = null,
    ): HttpTtsAudioResult = withContext(Dispatchers.IO) {
        val cleaned = normalizeSpeakText(text)
        require(cleaned.isNotEmpty()) { "Empty speak text" }
        val speakSpeed = toLegadoSpeakSpeed(rateMultiplier, source.speed)
        val speaker = speakerOverride ?: source.activeSpeaker()
        val emotion = emotionOverride ?: source.activeEmotion()
        val analyze = AnalyzeUrl(
            mUrl = source.url,
            speakText = cleaned,
            speakSpeed = speakSpeed,
            currentToneID = speaker?.toneID.orEmpty(),
            currentSpeakerName = speaker?.speakerName.orEmpty(),
            currentEmotionName = emotion?.emotionName.orEmpty(),
            currentEmotionTag = emotion?.emotionTag.orEmpty(),
            source = source,
            callTimeout = DEFAULT_TIMEOUT_MS,
            coroutineContext = currentCoroutineContext(),
        )
        val resp = analyze.getBinaryResponseAwait()
        if (resp.code !in 200..299) {
            val snippet = resp.bytes.decodeToString().take(160).trim()
            throw IOException("HTTP ${resp.code}${if (snippet.isNotEmpty()) ": $snippet" else ""}")
        }
        val rawCt = resp.contentType?.substringBefore(';')?.trim().orEmpty()
        val expectedCt = source.contentType?.trim().orEmpty()
        if (rawCt.isNotEmpty()) {
            val isErrorBody = rawCt.equals("application/json", ignoreCase = true) ||
                rawCt.startsWith("text/", ignoreCase = true)
            val mismatchExpected = expectedCt.isNotEmpty() && !matchesContentType(rawCt, expectedCt)
            if (isErrorBody || mismatchExpected) {
                val snippet = resp.bytes.decodeToString().take(160).trim()
                throw IOException("Unexpected content-type $rawCt${if (snippet.isNotEmpty()) ": $snippet" else ""}")
            }
        }
        if (resp.bytes.isEmpty()) {
            throw IOException("Empty audio response")
        }
        HttpTtsAudioResult(bytes = resp.bytes, contentType = rawCt.ifEmpty { null })
    }

    internal fun normalizeSpeakText(raw: String): String = raw
        .replace('\r', ' ')
        .replace('\n', ' ')
        .replace('\t', ' ')
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    private fun matchesContentType(actual: String, expected: String): Boolean {
        if (actual.equals(expected, ignoreCase = true)) return true
        return runCatching { Regex(expected, RegexOption.IGNORE_CASE).containsMatchIn(actual) }.getOrDefault(false)
    }
}

/**
 * One speakable chunk belonging to a chapter paragraph (`paraIndex == -1` for the chapter title,
 * `0..N-1` matching the reader's `formatParagraphs` indices).
 */
data class ReadAloudUtterance(
    val index: Int,
    val paraIndex: Int,
    val charOffset: Int,
    val text: String,
    val kind: SegmentKind = SegmentKind.Narration,
)

/**
 * Splits a chapter into speakable utterances aligned 1-to-1 with the reader's paragraph indices.
 * Very long paragraphs are subdivided at natural sentence boundaries so neither Android TTS
 * nor HTTP TTS endpoints choke on huge payloads.
 */
object ReadAloudTextSplitter {

    private const val MAX_CHUNK_CHARS = 320

    fun splitChapter(title: String, body: String, includeTitle: Boolean = true): List<ReadAloudUtterance> =
        splitChapterInternal(title, body, includeTitle, splitQuotes = false)

    /**
     * Multi-symbol, cross-paragraph dialogue splitter for multi-role narration:
     * - Recognizes `“...”`, `「...」`, `『...』`, `〝...〞`, `"..."`, `＂...＂`, standalone `‘...’`,
     *   paragraph-leading em-dash `——...`, and colon-introduced unquoted dialogue (`某某道：...`).
     * - Tracks standard Chinese cross-paragraph open quotes (leading `“` without closing `”` until the final paragraph)
     *   as well as dirty two-paragraph splits while protecting against unclosed-quote leaks.
     * - Preserves exact `paraIndex` and `charOffset` alignment with [ProcessedChapter.text].
     */
    fun splitChapterForMultiRole(title: String, body: String, includeTitle: Boolean = true): List<ReadAloudUtterance> =
        splitChapterInternal(title, body, includeTitle, splitQuotes = true)

    private fun splitChapterInternal(
        title: String,
        body: String,
        includeTitle: Boolean,
        splitQuotes: Boolean,
    ): List<ReadAloudUtterance> {
        val out = ArrayList<ReadAloudUtterance>()
        var seq = 0
        val cleanTitle = title.trim()
        if (includeTitle && cleanTitle.isNotEmpty()) {
            out.add(ReadAloudUtterance(index = seq++, paraIndex = -1, charOffset = 0, text = cleanTitle, kind = SegmentKind.Narration))
        }
        val paragraphs = body.replace("\r\n", "\n")
            .split('\n')
            .map { it.trim { ch -> ch <= ' ' || ch == '\u3000' } }
            .filter { it.isNotEmpty() }

        var runningOffset = 0
        val quoteState = CrossParagraphQuoteState()
        for ((paraIdx, para) in paragraphs.withIndex()) {
            val segments = if (splitQuotes) {
                splitParagraphMultiRole(para, quoteState)
            } else {
                listOf(para to SegmentKind.Narration)
            }
            var searchCursor = 0
            for ((segText, segKind) in segments) {
                val segStart = para.indexOf(segText, searchCursor).takeIf { it >= 0 } ?: searchCursor
                val chunks = splitLongParagraph(segText)
                var innerOffset = 0
                for (chunk in chunks) {
                    val localStart = segText.indexOf(chunk, innerOffset).takeIf { it >= 0 } ?: innerOffset
                    if (hasSpeakableContent(chunk)) {
                        out.add(
                            ReadAloudUtterance(
                                index = seq++,
                                paraIndex = paraIdx,
                                charOffset = runningOffset + segStart + localStart,
                                text = chunk,
                                kind = segKind,
                            ),
                        )
                    }
                    innerOffset = localStart + chunk.length
                }
                searchCursor = segStart + segText.length
            }
            // One separator between normalized paragraphs.
            runningOffset += para.length + 1
        }
        return out
    }

    private class CrossParagraphQuoteState(
        var openQuote: Char? = null,
    )

    private val DirectedQuotePairs = mapOf(
        '\u201C' to '\u201D', // “ ”
        '\u300C' to '\u300D', // 「 」
        '\u300E' to '\u300F', // 『 』
        '\u301D' to '\u301E', // 〝 〞
    )
    private val IntraQuotePairs = mapOf(
        '"' to '"',
        '\uFF02' to '\uFF02', // ＂ ＂
        '\u2018' to '\u2019', // ‘ ’
    )
    private val NonDialoguePrefixRegex = Regex(
        """(?:叫做|名为|称为|号称|所谓|写着|刻着|印着|题着|标着|标注|一词|二字|三字|四字|四个字|三个字|两个字)\s*$""", // ui-text: data
    )
    private val ShortQuoteStopChars = setOf('，', '。', '！', '？', '!', '?', '；', ';', '…', '\n')
    private val EmDashDialogueRegex = Regex("""^(?:——|—)\s*\S.*$""")
    private val ColonSpeechVerbRegex = Regex(
        """(?:说|道|问|笑|喝|喊|答|叫|叹|骂|斥|劝|催|哼|语|喃|嘀咕|自语|开口|插话|回应|解释|提醒|叮嘱|传音|暗想|心想|心道|暗道|低声|轻声|沉声|淡声|冷声|厉声|怒声)\s*[：:]""", // ui-text: data
    )
    private val LeadingSpeakerColonRegex = Regex(
        """^[\u4E00-\u9FA5]{1,6}\s*[：:]""",
    )

    private fun closingFor(open: Char): Char? = DirectedQuotePairs[open] ?: IntraQuotePairs[open]

    private fun isLikelyNounQuote(before: String, inner: String): Boolean {
        val trimmed = inner.trim()
        if (trimmed.isEmpty() || trimmed.length > 4) return false
        if (trimmed.any { it in ShortQuoteStopChars }) return false
        return NonDialoguePrefixRegex.containsMatchIn(before)
    }

    internal fun splitParagraphByQuotes(para: String): List<Pair<String, SegmentKind>> =
        splitParagraphMultiRole(para, CrossParagraphQuoteState())

    private fun splitParagraphMultiRole(
        para: String,
        state: CrossParagraphQuoteState,
    ): List<Pair<String, SegmentKind>> {
        val out = ArrayList<Pair<String, SegmentKind>>()
        var cursor = 0
        val len = para.length

        fun emitNarrationChunk(raw: String) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || !hasSpeakableContent(trimmed)) return
            // Check for colon-introduced unquoted dialogue inside narration spans.
            val verbMatch = ColonSpeechVerbRegex.find(trimmed)
            val colonEnd = when {
                verbMatch != null -> verbMatch.range.last + 1
                out.isEmpty() -> LeadingSpeakerColonRegex.find(trimmed)?.let { it.range.last + 1 }
                else -> null
            }
            if (colonEnd != null && colonEnd < trimmed.length) {
                val head = trimmed.substring(0, colonEnd).trim()
                val tail = trimmed.substring(colonEnd).trim()
                if (tail.length >= 2 && hasSpeakableContent(tail)) {
                    if (head.isNotEmpty() && hasSpeakableContent(head)) {
                        out += head to SegmentKind.Narration
                    }
                    out += tail to SegmentKind.Dialogue
                    return
                }
            }
            out += trimmed to SegmentKind.Narration
        }

        // Handle cross-paragraph continuation from a previous unclosed directed quote.
        val pendingOpen = state.openQuote
        if (pendingOpen != null) {
            val pendingClose = DirectedQuotePairs[pendingOpen]
            val startsWithSameOpen = para.isNotEmpty() && para[0] == pendingOpen
            val closePos = if (pendingClose != null) para.indexOf(pendingClose) else -1
            when {
                startsWithSameOpen -> {
                    if (closePos >= 0) {
                        val seg = para.substring(0, closePos + 1).trim()
                        if (seg.isNotEmpty() && hasSpeakableContent(seg)) out += seg to SegmentKind.Dialogue
                        state.openQuote = null
                        cursor = closePos + 1
                    } else {
                        val seg = para.trim()
                        if (seg.isNotEmpty() && hasSpeakableContent(seg)) out += seg to SegmentKind.Dialogue
                        // Stay open for standard multi-paragraph quotes that keep repeating leading “
                        return out.ifEmpty { listOf(para to SegmentKind.Narration) }
                    }
                }
                closePos >= 0 -> {
                    // Dirty two-paragraph split where paragraph 2 ends with the closing quote.
                    val seg = para.substring(0, closePos + 1).trim()
                    if (seg.isNotEmpty() && hasSpeakableContent(seg)) out += seg to SegmentKind.Dialogue
                    state.openQuote = null
                    cursor = closePos + 1
                }
                else -> {
                    // Safety circuit-breaker: paragraph neither repeats opening quote nor closes it -> reset state.
                    state.openQuote = null
                }
            }
        }

        // Paragraph-leading em-dash dialogue when no quotes are present.
        if (cursor == 0 && EmDashDialogueRegex.matches(para) &&
            para.none { it in DirectedQuotePairs || it in IntraQuotePairs }
        ) {
            val body = para.trimStart('—', ' ', '\u3000')
            if (hasSpeakableContent(body)) {
                return listOf(para to SegmentKind.Dialogue)
            }
        }

        var narrationStart = cursor
        var i = cursor
        while (i < len) {
            val ch = para[i]
            val closeCh = closingFor(ch)
            if (closeCh == null) {
                i++
                continue
            }
            val closeIdx = para.indexOf(closeCh, i + 1)
            val isDirected = ch in DirectedQuotePairs
            if (closeIdx < 0) {
                if (isDirected) {
                    // Directed quote opens and runs to the end of the paragraph (standard multi-paragraph speech).
                    val inner = para.substring(i + 1)
                    if (hasSpeakableContent(inner)) {
                        emitNarrationChunk(para.substring(narrationStart, i))
                        val dlg = para.substring(i).trim()
                        if (dlg.isNotEmpty()) out += dlg to SegmentKind.Dialogue
                        state.openQuote = ch
                        return out.ifEmpty { listOf(para to SegmentKind.Narration) }
                    }
                }
                i++
                continue
            }
            val inner = para.substring(i + 1, closeIdx)
            val before = para.substring(narrationStart, i)
            if (!hasSpeakableContent(inner) || isLikelyNounQuote(before, inner)) {
                // Keep non-dialogue noun quotes glued inside the surrounding narration span.
                i = closeIdx + 1
                continue
            }
            emitNarrationChunk(before)
            val quoteText = para.substring(i, closeIdx + 1).trim()
            if (quoteText.isNotEmpty() && hasSpeakableContent(quoteText)) {
                out += quoteText to SegmentKind.Dialogue
            }
            i = closeIdx + 1
            narrationStart = i
        }
        if (narrationStart < len) {
            emitNarrationChunk(para.substring(narrationStart))
        }
        return out.ifEmpty { listOf(para to SegmentKind.Narration) }
    }

    private fun splitLongParagraph(para: String): List<String> {
        if (para.length <= MAX_CHUNK_CHARS) return listOf(para)
        val result = ArrayList<String>()
        var start = 0
        while (start < para.length) {
            val remaining = para.length - start
            if (remaining <= MAX_CHUNK_CHARS) {
                val tail = para.substring(start).trim()
                if (tail.isNotEmpty()) result.add(tail)
                break
            }
            val limit = start + MAX_CHUNK_CHARS
            var cut = -1
            // Prefer sentence-ending punctuation, fall back to comma/clause break, then hard cut.
            for (i in limit downTo (start + MAX_CHUNK_CHARS / 2)) {
                val c = para[i - 1]
                if (c == '。' || c == '！' || c == '？' || c == '!' || c == '?' || c == '；' || c == ';') {
                    cut = i
                    break
                }
            }
            if (cut < 0) {
                for (i in limit downTo (start + MAX_CHUNK_CHARS / 2)) {
                    val c = para[i - 1]
                    if (c == '，' || c == ',' || c == '、' || c == '：' || c == ':' || c == ' ') {
                        cut = i
                        break
                    }
                }
            }
            if (cut < 0) cut = limit
            if (para[cut].isLowSurrogate() && para[cut - 1].isHighSurrogate()) cut--
            val piece = para.substring(start, cut).trim()
            if (piece.isNotEmpty()) result.add(piece)
            start = cut
        }
        return result
    }

    private fun hasSpeakableContent(text: String): Boolean =
        text.any { it.isLetterOrDigit() }
}
