package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import kotlin.math.ceil
import kotlin.math.roundToInt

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
 * For a list with keyboard controls and move buttons use [sortableList].
 */
public fun KitBuilder.sortable(onMove: (from: Int, to: Int) -> Unit, block: KitBuilder.() -> Unit): Container {
    val s = Sortable(onMove)
    KitBuilder(s.kids).block()
    return add(s)
}

/**
 * A numbered list of [height] px rows. Each has a drag handle (Up/Down, Home/End), [content] and move buttons.
 * Give each item a stable, unique [key] so its handle keeps focus after [onMove] changes the order (see [moved]).
 * [itemLabel] names the controls independently of the visible content.
 */
public fun <T : Any> KitBuilder.sortableList(
    items: List<T>,
    label: String,
    height: Int = 40,
    key: (T) -> Any = { it },
    itemLabel: (T) -> String = { it.toString() },
    onMove: (from: Int, to: Int) -> Unit,
    content: KitBuilder.(T) -> Unit,
): Container {
    require(height >= MOVE_SIZE) { "A sortable row must fit its move buttons" }
    val list = OrderList(height, onMove).label(label)
    return add(list) {
        for ((i, item) in items.withIndex()) {
            val name = itemLabel(item)
            val entry = OrderRow(list, i, name).fixedHeight(height).pad(0, 0, 6, 0).key(key(item))
            add(entry) {
                add(entry.grip).sized(MOVE_SIZE, height)
                add(entry.position)
                row(gap = 8) { content(item) }.grow()
                iconButton(KitIcons["arrow_up"], "Move $name up") { list.move(entry, i - 1) }
                    .sized(MOVE_SIZE, MOVE_SIZE).enabled(i > 0)
                iconButton(KitIcons["arrow_down"], "Move $name down") { list.move(entry, i + 1) }
                    .sized(MOVE_SIZE, MOVE_SIZE).enabled(i < items.lastIndex)
            }
        }
    }
}

private const val MOVE_SIZE = 28

private class OrderList(height: Int, private val onMove: (Int, Int) -> Unit) : Flex(false, 4), FrameSync {
    private val stride = height + gap
    var held: OrderRow? = null
        private set
    private var grabY = 0f
    private var target = -1
    private var justBuilt = true

    private fun entry(i: Int) = kids[i] as OrderRow

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val drag = held
        if (drag != null && (tree.focused !== drag.grip || !enabled)) cancel()
        if (justBuilt) {
            justBuilt = false
            // A keyed rebuild restores the grip by path, but the scroll must reveal its new position.
            val grip = tree.focused as? OrderGrip
            if (tree.focusVisible && grip?.row?.list === this) tree.setFocus(grip, true)
        }
    }

    fun move(row: OrderRow, to: Int) {
        if (to == row.index || to !in kids.indices || !enabled) return
        tree?.let { if (it.focused !== row.grip) it.setFocus(row.grip, it.focusVisible) }
        onMove(row.index, to)
    }

    fun start(row: OrderRow, py: Float) {
        held = row
        target = row.index
        grabY = py - row.y
        row.lift.snap(0f)
        row.drawVersion++
    }

    fun drag(py: Float) {
        val row = held ?: return
        val dy = py - grabY - row.y
        row.lift.snap(-dy)
        preview((row.index + dy / stride).roundToInt().coerceIn(kids.indices))
    }

    private fun preview(next: Int) {
        if (target == next) return
        val from = held?.index ?: return
        val now = Motion.now()
        for (i in minOf(target, next)..maxOf(target, next)) {
            if (i == from) continue
            val slot = when {
                i > from && i <= next -> i - 1
                i < from && i >= next -> i + 1
                else -> i
            }
            val row = entry(i)
            row.position.show(entry(slot).number)
            row.lift.to(((i - slot) * stride).toFloat(), Tokens.Motion.PRESS, now = now)
        }
        entry(from).position.show(entry(next).number)
        target = next
    }

    fun drop(px: Float, py: Float) {
        val row = held ?: return
        val last = kids.last()
        if (!row.grip.state.focused || !contains(px, py) || py >= last.y + last.h) return cancel()
        drag(py)
        val to = target
        cancel()
        move(row, to)
    }

    fun cancel() {
        val row = held ?: return
        preview(row.index)
        row.lift.to(0f, Tokens.Motion.PRESS)
        row.drawVersion++
        held = null
    }

    override fun drawChildren(d: KitDraw) {
        val row = held ?: return super.drawChildren(d)
        val slot = entry(target)
        d.panel(slot.x, slot.y, slot.x + slot.w, slot.y + slot.h, slot.radius, 0, d.theme.accent, 2f)
        for (i in kids.indices) if (kids[i] !== row) d.drawNode(kids[i])
        d.drawNode(row)
    }
}

private class OrderRow(val list: OrderList, val index: Int, name: String) : Flex(true, 4) {
    val number = (index + 1).toString()
    val position = OrderPosition(number)
    val grip = OrderGrip(this, name)
    val lift = Tween(0f)
    val held get() = list.held === this

    override fun lift(now: Long): Float = lift.value(now)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        if (held) d.shadow(x, y, x + w, y + h, radius, Tokens.Shadow.TILE_HOVER)
        d.panel(x, y, x + w, y + h, radius, if (held) t.surfacePopup else t.surfaceTile, if (held) t.accentLight else t.borderTile)
    }
}

private class OrderPosition(private var number: String) : Node() {
    fun show(value: String) {
        if (number == value) return
        number = value
        drawVersion++
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(maxOf(12, ceil(ctx.textWidth(number, Tokens.Type.DETAIL)).toInt()), lineHeightOf(Tokens.Type.DETAIL))

    override fun drawSelf(d: KitDraw) {
        d.text(number, x.toFloat(), y.toFloat(), Tokens.Type.DETAIL, d.theme.textSecondary)
    }
}

private class OrderGrip(val row: OrderRow, name: String) : Node() {
    init {
        label = "Reorder $name"
        tooltip = "Drag or use Up and Down"
    }

    override val hoverable: Boolean get() = true
    override val focusable: Boolean get() = enabled && row.list.enabled
    override val pressable: Boolean get() = focusable
    override val capturesKeys: Boolean get() = row.held
    override val radius: Float get() = Tokens.Radius.ROW

    override fun narration(): String = "$label, position ${row.number} of ${row.list.children.size}, $tooltip"

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        row.list.start(row, py)
        return true
    }

    override fun pointerDrag(px: Float, py: Float) = row.list.drag(py)
    override fun pointerUp(px: Float, py: Float) = row.list.drop(px, py)

    override fun key(key: Int, modifiers: Int): Boolean {
        val list = row.list
        if (key == Keys.ESCAPE && row.held) {
            list.cancel()
            return true
        }
        val to = when (key) {
            Keys.UP -> row.index - 1
            Keys.DOWN -> row.index + 1
            Keys.HOME -> 0
            Keys.END -> list.children.lastIndex
            else -> return false
        }
        list.cancel()
        tree?.let { if (!it.focusVisible) it.setFocus(this, true) }
        list.move(row, to)
        return true
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hover = state.hover.value(d.now)
        d.panel(x, y, x + w, y + h, radius, Lerp.color(0, t.surfaceControl, hover))
        val color = Lerp.color(t.textSecondary, t.accentLight, state.press.value(d.now))
        val left = x + w / 2 - 4
        val top = y + h / 2 - 6
        for (i in 0..1) for (j in 0..2) {
            val dx = left + i * 5
            val dy = top + j * 5
            d.panel(dx, dy, dx + 3, dy + 3, SoulPanel.PILL, color)
        }
    }
}
