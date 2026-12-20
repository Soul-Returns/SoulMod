package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SortableListTest {
    private val initial = listOf("First", "Middle", "Last")
    private val order = state(initial)
    private val moves = mutableListOf<Pair<Int, Int>>()
    private lateinit var list: Container
    private lateinit var scroll: Scroll
    private val tree = KitTree {
        scroll = scroll {
            scope {
                list = sortableList(order.value, "Order", height = 38, onMove = { from, to ->
                    moves += from to to
                    order.value = order.peek().moved(from, to)
                }) { text(it) }
            }
        }
    }.also {
        it.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
        }
    }

    private fun control(name: String): Node = list.children.flatMap { it.children }.single { it.label == name }

    private fun click(node: Node) {
        val x = node.x + node.w / 2f
        val y = node.y + node.h / 2f
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerUp(x, y, Keys.MOUSE_LEFT)
        tree.update(300, 240)
    }

    @Test
    fun `keys move the same item after a scoped rebuild and scroll its new position into view`() {
        tree.update(300, 60)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.UP, 0)
        tree.key(Keys.END, 0)
        tree.update(300, 60)
        assertEquals(listOf("Middle", "Last", "First"), order.peek())
        assertEquals(control("Reorder First"), tree.focused)
        assertTrue(tree.focused!!.narration()!!.contains("position 3 of 3"))
        val scrolling = scroll.state as ScrollState
        assertEquals(scrolling.max.toFloat(), scrolling.target)
        for (key in listOf(Keys.DOWN, Keys.UP, Keys.DOWN, Keys.HOME)) {
            tree.key(key, 0)
            tree.update(300, 60)
        }
        assertEquals(initial, order.peek())
        assertEquals(listOf(0 to 2, 2 to 1, 1 to 2, 2 to 0), moves)
        assertEquals(0f, scrolling.target)
    }

    @Test
    fun `move buttons restore the moved grip even when the button becomes disabled`() {
        tree.update(300, 240)
        click(control("Move First up"))
        click(control("Move Last down"))
        assertTrue(moves.isEmpty())
        click(control("Move Middle down"))
        assertEquals(listOf("First", "Last", "Middle"), order.peek())
        assertFalse(control("Move Middle down").enabled)
        assertEquals(control("Reorder Middle"), tree.focused)
        click(control("Move Middle up"))
        assertEquals(initial, order.peek())
        assertEquals(control("Reorder Middle"), tree.focused)
    }

    @Test
    fun `drag uses the grabbed point rather than pointer row and commits only on an inside drop`() {
        tree.update(300, 240)
        val grip = control("Reorder First")
        val x = grip.x + 8f
        val y = grip.y + grip.h - 1f
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerDragged(x, y + 15f)
        tree.pointerUp(x, y + 15f, Keys.MOUSE_LEFT)
        assertTrue(moves.isEmpty())
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerDragged(x, y + 80f)
        tree.pointerUp(x, 175f, Keys.MOUSE_LEFT)
        assertTrue(moves.isEmpty())
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerDragged(x, y + 80f)
        tree.pointerDragged(x, y + 42f)
        assertTrue(moves.isEmpty())
        tree.pointerUp(x, y + 42f, Keys.MOUSE_LEFT)
        tree.update(300, 240)
        assertEquals(listOf(0 to 1), moves)
        assertEquals(control("Reorder First"), tree.focused)
    }

    @Test
    fun `escape and blur cancel the drag without closing the screen or committing on release`() {
        var closed = false
        tree.onEscape = { closed = true }
        tree.update(300, 240)
        for (key in listOf(Keys.ESCAPE, Keys.TAB)) {
            tree.pointerDown(12f, 50f, Keys.MOUSE_LEFT)
            tree.pointerDragged(12f, 95f)
            tree.key(key, 0)
            tree.update(300, 240)
            tree.pointerUp(12f, 95f, Keys.MOUSE_LEFT)
        }
        assertFalse(closed)
        assertTrue(moves.isEmpty())
        assertEquals(initial, order.peek())
    }
}
