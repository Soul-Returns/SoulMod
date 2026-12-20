package com.soulreturns.soulkit.ui

/**
 * Children in a row that wraps (CSS `flex-wrap: wrap`): each child keeps its measured size and goes to the next line
 * when it no longer fits, [gap] px apart within a line and [rowGap] px between lines; a line's children are [align]ed
 * across it. Its narrowest width is its widest child.
 */
public class FlowRow(
    /** Px between children in a line. */
    public var gap: Int = 6,
    /** Px between lines. */
    public var rowGap: Int = gap,
    /** Placement of children across their line. */
    public var align: Align = Align.CENTER,
) : Container() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        for (i in kids.indices) measureChild(kids[i], maxW, maxH, ctx)
        return flow(maxW, false, ctx)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var m = 0
        for (i in kids.indices) m = maxOf(m, kids[i].minContent)
        return m
    }

    override fun layoutContent(ctx: LayoutContext) {
        for (i in kids.indices) if (measuredW(kids[i]) > contentW) measureChild(kids[i], contentW, contentH, ctx)
        flow(contentW, true, ctx)
    }

    /** Lines the children up within [maxW]; places them when [place] is set. Returns the packed size. */
    private fun flow(maxW: Int, place: Boolean, ctx: LayoutContext): Long {
        var widest = 0
        var top = 0
        var i = 0
        val n = kids.size
        while (i < n) {
            // One line: as many children as fit (at least one).
            var end = i
            var lineW = 0
            var lineH = 0
            while (end < n) {
                val cw = lineWidth(kids[end], maxW)
                val next = if (end == i) cw else lineW + gap + cw
                if (end > i && next > maxW) break
                lineW = next
                lineH = maxOf(lineH, measuredH(kids[end]))
                end++
            }
            if (place) {
                var x = contentX
                for (k in i until end) {
                    val c = kids[k]
                    val cw = lineWidth(c, maxW)
                    val ch = if (align == Align.STRETCH) lineH else measuredH(c)
                    val dy = if (align == Align.CENTER) (lineH - ch) / 2 else if (align == Align.END) lineH - ch else 0
                    placeChild(c, x, contentY + top + dy, cw, ch, ctx)
                    x += cw + gap
                }
            }
            widest = maxOf(widest, lineW)
            top += lineH
            i = end
            if (i < n) top += rowGap
        }
        return size(widest, top)
    }

    private fun lineWidth(child: Node, maxW: Int): Int = minOf(measuredW(child), maxW).coerceAtLeast(child.minContent)
}

/** A row of children that wraps to more lines when it runs out of width (chips, checkboxes). */
public fun KitBuilder.flow(gap: Int = 6, rowGap: Int = gap, align: Align = Align.CENTER, block: KitBuilder.() -> Unit): FlowRow {
    val f = FlowRow(gap, rowGap, align)
    KitBuilder(f.kids).block()
    return add(f)
}
