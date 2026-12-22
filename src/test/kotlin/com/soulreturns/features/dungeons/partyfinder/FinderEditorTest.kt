package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.state
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinderEditorTest {
    @Test
    fun `levels accept equal bounds but not crossed ranges or altered numbers`() {
        val lower = FinderPrompt(FinderField.CLASS_MIN, "8", 8, 24)
        val upper = FinderPrompt(FinderField.DUNGEON_MAX, "24", 8, 24)
        val required = FinderPrompt(FinderField.CLASS_REQUIRED, "0")
        assertNull(lower.error("24"))
        assertNull(upper.error("8"))
        assertNull(required.error("0"))
        assertNull(required.error("50"))
        assertNotNull(lower.error("25"))
        assertNotNull(upper.error("7"))
        for (value in listOf("", " ", " 1", "1.0", "-1", "+5", "５", "51", "4251976421")) {
            assertNotNull(required.error(value), value)
        }
        val note = FinderPrompt(FinderField.NOTE, "")
        assertNull(note.error(""))
        assertNull(note.error("a".repeat(50)))
        assertNotNull(note.error("a".repeat(51)))
    }

    @Test
    fun `changing a level by one can invalidate Apply without committing its last valid prefix`() {
        val saved = mutableListOf<String>()
        val prompt = FinderPrompt(FinderField.CLASS_MIN, "8", 8, 10)
        val editor = FinderEditor(prompt, { true }, { error("Not a rename") }, { saved.add(it) }, {})
        val t = tree { editor.build(this) { true } }
        t.replace("10")
        assertTrue(t.inspect().any { it.text == "Level 10 only" })
        t.key(Keys.UP, 0)
        t.keyUp(Keys.UP)
        t.refresh()
        assertTrue(t.inspect().any { it.text == prompt.error("11") })
        t.key(Keys.ENTER, 0)
        t.click("Set minimum")
        assertTrue(saved.isEmpty())
        t.click("No minimum")
        assertTrue(saved.isEmpty())
        assertTrue(t.inspect().any { it.text == "Levels 0–10" })
        t.click("Set minimum")
        assertEquals(listOf("0"), saved)
    }

    @Test
    fun `Enter submits only a valid ready draft and external close is not a cancellation`() {
        val ready = state(false)
        val saved = mutableListOf<String>()
        val editor = FinderEditor(FinderPrompt(FinderField.SEARCH, "old"), { '!' !in it && it.length <= 4 },
            { error("Search does not rename") }, { saved.add(it) }, { error("Already accepted") })
        val t = tree { editor.build(this) { ready.value } }
        t.replace("  S+ ")
        t.key(Keys.ENTER, 0)
        assertTrue(t.hasOverlay)
        ready.value = true
        t.refresh()
        t.replace("!")
        t.key(Keys.ENTER, 0)
        assertTrue(saved.isEmpty())
        t.replace("  S+ ")
        t.key(Keys.ENTER, 0)
        assertEquals(listOf("S+"), saved)
        editor.close()
        assertFalse(t.hasOverlay)
    }

    @Test
    fun `a blank search clears and a numeric Enter accepts the equal upper bound`() {
        val saved = mutableListOf<String>()
        val search = FinderPrompt(FinderField.SEARCH, "old")
        val upper = FinderPrompt(FinderField.DUNGEON_MAX, "50", low = 9)
        for (prompt in listOf(search, upper)) {
            val editor = FinderEditor(prompt, { true }, { error("Not a rename") }, { saved.add(it) }, {})
            val t = tree { editor.build(this) { true } }
            t.replace(if (prompt == search) "  " else "09")
            t.key(Keys.ENTER, 0)
            editor.close()
        }
        assertEquals(listOf("", "9"), saved)
    }

    @Test
    fun `neither Escape nor clicking Cancel submits a changed level`() {
        var cancelled = 0
        for (escape in listOf(true, false)) {
            val editor = FinderEditor(FinderPrompt(FinderField.DUNGEON_REQUIRED, "14"), { true },
                { error("Not a rename") }, { error("Unconfirmed change") }, { cancelled++ })
            val t = tree { editor.build(this) { true } }
            t.replace("17")
            if (escape) t.key(Keys.ESCAPE, 0) else t.click("Cancel")
            assertFalse(t.hasOverlay)
        }
        assertEquals(2, cancelled)
    }

    @Test
    fun `builder edits never press the listing slot and busy blocks stale actions`() {
        val slots = mutableListOf<Int>()
        val busy = state(false)
        val setup = FinderSetup(FinderKind.BUILDER, listOf(
            FinderOption(11, "Dungeon", "Catacombs"), FinderOption(12, "Floor", "Floor V"),
            FinderOption(13, "Note"), FinderOption(14, "Class", "Any"), FinderOption(15, "Dungeon level", "30"),
        ), back = 49, confirm = 32)
        val t = tree { finderSetup(setup, null, busy.value, { _, slot -> slots.add(slot) }, { error("Unexpected close") }) }
        t.click("Party note")
        t.click("Party Finder")
        t.click("List party")
        busy.value = true
        t.refresh()
        t.click("List party")
        assertEquals(listOf(13, 49, 32), slots)
    }

    @Test
    fun `search appears from the current summary before the live menu can handle a click`() {
        val page = FinderPage(emptyList(), FinderSettings("Any", "Floor V", "3–8", "0–50", "S+", "Recently Created"))
        val arrival = page.step(50, 0)!!
        val slots = mutableListOf<Int>()
        val live = state<FinderSetup?>(null)
        val t = tree { finderSetup(live.value, arrival, false, { _, slot -> slots.add(slot) }, { error("Unexpected close") }) }
        assertTrue(t.inspect().any { it.visible && it.text == "Floor V" })
        t.click("Floor")
        t.click("Party Finder")
        assertTrue(slots.isEmpty())
        live.value = FinderSetup(FinderKind.SEARCH, listOf(
            FinderOption(11, "Dungeon", "Any"), FinderOption(10, "Floor", "Floor VI"), FinderOption(15, "Search", "S+"),
            FinderOption(12, "Class", "3–8"), FinderOption(14, "Dungeon", "0–50"), FinderOption(16, "Sort", "Recently Created"),
        ), 30)
        t.refresh()
        assertTrue(t.inspect().any { it.visible && it.text == "Floor VI" })
        t.click("Floor")
        assertEquals(listOf(10), slots)
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also {
        it.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
        }
        it.refresh()
    }

    private fun KitTree.refresh() = update(800, 600)

    private fun KitTree.replace(value: String) {
        key(Keys.A, Keys.CTRL)
        for (c in value) char(c.code)
        refresh()
    }

    private fun KitTree.click(label: String) {
        val item = inspect().first { it.visible && it.text.substringBefore(',') == label }
        val x = item.x + item.w / 2f
        val y = item.y + item.h / 2f
        pointerDown(x, y, 0)
        pointerUp(x, y, 0)
        refresh()
    }
}
