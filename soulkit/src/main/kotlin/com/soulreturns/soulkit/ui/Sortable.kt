package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens

/**
 * Items that the pointer reorders: [Sortable] wraps one layout container (a grid, a column) and its children are the
 * items. A press on an item that moves a few px becomes a drag (the item's own click is cancelled): the item follows
 * the pointer, the slot it would land in shows an accent ring, and on release [onMove] gets the old and new index.
 */
internal class Sortable(private val onMove: (from: Int, to: Int) -> Unit) : Container(), DragAdopter {
    override fun newState(): NodeState = SortState()

    override fun accepts(state: NodeState): Boolean = state is SortState

    private val sort: SortState get() = state as SortState

    private val items: List<Node> get() = kids.getOrNull(0)?.children ?: emptyList()

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val c = kids.getOrNull(0) ?: return size(0, 0)
        measureChild(c, maxW, maxH, ctx)
        return size(measuredW(c), measuredH(c))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = kids.getOrNull(0)?.minContent ?: 0

    override fun layoutContent(ctx: LayoutContext) {
        val c = kids.getOrNull(0) ?: return
        if (measuredW(c) != contentW) measureChild(c, contentW, contentH, ctx)
        placeChild(c, contentX, contentY, contentW, measuredH(c), ctx)
    }

    override fun adopt(from: Node, x: Float, y: Float): Boolean {
        val list = items
        if (list.size < 2) return false
        var n: Node? = from
        while (n != null && n.parent !== kids.getOrNull(0)) n = n.parent
        val index = if (n == null) -1 else list.indexOf(n)
        if (index < 0) return false
        val item = list[index]
        val st = sort
        st.from = index
        st.target = index
        st.grabX = x - item.x
        st.grabY = y - item.y
        st.px = x
        st.py = y
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val st = sort
        if (st.from < 0) return
        st.px = px
        st.py = py
        val at = SortMath.slotAt(items, px, py)
        if (at >= 0) st.target = at
    }

    override fun pointerUp(px: Float, py: Float) {
        val st = sort
        val from = st.from
        val to = st.target
        st.from = -1
        st.target = -1
        if (from >= 0 && to >= 0 && from != to) onMove(from, to)
    }

    override fun dynamic(now: Long): Boolean = sort.from >= 0

    override fun drawChildren(d: KitDraw) {
        val st = retained as? SortState
        val list = items
        val from = st?.from ?: -1
        if (st == null || from !in list.indices) {
            super.drawChildren(d)
            return
        }
        for (i in list.indices) if (i != from) d.drawNode(list[i])
        val target = list.getOrNull(st.target)
        if (target != null && st.target != from) {
            val o = RING_OFFSET
            d.panel(target.x - o, target.y - o, target.x + target.w + o, target.y + target.h + o, SoulPanel.outer(target.radius, o.toFloat()), 0, d.color(d.theme.accent, 0.8f), 2f)
        }
        val item = list[from]
        val dx = st.px - st.grabX - item.x
        val dy = st.py - st.grabY - item.y
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(dx, dy)
        d.shadow(item.x, item.y, item.x + item.w, item.y + item.h, item.radius, Tokens.Shadow.TILE_HOVER)
        d.drawNode(item)
        pose.popMatrix()
    }

    companion object {
        const val RING_OFFSET = 2
    }
}

/** A [Sortable]'s drag: the item taken, the slot under the pointer and where the item was grabbed. */
internal class SortState : NodeState() {
    var from = -1
    var target = -1
    var grabX = 0f
    var grabY = 0f
    var px = 0f
    var py = 0f
}

/** The slot math of [Sortable]. */
internal object SortMath {
    /** The index of the item whose box holds ([x], [y]), else the nearest one by center distance; -1 for no items. */
    fun slotAt(items: List<Node>, x: Float, y: Float): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in items.indices) {
            val n = items[i]
            if (n.contains(x, y)) return i
            val dx = x - (n.x + n.w / 2f)
            val dy = y - (n.y + n.h / 2f)
            val dist = dx * dx + dy * dy
            if (dist < bestD) {
                bestD = dist
                best = i
            }
        }
        return best
    }
}

/** [this] with the element at [from] moved to [to] (the others shift); unchanged when either index is out of range. */
public fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    val out = ArrayList(this)
    out.add(to, out.removeAt(from))
    return out
}

/**
 * Items the pointer reorders by dragging: [block] adds one layout container (a [grid], a [column]) whose children are
 * the items. A press that moves a few px picks an item up (its click is cancelled); it follows the pointer, the slot it
 * would land in shows an accent ring, and the drop calls [onMove] with the old and new index (apply it with [moved]).
 * Keyboard users need another way to reorder.
 */
public fun KitBuilder.sortable(onMove: (from: Int, to: Int) -> Unit, block: KitBuilder.() -> Unit): Container {
    val s = Sortable(onMove)
    KitBuilder(s.kids).block()
    return add(s)
}
