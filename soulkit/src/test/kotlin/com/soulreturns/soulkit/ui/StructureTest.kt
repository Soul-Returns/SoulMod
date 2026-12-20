package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle
import java.io.File
import java.util.Locale
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** List rows, sections, the virtualized list, the table and the split, without Minecraft: text is 6 px per character. */
class StructureTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = metrics }

    private fun leaf(w: Int, h: Int): Spacer = Spacer().also { it.width = w; it.height = h }

    private var clock = 1_000_000L

    @AfterTest
    fun resetClock() {
        Motion.resetClock()
    }

    private fun rowIndex(n: Node?): Int {
        var p = n
        while (p != null && p !is VirtualRow) p = p.parent
        return if (p is VirtualRow) p.index else -1
    }

    // ---------------------------------------------------------------- height index and range math

    @Test
    fun `height index sums, corrects and finds rows by position`() {
        val h = HeightIndex()
        h.reset(10) { 10 + it }
        assertEquals((0 until 10).sumOf { 10 + it }, h.total)
        assertEquals(0, h.top(0))
        assertEquals(10 + 11 + 12, h.top(3))
        assertEquals(0, h.indexAt(-5))
        assertEquals(0, h.indexAt(9))
        assertEquals(1, h.indexAt(10), "a row starts at its top")
        assertEquals(2, h.indexAt(21))
        assertEquals(9, h.indexAt(100_000), "past the end: the last row")
        assertTrue(h.set(1, 50))
        assertFalse(h.set(1, 50), "same height: no change")
        assertEquals(10 + 50 + 12, h.top(3))
        assertEquals(1, h.indexAt(59))
        assertEquals(2, h.indexAt(60))
        val big = HeightIndex()
        big.reset(10_000) { 30 }
        for (i in intArrayOf(0, 1, 777, 5_000, 9_999)) {
            assertEquals(i * 30, big.top(i))
            assertEquals(i, big.indexAt(i * 30 + 29))
        }
    }

    @Test
    fun `the visible range covers the view plus overscan, clamped to the rows`() {
        val h = HeightIndex()
        h.reset(100) { 20 }
        val r = visibleRange(h, 200, 100, 2)
        assertEquals(10 - 2, rangeFirst(r))
        assertEquals(14 + 2, rangeLast(r), "rows 10..14 show in 200..299")
        val top = visibleRange(h, 0, 100, 3)
        assertEquals(0, rangeFirst(top))
        val end = visibleRange(h, 1_990, 100, 3)
        assertEquals(99, rangeLast(end))
        val empty = visibleRange(HeightIndex(), 0, 100, 2)
        assertTrue(rangeLast(empty) < rangeFirst(empty), "no rows: an empty range")
    }

    // ---------------------------------------------------------------- virtual list

    @Test
    fun `a virtual list builds only the rows in view`() {
        lateinit var list: VirtualList
        val t = tree { column { list = virtualList(10_000, estimate = 30) { add(leaf(100, 30)) }.fixedHeight(300) } }
        t.update(400, 400)
        assertEquals(0, list.firstBuilt)
        assertTrue(list.builtRows <= 300 / 30 + 1 + 2 * list.overscan, "built ${list.builtRows}")
        val st = list.state as VirtualState
        assertEquals(10_000 * 30, st.content)
        st.jumpTo(150_000f)
        t.update(400, 400)
        assertEquals(5_000 - list.overscan, list.firstBuilt)
        assertTrue(list.builtRows <= 300 / 30 + 1 + 2 * list.overscan)
        assertEquals(150_000 + list.contentY, list.builtRow(5_000)!!.y, "rows are placed at their offset")
    }

    @Test
    fun `measured heights correct the estimate without moving the rows on screen`() {
        lateinit var list: VirtualList
        val t = tree { column { list = virtualList(1_000, estimate = 20) { add(leaf(100, 40)) }.fixedHeight(200) } }
        t.update(400, 400)
        val st = list.state as VirtualState
        assertEquals(40, list.builtRow(0)!!.h, "measured, not estimated")
        assertEquals(st.measured * 40 + (1_000 - st.measured) * 20, st.total, "measured rows count exactly")
        // A jump into estimated rows: the row at the top stays at the top while the rows around it get measured.
        st.jumpTo(10_000f)
        t.update(400, 400)
        val p0 = st.pos.value()
        val k = st.heights.indexAt(p0.toInt())
        val r0 = list.builtRow(k)!!
        val sy0 = r0.y - list.contentY - p0
        assertTrue(sy0 <= 0f && sy0 > -40f, "row $k at the top of the view (at $sy0)")
        // Scroll up 200 px into rows not measured yet: they turn out twice the estimate, and what was on screen moves
        // down by exactly the 200 px scrolled, not by their correction too.
        st.jumpTo(p0 - 200f)
        t.update(400, 400)
        val p1 = st.pos.value()
        val r1 = assertNotNull(list.builtRow(k), "row $k still built")
        val sy1 = r1.y - list.contentY - p1
        assertEquals(sy0 + 200f, sy1, 0.001f)
        assertTrue(p1 > p0 - 200f, "the position took the correction ($p1)")
    }

    @Test
    fun `a scrolled list inside a scrolled page builds and draws the rows in view`() {
        lateinit var page: Scroll
        lateinit var list: VirtualList
        val t = tree {
            column {
                page = scroll {
                    column {
                        add(leaf(100, 400))
                        list = virtualList(1_000, estimate = 20) { add(leaf(100, 20)) }.fixedHeight(200)
                        add(leaf(100, 400))
                    }
                }.fixedHeight(300)
            }
        }
        t.update(400, 400)
        val pageSt = page.state as ScrollState
        val listSt = list.state as VirtualState
        // The page scrolled so the list shows at 100..300 on screen, the list scrolled 500 px into its rows.
        pageSt.jumpTo(300f)
        listSt.jumpTo(500f)
        t.update(400, 400)
        for (i in 25..34) assertNotNull(list.builtRow(i), "row $i in view is built")
        // The draw pass's cull, as Scroll.drawChildren nests it: the page's view, then the list's within it.
        val pageTop = innerViewTop(Float.NEGATIVE_INFINITY, page.y, pageSt.pos.value())
        val pageBottom = innerViewBottom(Float.POSITIVE_INFINITY, page.y, page.h, pageSt.pos.value())
        val top = innerViewTop(pageTop, list.y, listSt.pos.value())
        val bottom = innerViewBottom(pageBottom, list.y, list.h, listSt.pos.value())
        val drawn = list.children.filter { !(it.y + it.h < top || it.y > bottom) }.map { rowIndex(it) }
        assertTrue((25..34).all { it in drawn }, "rows 25..34 drawn, drew $drawn")
        assertTrue(drawn.size <= 12, "only what shows: $drawn")
    }

    @Test
    fun `stable keys keep row state when the data reorders`() {
        val data = state((0 until 50).toList())
        lateinit var list: VirtualList
        val t = tree {
            val d = data.value
            column { list = virtualList(d.size, estimate = 20, key = { d[it] }) { add(leaf(50, 20)) }.fixedHeight(200) }
        }
        t.update(400, 400)
        val before = list.builtRow(0)!!.children[0].state
        data.value = listOf(4, 3, 2, 1, 0) + (5 until 50)
        t.update(400, 400)
        assertSame(before, list.builtRow(4)!!.children[0].state, "key 0 moved to index 4 with its state")
        assertTrue(list.builtRow(0)!!.children[0].state !== before)
    }

    @Test
    fun `keyboard focus walks into rows that were not built and End builds the last`() {
        lateinit var list: VirtualList
        val t = tree { column { list = virtualList(10_000, estimate = 28) { i -> listRow("Row $i") { } }.fixedHeight(280) } }
        t.update(400, 400)
        t.key(Keys.TAB, 0)
        assertEquals(0, rowIndex(t.focused))
        for (i in 1..40) {
            t.key(Keys.DOWN, 0)
            t.update(400, 400)
            assertEquals(i, rowIndex(t.focused), "down $i")
        }
        val st = list.state as VirtualState
        assertTrue(st.target >= 40 * 28 + 28 - 280, "row 40 scrolled into view (target ${st.target})")
        assertTrue(list.builtRows <= 2 * (280 / 28 + 1 + 2 * list.overscan) + 1, "built ${list.builtRows}")
        t.key(Keys.END, 0)
        t.update(400, 400)
        assertEquals(9_999, rowIndex(t.focused))
        assertEquals(st.max.toFloat(), st.target, "scrolled to the end")
        t.key(Keys.HOME, 0)
        assertEquals(0, rowIndex(t.focused))
        t.key(Keys.PAGE_DOWN, 0)
        assertTrue(rowIndex(t.focused) in 8..10, "a page down: ${rowIndex(t.focused)}")
    }

    @Test
    fun `the focused row stays mounted across a rebuild while it is out of view`() {
        val n = state(0)
        lateinit var list: VirtualList
        val t = tree {
            column {
                text("v${n.value}")
                list = virtualList(1_000, estimate = 28) { i -> listRow("Row $i") { } }.fixedHeight(280)
            }
        }
        t.update(400, 400)
        t.key(Keys.TAB, 0)
        t.update(400, 400)
        (list.state as VirtualState).jumpTo(10_000f)
        t.update(400, 400)
        n.value = 1
        t.update(400, 400)
        assertEquals(0, rowIndex(t.focused), "focus restored on the rebuilt row 0")
        assertNotNull(list.builtRow(0))
    }

    @Test
    fun `scrolling ten thousand rows builds a bounded number of rows`() {
        val count = 10_000
        val w = 600
        val h = 520
        lateinit var list: VirtualList
        fun newTree(): KitTree = tree {
            column {
                list = virtualList(count, estimate = 32) { i ->
                    listRow(
                        "Row $i · item ${i * 37}",
                        sub = if (i % 3 == 0) "Detail line of row $i" else null,
                        selected = i == 7,
                        trailing = { if (i % 4 == 0) kbd("Ctrl $i") else if (i % 4 == 1) chip("NEW") else toggle(i % 2 == 0, "On") { } },
                    ) { }
                }.fixedHeight(480)
            }
        }
        val rnd = Random(7)
        val report = StringBuilder()
        // One pass: scroll top to bottom in 97 px steps (a wheel), then 300 jumps (a thumb drag), timing each update.
        val gcs = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()
        fun gcCount(): Long = gcs.sumOf { maxOf(0L, it.collectionCount) }
        fun pass(name: String, timed: Boolean) {
            val t = newTree()
            t.update(w, h)
            val st = list.state as VirtualState
            val steps = ArrayList<Long>()
            val jumps = ArrayList<Long>()
            val gcSteps = HashSet<Long>()
            var maxBuilt = 0
            var drawn = 0L
            var p = 0f
            fun step(into: ArrayList<Long>) {
                val g0 = gcCount()
                val t0 = System.nanoTime()
                t.update(w, h)
                drawn += fakeDraw(list, st)
                val ns = System.nanoTime() - t0
                into += ns
                // Steps a collection ran in: the JVM's pause, not the list's work.
                if (gcCount() != g0) gcSteps += ns
                maxBuilt = maxOf(maxBuilt, list.builtRows)
            }
            while (p < st.max) {
                st.jumpTo(p)
                step(steps)
                p += 97f
            }
            repeat(300) {
                st.jumpTo(rnd.nextInt(st.max + 1).toFloat())
                step(jumps)
            }
            assertTrue(maxBuilt <= 480 / 28 + 1 + 2 * list.overscan + 2, "built rows stay bounded: $maxBuilt")
            assertTrue(drawn > 0)
            if (!timed) return
            for ((kind, times) in listOf("scroll steps" to steps, "jumps" to jumps)) {
                val sorted = times.sorted()
                val avg = times.average() / 1e6
                val p99 = sorted[(sorted.size * 0.99).toInt().coerceAtMost(sorted.size - 1)] / 1e6
                val over = times.count { it > 2_000_000L }
                val overNoGc = times.count { it > 2_000_000L && it !in gcSteps }
                val line = String.format(
                    Locale.ROOT,
                    "[VirtualList] %s, %d rows, %d %s: avg %.4f ms, p99 %.4f ms, max %.4f ms, %d over 2 ms (%d of them without a GC in the step)" +
                        " (update: build, mount, layout + fake draw); at most %d rows built; %d measured, total %d px",
                    name, count, times.size, kind, avg, p99, sorted.last() / 1e6, over, overNoGc, maxBuilt, st.measured, st.total,
                )
                report.append(line).append('\n')
                // Timings go to the report only: wall-clock limits fail on shared CI runners.
            }
        }
        pass("warm-up", false)
        pass("cold cache", true)
        print(report)
        File("build/virtual-list-bench.txt").apply { parentFile.mkdirs() }.writeText(report.toString())
    }

    /** What drawing would touch: the built rows intersecting the view and their nodes. */
    private fun fakeDraw(list: VirtualList, st: VirtualState): Int {
        val top = list.contentY + st.pos.value()
        val bottom = top + st.view
        var nodes = 0
        for (r in list.children) {
            if (r.y + r.h < top || r.y > bottom) continue
            nodes += countNodes(r)
        }
        return nodes
    }

    private fun countNodes(n: Node): Int {
        var c = 1
        for (k in n.children) c += countNodes(k)
        return c
    }

    // ---------------------------------------------------------------- list row and sections

    @Test
    fun `a list row ellipsizes its title, clicks and narrates its selection`() {
        var clicks = 0
        lateinit var r: ListRow
        val t = tree { column { r = listRow("A rather long title for a row", sub = "and its sub line", selected = true) { clicks++ }.fixedWidth(120) } }
        t.update(400, 400)
        assertEquals(40, r.h, "a row with a sub line is 40 px")
        assertTrue(r.text.titleShown.endsWith("…"), r.text.titleShown)
        assertTrue(r.text.w <= 120 - 16)
        t.pointerDown(r.x + 5f, r.y + 5f, 0)
        t.pointerUp(r.x + 5f, r.y + 5f, 0)
        assertEquals(1, clicks)
        assertEquals("A rather long title for a row, and its sub line, selected", r.narration())
        assertEquals(1, tree { column { separator() } }.also { it.update(100, 100) }.root!!.children[0].h)
    }

    @Test
    fun `a collapsible animates its height, drops closed content and keeps its state`() {
        Motion.clock = { clock }
        val other = state(0)
        lateinit var c: Collapsible
        val t = tree {
            column {
                text("${other.value}")
                c = collapsible("Advanced", initiallyOpen = false) { add(leaf(100, 60)) }
            }
        }
        t.update(400, 400)
        val header = c.header.h
        assertEquals(28, header)
        assertEquals(header, c.h)
        assertEquals(1, c.children.size, "closed content is not built")
        c.toggle()
        t.update(400, 400)
        assertEquals(2, c.children.size)
        clock += 150
        t.update(400, 400)
        assertTrue(c.h > header && c.h < header + 6 + 60, "mid-animation: ${c.h}")
        clock += 400
        t.update(400, 400)
        assertEquals(header + 6 + 60, c.h)
        other.value = 1
        t.update(400, 400)
        assertTrue(c.isOpen, "open survives a rebuild")
        assertEquals(header + 6 + 60, c.h)
        // Keyboard: Left closes, Enter opens again.
        t.setFocus(c.header, true)
        t.key(Keys.LEFT, 0)
        assertFalse(c.isOpen)
        clock += 400
        t.update(400, 400)
        assertEquals(header, c.h)
        assertEquals(1, c.children.size, "closed: the content is gone")
        t.key(Keys.ENTER, 0)
        assertTrue(c.isOpen)
    }

    @Test
    fun `a controlled collapsible reports toggles and follows the value it is given`() {
        Motion.clock = { clock }
        val open = state(false)
        val heard = ArrayList<Boolean>()
        lateinit var c: Collapsible
        val t = tree {
            column { c = collapsible("Filters", open = open.value, onToggle = { heard += it; open.value = it }) { add(leaf(100, 40)) } }
        }
        t.update(400, 400)
        t.pointerDown(c.header.x + 4f, c.header.y + 4f, 0)
        t.pointerUp(c.header.x + 4f, c.header.y + 4f, 0)
        assertEquals(listOf(true), heard)
        t.update(400, 400)
        assertTrue(c.isOpen)
        clock += 400
        t.update(400, 400)
        assertEquals(c.header.h + 6 + 40, c.h)
    }

    // ---------------------------------------------------------------- table and split

    @Test
    fun `table columns share the width by weight and respect their minimums`() {
        val out = IntArray(3)
        val cols = listOf(TableColumn("A", Track.px(60)), TableColumn("B", Track.fr(1f), minWidth = 100), TableColumn("C", Track.fr(2f), minWidth = 40))
        TableMath.widths(cols, 400, out)
        assertEquals(listOf(60, 113, 227), out.toList())
        TableMath.widths(cols, 200, out)
        assertEquals(listOf(60, 100, 40), out.toList(), "B raised to its min, C takes the rest")
        TableMath.widths(cols, 100, out)
        assertEquals(listOf(60, 100, 40), out.toList(), "mins hold when nothing fits")
        TableMath.widths(listOf(TableColumn("X", Track.fr(1f), minWidth = 0), TableColumn("Y", Track.fr(1f), minWidth = 0)), 101, out)
        assertEquals(101, out[0] + out[1], "rounding goes to the last column")
    }

    @Test
    fun `a sortable header reports the sort and rows follow the column widths`() {
        val sort = state<TableSort?>(null)
        lateinit var table: Table
        val cols = listOf(TableColumn("Name", Track.fr(), sortable = true), TableColumn("Value", Track.px(80), align = Align.END, sortable = true))
        val t = tree {
            column {
                table = table(cols, 5_000, sort = sort.value, onSort = { sort.value = it }) { i, c -> text(if (c == 0) "Item number $i with a long name" else "$i") }
                    .fixedHeight(300)
            }
        }
        t.update(400, 400)
        val header = table.children[0]
        val value = header.children[1]
        t.pointerDown(value.x + 5f, value.y + 5f, 0)
        t.pointerUp(value.x + 5f, value.y + 5f, 0)
        assertEquals(TableSort(1, true), sort.peek())
        t.update(400, 400)
        t.pointerDown(value.x + 5f, value.y + 5f, 0)
        t.pointerUp(value.x + 5f, value.y + 5f, 0)
        assertEquals(TableSort(1, false), sort.peek())
        t.update(400, 400)
        val row = table.list.builtRow(0)!!.children[0]
        val nameCell = row.children[0]
        val valueCell = row.children[1]
        assertEquals(header.children[0].w - 16, nameCell.w)
        assertEquals(value.x + 8, valueCell.x, "cells line up under their headers")
        val name = nameCell.children[0] as TextNode
        assertTrue(name.w <= nameCell.w, "long text fits its cell (ellipsis)")
        val num = valueCell.children[0]
        assertEquals(valueCell.x + valueCell.w, num.x + num.w, "end-aligned")
        assertTrue(table.list.builtRows < 20)
    }

    @Test
    fun `a fixed rail keeps its filter pinned and tabs straight from entries to content`() {
        lateinit var s: Split
        lateinit var filter: Node
        lateinit var entry: Node
        lateinit var page: Node
        val t = tree {
            s = split(railWidth = 180, filter = { filter = button("Filter") {} }, rail = {
                entry = railItem("Home", null, selected = true) {}
                add(leaf(80, 600))
            }) { page = button("Open") {} }
        }
        t.update(800, 400)
        assertEquals(180, s.rail.w)
        assertTrue(filter.y + filter.h <= entry.y)
        val scroll = s.rail.children.filterIsInstance<Scroll>().single()
        (scroll.state as ScrollState).jumpTo(120f)
        assertEquals(120f, t.scrollAbove(entry))
        assertEquals(0f, t.scrollAbove(filter))
        t.setFocus(entry, true)
        t.key(Keys.TAB, 0)
        assertSame(page, t.focused)
    }

    @Test
    fun `a split follows its own width and reveals a late selection in its compact navigation`() {
        val width = state(220)
        val index = state(8)
        val pages = List(9) { StripItem("Page $it", enabled = it != 1) }
        lateinit var s: Split
        lateinit var page: Node
        val t = tree {
            center {
                s = split(pages, index.value, { index.value = it }, title = "Pages", compactBelow = 420) {
                    page = button("Open") {}
                }.sized(width.value, 300)
            }
        }
        t.update(800, 400)
        assertTrue(s.compact)
        t.key(Keys.TAB, 0)
        val bar = t.focused as OptionStrip
        assertTrue(bar.narration().contains("Page 8"))
        val scroll = bar.state as StripState
        assertTrue(scroll.maxScroll > 0)
        assertEquals(scroll.maxScroll.toFloat(), scroll.scroll.target)
        assertTrue(page.y >= bar.y + bar.h)
        t.key(Keys.HOME, 0)
        t.update(800, 400)
        t.key(Keys.RIGHT, 0)
        t.update(800, 400)
        assertEquals(2, index.peek())
        t.key(Keys.TAB, 0)
        assertSame(page, t.focused)
        width.value = 420
        t.update(800, 400)
        assertFalse(s.compact)
        assertTrue(page.x >= s.rail.x + s.rail.w)
        assertTrue(t.focusOrder.none { it is OptionStrip })
    }

    @Test
    fun `a narrow window keeps its close and actions above the split`() {
        lateinit var action: Button
        lateinit var shell: Split
        val t = tree {
            window("Collections", actions = { action = button("Search") {}.fixedWidth(220) }, onClose = {}, scrolls = false) {
                shell = split(listOf(StripItem("Home")), 0, {}) { text("Home") }.grow()
            }
        }
        t.update(300, 360)
        val close = t.focusOrder.single { it.label == "Close" }
        assertTrue(close.x + close.w <= 300)
        assertTrue(close.y + close.h <= action.y)
        assertTrue(action.y + action.h <= shell.y)
    }
}
