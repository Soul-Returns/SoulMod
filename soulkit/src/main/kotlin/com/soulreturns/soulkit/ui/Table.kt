package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * A [Table] column: its header [title], its [width] ([Track.px] fixed, or [Track.fr] a share of what fixed columns
 * leave), the [minWidth] a share never goes below, how cells [align] ([Align.START], [Align.CENTER], [Align.END]), and
 * whether a click on its header sorts by it ([sortable]).
 */
public class TableColumn(
    /** Header text. */
    public val title: String,
    /** Width: [Track.px] or [Track.fr] ([Track.auto] counts as `fr(1)`). */
    public val width: Track = Track.fr(),
    /** Smallest width in px. */
    public val minWidth: Int = 40,
    /** Cell alignment across the column. */
    public val align: Align = Align.START,
    /** Whether the header sorts by this column. */
    public val sortable: Boolean = false,
)

/** How a [Table] is sorted: by [column] (index), [ascending] or not. The caller sorts its data; the table shows it. */
public data class TableSort(
    /** Column index. */
    public val column: Int,
    /** Ascending (a caret up) or descending (down). */
    public val ascending: Boolean,
) {
    /** The sort a click on [column]'s header asks for: the other direction on the sorted column, else ascending. */
    public fun clicked(column: Int): TableSort = if (column == this.column) TableSort(column, !ascending) else TableSort(column, true)
}

/** Column width math of [Table], separate for tests. */
internal object TableMath {
    /**
     * Widths of [columns] in [avail] px into [out]: fixed columns take their px (at least their min), flexible ones share
     * the rest by weight; a share below its column's min is raised to the min and the others share what is left. When
     * the mins do not fit, columns stay at their mins and the table scrolls sideways.
     */
    fun widths(columns: List<TableColumn>, avail: Int, out: IntArray) {
        val n = columns.size
        var remaining = avail
        var frSum = 0f
        val frozen = BooleanArray(n)
        for (i in 0 until n) {
            val c = columns[i]
            if (c.width.px >= 0) {
                out[i] = maxOf(c.width.px, c.minWidth)
                remaining -= out[i]
                frozen[i] = true
            } else {
                frSum += weight(c)
            }
        }
        var changed = true
        while (changed && frSum > 0f) {
            changed = false
            for (i in 0 until n) {
                if (frozen[i]) continue
                val c = columns[i]
                val share = remaining * weight(c) / frSum
                if (share < c.minWidth) {
                    out[i] = c.minWidth
                    remaining -= c.minWidth
                    frSum -= weight(c)
                    frozen[i] = true
                    changed = true
                }
            }
        }
        var last = -1
        var given = 0
        for (i in 0 until n) {
            if (frozen[i]) continue
            out[i] = (remaining * weight(columns[i]) / frSum).toInt()
            given += out[i]
            last = i
        }
        if (last >= 0) out[last] = maxOf(columns[last].minWidth, out[last] + remaining - given)
    }

    /** Sum of [widths]. */
    fun total(widths: IntArray): Int {
        var s = 0
        for (w in widths) s += w
        return s
    }

    /** The farthest sideways scroll: how far the columns ([total] px) overhang a [view] px wide view (0 when they fit). */
    fun maxScroll(total: Int, view: Int): Int = (total - view).coerceAtLeast(0)

    /** The position after the wheel turned by [dx] notches of [step] px (positive: toward the left edge), kept in 0..[max]. */
    fun wheel(pos: Int, dx: Float, step: Int, max: Int): Int = (pos - (dx * step).roundToInt()).coerceIn(0, max)

    /**
     * The position that shows the column spanning [left]..[right] (px from the first column's left edge): unchanged when
     * it is in view already, else moved the least. A sticky first column ([stickyW] px, 0 for none) hides the first
     * [stickyW] px of the view; the sticky column itself is always in view.
     */
    fun reveal(pos: Int, view: Int, stickyW: Int, left: Int, right: Int, max: Int): Int {
        if (left < stickyW) return pos
        val next = if (left < pos + stickyW) left - stickyW else if (right > pos + view) right - view else pos
        return next.coerceIn(0, max)
    }

