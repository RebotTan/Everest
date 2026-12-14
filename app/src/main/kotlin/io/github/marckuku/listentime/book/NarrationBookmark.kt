package io.github.marckuku.listentime.book

import io.github.marckuku.listentime.core.book.model.Book
import io.github.marckuku.listentime.core.book.model.BookChapter
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** The history row already stores both times. Their ratio survives a later change in speech rate. */
@Serializable
internal data class NarrationBookmark(
    val book: Book,
    val chapterIndex: Int,
    val chapterUrl: String,
    val textLength: Int,
    val originalOffset: Int? = null,
    val originalTitle: String? = null,
) {
    fun locate(chapters: List<BookChapter>, title: String): Int {
        fun matches(chapter: BookChapter) = !chapter.isVolume && chapterUrl.isNotBlank() && chapter.url == chapterUrl
        val original = chapters.getOrNull(chapterIndex)
        if (original != null && matches(original)) return chapterIndex
        val byUrl = chapters.indexOfFirst(::matches)
        if (byUrl >= 0) return byUrl
        if (original != null && !original.isVolume && original.title == (originalTitle ?: title)) return chapterIndex
        return chapters.indexOfFirst { !it.isVolume && it.title == (originalTitle ?: title) }
    }

    fun offset(positionMs: Long, durationMs: Long): Int =
        if (durationMs <= 0 || positionMs !in 1 until durationMs) 0
        else originalOffset ?: (positionMs.toDouble() / durationMs * textLength).roundToInt()
}
