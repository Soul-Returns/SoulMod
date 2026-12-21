package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.withReducedMotion
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LayoutRowsTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    @AfterTest
    fun resetClock() {
        Motion.resetClock()
    }

    @Test
    fun `wrapped text fits between the leading icon and independent trailing controls`() {
        lateinit var route: ListRow
        lateinit var saved: Toggle
        lateinit var chevron: IconNode
        var rowClicks = 0
        var savedOn = false
        val t = tree {
            column {
                route = listRow("Route", "one two six ten", icon("map"), wrap = true, trailing = {
                    saved = toggle(false, "Save") { savedOn = it }
                    chevron = icon(icon("right"), 12)
                }) { rowClicks++ }
            }
        }
        t.update(120, 240)
        assertEquals(listOf("one", "two", "six", "ten"), route.text.subLines)
        assertTrue(route.text.x + route.text.w < saved.x)
        assertTrue(route.text.y + route.text.h <= route.y + route.h)
        assertTrue(saved.x + saved.w < chevron.x)
        assertEquals(route.contentX + route.contentW, chevron.x + chevron.w)
        t.key(Keys.TAB, 0)
        assertSame(route, t.focused)
        t.key(Keys.ENTER, 0)
        t.key(Keys.TAB, 0)
        assertSame(saved, t.focused)
        t.key(Keys.SPACE, 0)
        assertTrue(savedOn)
        assertEquals(1, rowClicks)
        t.pointerDown(chevron.x + 6f, chevron.y + 6f, Keys.MOUSE_LEFT)
        t.pointerUp(chevron.x + 6f, chevron.y + 6f, Keys.MOUSE_LEFT)
        assertEquals(2, rowClicks)
    }

    @Test
    fun `a passive row keeps its tooltip without selectable feedback or a Tab stop`() = withReducedMotion {
        lateinit var passive: ListRow
        lateinit var tab: ListRow
        val t = tree {
            column {
                passive = listRow("Storage", "/storage").tooltip("Opens your storage")
                tab = railItem("All bindings", null, selected = true) {}
            }
        }
        t.update(240, 120)
        t.pointerMoved(passive.x + 4f, passive.y + 4f)
        t.updateHover()
        assertSame(passive, t.tipNode)
        assertEquals(0f, passive.hoverAmount(Motion.now()))
        t.key(Keys.TAB, 0)
        assertSame(tab, t.focused)

        t.pointerMoved(tab.x + 4f, tab.y + 4f)
        t.updateHover()
        assertEquals(1f, tab.hoverAmount(Motion.now()))
    }

    @Test
    fun `a narrow section header keeps its full caption when it fits alongside the action`() {
        lateinit var heading: Flex
        lateinit var action: Button
        var activated = false
        val t = tree {
            column {
                heading = sectionHeader("Source") {
                    action = button("View") { activated = true }.fixedWidth(64)
                }
            }
        }
        t.update(108, 80)
        val caption = heading.children.first()
        assertTrue(caption.w >= metrics.textWidth("SOURCE", Tokens.Type.CAPTION))
        assertTrue(caption.x + caption.w < action.x)
        assertEquals(heading.x + heading.w, action.x + action.w)
        t.key(Keys.TAB, 0)
        assertSame(action, t.focused)
        t.key(Keys.ENTER, 0)
        assertTrue(activated)
    }

    @Test
    fun `a fixed-width flow does not squeeze the hit box of a wider control`() {
        lateinit var wide: Button
        lateinit var next: Button
        var clicks = 0
        val t = tree {
            column {
                flow {
                    wide = button("Filter") { clicks++ }.fixedWidth(50)
                    next = button("All") {}.fixedWidth(28)
                }.fixedWidth(32)
            }
        }
        t.update(100, 100)
        assertEquals(50, wide.w)
        assertTrue(next.y >= wide.y + wide.h)
        t.pointerDown(wide.x + 44f, wide.y + 5f, Keys.MOUSE_LEFT)
        t.pointerUp(wide.x + 44f, wide.y + 5f, Keys.MOUSE_LEFT)
        assertEquals(1, clicks)
    }

    @Test
    fun `a closing disclosure restores focus and skips the body while it is still visible`() {
        var now = 1_000L
        Motion.clock = { now }
        lateinit var section: Collapsible
        lateinit var notes: LinkText
        lateinit var after: LinkText
        var notesClicks = 0
        val t = tree {
            column {
                section = collapsible("Route options", trailing = { chip("1 on") }) {
                    notes = link("Review notes") { notesClicks++ }
                }
                after = link("Continue") {}
            }
        }
        t.update(110, 150)
        t.key(Keys.TAB, 0)
        assertSame(section.header, t.focused)
        t.key(Keys.RIGHT, 0)
        assertSame(section.header, t.focused)
        t.key(Keys.TAB, 0)
        assertSame(notes, t.focused)
        section.toggle()
        assertSame(section.header, t.focused)
        now += 20
        t.update(110, 150)
        assertTrue(section.progress() in 0f..<1f)
        assertTrue(notes.y + 2 < section.y + section.h)
        t.key(Keys.TAB, 0)
        assertSame(after, t.focused)
        t.pointerDown(notes.x + 2f, notes.y + 2f, Keys.MOUSE_LEFT)
        t.pointerUp(notes.x + 2f, notes.y + 2f, Keys.MOUSE_LEFT)
        assertEquals(0, notesClicks)
        val midway = section.progress()
        t.setFocus(section.header, true)
        t.key(Keys.RIGHT, 0)
        assertEquals(midway, section.progress())
        now += 1000
        t.update(110, 150)
        t.key(Keys.TAB, 0)
        assertSame(notes, t.focused)
        t.key(Keys.ENTER, 0)
        assertEquals(1, notesClicks)
    }

    @Test
    fun `reduced motion opens and closes a wrapped disclosure without leaving hidden controls in Tab order`() {
        withReducedMotion {
            lateinit var section: Collapsible
            lateinit var filters: FlowRow
            val t = tree {
                column {
                    section = collapsible("Route options", initiallyOpen = false) {
                        filters = flow {
                            checkbox(false, "Show notes") {}
                            checkbox(false, "Hide mine") {}
                        }
                    }
                }
            }
            t.update(100, 150)
            t.key(Keys.TAB, 0)
            t.key(Keys.SPACE, 0)
            t.update(100, 150)
            assertEquals(1f, section.progress())
            assertTrue(filters.children[0].y < filters.children[1].y)
            assertEquals(section.y + section.h, filters.y + filters.h)
            t.key(Keys.LEFT, 0)
            t.update(100, 150)
            assertFalse(section.isOpen)
            assertEquals(section.header.h, section.h)
            t.key(Keys.TAB, 0)
            assertSame(section.header, t.focused)
        }
    }

    @Test
    fun `tile reserves a stable chevron lane and keeps its trailing control usable in reduced motion`() {
        withReducedMotion {
            val selected = state(false)
            lateinit var card: Tile
            lateinit var saved: Toggle
            var savedOn = false
            var cardClicks = 0
            val t = tree {
                column {
                    card = tile(Tokens.Tint.CYAN, icon("map"), "Route", "Long description", selected = selected.value,
                        chip = { saved = toggle(false, "Save") { savedOn = it } }, onClick = { cardClicks++ })
                }
            }
            t.update(230, 120)
            val rest = saved.x
            assertTrue(saved.x + saved.w < card.contentX + card.contentW)
            selected.value = true
            t.update(230, 120)
            assertEquals(rest, saved.x)
            t.pointerDown(card.x + 4f, card.y + 4f, Keys.MOUSE_LEFT)
            t.updateHover()
            assertEquals(0f, card.lift(Motion.now()))
            assertEquals(1f, card.drawScale(Motion.now()))
            t.pointerUp(card.x + 4f, card.y + 4f, Keys.MOUSE_LEFT)
            t.pointerDown(saved.x + 4f, saved.y + 4f, Keys.MOUSE_LEFT)
            t.pointerUp(saved.x + 4f, saved.y + 4f, Keys.MOUSE_LEFT)
            assertEquals(1, cardClicks)
            assertTrue(savedOn)
            t.update(140, 120)
            assertEquals(card.contentX + card.contentW, saved.x + saved.w)
        }
    }
}