    /** Length of the scrollbar thumb on a [track] px track for a [view] of [total] px (at least [MIN_THUMB], at most the track). */
    fun thumbLength(track: Int, view: Int, total: Int): Int = maxOf(MIN_THUMB, (track.toLong() * view / maxOf(1, total)).toInt()).coerceAtMost(track.coerceAtLeast(0))

    /** Offset of the thumb along the track at position [pos] of [max]. */
    fun thumbOffset(track: Int, thumb: Int, pos: Int, max: Int): Float = (track - thumb).coerceAtLeast(0) * pos.toFloat() / maxOf(1, max)

    /** The position whose thumb starts [local] px along the track. */
    fun positionAt(local: Float, track: Int, thumb: Int, max: Int): Int = (local / (track - thumb).coerceAtLeast(1) * max).roundToInt().coerceIn(0, max)

    const val MIN_THUMB = 20

    private fun weight(c: TableColumn): Float = if (c.width.fr > 0f) c.width.fr else 1f
}

/** What header and rows of one [Table] share: the columns and their current widths. */
internal class TableSpec(val columns: List<TableColumn>, val stickyFirst: Boolean = false) {
    val widths = IntArray(columns.size)

    /** Px of columns shown at once (the table's width less the scrollbar gutter), all columns' px, farthest scroll, current scroll. */
    var view = 0
    var total = 0
    var max = 0
    var scrollX = 0

    /** Moves the table's sideways scroll by px; set by the [Table]. */
    var scrollBy: ((Int) -> Unit)? = null

    /** Whether the columns are wider than the table. */
    val overflow: Boolean get() = max > 0

    /** A frozen column must leave a usable strip to read the other columns. */
    val sticky: Boolean get() = stickyFirst && max > 0 && columns.size > 1 && view - widths[0] >= Table.KEY_STEP

    fun left(c: Int): Int {
        var x = 0
        for (i in 0 until c) x += widths[i]
        return x
    }

    /** Left edge of column [c] for a header or row whose content starts at [base]: scrolled, except a sticky first column. */
    fun cellX(base: Int, c: Int): Int = if (c == 0 && sticky) base else base + left(c) - scrollX
}

/**
 * A table on a [VirtualList]: a sticky header row over [count] rows, only the rows in view built. Columns have fixed or
 * flexible widths with minimums ([TableColumn]); cells align per column and text in them ends in an ellipsis. Sortable
 * columns show paired chevrons, or one pointing in the current direction. Click, Enter or Space reports the new
 * [TableSort] through `onSort`; the caller sorts its data and passes it back. With a row action, Tab enters at the
 * selected row and arrows, Page Up/Down, Home and End move focus independently of selection. Click, Enter or Space
 * activates the row. Filtering away a focused row returns focus to the selection, a nearby row or the empty action.
 *
 * Columns wider than the table in sum (fixed widths, or minimums that do not fit) keep their widths and the table
 * scrolls sideways, header and rows together: Shift+wheel (or a sideways wheel), the thin scrollbar under the rows
 * (thumb drag, click on the track pages), Left/Right on a focused row, and focus moving to a header cell. The position
 * survives rebuilds. With `stickyFirst` the first column stays at the left while the others slide under it, unless
 * that would leave less than 64 px for the remaining columns.
 */
