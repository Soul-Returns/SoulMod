package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import java.lang.management.ManagementFactory
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScopedRebuildTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private class Measured : Node() {
        var measures = 0
        override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
            measures++
            return size(30, 20)
        }
    }

    @Test
    fun `an inline editor can take focus after mounting without stealing it on later layouts`() {
        val editing = state(false)
        lateinit var opener: Button
        lateinit var input: TextField
        val t = tree {
            opener = button("Edit") { editing.value = true }
            scope { if (editing.value) input = textField("", "Command") {}.key("command") }
        }
        t.update(400, 200)
        t.setFocus(opener, true)
        t.requestFocus("command")
        t.update(400, 200)
        editing.value = true
        t.update(400, 200)
        assertSame(opener, t.focused)
        editing.value = false
        t.update(400, 200)
        editing.value = true
        t.requestFocus("command", false)
        t.update(400, 200)
        assertSame(input, t.focused)
        assertFalse(t.focusVisible)
        t.setFocus(opener, true)
        t.update(380, 190)
        assertSame(opener, t.focused)
    }

    @Test
    fun `only the reading scope rebuilds and unrelated nodes keep recordings layout focus and entrance`() {
        val value = state("a")
        var pages = 0
        var scopes = 0
        lateinit var outside: Measured
        lateinit var field: TextField
        val t = tree {
            pages++
            column {
                outside = add(Measured()).key("outside")
                scope {
                    scopes++
                    field = textField(value.value) { value.value = it }.key("field").enter(Enter.FADE)
                }.sized(200, 36).key("field-scope")
            }
        }
        t.update(400, 200)
        t.setFocus(field, true)
        val oldOutside = outside
        val oldField = field
        val oldState = field.state
        val enter = oldState.enter
        val enteredAt = enter.value(0)
        val path = field.path
        val measured = outside.measures
        val drawVersion = outside.drawVersion
        val layoutVersion = t.layoutVersion
        val cache = DrawCache().also {
            it.valid = true
            it.drawVersion = drawVersion
            it.layoutVersion = layoutVersion
        }
        outside.cache = cache
        value.value = "ab"
        t.update(400, 200)
        assertEquals(1, pages)
        assertEquals(2, scopes)
        assertSame(oldOutside, outside)
        assertSame(cache, outside.cache)
        assertTrue(cache.valid)
        assertEquals(drawVersion, outside.drawVersion)
        assertEquals(layoutVersion, t.layoutVersion)
        assertEquals(measured, outside.measures, "an unchanged scope size does not remeasure its parent or siblings")
        assertNotSame(oldField, field)
        assertSame(oldState, field.state)
        assertSame(field, t.focused)
        assertEquals(path, field.path)
        assertSame(enter, field.state.enter)
        assertEquals(enteredAt, enter.value(0), "scope rebuild did not restart the entrance")
    }

    @Test
    fun `scopes drop conditional reads and skip replaced nested readers`() {
        val choose = state(true)
        val a = state(0)
        val b = state(0)
        var pages = 0
        var outer = 0
        var inner = 0
        val t = tree {
            pages++
            scope {
                outer++
                val first = choose.value
                scope {
                    inner++
                    text((if (first) a.value else b.value).toString())
                }
            }
        }
        t.update(300, 100)
        choose.value = false
        a.value = 1
        t.update(300, 100)
        assertEquals(1, pages)
        assertEquals(2, outer)
        assertEquals(2, inner, "outer replaces queued inner, so it only builds once")
        a.value = 2
        t.update(300, 100)
        assertEquals(2, inner, "a removed read no longer subscribes")
        b.value = 3
        t.update(300, 100)
        assertEquals(3, inner)
        assertEquals(2, outer)
    }

    @Test
    fun `selected state only rebuilds when the selected part changes`() {
        val query = state("")
        var pages = 0
        var scopes = 0
        val t = tree {
            pages++
            scope {
                scopes++
                text(if (query.select { it.isEmpty() }) "close" else "clear")
            }
        }
        t.update(200, 100)
        query.value = "s"
        t.update(200, 100)
        query.value = "se"
        t.update(200, 100)
        assertEquals(1, pages)
        assertEquals(2, scopes)
        query.value = ""
        t.update(200, 100)
        assertEquals(3, scopes)
    }

    @Test
    fun `bound field slider toggle and checkbox refresh without rebuilding page or losing live nodes`() {
        val q = state("")
        val v = state(30.0)
        val on = state(false)
        var pages = 0
        lateinit var field: TextField
        lateinit var slider: Slider
        lateinit var toggle: Toggle
        lateinit var checkbox: Checkbox
        val t = tree {
            pages++
            column {
                field = textField(q).fixedWidth(200)
                slider = slider(v, 0.0, 100.0).fixedWidth(200)
                toggle = toggle(on, "switch")
                checkbox = checkbox(on, "box")
            }
        }
        t.update(400, 300)
        val oldRoot = t.root
        t.setFocus(field, false)
        assertTrue(t.char('x'.code))
        t.update(400, 300)
        assertEquals("x", q.peek())
        assertSame(field, t.focused)
        q.value = "from outside"
        t.update(400, 300)
        assertEquals("from outside", (field.state as TextFieldState).edit.text)
        t.pointerDown(slider.x + 30f, slider.y + 10f, 0)
        t.pointerDragged(slider.x + 70f, slider.y + 10f)
        t.update(400, 300)
        t.pointerUp(slider.x + 70f, slider.y + 10f, 0)
        assertTrue(v.peek() != 30.0)
        assertEquals(v.peek(), slider.value)
        toggle.activate()
        t.update(400, 300)
        assertTrue(toggle.on)
        assertEquals(CheckValue.ON, checkbox.value)
        checkbox.activate()
        t.update(400, 300)
        assertFalse(toggle.on)
        assertEquals(CheckValue.OFF, checkbox.value)
        assertSame(oldRoot, t.root)
        assertEquals(1, pages)
    }

    @Test
    fun `scope writes from a worker build only on the client and background reads never subscribe`() {
        val v = state(0)
        val off = state(0)
        val builds = ArrayList<Thread>()
        val t = tree { scope { builds.add(Thread.currentThread()); text(v.value.toString()); thread { off.value }.join() } }
        t.update(200, 100)
        thread { v.value = 2 }.join()
        assertEquals(1, builds.size)
        t.update(200, 100)
        assertEquals(listOf(Thread.currentThread(), Thread.currentThread()), builds)
        off.value = 4
        t.update(200, 100)
        assertEquals(2, builds.size)
    }

    @Test
    fun `state read in overlay content rebuilds that overlay not its page`() {
        val v = state("one")
        var pages = 0
        var overlays = 0
        lateinit var text: TextNode
        val t = tree { pages++; text("page") }
        t.update(400, 300)
        t.open(KitOverlay("popup") { overlays++; text = text(v.value) })
        t.update(400, 300)
        val page = t.root
        val count = pages
        v.value = "two"
        t.update(400, 300)
        assertSame(page, t.root)
        assertEquals(count, pages)
        assertEquals(2, overlays)
        assertEquals("two", text.text)
    }

    @Test
    fun `scope size propagation produces the same bounds as a fresh full layout`() {
        val v = state("x")
        val t = tree {
            column(gap = 4) {
                row(gap = 8) {
                    text("before").key("before")
                    scope { text(v.value, wrap = true).key("changing") }.grow()
                    button("After") {}.key("after")
                }.fixedWidth(240)
                text("below").key("below")
            }
        }
        fun bounds(n: Node, out: MutableMap<String, List<Int>>) {
            n.key?.let { out[it.toString()] = listOf(n.x, n.y, n.w, n.h, n.minContent) }
            for (c in n.children) bounds(c, out)
        }
        for (text in listOf("a much longer text that wraps to several lines", "short", "word ".repeat(12), "x")) {
            t.update(400, 300)
            v.value = text
            t.update(400, 300)
            val local = linkedMapOf<String, List<Int>>()
            bounds(t.root!!, local)
            t.invalidate()
            t.update(400, 300)
            val full = linkedMapOf<String, List<Int>>()
            bounds(t.root!!, full)
            assertEquals(full, local, text)
        }
    }

    @Test
    fun `an anchored overlay follows a jump and a smooth scroll during the same update`() {
        var now = 1000L
        Motion.clock = { now }
        try {
            lateinit var anchor: Spacer
            lateinit var scroll: Scroll
            val t = tree {
                column {
                    scroll = scroll {
                        column {
                            gap(h = 100)
                            anchor = gap(w = 100, h = 20).key("anchor")
                            gap(h = 300)
                        }
                    }.fixedHeight(200)
                }
            }
            t.update(500, 400)
            t.open(KitOverlay("popup", Placement.BELOW, anchor = anchor, autoFocus = false) { gap(w = 100, h = 40) })
            t.update(500, 400)
            val content = t.openOverlays.single().root.children.single()
            val st = scroll.state as ScrollState
            st.jumpTo(30f)
            t.update(500, 400)
            assertEquals((anchor.y - t.scrollAbove(anchor)).toInt() + anchor.h + 4, content.y)
            st.scrollTo(70f)
            now += 80
            t.update(500, 400)
            assertEquals((anchor.y - t.scrollAbove(anchor)).toInt() + anchor.h + 4, content.y)
        } finally {
            Motion.resetClock()
        }
    }

    @Test
    fun `settings-like keystrokes and slider steps allocate well below twenty kilobytes`() {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled = true
        val query = state("opacity")
        val values = List(16) { state(50.0) }
        var pages = 0
        lateinit var field: TextField
        lateinit var slider: Slider
        val labels = List(16) { if (it < 8) "Panel opacity $it" else "Frame budget $it" }
        fun matches(q: String): Int {
            var mask = 0
            for (i in labels.indices) if (labels[i].contains(q, ignoreCase = true)) mask = mask or (1 shl i)
            return mask
        }
        val t = tree {
            pages++
            column {
                row {
                    text("Settings")
                    field = textField(query, "Search settings").fixedWidth(220)
                }
                scroll {
                    scope {
                        val mask = query.select(::matches)
                        for (i in labels.indices) if (mask and (1 shl i) != 0) {
                            listRow(labels[i], "A setting with a description", trailing = {
                                val s = slider(values[i], 20.0, 100.0, label = labels[i]).fixedWidth(170)
                                if (i == 0) slider = s
                            }).key(i)
                        }
                    }
                }.fixedHeight(400)
                scope { text(if (query.select { it.isEmpty() }) "close" else "clear search") }
            }.fixedWidth(760)
        }
        t.update(800, 600)
        t.setFocus(field, false)
        fun typeStep(i: Int) {
            if (i % 2 == 0) t.key(Keys.BACKSPACE, 0) else t.char('y'.code)
            t.update(800, 600)
        }
        repeat(300) { typeStep(it) }
        val n = 1000
        var before = bean.currentThreadAllocatedBytes
        repeat(n) { typeStep(it) }
        val typing = (bean.currentThreadAllocatedBytes - before) / n
        t.pointerDown(slider.x + 30f, slider.y + 10f, 0)
        fun dragStep(i: Int) {
            t.pointerDragged(slider.x + 20f + i % 100, slider.y + 10f)
            t.update(800, 600)
        }
        repeat(300) { dragStep(it) }
        before = bean.currentThreadAllocatedBytes
        repeat(n) { dragStep(it) }
        val dragging = (bean.currentThreadAllocatedBytes - before) / n
        t.pointerUp(slider.x + 60f, slider.y + 10f, 0)
        println("Scoped settings allocation: typing=$typing B/step, dragging=$dragging B/step ($n update+layout steps, no GPU)")
        assertEquals(1, pages, "neither a keystroke nor a drag ran the page builder")
        assertTrue(typing < 20_000, "typing allocated $typing B/step")
        assertTrue(dragging < 20_000, "dragging allocated $dragging B/step")
    }
}
