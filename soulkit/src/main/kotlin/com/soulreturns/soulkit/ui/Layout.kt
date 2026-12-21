package com.soulreturns.soulkit.ui

/** A container: its children are the nodes its build block added. */
public abstract class Container : Node() {
    internal val kids = ArrayList<Node>()

    override val children: List<Node> get() = kids
}

/**
 * A row ([horizontal]) or column of children with [gap] px between them (CSS flexbox, no wrapping). Children with
 * [Node.grow] share the free space along the axis; when the children do not fit, those with [Node.shrink] give up width
 * in proportion to theirs. [align] places children across the axis (a child's [Node.alignSelf] wins), [justify] spreads
 * them along it when nothing grows.
 */
public open class Flex(
    /** True for a row, false for a column. */
    public val horizontal: Boolean,
    /** Px between children. */
    public var gap: Int = 0,
    /** Cross-axis placement. */
    public var align: Align = if (horizontal) Align.CENTER else Align.STRETCH,
    /** Main-axis placement of leftover space. */
    public var justify: Justify = Justify.START,
) : Container() {
    private var mainSizes = IntArray(0)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var main = 0
        var cross = 0
        var flexes = false
        for (i in kids.indices) {
            val c = kids[i]
            if (horizontal) measureChild(c, maxW, maxH, ctx) else measureChild(c, maxW, UNBOUNDED, ctx)
            main += if (horizontal) measuredW(c) else measuredH(c)
            cross = maxOf(cross, if (horizontal) measuredH(c) else measuredW(c))
            flexes = flexes || c.grow > 0f || c.shrink
        }
        main += gap * (kids.size - 1).coerceAtLeast(0)
        // A row's height comes from its children at the widths they will really get: a wrapping text that grows or
        // shrinks into less than the whole row takes more lines than it measured at full width (CSS does the same).
        if (horizontal && flexes && maxW < UNBOUNDED && kids.isNotEmpty()) {
            val sizes = resolve(maxW)
            cross = 0
            for (i in kids.indices) {
                val c = kids[i]
                if (sizes[i] != measuredW(c)) measureChild(c, sizes[i], maxH, ctx)
                cross = maxOf(cross, measuredH(c))
            }
        }
        return if (horizontal) size(main, cross) else size(cross, main)
    }

    /** The children's sizes along the main axis in [mainAvail] px: grow shares the free space, shrink gives it up. */
    private fun resolve(mainAvail: Int): IntArray {
        val n = kids.size
        if (mainSizes.size < n) mainSizes = IntArray(n)
        val sizes = mainSizes
        var sum = 0
        var grow = 0f
        var shrinkBase = 0
        for (i in 0 until n) {
            val c = kids[i]
            // A growing child starts from nothing (CSS `flex: 1`, basis 0): it takes its share of whatever is left.
            sizes[i] = if (c.grow > 0f) 0 else if (horizontal) measuredW(c) else measuredH(c)
            sum += sizes[i]
            grow += c.grow
            // Only a row gives up width; a column's children keep their heights and overflow.
            if (horizontal && c.shrink && c.grow <= 0f) shrinkBase += sizes[i]
        }
        var free = mainAvail - sum - gap * (n - 1)
        if (free > 0 && grow > 0f) {
            var given = 0
            var last = -1
            for (i in 0 until n) {
                val g = kids[i].grow
                if (g <= 0f) continue
                val add = (free * g / grow).toInt()
                sizes[i] += add
                given += add
                last = i
            }
            if (last >= 0) sizes[last] += free - given
            free = 0
        } else if (free < 0 && shrinkBase > 0) {
            // Shrinking children give up width in proportion to theirs; one that reaches its min content stops and the
            // rest take over its share (CSS flex-shrink with min-width: auto).
            var over = -free
            var pass = 0
            while (over > 0 && pass < n) {
                var base = 0L
                for (i in 0 until n) if (shrinks(kids[i]) && sizes[i] > minMain(kids[i])) base += sizes[i]
                if (base == 0L) break
                var taken = 0
                for (i in 0 until n) {
                    val c = kids[i]
                    val min = minMain(c)
                    if (!shrinks(c) || sizes[i] <= min) continue
                    val cut = ((over.toLong() * sizes[i] + base - 1) / base).toInt()
                    val next = maxOf(sizes[i] - cut, min)
                    taken += sizes[i] - next
                    sizes[i] = next
                }
                over -= taken
                pass++
            }
            free = 0
        }
        lastFree = free
        return sizes
    }

    private var lastFree = 0

    override fun layoutContent(ctx: LayoutContext) {
        val n = kids.size
        if (n == 0) return
        val mainAvail = if (horizontal) contentW else contentH
        val crossAvail = if (horizontal) contentH else contentW
        val sizes = resolve(mainAvail)
        val free = lastFree
        var pos: Int
        var between = gap
        if (free > 0) {
            pos = if (justify == Justify.CENTER) free / 2 else if (justify == Justify.END) free else 0
            if (justify == Justify.SPACE_BETWEEN && n > 1) between = gap + free / (n - 1)
        } else {
            pos = 0
        }
        for (i in 0 until n) {
            val c = kids[i]
            // A fixed size along the cross axis is never stretched (CSS: stretch applies to auto sizes only).
            val fixedCross = if (horizontal) c.height >= 0 else c.width >= 0
            val a = if (fixedCross && (c.alignSelf ?: align) == Align.STRETCH) Align.START else c.alignSelf ?: align
            val mainSize = sizes[i]
            // A child given another width than it measured at (grown, shrunk, stretched) measures again for its height.
            if (horizontal && mainSize != measuredW(c)) measureChild(c, mainSize, crossAvail, ctx)
            if (!horizontal && a == Align.STRETCH && crossAvail != measuredW(c)) measureChild(c, crossAvail, UNBOUNDED, ctx)
            val natural = if (horizontal) measuredH(c) else measuredW(c)
            // A child never gets narrower than its content can go (a button keeps its label), even when that overflows.
            val crossSize = if (horizontal) {
                if (a == Align.STRETCH) crossAvail else minOf(natural, crossAvail)
            } else {
                maxOf(if (a == Align.STRETCH) crossAvail else minOf(natural, crossAvail), c.minContent)
            }
            val crossPos = if (a == Align.CENTER) (crossAvail - crossSize) / 2 else if (a == Align.END) crossAvail - crossSize else 0
            if (horizontal) {
                placeChild(c, contentX + pos, contentY + crossPos, mainSize, crossSize, ctx)
            } else {
                placeChild(c, contentX + crossPos, contentY + pos, crossSize, mainSize, ctx)
            }
            pos += mainSize + between
        }
    }

    private fun shrinks(c: Node): Boolean = c.shrink && c.grow <= 0f

    private fun minMain(c: Node): Int = maxOf(c.minWidth, c.minContent)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var m = 0
        for (i in kids.indices) m = if (horizontal) m + kids[i].minContent else maxOf(m, kids[i].minContent)
        if (horizontal) m += gap * (kids.size - 1).coerceAtLeast(0)
        return m
    }
}

