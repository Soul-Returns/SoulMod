package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens
import java.util.Locale
import kotlin.math.ceil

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
     * the mins do not fit, columns stay at their mins (the table overflows and clips).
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

    private fun weight(c: TableColumn): Float = if (c.width.fr > 0f) c.width.fr else 1f
}

/** What header and rows of one [Table] share: the columns and their current widths. */
internal class TableSpec(val columns: List<TableColumn>) {
    val widths = IntArray(columns.size)

    fun left(c: Int): Int {
        var x = 0
        for (i in 0 until c) x += widths[i]
        return x
    }
}

/**
 * A table on a [VirtualList]: a sticky header row over [count] rows, only the rows in view built. Columns have fixed or
 * flexible widths with minimums ([TableColumn]); cells align per column and text in them ends in an ellipsis. Sortable
 * columns show a caret when sorted and sort on a header click (or Enter): the table reports the new [TableSort] through
 * `onSort`, the caller sorts its data and passes it back. Rows wash on hover; with a row action they are clickable and
 * focusable, and [selected] marks one.
 */
public class Table internal constructor(
    internal val spec: TableSpec,
) : Flex(false) {
    /** The rows. */
    public lateinit var list: VirtualList
        internal set

    override fun layoutContent(ctx: LayoutContext) {
        TableMath.widths(spec.columns, (contentW - GUTTER).coerceAtLeast(0), spec.widths)
        super.layoutContent(ctx)
    }

    internal companion object {
        /** Px kept at the right of header and rows for the scrollbar. */
        const val GUTTER = 10
        const val CELL_PAD = 8
    }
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
        var x = contentX
        for (i in kids.indices) {
            val wd = spec.widths[i]
            placeChild(kids[i], x, contentY, wd, contentH, ctx)
            x += wd
        }
    }

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y + h - 1, x + w, y + h, 0f, d.theme.borderControl)
    }

    companion object {
        const val HEIGHT = 26
    }
}

/** One header cell: the title in small caps, a caret on the sorted column, a click to sort on sortable ones. */
internal class HeaderCell(
    private val column: TableColumn,
    /** -1 not sorted, 0 descending, 1 ascending. */
    private val sorted: Int,
) : Node() {
    private val shown = column.title.uppercase(Locale.ROOT)
    private val caret = KitIcons["right"]

    init {
        label = column.title
    }

    override fun newState(): NodeState = HeaderCellState(sorted == 1)

    override fun accepts(state: NodeState): Boolean = state is HeaderCellState

    override val radius: Float get() = Tokens.Radius.KBD

    override val hoverable: Boolean get() = onClick != null

    private var fit = shown
    private var fitW = 0

    override fun layoutContent(ctx: LayoutContext) {
        val room = (w - Table.CELL_PAD * 2 - if (column.sortable) CARET_GAP + CARET else 0).coerceAtLeast(0)
        fit = Wrap.ellipsize(shown, room, STYLE, ctx)
        fitW = ceil(ctx.textWidth(fit, STYLE)).toInt()
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val st = state as HeaderCellState
        val up = sorted == 1
        if (sorted >= 0 && st.turn.target != (if (up) 0f else 1f)) st.turn.to(if (up) 0f else 1f, Tokens.Motion.QUICK, now = d.now)
        val h = st.hover.value(d.now)
        val color = if (sorted >= 0) t.accentLabel else Lerp.color(t.textDim, t.textSecondary, h)
        val tw = fitW
        val caretAlpha = if (sorted >= 0) 1f else 0.6f * h
        val showCaret = column.sortable && caretAlpha > 0.01f
        val pad = Table.CELL_PAD
        val inner = w - pad * 2
        val total = tw + if (column.sortable) CARET_GAP + CARET else 0
        val tx = x + pad + if (column.align == Align.END) maxOf(0, inner - total) else if (column.align == Align.CENTER) maxOf(0, (inner - total) / 2) else 0
        val ty = y + (this.h - lineHeightOf(STYLE)) / 2f
        d.text(fit, tx.toFloat(), ty, STYLE, color)
        if (!showCaret) return
        val cx = tx + tw + CARET_GAP + CARET / 2f
        val cy = y + this.h / 2f
        // Up (ascending) is the chevron turned back a quarter, down turned forward; the turn animates on a flip.
        val angle = -90f + 180f * st.turn.value(d.now)
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(cx, cy)
        pose.rotate(Math.toRadians(angle.toDouble()).toFloat())
        pose.translate(-cx, -cy)
        d.icon(caret, cx - CARET / 2f, cy - CARET / 2f, CARET.toFloat(), d.color(color, caretAlpha))
        pose.popMatrix()
    }

    override fun narration(): String {
        val s = StringBuilder(column.title).append(", column")
        if (sorted == 1) s.append(", sorted ascending") else if (sorted == 0) s.append(", sorted descending")
        return s.toString()
    }

    private companion object {
        val STYLE = Tokens.Type.CAPTION
        const val CARET = 10
        const val CARET_GAP = 4
    }
}

