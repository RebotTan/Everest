package io.github.marckuku.listentime.book

import io.github.marckuku.listentime.core.book.engine.ReadAloudUtterance
import kotlin.math.roundToInt

/** Like Legado, the chapter clock counts body text only, at four characters per second at 1×. */
internal class NarrationTimeline(length: Int, rate: Float) {
    private val charsPerSecond = 4.0 * rate.coerceIn(0.5f, 3f)
    val durationMs = (length * 1000.0 / charsPerSecond).toLong()

    fun timeAt(offset: Int) = (offset * 1000.0 / charsPerSecond).toLong().coerceIn(0L, durationMs)

    fun offsetAt(positionMs: Long) =
        (positionMs.coerceIn(0L, durationMs) * charsPerSecond / 1000.0).roundToInt()
}

/** Keep the original chunks for later backward seeks. A newline or trailing punctuation skips to the next speakable slice. */
internal fun List<ReadAloudUtterance>.speechAt(offset: Int): ReadAloudUtterance? {
    val index = binarySearch { it.charOffset.compareTo(offset) }
    var target = if (index >= 0) index else (-index - 2).coerceAtLeast(0)
    while (target < lastIndex && (this[target].paraIndex < 0 || this[target + 1].charOffset <= offset ||
            this[target].charOffset + this[target].text.length <= offset)) target++
    while (target < size) {
        val chunk = this[target]
        if (chunk.paraIndex < 0) {
            target++
            continue
        }
        val skip = (offset - chunk.charOffset).coerceIn(0, (chunk.text.length - 1).coerceAtLeast(0))
        val adjustedSkip = if (skip > 0 && chunk.text[skip].isLowSurrogate() && chunk.text[skip - 1].isHighSurrogate()) skip - 1 else skip
        val sliced = chunk.text.drop(adjustedSkip)
        if (sliced.any { it.isLetterOrDigit() }) {
            return if (adjustedSkip == 0) chunk else chunk.copy(charOffset = chunk.charOffset + adjustedSkip, text = sliced)
        }
        target++
    }
    return null
}
