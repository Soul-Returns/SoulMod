package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The palette's default ranking and grouping, and keyboard use of an open palette, without Minecraft. */
class PaletteTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun item(title: String, group: String = "", keywords: String = "", ran: MutableList<String>? = null): PaletteItem =
        PaletteItem(title, group, keywords = keywords) { ran?.add(title) }

    @Test
    fun `exact beats prefix beats word start beats subsequence`() {
        assertEquals(PaletteRanking.EXACT, PaletteRanking.score("Friends", "friends"))
        assertEquals(PaletteRanking.PREFIX, PaletteRanking.score("nuc", "Nucleus run tracker"))
        assertEquals(PaletteRanking.WORD, PaletteRanking.score("run", "Nucleus run tracker"))
        assertEquals(PaletteRanking.WORD, PaletteRanking.score("run tr", "Nucleus run tracker"), "a phrase at a word start")
        assertEquals(PaletteRanking.WORD, PaletteRanking.score("box", "Metal-box"), "a symbol starts a word too")
        assertEquals(PaletteRanking.SUBSEQUENCE, PaletteRanking.score("nrt", "Nucleus run tracker"))
        assertEquals(PaletteRanking.SUBSEQUENCE, PaletteRanking.score("ucl", "Nucleus"), "inside a word is only a subsequence")
        assertEquals(-1, PaletteRanking.score("xyz", "Nucleus"))
        assertEquals(-1, PaletteRanking.score("trackers", "tracker"))
    }

    @Test
    fun `highlights mark the winning occurrence or separated letters without shifting the original text`() {
        fun marked(query: String, text: String): List<Int> {
            val marks = assertNotNull(PaletteRanking.marks(query, text))
            return marks.indices.filter { marks[it] }
        }
        assertEquals(listOf(0, 8, 12), marked(" n R\tt ", "Nucleus run tracker"))
        assertEquals(listOf(7, 8, 9), marked("run", "Brunch run"), "prefer the word that earned the score")
        assertEquals(listOf(2, 3), marked("ab", "Alabama"), "prefer a contiguous match to earlier separated letters")
        assertEquals(listOf(7, 8, 9), marked("sky", "İndigo Sky"))
        assertNull(PaletteRanking.marks("nrx", "Nucleus run tracker"), "a custom or keyword result must not show a partial title match")
        assertNull(PaletteRanking.marks("  ", "Any title"))
    }

    @Test
    fun `ranking orders by score, keeps ties in order and drops misses`() {
        val items = listOf(
            item("Commissions HUD"),
            item("Nucleus chat compaction"),
            item("Metal Detector solver"),
            item("Nucleus run tracker"),
            item("Contests", keywords = "nucleus profit"),
            item("Run nucleus"),
        )
        val ranked = PaletteRanking.rank("nucleus", items).map { it.title }
        assertEquals(listOf("Nucleus chat compaction", "Nucleus run tracker", "Contests", "Run nucleus"), ranked)
        assertEquals(items, PaletteRanking.rank("  ", items), "an empty query lists everything in order")
        val custom = PaletteRanking.rank("x", items, PaletteRanker { _, it -> if (it.title.startsWith("M")) 1 else -1 })
        assertEquals(listOf("Metal Detector solver"), custom.map { it.title })
    }

    @Test
    fun `groups come in the order of their best item`() {
        val ranked = PaletteRanking.rank(
            "fr",
            listOf(item("Wolf front", "Players"), item("Friends", "Jump to"), item("Frame rate", "Features"), item("Free cam", "Jump to")),
        )
        val groups = PaletteRanking.grouped(ranked)
        assertEquals(listOf("Jump to", "Features", "Players"), groups.map { it.first })
        assertEquals(listOf("Friends", "Free cam"), groups[0].second.map { it.title })
    }

    private fun tree(): KitTree = KitTree(content = { button("Search") {} }).also {
        it.metrics = metrics
        it.update(400, 280)
    }

    private fun KitTree.frame() = update(width, height)

    private fun KitTree.press(key: Int, modifiers: Int = 0) {
        assertTrue(this.key(key, modifiers))
        keyUp(key)
        frame()
    }

    private fun KitTree.click(label: String) {
        val n = inspect().single { it.visible && it.interactive && it.text.startsWith(label, ignoreCase = true) }
        val x = n.x + n.w / 2f
        val y = n.y + n.h / 2f
        assertTrue(pointerDown(x, y, Keys.MOUSE_LEFT))
        assertTrue(pointerUp(x, y, Keys.MOUSE_LEFT))
        frame()
    }

    @Test
    fun `custom matches keep their provider order within groups and navigation does not repeat the search`() {
        val t = tree()
        val items = listOf(
            PaletteItem("First", "Tools", verb = "Edit") {},
            PaletteItem("Second", "Saved", verb = "Use layout") {},
            PaletteItem("Third", "Tools", verb = "Rename") {},
        )
        var searches = 0
        val palette = t.openPalette(ranker = PaletteRanker { query, item ->
            assertEquals("@", query)
            if (item === items.last()) 2 else 1
        }) { searches++; items }
        t.frame()
        t.char('@'.code)
        t.frame()
        assertEquals(listOf(items[2], items[0], items[1]), palette.items)
        val before = searches
        val first = assertNotNull(palette.rowOf(items.first()))
        t.press(Keys.DOWN)
        assertSame(first, palette.rowOf(items.first()))
        assertTrue(t.inspect().any { it.visible && it.text == "Edit" })
        t.press(Keys.DOWN)
        assertTrue(t.inspect().any { it.visible && it.text == "Use layout" })
        assertEquals(before, searches)
    }

    @Test
    fun `navigation reveals full rows above a pinned footer and edits reset even a still long list`() {
        val t = tree()
        val items = List(24) { PaletteItem("Action $it", "Group ${it / 6}", detail = "Destination $it") {} }
        val p = t.openPalette { items }
        t.update(396, 226)
        t.press(Keys.UP)
        val last = assertNotNull(p.rowOf(items.last()))
        assertTrue(t.scrollAbove(last) > 0)
        val count = t.inspect().single { it.text == "24 results" && it.visible }
        assertTrue(last.y + last.h - t.scrollAbove(last) <= count.y, "the last row must clear the footer")
        t.press(Keys.PAGE_DOWN)
        assertEquals(items.lastIndex, p.selected.peek())
        t.press(Keys.PAGE_UP)
        assertTrue(p.selected.peek() in 1 until items.lastIndex)
        t.char('a'.code)
        t.frame()
        assertEquals(0, p.selected.peek())
        assertEquals(0f, t.scrollAbove(assertNotNull(p.rowOf(items.first()))))
        assertTrue(t.inspect().any { it.visible && it.text.equals("Group 0", ignoreCase = true) })
        t.press(Keys.UP)
        t.click("Clear search")
        assertTrue(t.focused is TextField)
        assertEquals("", p.query.peek())
        assertEquals(0f, t.scrollAbove(assertNotNull(p.rowOf(items.first()))))
    }

    @Test
    fun `no match recovery returns to editing and close restores the original opener`() {
        val t = tree()
        t.moveFocus(1)
        val opener = assertNotNull(t.focused).path
        val ran = mutableListOf<String>()
        val palette = t.openPalette { listOf(item("Settings", ran = ran)) }
        t.frame()
        t.char('x'.code)
        t.frame()
        assertTrue(t.inspect().any { it.visible && it.text == "No matches" })
        assertFalse(t.inspect().any { it.visible && it.text == "Enter" })
        t.press(Keys.ENTER)
        assertTrue(ran.isEmpty())
        t.click("Show everything")
        assertEquals("", palette.query.peek())
        assertTrue(t.focused is TextField)
        assertTrue(t.inspect().any { it.visible && it.text == "1 result" })
        t.char('s'.code)
        t.frame()
        t.press(Keys.TAB)
        t.press(Keys.A + ('K' - 'A'), Keys.CTRL)
        assertTrue(t.focused is TextField)
        assertEquals("s", palette.query.peek())
        t.click("Close search")
        assertFalse(t.hasOverlay)
        assertEquals(opener, t.focused?.path)
        assertTrue(t.focusVisible)
    }

    @Test
    fun `a custom filter can shorten the list without a stale selection or conflicting action hint`() {
        val t = tree()
        val limited = state(false)
        val ran = mutableListOf<String>()
        val items = listOf(item("Bank", ran = ran), item("Purse", ran = ran), item("Time", ran = ran))
        val p = t.openPalette(
            header = { button("Money only") { limited.value = true } },
            footer = { text("Enter adds a line") },
        ) { if (limited.value) items.take(2) else items }
        t.frame()
        t.press(Keys.UP)
        t.click("Money only")
        assertTrue(t.inspect().any { it.visible && it.text == "Enter adds a line" })
        assertFalse(t.inspect().any { it.text.contains("Enter: Open") })
        assertEquals(1, p.selected.peek())
        t.press(Keys.A + ('K' - 'A'), Keys.SUPER)
        t.press(Keys.ENTER)
        assertEquals(listOf("Purse"), ran)
    }

    @Test
    fun `an immediate Enter runs the latest query even before the next frame`() {
        val t = tree()
        val ran = mutableListOf<String>()
        t.openPalette { listOf(item("Settings", ran = ran), item("Friends", ran = ran)) }
        t.frame()
        t.char('f'.code)
        t.press(Keys.ENTER)
        assertEquals(listOf("Friends"), ran)
    }

    @Test
    fun `a clicked switch stays selected with fresh state and the next Enter reverses it`() {
        val t = tree()
        var on = false
        val p = t.openPalette(keepOpen = { it.group == "Options" }) {
            listOf(
                item("Settings", "Pages"),
                PaletteItem("Show names", "Options", note = if (on) "On" else "Off", verb = if (on) "Turn off" else "Turn on") {
                    on = !on
                },
            )
        }
        t.frame()
        t.char('s'.code)
        t.frame()
        t.click("Show names")
        assertTrue(on)
        assertTrue(t.focused is TextField)
        assertEquals("s", p.query.peek())
        assertEquals("On", p.items[p.selected.peek()].note)
        assertTrue(t.inspect().any { it.visible && it.text == "Turn off" })
        t.press(Keys.ENTER)
        assertFalse(on)
        assertTrue(t.inspect().any { it.visible && it.text == "Turn on" })
        t.press(Keys.UP)
        t.press(Keys.ENTER)
        assertFalse(t.hasOverlay)
    }

    @Test
    fun `an open palette walks rows with the arrows, runs with enter and closes`() {
        val ran = ArrayList<String>()
        val items = listOf(
            item("Nucleus run tracker", "Features", ran = ran),
            item("Nucleus chat compaction", "Features", ran = ran),
            item("Nucleus profit", "Jump to", ran = ran),
        )
        val t = KitTree(content = { text("screen") }).also { it.metrics = metrics }
        t.update(800, 600)
        t.openPalette(items)
        t.update(800, 600)
        assertTrue(t.focused is TextField, "the search field takes focus")
        for (c in "nuc") t.char(c.code)
        t.update(800, 600)
        t.key(Keys.DOWN, 0)
        t.update(800, 600)
        t.key(Keys.DOWN, 0)
        t.update(800, 600)
        t.key(Keys.DOWN, 0)
        t.update(800, 600)
        t.key(Keys.UP, 0)
        t.update(800, 600)
        t.key(Keys.ENTER, 0)
        t.update(800, 600)
        assertEquals(listOf("Nucleus profit"), ran, "down, down, down wraps to the top, up to the last")
        assertTrue(t.openOverlays.isEmpty(), "running an item closed the palette")

        t.openPalette(items)
        t.update(800, 600)
        t.key(Keys.ESCAPE, 0)
        assertTrue(t.openOverlays.isEmpty())
    }
}
