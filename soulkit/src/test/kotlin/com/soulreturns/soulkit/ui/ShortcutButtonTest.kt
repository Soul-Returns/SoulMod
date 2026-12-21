package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ShortcutButtonTest {
    @Test
    fun `idle click and keyboard activate but all recording presses are captured on down`() {
        val listening = state(false)
        var activations = 0
        val captured = mutableListOf<Int>()
        lateinit var trigger: Node
        val tree = tree {
            column {
                trigger = shortcutButton(emptyList(), "Open storage", listening.value, warning = false, dim = true,
                    onMouse = { captured += it; listening.value = false }, onClick = { activations++ })
            }
        }
        tree.update(240, 160)
        val x = trigger.x + 8f
        val y = trigger.y + 8f
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_RIGHT))
        tree.pointerUp(x, y, Keys.MOUSE_RIGHT)
        assertEquals(0, activations)
        assertTrue(captured.isEmpty())

        tree.key(Keys.TAB, 0)
        assertSame(trigger, tree.focused)
        assertTrue(tree.key(Keys.ENTER, 0))
        assertTrue(tree.pointerDown(x, y, Keys.MOUSE_LEFT))
        assertEquals(1, activations)
        assertTrue(tree.pointerUp(x, y, Keys.MOUSE_LEFT))
        assertEquals(2, activations)

        val buttons = listOf(Keys.MOUSE_LEFT, Keys.MOUSE_RIGHT, Keys.MOUSE_MIDDLE, 4)
        for ((i, button) in buttons.withIndex()) {
            listening.value = true
            tree.update(240, 160)
            assertFalse(tree.key(Keys.ENTER, 0))
            assertTrue(tree.pointerDown(x, y, button))
            assertEquals(buttons.take(i + 1), captured)
            // Commit rebuilds the button to idle before the player's release comes in.
            tree.update(240, 160)
            assertTrue(tree.pointerUp(x, y, button))
            assertEquals(2, activations)
        }
    }

    @Test
    fun `held keys wrap without widening the fixed column or losing focus`() {
        val parts = state(emptyList<String>())
        val listening = state(false)
        lateinit var trigger: Node
        lateinit var next: Button
        val tree = tree {
            column {
                trigger = shortcutButton(parts.value, "Open storage", listening.value, warning = false, dim = false, onMouse = {}) {}
                    .fixedWidth(108)
                next = button("Continue") {}
            }
        }
        tree.update(240, 160)
        tree.key(Keys.TAB, 0)
        assertEquals(30, trigger.h)
        assertTrue(trigger.narration()!!.endsWith("Set shortcut"))

        listening.value = true
        tree.update(240, 160)
        assertTrue(trigger.narration()!!.endsWith("Press a key…"))
        parts.value = listOf("L Ctrl", "R Shift", "L Super", "Mouse 4")
        tree.update(240, 160)
        assertEquals(108, trigger.w)
        assertTrue(trigger.h > 30)
        assertTrue(next.y >= trigger.y + trigger.h)
        assertSame(trigger, tree.focused)
        assertTrue(trigger.narration()!!.endsWith("L Ctrl + R Shift + L Super + Mouse 4"))

        parts.value = listOf("LAlt", "S")
        listening.value = false
        tree.update(240, 160)
        assertEquals(30, trigger.h)
        assertSame(trigger, tree.focused)
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { t ->
        t.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
        }
    }
}
