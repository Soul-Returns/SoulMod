package com.soulreturns.soulkit.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DataSplitTest {
    private val width = state(180)
    private val commits = mutableListOf<Int>()
    private lateinit var panes: Container
    private val separator get() = panes.children[1]
    private val left get() = panes.children.first().w
    private val tree = KitTree {
        panes = dataSplit(
            "Resize results", width.value, minFirst = 150, maxFirst = 240,
            onResize = { commits += it; width.value = it },
            first = { gap(w = 100) },
        ) { gap(w = 120) }
    }

    @Test
    fun `drag keeps its grab offset across live layout and commits only the final bounded width`() {
        tree.update(500, 300)
        val x = separator.x + 16f
        tree.pointerDown(x, 30f, Keys.MOUSE_LEFT)
        tree.pointerDragged(x - 100f, 30f)
        tree.update(500, 300)
        assertEquals(150, left)
        tree.pointerDragged(x + 21.7f, 30f)
        tree.update(500, 300)
        assertEquals(202, left)
        assertTrue(commits.isEmpty())
        tree.pointerUp(x + 200f, 30f, Keys.MOUSE_LEFT)
        tree.update(500, 300)
        assertEquals(listOf(240), commits)
        assertEquals(240, left)
    }

    @Test
    fun `escape and focus loss roll back a live preview and a later release cannot commit it`() {
        var closed = false
        tree.onEscape = { closed = true }
        tree.update(500, 300)
        for (escape in listOf(true, false)) {
            tree.pointerDown(separator.x + 5f, 80f, Keys.MOUSE_LEFT)
            tree.pointerDragged(210f, 80f)
            tree.update(500, 300)
            assertEquals(205, left)
            if (escape) assertTrue(tree.key(Keys.ESCAPE, 0)) else tree.setFocus(null, false)
            tree.update(500, 300)
            assertEquals(180, left)
            tree.pointerDragged(230f, 80f)
            tree.pointerUp(230f, 80f, Keys.MOUSE_LEFT)
        }
        assertTrue(commits.isEmpty())
        assertFalse(closed)
        tree.key(Keys.ESCAPE, 0)
        assertTrue(closed)
    }

    @Test
    fun `keyboard bounds preserve the second pane and resizing the window never changes the saved preference`() {
        width.value = 300
        tree.update(500, 300)
        assertEquals(240, left)
        tree.key(Keys.TAB, 0)
        assertTrue(tree.focused?.narration()?.startsWith("Resize results, vertical separator, 240 px") == true)
        for (key in listOf(Keys.HOME, Keys.LEFT, Keys.RIGHT, Keys.LEFT, Keys.END, Keys.RIGHT)) {
            tree.key(key, 0)
            tree.update(500, 300)
        }
        assertEquals(listOf(150, 166, 150, 240), commits)
        tree.update(340, 300)
        assertEquals(120, panes.children.last().w)
        assertEquals(340 - 120 - separator.w, left)
        tree.update(500, 300)
        assertEquals(240, left)
        assertEquals(4, commits.size)
    }
}
