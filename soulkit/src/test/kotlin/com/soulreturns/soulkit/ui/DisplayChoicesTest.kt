package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DisplayChoicesTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    @Test
    fun `wrapped radio labels extend their own hit areas and release outside cancels`() {
        val choices = mutableListOf<Int>()
        lateinit var group: RadioGroup
        val t = tree {
            column {
                group = radioGroup(listOf("Crystal Hollows only", "Everywhere"), selected = -1) { choices += it }
            }
        }
        t.update(320, 180)
        val wideHeight = group.h
        t.update(96, 180)
        assertTrue(group.h > wideHeight, "a long label wraps rather than making the column overflow")
        assertTrue(group.w <= 96)

        val px = group.x + group.w / 2f
        val wrappedLabelY = group.y + group.h - wideHeight + 20f
        t.pointerDown(px, wrappedLabelY, Keys.MOUSE_LEFT)
        t.pointerUp(px, wrappedLabelY, Keys.MOUSE_LEFT)
        assertEquals(listOf(0), choices, "the first option still owns the lower part of its label")

        val lastRow = group.y + group.h - 4f
        t.pointerDown(px, lastRow, Keys.MOUSE_LEFT)
        t.pointerUp(px, group.y + group.h + 4f, Keys.MOUSE_LEFT)
        assertEquals(listOf(0), choices, "releasing beyond the control must not select the last option")
    }

    @Test
    fun `narrow horizontal radio options wrap without losing the trailing option`() {
        val choices = mutableListOf<Int>()
        lateinit var group: RadioGroup
        val t = tree {
            column {
                group = radioGroup(listOf("Mining islands only", "Everywhere"), selected = 0, horizontal = true) { choices += it }
            }
        }
        t.update(300, 180)
        val wideHeight = group.h
        t.update(188, 180)
        assertTrue(group.h > wideHeight)
        assertTrue(group.w <= 188)

        val px = group.x + group.w - 12f
        val py = group.y + group.h / 2f
        t.pointerDown(px, py, Keys.MOUSE_LEFT)
        t.pointerUp(px, py, Keys.MOUSE_LEFT)
        assertEquals(listOf(1), choices)
    }

    @Test
    fun `mixed checkbox and unselected radio can be chosen with Space`() {
        val choices = mutableListOf<String>()
        lateinit var mixed: Checkbox
        lateinit var group: RadioGroup
        val t = tree {
            mixed = checkbox(CheckValue.MIXED, "All lines") { choices += "all lines: $it" }
            group = radioGroup(listOf("Always", "While mining"), selected = -1) { choices += "visibility: $it" }
        }
        t.update(200, 150)
        t.key(Keys.TAB, 0)
        assertSame(mixed, t.focused)
        t.key(Keys.SPACE, 0)
        t.key(Keys.TAB, 0)
        assertSame(group, t.focused)
        t.key(Keys.SPACE, 0)
        assertEquals(listOf("all lines: true", "visibility: 0"), choices)
    }

    @Test
    fun `a dropdown with a long option fits before a neighboring control`() {
        lateinit var select: Dropdown<String>
        lateinit var apply: Button
        val t = tree {
            row(gap = 8) {
                select = dropdown("Top left", listOf("Top left", "An anchor with a long description"), "Anchor") {}
                apply = button("Apply") {}
            }
        }
        t.update(180, 90)
        assertTrue(apply.x >= select.x + select.w + 8, "the select and Apply do not overlap")
        assertTrue(apply.x + apply.w <= 180, "Apply stays reachable at the compact width")
        assertTrue(select.w >= select.minContent, "the select keeps room for its chevron and truncated label")
    }
}
