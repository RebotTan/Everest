package io.github.marckuku.listentime.core.book.engine

import io.github.marckuku.listentime.core.book.model.HttpTtsEmotion
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.HttpTtsSpeaker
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
     * Converts a playback rate multiplier (`0.5f..3.0f`) to Legado's `speakSpeed` scale (`5..50`, where `10 = 1.0x`).
     * If the source defines an explicit `speed` override (`0..80`, where `5 = 1.0x`), honors Legado's `(speed + 5)` formula.
     */
    fun toLegadoSpeakSpeed(rateMultiplier: Float, sourceSpeedOverride: Int? = null): Int {
        if (sourceSpeedOverride != null) {
            return (sourceSpeedOverride + 5).coerceIn(5, 85)
        }
        return (rateMultiplier * 10f).roundToInt().coerceIn(5, 50)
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
)

/**
 * Splits a chapter into speakable utterances aligned 1-to-1 with the reader's paragraph indices.
 * Very long paragraphs are subdivided at natural sentence boundaries so neither Android TTS
 * nor HTTP TTS endpoints choke on huge payloads.
 */
object ReadAloudTextSplitter {

    private const val MAX_CHUNK_CHARS = 320

    fun splitChapter(title: String, body: String, includeTitle: Boolean = true): List<ReadAloudUtterance> {
        val out = ArrayList<ReadAloudUtterance>()
        var seq = 0
        val cleanTitle = title.trim()
        if (includeTitle && cleanTitle.isNotEmpty()) {
            out.add(ReadAloudUtterance(index = seq++, paraIndex = -1, charOffset = 0, text = cleanTitle))
        }
        val paragraphs = body.replace("\r\n", "\n")
            .split('\n')
            .map { it.trim { ch -> ch <= ' ' || ch == '\u3000' } }
            .filter { it.isNotEmpty() }

        var runningOffset = 0
        for ((paraIdx, para) in paragraphs.withIndex()) {
            val chunks = splitLongParagraph(para)
            var innerOffset = 0
            for (chunk in chunks) {
                // A split may have trimmed spaces. Keep offsets in the original paragraph for time seeks.
                val start = para.indexOf(chunk, innerOffset).takeIf { it >= 0 } ?: innerOffset
                if (hasSpeakableContent(chunk)) {
                    out.add(
                        ReadAloudUtterance(
                            index = seq++,
                            paraIndex = paraIdx,
                            charOffset = runningOffset + start,
                            text = chunk,
                        ),
                    )
                }
                innerOffset = start + chunk.length
            }
            // One separator between normalized paragraphs.
            runningOffset += para.length + 1
        }
        return out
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