public class Table internal constructor(
    internal val spec: TableSpec,
) : Flex(false), FrameSync {
    /** The rows. */
    public lateinit var list: VirtualList
        internal set

    internal lateinit var header: TableHeader

    /**
     * Optional ARGB wash by row index, or null for an ordinary row. Set at build time; evaluated as rows mount.
     * The selection replaces the wash, while hover and press feedback remain visible over it.
     */
    public var rowTint: ((Int) -> Int?)? = null

    private var reserved = 0
    private var revealed: Node? = null
    private val ts: TableState get() = state as TableState

    init {
        spec.scrollBy = { setScroll(ts.pos + it) }
    }

    override fun newState(): NodeState = TableState()

    override fun accepts(state: NodeState): Boolean = state is TableState

    /** The sideways scroll position in px (0 when the columns fit). */
    internal val scrollX: Int get() = (retained as? TableState)?.pos ?: 0

    override fun layoutContent(ctx: LayoutContext) {
        val view = (contentW - GUTTER).coerceAtLeast(0)
        TableMath.widths(spec.columns, view, spec.widths)
        val total = TableMath.total(spec.widths)
        val max = TableMath.maxScroll(total, view)
        val s = ts
        s.pos = s.pos.coerceIn(0, max)
        if (spec.view != view) revealed = null
        spec.view = view
        spec.total = total
        spec.max = max
        spec.scrollX = s.pos
        // Room for the horizontal scrollbar under the rows, only while there is something to scroll.
        val want = if (max > 0) HBAR else 0
        if (want != reserved) {
            padding = Insets(padding.left, padding.top, padding.right, padding.bottom - reserved + want)
            reserved = want
        }
        super.layoutContent(ctx)
    }

    internal fun setScroll(p: Int) {
        val s = ts
        val next = p.coerceIn(0, spec.max)
        if (next == s.pos) return
        s.pos = next
        spec.scrollX = next
        drawVersion++
        tree?.requestLayout()
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        if (spec.max <= 0 || dx == 0f) return false
        val before = ts.pos
        setScroll(TableMath.wheel(before, dx, STEP, spec.max))
        return ts.pos != before
    }

    private val trackLeft: Int get() = contentX + INSET

    private val track: Int get() = (spec.view - INSET * 2).coerceAtLeast(0)

    override fun wantsPress(px: Float, py: Float): Boolean = spec.max > 0 && py >= y + h - HBAR

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val s = ts
        val thumb = TableMath.thumbLength(track, spec.view, spec.total)
        val at = TableMath.thumbOffset(track, thumb, s.pos, spec.max)
        val local = px - trackLeft
        if (local >= at && local <= at + thumb) {
            s.grab = local - at
            s.dragging = true
            return true
        }
        setScroll(s.pos + (Math.signum(local - (at + thumb / 2f)) * spec.view * PAGE).toInt())
        return false
    }

    override fun pointerDrag(px: Float, py: Float) {
        val s = ts
        if (!s.dragging) return
        val thumb = TableMath.thumbLength(track, spec.view, spec.total)
        setScroll(TableMath.positionAt(px - trackLeft - s.grab, track, thumb, spec.max))
    }

    override fun pointerUp(px: Float, py: Float) {
        ts.dragging = false
    }

    override fun dynamic(now: Long): Boolean = ts.dragging

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        if (!spec.overflow) return
        val focus = if (tree.focusVisible) tree.focused else null
        if (focus === revealed) return
        revealed = focus
        var cell = focus ?: return
        while (cell.parent !== header && cell.parent !is TableRow) cell = cell.parent ?: return
        val owner = cell.parent ?: return
        if (owner !== header && owner.parent?.parent !== list) return
        val i = owner.children.indexOf(cell)
        if (i < 0 || spec.sticky && i == 0) return
        val left = spec.left(i)
        val frozen = if (spec.sticky) spec.widths[0] else 0
        val width = spec.widths[i]
        val next = if (width <= spec.view - frozen) {
            TableMath.reveal(scrollX, spec.view, frozen, left, left + width, spec.max)
        } else if (owner !== header) {
            val start = focus.x - contentX + scrollX
            TableMath.reveal(scrollX, spec.view, frozen, start, start + focus.w, spec.max)
        } else {
            when (spec.columns[i].align) {
                Align.END -> left + width - spec.view
                Align.CENTER -> left + (width - spec.view - frozen) / 2
                else -> left - frozen
            }
        }
        setScroll(next)
    }

    override fun drawOver(d: KitDraw) {
        if (spec.max <= 0) return
        val s = ts
        val thumb = TableMath.thumbLength(track, spec.view, spec.total)
        val at = TableMath.thumbOffset(track, thumb, s.pos, spec.max).toInt()
        val bottom = y + h - BAR_BOTTOM
        val top = bottom - THICK
        val x0 = trackLeft
        val over = d.hasPointer && d.pointerY >= y + h - HBAR && d.pointerY < y + h && d.pointerX >= x0 && d.pointerX < x0 + track
        val color = if (s.dragging) d.theme.accent else if (over) THUMB_HOVER else THUMB
        d.panel(x0, top, x0 + track, bottom, SoulPanel.PILL, TRACK)
        d.panel(x0 + at, top, x0 + at + thumb, bottom, SoulPanel.PILL, color)
    }

    internal companion object {
        /** Px kept at the right of header and rows for the scrollbar. */
        const val GUTTER = 10
        const val CELL_PAD = 8

        /** Px kept under the rows for the horizontal scrollbar. */
        const val HBAR = 10
        const val BAR_BOTTOM = 3
        const val THICK = 3
        const val INSET = 2
        const val PAGE = 0.9f

        /** Px one wheel notch moves sideways. */
        const val STEP = 48

        /** Px one Left/Right press on a row moves. */
        const val KEY_STEP = 64
        const val TRACK = 0xFF2A2A2A.toInt()
        const val THUMB = 0xFF555555.toInt()
        const val THUMB_HOVER = 0xFF777777.toInt()
    }
}

