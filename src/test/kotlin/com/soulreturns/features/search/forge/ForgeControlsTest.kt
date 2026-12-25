package com.soulreturns.features.search.forge

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForgeControlsTest {
    @Test
    fun `shrinking a plan never erases a saved excess unless the user changes it`() {
        assertEquals(18L, markValue(18L, 7L, "18"))
        assertEquals(18L, markValue(18L, 7L, "18", 1))
        assertEquals(6L, markValue(18L, 7L, "18", -1))
        assertEquals(7L, markValue(18L, 7L, "19"))
        assertEquals(0L, markValue(18L, 7L, ""))
    }

    @Test
    fun `typing does not replan until commit and Escape cancels the draft`() {
        val writes = mutableListOf<Long>()
        val tree = KitTree { column { add(MarkField(3, 12) { writes += it }).key("count") } }
        tree.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        tree.requestFocus("count", false)
        tree.update(120, 60)
        assertTrue(tree.key(Keys.A, Keys.CTRL))
        assertTrue(tree.char('8'.code))
        assertTrue(writes.isEmpty())
        tree.key(Keys.ESCAPE, 0)
        assertNull(tree.focused)
        assertFalse(tree.scroll(30f, 10f, 0f, 1f))
        assertTrue(writes.isEmpty())
        tree.requestFocus("count", false)
        tree.update(120, 60)
        tree.key(Keys.A, Keys.CTRL)
        tree.char('1'.code)
        tree.char('9'.code)
        assertTrue(writes.isEmpty())
        tree.key(Keys.ENTER, 0)
        assertEquals(listOf(12L), writes)
        assertNull(tree.focused)
    }
}
