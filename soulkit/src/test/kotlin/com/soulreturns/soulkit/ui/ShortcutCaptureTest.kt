package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortcutCaptureTest {
    private class Field(width: Int = 300, initial: KitKeyCombo? = CURRENT) {
        val value = state(initial)
        val assignments = mutableListOf<KitKeyCombo?>()
        val taken = mutableMapOf(TAKEN to "Open search")
        val tree = testTree {
            column(align = Align.START, gap = 10) {
                shortcutCapture(value, "Open editor", conflict = taken::get) { assignments += it }
                button("Outside") {}
            }
        }
        private val width = width

        init {
            frame()
        }

        fun frame() = tree.update(width, 300)

        fun node(prefix: String): NodeInfo = tree.inspect().single { it.text.startsWith(prefix) }

        fun click(prefix: String, button: Int = Keys.MOUSE_LEFT, modifiers: Int = 0) {
            val node = node(prefix)
            tree.click(node.x + node.w / 2f, node.y + node.h / 2f, button, modifiers)
            frame()
        }

        fun key(key: Int, modifiers: Int = 0) {
            assertTrue(tree.key(key, modifiers))
            tree.keyUp(key)
            frame()
        }

        fun propose(combo: KitKeyCombo) {
            click(RECORD)
            key(combo.key, combo.modifiers)
        }
    }

    @Test
    fun `conflicting candidate leaves the binding intact and Keep current is keyboard reachable`() {
        val field = Field()
        field.propose(TAKEN)
        assertEquals(CURRENT, field.value.peek())
        assertTrue(field.assignments.isEmpty())
        assertTrue(field.node(RECORD).text.contains("Ctrl + K"))
        assertEquals("Already used by Open search. Current shortcut: Ctrl + M.", field.node("Already used").text)
        assertFalse(field.node("Clear, button").enabled)

        field.key(Keys.TAB)
        assertEquals("Try another", field.tree.focused?.label)
        field.key(Keys.TAB)
        field.key(Keys.ENTER)
        assertTrue(field.node(RECORD).focused)
        assertTrue(field.node("Assigned: Ctrl + M").visible)
        assertTrue(field.assignments.isEmpty())
    }

    @Test
    fun `retry captures a modified mouse button and Undo restores the previous assignment`() {
        val field = Field()
        field.propose(TAKEN)
        field.click("Try another, button")
        assertTrue(field.tree.focused?.capturesKeys == true)
        field.click(RECORD, 4, Keys.SHIFT)
        val mouse = KitKeyCombo.mouse(4, Keys.SHIFT)
        assertEquals(mouse, field.value.peek())
        assertEquals(listOf<KitKeyCombo?>(mouse), field.assignments)

        field.click("Undo, button")
        assertEquals(CURRENT, field.value.peek())
        assertEquals(listOf<KitKeyCombo?>(mouse, CURRENT), field.assignments)
        assertTrue(field.node(RECORD).focused)
        assertTrue(field.tree.inspect().none { it.text.startsWith("Undo, button") })
    }

    @Test
    fun `Escape and keyboard Cancel do not clear but explicit Clear is undoable`() {
        val field = Field()
        field.click(RECORD)
        field.key(Keys.ESCAPE)
        assertTrue(field.assignments.isEmpty())
        field.key(Keys.ENTER)
        field.key(Keys.TAB)
        assertEquals("Cancel", field.tree.focused?.label)
        field.key(Keys.ENTER)
        assertEquals(CURRENT, field.value.peek())
        assertTrue(field.assignments.isEmpty())

        field.key(Keys.TAB)
        field.key(Keys.ENTER)
        assertNull(field.value.peek())
        assertTrue(field.node("No shortcut assigned.").visible)
        field.click("Undo, button")
        assertEquals(listOf(null, CURRENT), field.assignments)
    }

    @Test
    fun `leaving the field stops recording without consuming the next click on the trigger`() {
        val field = Field()
        field.click(RECORD)
        field.click("Outside, button")
        field.frame()
        assertTrue(field.node("Assigned: Ctrl + M").visible)
        field.click(RECORD)
        assertTrue(field.tree.focused?.capturesKeys == true)
        assertTrue(field.assignments.isEmpty())
    }

    @Test
    fun `Undo can restore unbound and a stale Undo cannot recreate a conflict`() {
        val unbound = Field(initial = null)
        unbound.propose(CURRENT)
        unbound.click("Undo, button")
        assertNull(unbound.value.peek())
        assertEquals(listOf(CURRENT, null), unbound.assignments)

        val field = Field()
        field.propose(AVAILABLE)
        field.taken[CURRENT] = "Open another editor"
        field.click("Undo, button")
        assertEquals(AVAILABLE, field.value.peek())
        assertEquals(listOf<KitKeyCombo?>(AVAILABLE), field.assignments)
        assertTrue(field.node("Already used by Open another editor").visible)
        field.value.value = TAKEN
        field.frame()
        assertTrue(field.node("Assigned: Ctrl + K").visible)
        assertTrue(field.tree.inspect().none { it.text.startsWith("Undo, button") })
    }

    @Test
    fun `compact form wraps a long chord and recovery buttons without losing pointer access`() {
        val field = Field(width = 130)
        val height = field.node(RECORD).h
        val chord = KitKeyCombo(Keys.A, Keys.CTRL or Keys.ALT or Keys.SHIFT or Keys.SUPER)
        field.taken[chord] = "Context action"
        field.propose(chord)
        val record = field.node(RECORD)
        val retry = field.node("Try another, button")
        val keep = field.node("Keep current, button")
        assertTrue(record.h > height && record.x + record.w <= 130)
        assertTrue(keep.y >= retry.y + retry.h)
        assertTrue(keep.visible && keep.x + keep.w <= 130)
        field.click("Keep current, button")
        assertEquals(CURRENT, field.value.peek())
        assertTrue(field.node("Assigned: Ctrl + M").visible)
    }

    @Test
    fun `compact standalone capture offers pointer Clear without taking right button capture`() {
        val value = state<KitKeyCombo?>(CURRENT)
        val t = testTree { column(align = Align.START) { keyCapture(value.value, "Shortcut") { value.value = it } } }
        t.update(350, 200)
        t.click(10f, 10f)
        t.click(10f, 10f, Keys.MOUSE_RIGHT, Keys.CTRL)
        assertEquals(KitKeyCombo.mouse(Keys.MOUSE_RIGHT, Keys.CTRL), value.peek())
        assertTrue(t.openOverlays.isEmpty())
        t.update(350, 200)

        t.click(10f, 10f, Keys.MOUSE_RIGHT)
        assertEquals(KitKeyCombo.mouse(Keys.MOUSE_RIGHT, Keys.CTRL), value.peek())
        t.update(350, 200)
        val menu = assertIs<MenuList>(t.openOverlays.single().root.children.single())
        assertEquals("Clear", menu.items.single().label)
        t.click(menu.x + menu.w / 2f, menu.y + menu.h / 2f)
        assertNull(value.peek())
        assertTrue(t.openOverlays.isEmpty())
    }

    private companion object {
        const val RECORD = "Open editor, key binding"
        val CURRENT = KitKeyCombo(Keys.A + ('M' - 'A'), Keys.CTRL)
        val TAKEN = KitKeyCombo(Keys.A + ('K' - 'A'), Keys.CTRL)
        val AVAILABLE = KitKeyCombo(Keys.A, Keys.CTRL)

        fun testTree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { t ->
            t.metrics = object : LayoutContext {
                override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
            }
        }

        fun KitTree.click(x: Float, y: Float, button: Int = Keys.MOUSE_LEFT, modifiers: Int = 0) {
            assertTrue(pointerDown(x, y, button, modifiers))
            assertTrue(pointerUp(x, y, button))
        }
    }
}
