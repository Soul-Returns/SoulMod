package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudTransform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The HUD editor's pure rules: selection walks, nudges, scale steps and the undo history's merging. */
class EditorLogicTest {
    private fun t(x: Float) = mapOf("a" to HudTransform(offsetX = x))

    @Test
    fun categoryArrowsWrapBetweenGroupsWithoutShowingAll() {
        val fishing = EditorTab("example", "fishing")
        val general = EditorTab("example", "general")
        val tabs = listOf(fishing, general)
        assertEquals(general, EditorMath.defaultTab(tabs))
        assertEquals(fishing, EditorMath.defaultTab(listOf(fishing)))
        assertEquals(fishing, EditorMath.adjacentTab(tabs, general, back = false))
        assertEquals(general, EditorMath.adjacentTab(tabs, fishing, back = true))
        assertEquals(general, EditorMath.adjacentTab(tabs, null, back = true))
        assertEquals(fishing, EditorMath.adjacentTab(tabs, null, back = false))
        assertNull(EditorMath.adjacentTab(emptyList(), null, back = false))
    }

    @Test
    fun `the selection is first under the pointer and a click cycles through the stack`() {
        val drawOrder = listOf("a", "b", "c")
        val under = EditorMath.stackAt(drawOrder, null) { it != "b" }
        assertEquals(listOf("c", "a"), under, "top-most (last drawn) first")
        assertEquals(listOf("a", "c"), EditorMath.stackAt(drawOrder, "a") { it != "b" }, "selection first")
        assertEquals("c", EditorMath.cycle(drawOrder, "a") { it != "b" })
        assertEquals("a", EditorMath.cycle(drawOrder, "c") { it != "b" }, "wraps")
        var selected: String? = "c"
        val visited = List(3) {
            selected = EditorMath.cycle(drawOrder, selected) { true }
            selected
        }
        assertEquals(listOf("b", "a", "c"), visited, "three overlapping HUDs remain reachable despite selection-on-top drawing")
    }

    @Test
    fun `Tab walks the visible HUDs in registration order and wraps`() {
        val ids = listOf("a", "b", "c")
        assertEquals("a", EditorMath.tabNext(ids, null, back = false))
        assertEquals("a", EditorMath.tabNext(ids, "gone", back = true), "an unknown selection starts at the first")
        assertEquals("c", EditorMath.tabNext(ids, "b", back = false))
        assertEquals("a", EditorMath.tabNext(ids, "c", back = false))
        assertEquals("c", EditorMath.tabNext(ids, "a", back = true))
        assertNull(EditorMath.tabNext(emptyList(), "a", back = false))
    }

    @Test
    fun `arrows nudge one px and Shift ten`() {
        assertEquals(listOf(-1f, 0f), EditorMath.nudge(0, false).toList())
        assertEquals(listOf(10f, 0f), EditorMath.nudge(1, true).toList())
        assertEquals(listOf(0f, -10f), EditorMath.nudge(2, true).toList())
        assertEquals(listOf(0f, 1f), EditorMath.nudge(3, false).toList())
    }

    @Test
    fun `wheel and typed scales stay on their grid and in range`() {
        assertEquals(1.1f, EditorMath.wheelScale(1f, 1, false))
        assertEquals(1.05f, EditorMath.wheelScale(1.02f, 1, true), "Shift steps 0.05 on the 0.05 grid")
        assertEquals(0.25f, EditorMath.wheelScale(0.3f, -1, false))
        assertEquals(4f, EditorMath.wheelScale(4f, 1, false))
        assertEquals(1.23f, EditorMath.typedScale(1.234f))
        assertEquals(1.25f, EditorMath.sliderScale(1.26f))
        assertEquals(12.5f, EditorMath.halfPx(12.3f, 20f))
        assertEquals(20f, EditorMath.halfPx(33f, 20f))
        assertEquals(1.5f, EditorMath.bump(1.42f, 1, 0.1f), 0.0001f)
        assertEquals("1.0", EditorMath.formatScale(1f))
        assertEquals("1.25", EditorMath.formatScale(1.25f))
        assertEquals("-3.5", EditorMath.fmt(-3.5f))
        assertEquals(2.5f, EditorMath.parse(" 2,5 "))
    }

    @Test
    fun `same-key steps within the merge window are one step and a new step clears redo`() {
        var now = 1000L
        val h = EditorHistory { now }
        assertFalse(h.push(t(0f), t(0f), null, "a"), "no change, no step")
        h.push(t(0f), t(1f), "nudge:a", "a")
        now += 500
        h.push(t(1f), t(2f), "nudge:a", "a")
        now += 799
        h.push(t(2f), t(3f), "nudge:a", "a")
        val merged = h.undo()!!
        assertEquals(t(0f), merged.before)
        assertEquals(t(3f), merged.after)
        assertFalse(h.canUndo)
        assertTrue(h.canRedo)
        assertEquals(merged, h.redo())
        h.push(t(3f), t(4f), "scale:a", "a")
        assertFalse(h.canRedo)
    }

    @Test
    fun `steps after the merge window, with another key or without one stay apart`() {
        var now = 0L
        val h = EditorHistory { now }
        h.push(t(0f), t(1f), "nudge:a", "a")
        now += 800
        h.push(t(1f), t(2f), "nudge:a", "a")
        h.push(t(2f), t(3f), "scale:a", "a")
        h.push(t(3f), t(4f), null, "a")
        h.push(t(4f), t(5f), null, "a")
        var steps = 0
        while (h.undo() != null) steps++
        assertEquals(5, steps)
    }
}
