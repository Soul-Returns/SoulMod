package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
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