/** What a [Table] keeps across rebuilds: the sideways scroll position and a scrollbar drag. */
internal class TableState : NodeState() {
    var pos = 0
    var dragging = false
    var grab = 0f

    override fun running(now: Long): Boolean = super.running(now) || dragging
}

/** Draws a header's or row's cells through the table's view: scrolled cells clipped to it, a sticky first column on top. */
private fun drawColumns(n: Node, d: KitDraw, spec: TableSpec, a: ClipCache, b: ClipCache) {
    val outer = d.scissor
    val left = n.contentX
    val sticky = spec.sticky
    val w0 = if (sticky) minOf(spec.widths[0], spec.view) else 0
    val scrolled = a.clip(d, left + w0, n.y, (spec.view - w0).coerceAtLeast(0), n.h, outer)
    val kids = n.children
    if (scrolled != null) {
        d.scissor = scrolled
        for (i in (if (sticky) 1 else 0) until kids.size) d.drawNode(kids[i])
    }
    val first = if (sticky) b.clip(d, left, n.y, w0, n.h, outer) else null
    if (first != null) {
        d.scissor = first
        d.drawNode(kids[0])
    }
    d.scissor = outer
}

/** The hairline at the right of a sticky first column while the others slide under it. */
private fun drawStickyEdge(n: Node, d: KitDraw, spec: TableSpec) {
    if (!spec.sticky || spec.scrollX <= 0) return
    val x1 = n.contentX + minOf(spec.widths[0], spec.view)
    d.panel(x1 - 1, n.y, x1, n.y + n.h, 0f, d.theme.borderControl)
}

// The usual outset ring is clipped off at the viewport edges.
private fun Node.insetFocus(d: KitDraw, right: Int) {
    if (!state.focused || right <= x) return
    val level = state.focus.value(d.now)
    if (level > 0.01f) SoulPanel.draw(d.g, x, y, right, y + h, radius, 0, d.color(d.theme.accentLight, level), 2f, d.scissor)
}

