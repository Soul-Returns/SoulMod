package com.soulreturns.features.islandchests

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IslandChestCheckboxTest {
    private val changes = mutableListOf<Boolean>()
    private val control = ChestExclusionControl(false) { changes += it }.also {
        it.tree.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
    }

    private fun layout(top: Int, height: Int, buttons: List<IntArray> = emptyList()): Float {
        val scale = control.fit(72, top, 176, height, 0.75f, buttons)
        control.tree.update((control.right / scale).toInt(), (control.bottom / scale).toInt())
        return scale
    }

    @Test
    fun labelClickAndKeyboardToggleButSecondaryClickAndDragOffDoNot() {
        val scale = layout(36, 168)
        val panel = control.panel
        assertTrue(panel.y >= 0 && (panel.y + panel.h) * scale < 36)
        val label = panel.children.single()
        val x = label.x + label.w - 6f
        val y = label.y + label.h / 2f
        val tree = control.tree
        assertFalse(tree.pointerDown(80 / scale, 54 / scale, Keys.MOUSE_LEFT))
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_RIGHT))
        tree.pointerUp(x, y, Keys.MOUSE_RIGHT)
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_LEFT))
        tree.pointerUp(0f, 0f, Keys.MOUSE_LEFT)
        assertTrue(changes.isEmpty())
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_LEFT))
        assertTrue(tree.pointerUp(x, y, Keys.MOUSE_LEFT))
        assertTrue(control.checked.value)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.SPACE, 0)
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun smallWindowsAndOccupiedTopEdgeLeaveBothSlotGridsFree() {
        for (top in listOf(9, 60)) {
            val buttons = if (top == 60) listOf(intArrayOf(210, 38, 18, 18)) else emptyList()
            val scale = layout(top, 222, buttons)
            val panel = control.panel
            assertTrue(panel.x * scale >= 72 + 60)
            assertTrue((panel.x + panel.w) * scale <= 72 + 176)
            assertTrue(panel.y * scale >= top + 124)
            assertTrue((panel.y + panel.h) * scale <= top + 139)
        }
    }
}
