package com.soulreturns.features.dungeons.terminals

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerminalBoardTest {
    private val clicks = mutableListOf<Pair<Int, Int>>()

    private fun tree(board: TerminalBoard, shown: TerminalTracker.Solution? = null) = KitTree {
        board.mount(this, shown, emptyArray()) { slot, button -> clicks.add(slot to button) }
    }.also {
        it.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        it.update(board.width, board.height)
    }

    @Test
    fun `outer corners press only their actual chest slots at both size limits`() {
        for (size in listOf(0.5f, 2f)) for ((type, first, last) in listOf(
            Triple(TerminalType.StartsWith, 10, 34), Triple(TerminalType.Select, 10, 43),
            Triple(TerminalType.Panes, 11, 33), Triple(TerminalType.Order, 11, 24), Triple(TerminalType.Rubix, 12, 32),
        )) {
            clicks.clear()
            val board = TerminalBoard(type, size, false)
            val tree = tree(board)
            tree.pointerDown(1f, 1f, Keys.MOUSE_LEFT)
            tree.pointerDown(board.width - 1f, board.height - 1f, Keys.MOUSE_RIGHT)
            tree.pointerDown(board.width.toFloat(), board.height - 1f, Keys.MOUSE_LEFT)
            assertEquals(listOf(first to LEFT, last to RIGHT), clicks, "${type.key} at $size")
        }
    }

    @Test
    fun `overlapping Rubix presses act immediately but releases, other buttons, and keyboard do not play`() {
        val step = TerminalTracker.Cell(22, TerminalTracker.TARGET, clicks = -2)
        val solution = TerminalTracker.Solution(mapOf(22 to step), 2, 2, 0, null)
        val board = TerminalBoard(TerminalType.Rubix, 1f, true)
        val tree = tree(board, solution)
        val x = board.width / 2f
        val y = board.height / 2f
        tree.pointerDown(x, y, Keys.MOUSE_RIGHT)
        assertEquals(listOf(22 to RIGHT), clicks)
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        assertEquals(listOf(22 to RIGHT, 22 to LEFT), clicks)
        tree.pointerUp(0f, 0f, Keys.MOUSE_RIGHT)
        tree.pointerUp(x, y, Keys.MOUSE_LEFT)
        tree.pointerDown(x, y, Keys.MOUSE_MIDDLE)
        tree.pointerDown(x, y, 4)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.ENTER, 0)
        tree.key(Keys.SPACE, 0)
        assertEquals(listOf(22 to RIGHT, 22 to LEFT), clicks)
    }

    @Test
    fun `Melody caps and gutters never send and pane and lock route independently while awaiting a response`() {
        val lanes = (1..3).map { MelodyState.Lane(it, 3, it == 2) }
        val solution = TerminalTracker.Solution(emptyMap(), 2, 3, -1, MelodyState(3, lanes, 1), melodyLocked = 1)
        val board = TerminalBoard(TerminalType.Melody, 1f, false)
        val tree = tree(board, solution)
        val lock = tree.inspect().single { it.text == "Lane 2, locked" }
        val mid = board.height / 2f
        val target = (lock.x - 4 * 8) / 2f
        tree.pointerDown(target, 1f, Keys.MOUSE_LEFT)
        tree.pointerDown(target, board.height - 1f, Keys.MOUSE_LEFT)
        tree.pointerDown(lock.x - 1f, mid, Keys.MOUSE_LEFT)
        assertTrue(clicks.isEmpty())
        tree.pointerDown(target, mid, Keys.MOUSE_LEFT)
        tree.pointerDown(lock.x + lock.w - 1f, mid, Keys.MOUSE_LEFT)
        assertEquals(listOf(21 to LEFT, 25 to LEFT), clicks)
    }
}
