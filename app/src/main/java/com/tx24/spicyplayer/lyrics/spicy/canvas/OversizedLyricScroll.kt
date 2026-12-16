package com.tx24.spicyplayer.lyrics.spicy.canvas

import kotlin.math.abs
import kotlin.math.roundToLong

/** The time the first word or fragment of a wrapped row is sung, and its bounds in line space. */
internal data class TimedLyricRow(val startMs: Long, val top: Float, val bottom: Float)

internal class OversizedLyricScroll(private val rows: List<TimedLyricRow>) {
    data class Page(val startMs: Long, val travel: Float)

    private val pages = mutableListOf<Page>()
    private var pageHeight = Float.NaN

    /** Hold the current page until the song reaches a row that it doesn't show in full. */
    fun pageAt(timeMs: Long, visibleHeight: Float): Page? {
        if (visibleHeight <= 0f || rows.isEmpty()) return null
        if (visibleHeight != pageHeight) buildPages(visibleHeight)
        val found = pages.binarySearchBy(timeMs) { it.startMs }
        val index = if (found >= 0) found else -found - 2
        return pages.getOrNull(index)
    }

    private fun buildPages(visibleHeight: Float) {
        pageHeight = visibleHeight
        pages.clear()
        val limit = (rows.maxOf { it.bottom } - visibleHeight).coerceAtLeast(0f)
        var offset = 0f
        var start = Long.MIN_VALUE
        for (row in rows) {
            start = maxOf(start, row.startMs)
            if (row.bottom <= offset + visibleHeight) continue
            // Put the newly sung row at the top of the next page. End-align the final page
            // so the rest of the view is still filled with lyrics.
            val next = minOf(row.top, limit)
            if (next <= offset) continue
            // One time can only select one page, even if several rows start together.
            if (pages.lastOrNull()?.startMs == start) pages.removeAt(pages.lastIndex)
            pages += Page(start, next)
            offset = next
        }
    }

    companion object {
        fun fromLayout(layout: LineLayout, wordSynced: Boolean): OversizedLyricScroll {
            val line = layout.line
            val rows = mutableListOf<TimedLyricRow>()
            var baseline = Float.NEGATIVE_INFINITY
            for (piece in layout.words) {
                val text = piece.textLayoutResult
                if (text.layoutInput.text.isBlank()) continue
                val word = piece.word
                val start = when {
                    !wordSynced -> line.startMs
                    word.isLetterGroup -> word.letters.getOrNull(piece.charIndex)?.startMs ?: word.startMs
                    piece.fullWordWidth > 0f -> {
                        val fraction = (piece.startXOffset / piece.fullWordWidth).coerceIn(0f, 1f)
                        word.startMs + (fraction * word.duration).roundToLong()
                    }
                    else -> word.startMs
                }

                val y = piece.relativeOffset.y
                for (index in 0 until text.lineCount) {
                    val top = y + text.getLineTop(index)
                    val bottom = y + text.getLineBottom(index)
                    val pieceBaseline = y + text.getLineBaseline(index)
                    val previous = rows.lastOrNull()
                    if (previous != null && abs(pieceBaseline - baseline) < 0.5f) {
                        rows[rows.lastIndex] = TimedLyricRow(
                            minOf(previous.startMs, start), minOf(previous.top, top), maxOf(previous.bottom, bottom),
                        )
                    } else {
                        rows += TimedLyricRow(start, top, bottom)
                        baseline = pieceBaseline
                    }
                }
            }
            // A line without distinct word times still has the line-mode wipe's top-to-bottom pace.
            val hasRowTimes = wordSynced && (1 until rows.size).any { rows[it - 1].startMs < rows[it].startMs }
            val lyricHeight = (layout.lyricHeight ?: layout.height).coerceAtLeast(1f)
            for (index in rows.indices) {
                val row = rows[index]
                val start = if (hasRowTimes) row.startMs.coerceIn(line.startMs, maxOf(line.startMs, line.endMs))
                    else line.startMs + ((row.top / lyricHeight).coerceIn(0f, 1f) * line.duration).roundToLong()
                rows[index] = row.copy(startMs = start)
            }
            return OversizedLyricScroll(rows)
        }
    }
}