/** A [HeaderCell]'s caret turn: 0 up (ascending) .. 1 down. */
internal class HeaderCellState(up: Boolean) : NodeState() {
    val turn = Tween(if (up) 0f else 1f)

    override fun running(now: Long): Boolean = super.running(now) || turn.running(now)
}

/** One row of a [Table]: a cell per column at the header's widths, hover wash, selection, an optional action. */
internal class TableRow(
    private val spec: TableSpec,
    private val rowHeight: Int,
    private val selected: Boolean,
) : Container() {
    init {
        padding = Insets(0, 0, Table.GUTTER, 0)
    }

    override val hoverable: Boolean get() = true

    override val radius: Float get() = Tokens.Radius.ROW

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
        var x = contentX
        for (i in kids.indices) {
            val wd = spec.widths[i]
            val cw = (wd - Table.CELL_PAD * 2).coerceAtLeast(0)
            measureChild(kids[i], cw, contentH, ctx)
            placeChild(kids[i], x + Table.CELL_PAD, contentY, cw, contentH, ctx)
            x += wd
        }
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = state.hover.value(d.now)
        val p = state.press.value(d.now)
        val x1 = x + w - Table.GUTTER
        if (selected) {
            d.panel(x, y, x1, y + this.h, radius, d.color(t.accent, 0.16f + 0.06f * h))
        } else if (h > 0.01f || p > 0.01f) {
            d.panel(x, y, x1, y + this.h, radius, d.color(t.surfaceRowHover, minOf(1f, h * 1.2f + p * 1.3f)))
        }
    }

    override fun key(key: Int, modifiers: Int): Boolean = VirtualList.handleKey(this, key)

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
 * headers do not sort). [selected] marks a row, [onRowClick] makes rows clickable. Give the table a height.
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
    cell: KitBuilder.(row: Int, column: Int) -> Unit,
): Table {
    val spec = TableSpec(columns)
    val table = Table(spec)
    val header = TableHeader(spec)
    for ((i, c) in columns.withIndex()) {
        val sorted = if (sort != null && sort.column == i) (if (sort.ascending) 1 else 0) else -1
        val hc = HeaderCell(c, sorted)
        if (c.sortable && onSort != null) hc.onClick = { onSort(sort?.clicked(i) ?: TableSort(i, true)) }
        header.kids.add(hc)
    }
    table.kids.add(header)
    val list = VirtualList(count, rowHeight, key) { i ->
        val r = TableRow(spec, rowHeight, i == selected)
        for (c in columns.indices) {
            val box = Stack(columns[c].align, Align.CENTER)
            KitBuilder(box.kids).cell(i, c)
            r.kids.add(box)
        }
        if (onRowClick != null) r.onClick = { onRowClick(i) }
        add(r)
    }
    list.grow = 1f
    list.key = "rows"
    table.list = list
    table.kids.add(list)
    return add(table)
}