/** The header row of a [Table]. */
internal class TableHeader(private val spec: TableSpec) : Container() {
    init {
        height = HEIGHT
        padding = Insets(0, 0, Table.GUTTER, 0)
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, HEIGHT)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        for (i in kids.indices) placeChild(kids[i], spec.cellX(contentX, i), contentY, spec.widths[i], contentH, ctx)
    }

    override val clips: Boolean get() = spec.overflow

    private val clipA = ClipCache()
    private val clipB = ClipCache()

    override fun drawChildren(d: KitDraw) {
        if (spec.overflow) drawColumns(this, d, spec, clipA, clipB) else super.drawChildren(d)
    }

    override fun drawOver(d: KitDraw) = drawStickyEdge(this, d, spec)

    override fun drawSelf(d: KitDraw) {
        if (contentW > 0) d.panel(contentX, y, contentX + contentW, y + h, Tokens.Radius.ROW, d.theme.surfacePopup)
    }

    companion object {
        const val HEIGHT = 28
    }
}

/** One header cell: the title in small caps, a caret on the sorted column, a click to sort on sortable ones. */
internal class HeaderCell(
    private val column: TableColumn,
    /** -1 not sorted, 0 descending, 1 ascending. */
    private val sorted: Int,
    private val spec: TableSpec,
    private val index: Int,
) : Node() {
    private val shown = column.title.uppercase(Locale.ROOT)
    private val caret = KitIcons["right"]

    init {
        label = column.title
    }

    override fun newState(): NodeState = HeaderCellState(sorted)

    override fun accepts(state: NodeState): Boolean = state is HeaderCellState

    override val radius: Float get() = Tokens.Radius.ROW

    override val drawsFocusRing: Boolean get() = false

    override val hoverable: Boolean get() = onClick != null

    override fun drawOver(d: KitDraw) = insetFocus(d, x + w)

    override fun key(key: Int, modifiers: Int): Boolean {
        val header = parent as? TableHeader ?: return false
        if (key == Keys.DOWN) {
            val list = (header.parent as Table).list
            return list.focusRow(list.focusEntry.coerceAtLeast(0))
        }
        val step = when (key) {
            Keys.LEFT, Keys.END -> -1
            Keys.RIGHT, Keys.HOME -> 1
            else -> return false
        }
        var i = when (key) {
            Keys.HOME -> 0
            Keys.END -> header.kids.lastIndex
            else -> index + step
        }
        while (i in header.kids.indices) {
            val cell = header.kids[i]
            if (cell.focusable && cell.forced == null) {
                tree?.setFocus(cell, true)
                break
            }
            i += step
        }
        return true
    }

    override fun contains(px: Float, py: Float): Boolean {
        if (!super.contains(px, py)) return false
        val p = parent ?: return true
        val left = p.contentX + if (spec.sticky && index > 0) minOf(spec.widths[0], spec.view) else 0
        val right = p.contentX + if (spec.sticky && index == 0) minOf(spec.widths[0], spec.view) else spec.view
        return px >= left && px < right
    }

    private var fit = shown
    private var textX = 0
    private var caretX = 0f

    override fun layoutContent(ctx: LayoutContext) {
        val indicator = sorted >= 0 || onClick != null
        val slot = if (indicator) CARET_GAP + CARET else 0
        val inner = (w - Table.CELL_PAD * 2).coerceAtLeast(0)
        fit = fittedLine(shown, inner - slot, STYLE, ctx)
        val textW = ceil(ctx.textWidth(fit, STYLE)).toInt()
        val free = (inner - slot - textW).coerceAtLeast(0)
        textX = x + Table.CELL_PAD + when (column.align) {
            Align.END -> free
            Align.CENTER -> free / 2
            else -> 0
        }
        caretX = if (inner < slot) x + w / 2f else textX + textW + CARET_GAP + CARET / 2f
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val st = state as HeaderCellState
        val hover = st.hover.value(d.now)
        val press = st.press.value(d.now)
        if (hover > 0f || press > 0f) {
            val fill = Lerp.color(t.surfaceControl, t.surfaceControlHover, press)
            SoulPanel.draw(d.g, x, y, x + w, y + h, radius, d.color(fill, maxOf(hover, press)), scissor = d.scissor)
        }
        val color = if (sorted >= 0) t.accentLight else t.textSecondary
        if (fit.isNotEmpty()) d.text(fit, textX.toFloat(), y + (h - lineHeightOf(STYLE)) / 2f, STYLE, color)
        if (w < CARET) return
        val cy = y + h / 2f
        if (sorted >= 0) {
            val target = if (sorted == 1) 0f else 1f
            if (st.sorted < 0) st.turn.snap(target) else st.turn.to(target, Tokens.Motion.QUICK, now = d.now)
            caret(d, cy, -90f + 180f * st.turn.value(d.now), color)
        } else if (onClick != null) {
            caret(d, cy - 2.5f, -90f, t.textDim)
            caret(d, cy + 2.5f, 90f, t.textDim)
        }
        st.sorted = sorted
    }

    private fun caret(d: KitDraw, cy: Float, angle: Float, color: Int) {
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(caretX, cy)
        pose.rotate(Math.toRadians(angle.toDouble()).toFloat())
        d.icon(caret, -CARET / 2f, -CARET / 2f, CARET.toFloat(), color, stroke = 2.5f)
        pose.popMatrix()
    }

    override fun narration(): String {
        val s = StringBuilder(column.title).append(", column")
        if (sorted == 1) s.append(", sorted ascending") else if (sorted == 0) s.append(", sorted descending") else if (onClick != null) s.append(", sortable")
        return s.toString()
    }

    private companion object {
        val STYLE = Tokens.Type.CAPTION
        const val CARET = 11
        const val CARET_GAP = 4
    }
}