/** Children on top of each other in one box, each placed by [alignX]/[alignY] (stretch fills the box). */
public class Stack(
    /** Horizontal placement of each child. */
    public var alignX: Align = Align.STRETCH,
    /** Vertical placement of each child. */
    public var alignY: Align = Align.STRETCH,
) : Container() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = 0
        var h = 0
        for (i in kids.indices) {
            measureChild(kids[i], maxW, maxH, ctx)
            w = maxOf(w, measuredW(kids[i]))
            h = maxOf(h, measuredH(kids[i]))
        }
        return size(w, h)
    }

    override fun layoutContent(ctx: LayoutContext) {
        for (i in kids.indices) {
            val c = kids[i]
            val sx = alignX == Align.STRETCH && c.width < 0
            val sy = alignY == Align.STRETCH && c.height < 0
            if (sx && measuredW(c) != contentW) measureChild(c, contentW, contentH, ctx)
            val cw = maxOf(if (sx) contentW else minOf(measuredW(c), contentW), c.minContent)
            val ch = if (sy) contentH else minOf(measuredH(c), contentH)
            placeChild(c, contentX + offset(alignX, contentW - cw), contentY + offset(alignY, contentH - ch), cw, ch, ctx)
        }
    }

    private fun offset(a: Align, free: Int): Int = if (a == Align.CENTER) free / 2 else if (a == Align.END) free else 0

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var m = 0
        for (i in kids.indices) m = maxOf(m, kids[i].minContent)
        return m
    }
}

/**
 * A grid (CSS grid, row-major auto placement): [columns] and [rows] tracks, [colGap] and [rowGap] px between them; children span
 * [Node.colSpan] x [Node.rowSpan] cells and fill their area. Rows past [rows] are [Track.auto].
 */
