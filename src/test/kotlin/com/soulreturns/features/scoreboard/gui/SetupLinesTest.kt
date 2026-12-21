package com.soulreturns.features.scoreboard.gui

import com.soulreturns.config.ScoreboardEntry
import com.soulreturns.features.scoreboard.lines.BitsLine
import com.soulreturns.features.scoreboard.lines.EmptyLine
import com.soulreturns.features.scoreboard.lines.FooterLine
import com.soulreturns.features.scoreboard.lines.HeaderLine
import com.soulreturns.features.scoreboard.lines.PurseLine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class SetupLinesTest {
    @Test
    fun movingOneOfTwoEqualGapsMovesThatOccurrenceAndKeepsTheOriginalSelection() {
        val firstGap = ScoreboardEntry(EmptyLine.id)
        val secondGap = firstGap.copy()
        val purse = ScoreboardEntry(PurseLine.id)
        val entries = listOf(purse, firstGap, secondGap)

        val moved = assertNotNull(moveScoreboardLine(entries, from = 2, to = 1, selected = 1))

        assertSame(purse, moved.entries[0])
        assertSame(secondGap, moved.entries[1])
        assertSame(firstGap, moved.entries[moved.selected])
        assertEquals(2, moved.selected)
    }

    @Test
    fun reorderKeepsPinsAndUnknownEntriesInTheirStoredSlotsAndMovesHiddenKnownRows() {
        val unknown = ScoreboardEntry("future-line", hidden = true, options = JsonObject(mapOf("mode" to JsonPrimitive("future"))))
        val hidden = ScoreboardEntry(PurseLine.id, hidden = true)
        val bits = ScoreboardEntry(BitsLine.id)
        val footer = ScoreboardEntry(FooterLine.id)
        val header = ScoreboardEntry(HeaderLine.id)
        val gap = ScoreboardEntry(EmptyLine.id)
        val entries = listOf(footer, hidden, unknown, gap, header, bits)

        assertEquals(listOf(4, 1, 3, 5, 0), orderedLineIndices(entries))
        val moved = assertNotNull(moveScoreboardLine(entries, from = 0, to = 2, selected = 1))

        assertEquals(listOf(footer, gap, unknown, bits, header, hidden), moved.entries)
        assertEquals(5, moved.selected)
        assertContentEquals(intArrayOf(0, 3, 2, 5, 4, 1), moved.sourceIndices)
    }

    @Test
    fun reorderKeepsAnUnmovedPinOrNoSelection() {
        val entries = listOf(ScoreboardEntry(PurseLine.id), ScoreboardEntry(HeaderLine.id), ScoreboardEntry(BitsLine.id))

        assertEquals(1, assertNotNull(moveScoreboardLine(entries, from = 0, to = 1, selected = 1)).selected)
        assertEquals(-1, assertNotNull(moveScoreboardLine(entries, from = 1, to = 0, selected = -1)).selected)
    }
}
