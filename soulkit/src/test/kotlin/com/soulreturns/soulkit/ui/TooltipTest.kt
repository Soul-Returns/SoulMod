package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.withReducedMotion
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TooltipTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    @Test
    fun `crossing unshown targets does not skip pointer dwell with reduced motion`() = withReducedMotion {
        val state = TooltipState()
        state.follow(target("First"), 0)
        state.present(349) { error("Pointer dwell has not elapsed") }
        assertFalse(state.dismiss(349))
        // Even a target whose dwell has elapsed cannot warm a neighbor without a rendered frame.
        state.follow(target("Second"), 375)
        state.present(724) { error("The new target should dwell too") }
        assertNull(state.shownText(724))
        assertEquals("Second", state.shownText(725))
        state.present(725) { true }
        state.follow(null, 726)
        state.follow(target("Third"), 1225)
        assertEquals("Third", state.shownText(1225))
        state.follow(target("Fourth"), 1226)
        assertNull(state.shownText(1226), "An unshown warm target does not renew the warm window")
    }

    @Test
    fun `keyboard focus presents at once and Escape dismisses only a displayed tip`() {
        val state = TooltipState()
        val first = target("First").also { it.path = "root/#first" }
        state.follow(first, 0)
        state.follow(first, 10, immediate = true)
        assertEquals("First", state.shownText(10))
        state.present(10) { false }
        assertFalse(state.dismiss(11), "Nothing fit on-screen")
        state.present(12) { true }
        assertTrue(state.dismiss(13))
        val rebuilt = target("Updated help").also { it.path = first.path }
        state.follow(rebuilt, 14, immediate = true)
        assertNull(state.shownText(14))
        assertFalse(state.dismiss(14), "A second Escape should reach the screen")
        state.follow(target("Next"), 15, immediate = true)
        assertEquals("Next", state.shownText(15))
    }

    @Test
    fun `pointer handoff is warm after the current tip is displayed`() {
        val state = TooltipState()
        state.follow(target("First"), 0)
        state.present(600) { true }
        state.follow(target("Second"), 601)
        assertEquals("Second", state.shownText(601))
    }

    @Test
    fun `plain text wraps at viewport width without dropping a long word`() {
        val word = "Supercalifragilisticexpialidocious"
        val layout = TooltipLayout(kitTooltip { line("Open settings\n$word") }, metrics, tooltipWidth(76))
        assertEquals("Open settings", layout.rows.take(2).joinToString(" ") { it.text })
        assertEquals(word, layout.rows.drop(2).joinToString("") { it.text })
        assertTrue(layout.rows.all { metrics.textWidth(it.text, TooltipLayout.BODY) <= layout.w - layout.padX * 2 })
        assertTrue(layout.w <= 76 - 2 * Anchoring.MARGIN)
    }

    @Test
    fun `narrow rich help moves the shortcut under the title without losing colors or narration`() {
        val warning = 0xffe6a739.toInt()
        val tip = kitTooltip {
            title("Quick search")
            keys("Ctrl", "Shift", "K")
            line("Find a layout or change a view option.", warning)
        }
        val wide = TooltipLayout(tip, metrics, tooltipWidth(500))
        assertEquals(0, wide.keysY)
        assertTrue(wide.keysX >= wide.padX + metrics.textWidth("Quick search", TooltipLayout.TITLE))
        val narrow = TooltipLayout(tip, metrics, tooltipWidth(94))
        assertTrue(narrow.keysY >= narrow.titleRows.size * lineHeightOf(TooltipLayout.TITLE))
        assertTrue(narrow.chips.last().y > narrow.chips.first().y)
        assertTrue(narrow.chips.all { narrow.keysX + it.x + it.w <= narrow.w - narrow.padX })
        assertEquals(listOf("Ctrl", "Shift", "K"), narrow.chips.map { it.text })
        assertTrue(narrow.rows.size > 1 && narrow.rows.all { it.color == warning })
        assertEquals("Quick search. Find a layout or change a view option. Ctrl Shift K", tip.plainText)
    }

    @Test
    fun `edge placement flips and a tall tip is confined to the usable viewport`() {
        val margin = Anchoring.MARGIN
        val at = assertNotNull(placeTooltip(75, 1, 23, 18, 60, 25, 100, 100))
        assertFalse(at.above)
        assertEquals(1 + 18 + 6, at.y)
        assertEquals(100 - margin, at.x + 60)
        val tall = assertNotNull(placeTooltip(4, 43, 23, 18, tooltipWidth(100), 200, 100, 100))
        assertEquals(margin, tall.y)
        assertEquals(100 - margin, tall.y + tall.h)
        assertNull(placeTooltip(4, 0, 20, 10, 60, 25, 100, margin * 2))
    }

    private fun target(text: String): Node = Spacer().tooltip(text)
}