public class Grid(
    /** Column tracks. */
    public val columns: List<Track>,
    /** Row tracks (more rows are auto). */
    public val rows: List<Track> = emptyList(),
    /** Px between columns. */
    public var colGap: Int = 0,
    /** Px between rows. */
    public var rowGap: Int = colGap,
) : Container() {
    private var cellCol = IntArray(0)
    private var cellRow = IntArray(0)
    private var colW = IntArray(0)
    private var rowH = IntArray(0)
    private var rowCount = 0

    private fun assignCells() {
        val n = kids.size
        if (cellCol.size < n) {
            cellCol = IntArray(n)
            cellRow = IntArray(n)
        }
        val cols = columns.size.coerceAtLeast(1)
        val taken = ArrayList<BooleanArray>()
        var r = 0
        var c = 0
        rowCount = 0
        for (i in 0 until n) {
            val span = kids[i].colSpan.coerceIn(1, cols)
            val rspan = kids[i].rowSpan.coerceAtLeast(1)
            while (true) {
                if (c + span > cols) { c = 0; r++ }
                var free = true
                for (rr in r until r + rspan) for (cc in c until c + span) if (row(taken, rr, cols)[cc]) free = false
                if (free) break
                c++
            }
            for (rr in r until r + rspan) for (cc in c until c + span) row(taken, rr, cols)[cc] = true
            cellCol[i] = c
            cellRow[i] = r
            rowCount = maxOf(rowCount, r + rspan)
            c += span
        }
    }

    private fun row(taken: ArrayList<BooleanArray>, r: Int, cols: Int): BooleanArray {
        while (taken.size <= r) taken.add(BooleanArray(cols))
        return taken[r]
    }

    private fun columnWidths(avail: Int, ctx: LayoutContext) {
        val cols = columns.size
        if (colW.size != cols) colW = IntArray(cols)
        var fixed = colGap * (cols - 1).coerceAtLeast(0)
        var fr = 0f
        for (i in 0 until cols) {
            val t = columns[i]
            colW[i] = if (t.px >= 0) t.px else 0
            if (t.px < 0 && t.fr <= 0f) {
                for (k in kids.indices) if (cellCol[k] == i && kids[k].colSpan == 1) {
                    measureChild(kids[k], UNBOUNDED, UNBOUNDED, ctx)
                    colW[i] = maxOf(colW[i], measuredW(kids[k]))
                }
            }
            fixed += colW[i]
            fr += t.fr
        }
        if (fr > 0f) {
            val free = (if (avail >= UNBOUNDED) 0 else avail - fixed).coerceAtLeast(0)
            // Round shared edges, not individual widths, so fractional tracks use every pixel.
            var weight = 0f
            var previous = 0
            for (i in 0 until cols) if (columns[i].fr > 0f) {
                weight += columns[i].fr
                val edge = (free * (weight / fr)).toInt()
                colW[i] = edge - previous
                previous = edge
            }
        }
    }

    private fun spanWidth(i: Int): Int {
        var w = colGap * (kids[i].colSpan - 1)
        val end = minOf(cellCol[i] + kids[i].colSpan, colW.size)
        for (c in cellCol[i] until end) w += colW[c]
        return w
    }

    private fun rowHeights(avail: Int, ctx: LayoutContext) {
        if (rowH.size != rowCount) rowH = IntArray(rowCount)
        var fixed = rowGap * (rowCount - 1).coerceAtLeast(0)
        var fr = 0f
        for (r in 0 until rowCount) {
            val t = if (r < rows.size) rows[r] else Track.auto
            rowH[r] = if (t.px >= 0) t.px else 0
            if (t.px < 0) {
                for (k in kids.indices) if (cellRow[k] == r && kids[k].rowSpan == 1) {
                    measureChild(kids[k], spanWidth(k), UNBOUNDED, ctx)
                    rowH[r] = maxOf(rowH[r], measuredH(kids[k]))
                }
            }
            fixed += rowH[r]
            if (t.fr > 0f) fr += t.fr
        }
        if (fr > 0f && avail < UNBOUNDED) {
            val free = (avail - fixed).coerceAtLeast(0)
            for (r in 0 until rowCount) {
                val t = if (r < rows.size) rows[r] else Track.auto
                if (t.fr > 0f) rowH[r] += (free * t.fr / fr).toInt()
            }
        }
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        assignCells()
        columnWidths(maxW, ctx)
        rowHeights(maxH, ctx)
        var w = colGap * (colW.size - 1).coerceAtLeast(0)
        for (c in colW) w += c
        var h = rowGap * (rowCount - 1).coerceAtLeast(0)
        for (r in 0 until rowCount) h += rowH[r]
        return size(w, h)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var w = colGap * (columns.size - 1).coerceAtLeast(0)
        for (i in columns.indices) {
            val t = columns[i]
            if (t.px >= 0) {
                w += t.px
            } else {
                var m = 0
                for (k in kids.indices) if (cellCol[k] == i && kids[k].colSpan == 1) m = maxOf(m, kids[k].minContent)
                w += m
            }
        }
        return w
    }

    override fun layoutContent(ctx: LayoutContext) {
        assignCells()
        columnWidths(contentW, ctx)
        rowHeights(contentH, ctx)
        for (i in kids.indices) {
            var x = contentX
            for (c in 0 until cellCol[i]) x += colW[c] + colGap
            var y = contentY
            for (r in 0 until cellRow[i]) y += rowH[r] + rowGap
            var h = rowGap * (kids[i].rowSpan - 1)
            val end = minOf(cellRow[i] + kids[i].rowSpan, rowCount)
            for (r in cellRow[i] until end) h += rowH[r]
            val w = spanWidth(i)
            measureChild(kids[i], w, h, ctx)
            placeChild(kids[i], x, y, w, h, ctx)
        }
    }
}

/** Empty space: grows by default (CSS `margin-left: auto`), or a fixed size. */
public class Spacer : Node()
