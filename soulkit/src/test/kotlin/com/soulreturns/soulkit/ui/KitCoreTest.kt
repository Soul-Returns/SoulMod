package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Min-content sizing, forced states and cross-thread state writes. Text is 6 px per character. */
class KitCoreTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun naturalWidth(label: String): Int {
        lateinit var b: Button
        tree { row { b = button(label) { } } }.update(1000, 100)
        return b.w
    }

    @Test
    fun `a button never gets narrower than its label`() {
        val natural = naturalWidth("What's new")
        lateinit var inColumn: Button
        lateinit var stretched: Button
        lateinit var inRow: Button
        lateinit var squeezedText: TextNode
        val t = tree {
            column {
                // A shrinking column narrower than the button, as a gallery specimen in a tight row.
                column(align = Align.START) { inColumn = button("What's new") { } }.fixedWidth(30).shrinks()
                column { stretched = button("What's new") { } }.fixedWidth(30)
                row {
                    squeezedText = text("a long label that has to give way")
                    inRow = button("What's new") { }.shrinks()
                }.fixedWidth(natural + 40)
            }
        }
        t.update(400, 400)
        assertEquals(natural, inColumn.w)
        assertEquals(natural, stretched.w, "stretch never goes below the content either")
        assertEquals(natural, inRow.w, "a shrinking button stops at its label")
        assertEquals(40, squeezedText.w, "the text gives way instead")
    }

    @Test
    fun `min content adds up along a row and is the widest down a column`() {
        lateinit var row: Flex
        lateinit var col: Flex
        lateinit var wrapped: TextNode
        val t = tree {
            column {
                row = row(gap = 4) { button("ab") { }; button("abcd") { }; text("ellipsized away") }
                col = column { button("ab") { }; wrapped = text("short averylongword", wrap = true) }
            }
        }
        t.update(400, 400)
        assertEquals(naturalWidth("ab") + naturalWidth("abcd") + 4 + 4, row.minContent)
        assertEquals(6 * "averylongword".length, wrapped.minContent, "wrapping text goes down to its longest word")
        assertEquals(maxOf(naturalWidth("ab"), wrapped.minContent), col.minContent)
    }

    @Test
    fun `a forced node holds its state and takes no input`() {
        var clicks = 0
        lateinit var held: Spacer
        lateinit var live: Spacer
        val t = tree {
            row {
                held = add(Spacer().also { it.width = 40; it.height = 20 }).onClick { clicks++ }.force(hover = true, focus = true)
                live = add(Spacer().also { it.width = 40; it.height = 20 }).onClick { }
            }
        }
        t.update(200, 50)
        assertTrue(held.state.hovered)
        assertEquals(1f, held.state.hover.value(0L), "the tween is snapped, not animating in")
        assertTrue(held.state.focused)
        t.pointerMoved(150f, 40f)
        t.updateHover()
        assertTrue(held.state.hovered, "pointer elsewhere: still hovered")
        t.pointerDown(held.x + 5f, held.y + 5f, 0)
        t.pointerUp(held.x + 5f, held.y + 5f, 0)
        assertEquals(0, clicks)
        t.key(Keys.TAB, 0)
        assertSame(live, t.focused, "Tab skips the forced node")
        t.key(Keys.TAB, 0)
        assertSame(live, t.focused)
    }

    @Test
    fun `a write from another thread rebuilds on the client thread`() {
        val s = state(0)
        val buildThreads = ArrayList<Thread>()
        val t = tree {
            buildThreads.add(Thread.currentThread())
            text("v=${s.value}")
        }
        t.update(100, 20)
        thread { s.value = 7 }.join()
        t.update(100, 20)
        assertEquals("v=7", (t.root as TextNode).text)
        assertEquals(listOf(Thread.currentThread(), Thread.currentThread()), buildThreads)
    }

    @Test
    fun `update is atomic across threads and a read off the build thread subscribes nothing`() {
        val s = state(0)
        val workers = List(4) { thread { repeat(5000) { s.update { it + 1 } } } }
        workers.forEach { it.join() }
        assertEquals(20000, s.peek())

        var builds = 0
        val other = state("x")
        val t = tree { builds++; text("n") }
        t.update(100, 20)
        // The other thread reads while no build runs on it; a later write must not rebuild this tree.
        thread { other.value }.join()
        other.value = "y"
        t.update(100, 20)
        assertEquals(1, builds)
        assertNull(KitTree.building)
        assertFalse(t.root == null)
    }

    @Test
    fun `the narrator hears the name, the role and the state`() {
        lateinit var save: Button
        lateinit var off: Button
        lateinit var named: Toggle
        lateinit var bare: Toggle
        lateinit var field: TextField
        lateinit var pass: TextField
        tree {
            column {
                save = button("Save") { }
                off = button("Delete") { }.enabled(false)
                named = toggle(true, "Show the HUD") { }
                bare = toggle(false, "") { }
                field = textField("Kibo", "Your name") { }
                pass = passwordField("hunter2", "Password") { }
            }
        }.update(400, 400)
        assertEquals("Save, button", save.narration())
        assertEquals("Delete, button, disabled", off.narration())
        assertEquals("Show the HUD, switch, on", named.narration())
        assertEquals("switch, off", bare.narration())
        assertEquals("Your name, text field, Kibo", field.narration())
        assertEquals("Password, password field, 7 characters", pass.narration())
    }
}