/** A [HeaderCell]'s caret turn: 0 up (ascending) .. 1 down. */
internal class HeaderCellState(var sorted: Int) : NodeState() {
    val turn = Tween(if (sorted == 1) 0f else 1f)

    override fun running(now: Long): Boolean = super.running(now) || turn.running(now)
}

/** One row of a [Table]: a cell per column at the header's widths, hover wash, selection, an optional action. */
internal class TableRow(
    private val spec: TableSpec,
    private val rowHeight: Int,
    private val selected: Boolean,
    val tint: Int?,
) : Container() {
    init {
        padding = Insets(0, 0, Table.GUTTER, 0)
    }

    override val hoverable: Boolean get() = true

    override val radius: Float get() = Tokens.Radius.ROW

    override val drawsFocusRing: Boolean get() = false

    override fun contains(px: Float, py: Float): Boolean = px < contentX + contentW && super.contains(px, py)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var h = rowHeight
        for (i in kids.indices) {
            measureChild(kids[i], (spec.widths[i] - Table.CELL_PAD * 2).coerceAtLeast(0), UNBOUNDED, ctx)
            h = maxOf(h, measuredH(kids[i]))
        }
        return size(0, h)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        for (i in kids.indices) {
            val cw = (spec.widths[i] - Table.CELL_PAD * 2).coerceAtLeast(0)
            measureChild(kids[i], cw, contentH, ctx)
            placeChild(kids[i], spec.cellX(contentX, i) + Table.CELL_PAD, contentY, cw, contentH, ctx)
        }
    }

    override val clips: Boolean get() = spec.overflow

    private val clipA = ClipCache()
    private val clipB = ClipCache()

    override fun drawChildren(d: KitDraw) {
        if (spec.overflow) drawColumns(this, d, spec, clipA, clipB) else super.drawChildren(d)
    }

    override fun drawOver(d: KitDraw) {
        drawStickyEdge(this, d, spec)
        val right = contentX + contentW
        if (selected && right > x) {
            SoulPanel.slice(d.g, x, y, right, y + h, radius, x, y, minOf(x + 3, right), y + h, d.color(d.theme.accent), d.scissor)
        }
        insetFocus(d, right)
    }

    override fun drawSelf(d: KitDraw) {
        if (contentW <= 0) return
        if (tint != null && h > 2) {
            SoulPanel.draw(d.g, x, y + 1, contentX + contentW, y + h - 1, radius, d.color(tint, 0.09f), scissor = d.scissor)
        }
        val t = d.theme
        val hover = state.hover.value(d.now)
        val press = state.press.value(d.now)
        val fill = when {
            selected -> d.color(t.accent, 0.16f + 0.06f * hover + 0.06f * press)
            hover > 0f || press > 0f -> d.color(Lerp.color(t.surfaceRowHover, t.surfaceControlHover, press), maxOf(hover, press))
            else -> return
        }
        SoulPanel.draw(d.g, x, y, contentX + contentW, y + h, radius, fill, scissor = d.scissor)
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.LEFT || key == Keys.RIGHT) {
            if (spec.overflow) spec.scrollBy?.invoke(if (key == Keys.LEFT) -Table.KEY_STEP else Table.KEY_STEP)
            return true
        }
        return VirtualList.handleKey(this, key)
    }

    override fun narration(): String {
        val s = StringBuilder()
        collect(this, s)
        if (selected) s.append(", selected")
        return s.toString()
    }

    private fun collect(n: Node, s: StringBuilder) {
        if (n is TextNode) {
            if (s.isNotEmpty()) s.append(", ")
            s.append(n.text)
        }
        for (c in n.children) collect(c, s)
    }
}

