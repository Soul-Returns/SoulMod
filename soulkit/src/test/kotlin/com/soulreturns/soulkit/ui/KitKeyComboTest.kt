package com.soulreturns.soulkit.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Names, text form and parsing of [KitKeyCombo], without Minecraft. */
class KitKeyComboTest {
    @Test
    fun `labels name modifiers then the key`() {
        val ctrlK = KitKeyCombo.of(Keys.A + 10, Keys.CTRL)
        assertEquals(listOf("Ctrl", "K"), ctrlK.parts())
        assertEquals("Ctrl + K", ctrlK.label())
        assertEquals("Ctrl + Alt + Shift + Super + F5", KitKeyCombo.of(Keys.F1 + 4, Keys.SHIFT or Keys.ALT or Keys.CTRL or Keys.SUPER).label())
        assertEquals(listOf("Space"), KitKeyCombo(Keys.SPACE).parts())
        assertEquals("Page Down", KitKeyCombo(Keys.PAGE_DOWN).label())
        assertEquals("7", KitKeyCombo(Keys.DIGIT_0 + 7).label())
        assertEquals("Esc", KitKeyCombo(Keys.ESCAPE).label())
        assertEquals("Num Enter", KitKeyCombo(Keys.KP_ENTER).label())
    }

    @Test
    fun `mouse buttons are their own range`() {
        val left = KitKeyCombo.mouse(0)
        assertTrue(left.isMouse)
        assertEquals(0, left.mouseButton)
        assertEquals("Left click", left.label())
        assertEquals("Right click", KitKeyCombo.mouse(1).label())
        assertEquals("Middle click", KitKeyCombo.mouse(2).label())
        assertEquals("Mouse 4", KitKeyCombo.mouse(3).label())
        val key = KitKeyCombo(Keys.A)
        assertFalse(key.isMouse)
        assertEquals(-1, key.mouseButton)
        assertFalse(KitKeyCombo(Keys.PLATFORM_BASE - 280).isMouse, "a platform key is not a mouse button")
    }

    @Test
    fun `an unnamed platform key still has a label`() {
        val caps = KitKeyCombo(Keys.PLATFORM_BASE - 280)
        assertTrue(caps.label().isNotBlank(), "Minecraft's name when it can say, else 'Key 280'")
    }

    @Test
    fun `of keeps only the modifier bits`() {
        assertEquals(KitKeyCombo(Keys.A, Keys.CTRL), KitKeyCombo.of(Keys.A, Keys.CTRL or 0x40 or 0x1000))
    }

    @Test
    fun `serialize writes the canonical short form`() {
        assertEquals("k", KitKeyCombo(Keys.A + 10).serialize())
        assertEquals("ctrl+k", KitKeyCombo.of(Keys.A + 10, Keys.CTRL).serialize())
        assertEquals("ctrl+alt+shift+super+f12", KitKeyCombo.of(Keys.F1 + 11, Keys.SUPER or Keys.SHIFT or Keys.ALT or Keys.CTRL).serialize())
        assertEquals("pageup", KitKeyCombo(Keys.PAGE_UP).serialize())
        assertEquals("mouse1", KitKeyCombo.mouse(0).serialize())
        assertEquals("mouse5", KitKeyCombo.mouse(4).serialize())
        assertEquals("key280", KitKeyCombo(Keys.PLATFORM_BASE - 280).serialize())
    }

    @Test
    fun `every kind of combo round trips`() {
        val combos = ArrayList<KitKeyCombo>()
        for (i in 0 until 26) combos += KitKeyCombo(Keys.A + i)
        for (i in 0 until 10) combos += KitKeyCombo(Keys.DIGIT_0 + i, Keys.SHIFT)
        for (i in 0 until 12) combos += KitKeyCombo(Keys.F1 + i, Keys.CTRL or Keys.ALT)
        for (k in listOf(Keys.ENTER, Keys.KP_ENTER, Keys.SPACE, Keys.TAB, Keys.ESCAPE, Keys.BACKSPACE, Keys.DELETE, Keys.INSERT, Keys.HOME, Keys.END, Keys.PAGE_UP, Keys.PAGE_DOWN, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT)) {
            combos += KitKeyCombo(k)
            combos += KitKeyCombo(k, Keys.SUPER or Keys.CTRL)
        }
        for (b in 0 until 8) combos += KitKeyCombo.mouse(b)
        combos += KitKeyCombo.mouse(4, Keys.CTRL or Keys.SHIFT)
        for (c in listOf(0, 1, 96, 280, 348, 511)) combos += KitKeyCombo(Keys.PLATFORM_BASE - c, Keys.SHIFT)
        for (c in combos) assertEquals(c, KitKeyCombo.parse(c.serialize()), "round trip of ${c.serialize()}")
    }

    @Test
    fun `parse is forgiving about case, spaces and modifier order`() {
        val expected = KitKeyCombo.of(Keys.A + 10, Keys.CTRL or Keys.SHIFT)
        assertEquals(expected, KitKeyCombo.parse("Shift + Ctrl + K"))
        assertEquals(expected, KitKeyCombo.parse("  ctrl+shift+k "))
        assertEquals("ctrl+shift+k", KitKeyCombo.parse("SHIFT+CTRL+K")!!.serialize())
        assertEquals(KitKeyCombo.mouse(3), KitKeyCombo.parse("Mouse4"))
        assertNotNull(KitKeyCombo.parse("f12"))
    }

    @Test
    fun `parse refuses text that names no combo`() {
        for (bad in listOf("", " ", "+", "ctrl", "ctrl+", "+k", "ctrl++k", "ctrl+ctrl+k", "k+ctrl", "f13", "f0", "f01", "mouse0", "mouse", "ctrl+mouse0", "key", "key-1", "hyper+k", "kk", "code5", "ctrl+shift")) {
            assertNull(KitKeyCombo.parse(bad), "should not parse: '$bad'")
        }
    }

    @Test
    fun `mouse buttons carry the modifiers held`() {
        val c = KitKeyCombo.mouse(3, Keys.SHIFT or 0x400)
        assertEquals(Keys.SHIFT, c.modifiers, "only the four modifier bits stay")
        assertEquals("shift+mouse4", c.serialize())
        assertEquals(c, KitKeyCombo.parse("Shift + Mouse4"))
    }
}
