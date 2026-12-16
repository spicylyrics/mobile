package com.tx24.spicyplayer.lyrics.spicy.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OversizedLyricScrollTest {
    private fun wrappedLine(rowCount: Int) = OversizedLyricScroll(
        List(rowCount) { row -> TimedLyricRow((row + 1) * 1_000L, row * 100f, (row + 1) * 100f) },
    )
    private val scroll = wrappedLine(4)

    private fun at(time: Long, visible: Float = 240f) = scroll.pageAt(time, visible)?.travel ?: 0f

    @Test fun linesThatFitAndEmptyViewportsDoNotTravel() {
        assertEquals(0f, at(4_000, visible = 400f), 0f)
        assertEquals(0f, at(4_000, visible = 800f), 0f)
        assertEquals(0f, at(4_000, visible = 0f), 0f)
    }

    @Test fun thePageWaitsUntilASungRowWouldBeClippedThenRevealsTheWholeTail() {
        assertEquals(0f, at(1_000), 0f)
        assertEquals(0f, at(2_999), 0f)
        assertEquals(160f, at(3_000), 0.01f)
        assertEquals(160f, at(4_000), 0.01f)
        assertEquals(160f, at(9_000), 0.01f)
        val offsets = (1_000L..5_000L step 10).map { at(it) }
        assertTrue(offsets.zipWithNext().all { (before, after) -> before <= after })
    }

    @Test fun seekingInEitherDirectionUsesTheDestinationTime() {
        assertEquals(0f, at(2_875), 0.01f)
        assertEquals(160f, at(4_250), 0.01f)
        assertEquals(0f, at(1_200), 0.01f)
    }

    @Test fun lessSpaceAboveControlsRequiresMoreTravelForTheSameRow() {
        assertEquals(0f, at(2_120), 0.01f)
        assertEquals(100f, at(2_120, visible = 180f), 0.01f)
        assertEquals(200f, at(3_120, visible = 180f), 0.01f)
        assertEquals(220f, at(4_120, visible = 180f), 0.01f)
        assertEquals(160f, at(4_120), 0.01f)
    }

    @Test fun aLongLinePagesThreeTimesAndStopsAtItsEnd() {
        val longLine = wrappedLine(8)
        fun travel(time: Long) = longLine.pageAt(time, 240f)?.travel ?: 0f

        assertEquals(0f, travel(2_999), 0f)
        assertEquals(200f, travel(3_120), 0.01f)
        assertEquals(200f, travel(4_999), 0.01f)
        assertEquals(400f, travel(5_120), 0.01f)
        assertEquals(400f, travel(6_999), 0.01f)
        assertEquals(560f, travel(7_120), 0.01f)
        assertEquals(560f, travel(9_000), 0.01f)
        assertEquals(200f, travel(4_000), 0.01f)
    }

    @Test fun closelyTimedPagesGiveTheScrollerOnlyTheirLatestDestination() {
        val rapid = OversizedLyricScroll(List(4) { row -> TimedLyricRow(row * 50L, row * 100f, (row + 1) * 100f) })
        assertEquals(OversizedLyricScroll.Page(50L, 100f), rapid.pageAt(99L, 100f))
        assertEquals(OversizedLyricScroll.Page(100L, 200f), rapid.pageAt(100L, 100f))
        assertEquals(OversizedLyricScroll.Page(150L, 300f), rapid.pageAt(150L, 100f))
    }

    @Test fun simultaneousAndReversedStartsSelectTheFurthestPageAtThatTime() {
        val line = OversizedLyricScroll(listOf(
            TimedLyricRow(0L, 0f, 100f),
            TimedLyricRow(200L, 100f, 200f),
            TimedLyricRow(200L, 200f, 300f),
            TimedLyricRow(180L, 300f, 400f),
        ))
        assertEquals(null, line.pageAt(199L, 100f))
        assertEquals(OversizedLyricScroll.Page(200L, 300f), line.pageAt(200L, 100f))
    }
}