/**
 * A table (see [Table]) of [count] rows in [columns]; [cell] declares the cell of a row and column (text in it ends in
 * an ellipsis when narrow). [sort] is the current sort and [onSort] hears a header click with the new one (null:
 * headers do not sort). [selected] marks a row, [onRowClick] makes rows clickable. [stickyFirst] keeps the first column
 * in place while a table wider than its box scrolls sideways. [empty] is centered below the headers when there are
 * no rows. Use a stable [key] to keep focus with the same item on sort or filter. Give the table a height.
 */
public fun KitBuilder.table(
    columns: List<TableColumn>,
    count: Int,
    key: (Int) -> Any = { it },
    sort: TableSort? = null,
    onSort: ((TableSort) -> Unit)? = null,
    rowHeight: Int = 26,
    selected: Int = -1,
    onRowClick: ((Int) -> Unit)? = null,
    stickyFirst: Boolean = false,
    empty: (KitBuilder.() -> Unit)? = null,
    cell: KitBuilder.(row: Int, column: Int) -> Unit,
): Table {
    val spec = TableSpec(columns, stickyFirst)
    val table = Table(spec)
    val header = TableHeader(spec)
    table.header = header
    for ((i, c) in columns.withIndex()) {
        val sorted = if (sort != null && sort.column == i) (if (sort.ascending) 1 else 0) else -1
        val hc = HeaderCell(c, sorted, spec, i)
        if (c.sortable && onSort != null) hc.onClick = { onSort(sort?.clicked(i) ?: TableSort(i, true)) }
        header.kids.add(hc)
    }
    table.kids.add(header)
    val list = VirtualList(count, rowHeight, key) { i ->
        val r = TableRow(spec, rowHeight, i == selected, if (i == selected) null else table.rowTint?.invoke(i))
        for (c in columns.indices) {
            val box = Stack(columns[c].align, Align.CENTER)
            KitBuilder(box.kids).cell(i, c)
            r.kids.add(box)
        }
        if (onRowClick != null) r.onClick = { onRowClick(i) }
        add(r)
    }
    if (onRowClick != null) list.focusEntry = selected
    list.emptySlot(empty)
    list.grow = 1f
    list.key = "rows"
    table.list = list
    table.kids.add(list)
    return add(table)
}

