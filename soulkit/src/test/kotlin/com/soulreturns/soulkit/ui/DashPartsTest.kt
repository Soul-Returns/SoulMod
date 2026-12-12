package com.soulreturns.soulkit.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The ticker's turn math, the rank row's bar and stagger, and the icon square's icon size. */
class DashPartsTest {
    private val turn = 4500L

    @Test
    fun `lines take turns in order and wrap around`() {
        assertEquals(0, TickerPhase.index(0, 3, turn))
        assertEquals(0, TickerPhase.index(turn - 1, 3, turn))
        assertEquals(1, TickerPhase.index(turn, 3, turn))
        assertEquals(2, TickerPhase.index(2 * turn + 10, 3, turn))
        assertEquals(0, TickerPhase.index(3 * turn, 3, turn))
        // A clock before its epoch still picks a valid line.
        assertEquals(2, TickerPhase.index(-1, 3, turn))
    }

    @Test
    fun `a line rises in over the first tenth, holds, and rises out over the last`() {
        fun at(ms: Long) = TickerPhase.progress(ms, turn)
        assertEquals(0f, TickerPhase.alpha(at(0)))
        assertEquals(TickerPhase.RISE, TickerPhase.offset(at(0)))
        assertEquals(0.5f, TickerPhase.alpha(at(225)), 1e-4f)
        assertEquals(4f, TickerPhase.offset(at(225)), 1e-3f)
        assertEquals(1f, TickerPhase.alpha(at(450)))
        assertEquals(0f, TickerPhase.offset(at(450)))
        assertEquals(1f, TickerPhase.alpha(at(4049)))
        assertEquals(0.5f, TickerPhase.alpha(at(4275)), 1e-4f)
        assertEquals(-4f, TickerPhase.offset(at(4275)), 1e-3f)
        assertTrue(TickerPhase.alpha(at(4499)) < 0.01f)
        assertTrue(TickerPhase.offset(at(4499)) < -7.9f)
    }

    @Test
    fun `a line moves only at the edges of its turn`() {
        assertTrue(TickerPhase.moving(TickerPhase.progress(100, turn)))
        assertFalse(TickerPhase.moving(TickerPhase.progress(2000, turn)))
        assertTrue(TickerPhase.moving(TickerPhase.progress(4100, turn)))
        assertEquals(TickerPhase.turn(4499, turn) + 1, TickerPhase.turn(4500, turn))
    }

    @Test
    fun `the bar grows with the entrance to its share of the row`() {
        assertEquals(0, RankRow.barWidth(300, 0.62f, 0f))
        assertEquals(93, RankRow.barWidth(300, 0.62f, 0.5f))
        assertEquals(186, RankRow.barWidth(300, 0.62f, 1f))
        // Out-of-range shares and overshooting progress stay inside the row.
        assertEquals(300, RankRow.barWidth(300, 1.4f, 1.1f))
        assertEquals(0, RankRow.barWidth(300, -0.2f, 1f))
    }

    @Test
    fun `rows start growing one after another`() {
        assertEquals(520, RankRow.delayOf(0))
        assertEquals(700, RankRow.delayOf(2))
    }

    @Test
    fun `the icon keeps its share of the square`() {
        assertEquals(15f, IconSquare.iconSize(28))
        assertEquals(30f, IconSquare.iconSize(56))
    }
}
