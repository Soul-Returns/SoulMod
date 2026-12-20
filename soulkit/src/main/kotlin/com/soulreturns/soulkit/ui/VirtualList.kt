package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion

/**
 * Heights of a list's rows with prefix sums and position lookup in O(log n) (a Fenwick tree): what a [VirtualList]
 * needs to find the rows at a scroll position among thousands, and to correct one row's height without a pass over all.
 */
internal class HeightIndex {
    var size = 0
        private set

    /** Sum of all heights. */
    var total = 0
        private set

    private var heights = IntArray(0)
    private var tree = IntArray(1)

    /** Sets [n] rows, row i [heightOf] i, in O(n). */
    fun reset(n: Int, heightOf: (Int) -> Int) {
        size = n
        if (heights.size < n) heights = IntArray(n)
        if (tree.size < n + 1) tree = IntArray(n + 1)
        var sum = 0
        for (i in 0 until n) {
            val h = heightOf(i)
            heights[i] = h
            sum += h
        }
        total = sum
        val t = tree
        for (i in 1..n) t[i] = heights[i - 1]
        for (i in 1..n) {
            val j = i + (i and -i)
            if (j <= n) t[j] += t[i]
        }
    }

    /** Row [i]'s height. */
    operator fun get(i: Int): Int = heights[i]

    /** Sets row [i]'s height; returns whether it changed. */
    fun set(i: Int, h: Int): Boolean {
        val d = h - heights[i]
        if (d == 0) return false
        heights[i] = h
        total += d
        var j = i + 1
        while (j <= size) {
            tree[j] += d
            j += j and -j
        }
        return true
    }

    /** The top of row [i]: the sum of the heights before it (`top(size)` is [total]). */
    fun top(i: Int): Int {
        var s = 0
        var j = i.coerceIn(0, size)
        while (j > 0) {
            s += tree[j]
            j -= j and -j
        }
        return s
    }

    /** The row at position [y]: the last row whose top is at or above it (clamped to the rows; 0 when empty). */
    fun indexAt(y: Int): Int {
        if (size == 0 || y <= 0) return 0
        var pos = 0
        var rem = y
        var step = Integer.highestOneBit(size)
        while (step > 0) {
            val next = pos + step
            if (next <= size && tree[next] <= rem) {
                pos = next
                rem -= tree[next]
            }
            step = step shr 1
        }
        return minOf(pos, size - 1)
    }
}

/**
 * A list of [count] rows that builds, mounts, lays out and draws only the rows in view, plus [overscan] rows on each
 * side: ten thousand rows cost what the twenty on screen cost. Row `i` is [row] `i`, keyed by [keyOf] `i`, so a row's
 * retained state (hover, a toggle's knob, focus) follows its key when the data reorders.
 *
 * Rows may differ in height: a row not measured yet counts as [estimate] px; once built it is measured, its height cached
 * by key, and the position corrected so the rows on screen do not jump while rows above them get their real heights. The
 * scrollbar is sized from the sum of measured and estimated heights. Scroll with the wheel, the thumb, or the keyboard:
 * Tab enters a set of clickable [ListRow]s or table rows once. Up/Down, Page Up/Down, Home and End move focus, building
 * the destination even without overscan. Enter and Space activate the focused row without selecting as you navigate.
 *
 * Give it a height ([fixedHeight], or [grow] in a column); without one it is at most [NATURAL_MAX] px tall. It stretches
 * to its column's width (in a row, give it a width or [grow]). Keys must be unique among the rows.
 */
public class VirtualList(
    /** Number of rows. */
    public val count: Int,
    /** Height in px assumed for a row not measured yet. */
    public val estimate: Int,
    private val keyOf: (Int) -> Any,
    private val row: KitBuilder.(Int) -> Unit,
) : Scroll(), FrameSync {
    /** Px between rows. */
    public var gap: Int = 0

    /** Rows built beyond each edge of the view so a fast wheel shows no blank. */
    public var overscan: Int = 2

    /** Row to enter with Tab, even offscreen; -1 uses the selected or first visible clickable row. */
    public var focusEntry: Int = -1

    private var tabRow = -1
    private var restore = false
    private var restoreVisible = false
    private var previousIndex = -1
    private var requested = -1

    internal fun emptySlot(block: (KitBuilder.() -> Unit)?) {
        if (count == 0 && block != null) KitBuilder(kids).column(align = Align.CENTER, justify = Justify.CENTER, block = block)
    }

    override fun newState(): NodeState = VirtualState()

    override fun accepts(state: NodeState): Boolean = state is VirtualState

    private val vs: VirtualState get() = state as VirtualState

    /** Rows mounted right now (the view, overscan and any pinned focus targets). */
    public val builtRows: Int get() = if (count == 0) 0 else kids.size

    /** Index of the first row built, or -1. */
    public val firstBuilt: Int get() = (kids.firstOrNull() as? VirtualRow)?.index ?: -1

    /** Index of the last row built, or -1. */
    public val lastBuilt: Int get() = (kids.lastOrNull() as? VirtualRow)?.index ?: -1

    /** The built row node of index [i] (the container holding what [row] declared), or null when it is not built. */
    public fun builtRow(i: Int): Node? {
        if (i !in 0 until count) return null
        for (k in kids) if ((k as VirtualRow).index == i) return k
        return null
    }

    /** The top of row [i] in content px (measured rows exact, the rest estimated). */
    public fun rowTop(i: Int): Int = vs.heights.top(i)

    // ---------------------------------------------------------------- mounting

    override fun beforeMount(tree: KitTree) {
        val st = vs
        val g = gap
        st.lastPos = Float.NaN
        // A click can rebuild the list before the next sync. Read the actual old focus while it is still mounted.
        var old = tree.focused
        while (old != null && (old.parent !is VirtualList || old.parent?.path != path)) old = old.parent
        restore = old != null
        restoreVisible = tree.focusVisible
        val row = old as? VirtualRow
        previousIndex = row?.index ?: -1
        val focusKey = row?.key
        if ((st.heights.size == 0) != (count == 0)) st.jumpTo(0f)
        st.focusIndex = -1
        if (focusKey == null && st.cache.isEmpty()) {
            st.heights.reset(count) { estimate + g }
        } else {
            st.heights.reset(count) { i ->
                val key = keyOf(i)
                if (key == focusKey) st.focusIndex = i
                (st.cache[key] ?: estimate) + g
            }
        }
        if (restore && st.focusIndex < 0 && count > 0) {
            st.focusIndex = if (focusEntry in 0 until count) focusEntry else previousIndex.coerceIn(0, count - 1)
        }
        if (st.cache.size > count * 2 + 64) {
            pruneCache(st)
        } else if (st.cacheRoom < count) {
            // Room for every row's height up front: a resize while scrolling would rehash thousands of keys in one frame.
            val m = HashMap<Any, Int>(count * 4 / 3 + 16)
            m.putAll(st.cache)
            st.cache = m
            st.cacheRoom = count
        }
        if (st.anchor >= count) st.anchor = -1
        if (count == 0) return
        if (st.view <= 0) st.view = tree.height
        wanted(st, position(st, Motion.now()), st.pos.target)
        for (j in 0 until st.wantSize) kids.add(newRow(tree, st.want[j]))
    }

    private fun pruneCache(st: VirtualState) {
        val keep = HashMap<Any, Int>(count * 4 / 3 + 16)
        for (i in 0 until count) {
            val k = keyOf(i)
            val h = st.cache[k]
            if (h != null) keep[k] = h
        }
        st.cache = keep
        st.cacheRoom = count
    }

    private fun newRow(tree: KitTree, i: Int): VirtualRow {
        val r = VirtualRow(i)
        r.key = keyOf(i)
        r.kids.addAll(tree.buildLazy { row(i) })
        return r
    }

    // ---------------------------------------------------------------- layout

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (count == 0) return super.measureContent(maxW, maxH, ctx)
        val total = maxOf(0, vs.heights.total - gap)
        return size(0, minOf(total, maxH, NATURAL_MAX))
    }

    override fun layoutContent(ctx: LayoutContext) {
        if (count == 0) {
            val st = vs
            st.view = contentH
            val slot = kids.firstOrNull()
            st.content = if (slot == null) 0 else maxOf(contentH, measuredH(slot))
            st.clampNow()
            if (slot != null) placeChild(slot, contentX, contentY, contentW, st.content, ctx)
            return
        }
        fill(ctx, Motion.now(), true)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val st = vs
        if (restore) {
            restore = false
            val current = tree.focused
            if (current == null) {
                val target = if (count == 0) firstFocusable(this) ?: (parent as? Table)?.header?.let(::firstFocusable)
                else builtRow(st.focusIndex)?.let(::firstFocusable)
                tree.setFocus(target, restoreVisible)
            } else if (previousIndex != st.focusIndex && indexOf(current) >= 0) {
                if (restoreVisible) tree.setFocus(current, true) else reveal(current.y, current.y + current.h)
            }
        }
        if (count == 0 || st.cacheWidth < 0) return
        st.focusIndex = tree.focused?.let(::indexOf) ?: -1
        if (st.pos.value(now) == st.lastPos && st.pos.target == st.lastTarget && st.focusIndex == st.lastFocus && contentW == st.lastW && contentH == st.view) return
        fill(ctx, now, false)
    }

    // Clamp before choosing rows: after filtering, the old window can be entirely past the new end.
    private fun position(st: VirtualState, now: Long): Float {
        st.content = maxOf(0, st.heights.total - gap)
        val shown = st.pos.value(now)
        if (shown >= 0f && shown <= st.max && st.target >= 0f && st.target <= st.max) return shown
        st.jumpTo(st.target)
        return st.target
    }

    /**
     * Brings the built rows in line with the position: unmounts rows that left, builds, mounts and measures rows that
     * came in, keeps the anchor row still while rows above it get measured, and places the rows. [relayout] (a tree
     * layout) measures every built row again.
     */
    private fun fill(ctx: LayoutContext, now: Long, relayout: Boolean) {
        val st = vs
        val tree = tree ?: return
        val g = gap
        // Keep a keyboard jump on its destination as the rows around it get measured. A wheel away releases it.
        val focus = st.focusIndex
        val follow = focus >= 0 && tree.focusVisible && st.heights.top(focus) >= st.target &&
            st.heights.top(focus + 1) - g <= st.target + st.view
        if (contentW != st.cacheWidth) {
            // Another width wraps text differently: every measured height is stale.
            if (st.cacheWidth >= 0) {
                st.cache.clear()
                st.heights.reset(count) { estimate + g }
            }
            st.cacheWidth = contentW
        }
        st.view = contentH
        var remeasure = relayout
        var rounds = 0
        while (true) {
            val p = position(st, now)
            val range = wanted(st, p, st.pos.target)
            // The anchor: the row at the top of the view last time, if it is still near the view (a scroll step);
            // after a jump, the row now at the top. Rows measured above it move the position by their correction.
            val anchor = if (st.anchor in rangeFirst(range)..rangeLast(range)) st.anchor else st.heights.indexAt(p.toInt())
            val anchorTop = st.heights.top(anchor)
            var changed = reconcile(tree, st)
            for (k in kids) {
                val r = k as VirtualRow
                if (r.measuredAt == contentW && !remeasure) continue
                measureChild(r, contentW, UNBOUNDED, ctx)
                r.measuredAt = contentW
                val h = measuredH(r)
                st.cache[r.key!!] = h
                if (st.heights.set(r.index, h + g)) changed = true
            }
            remeasure = false
            val d = st.heights.top(anchor) - anchorTop
            if (d != 0) st.shift(d.toFloat(), now)
            if (follow && (changed || relayout)) {
                val top = st.heights.top(focus)
                val bottom = top + st.heights[focus] - g
                if (top < st.target || bottom > st.target + st.view) {
                    st.content = maxOf(0, st.heights.total - g)
                    reveal(contentY + top, contentY + bottom)
                }
            }
            rounds++
            if (!changed || rounds >= MAX_ROUNDS) break
        }
        val p = position(st, now)
        st.anchor = st.heights.indexAt(p.toInt())
        st.lastPos = if (rounds == MAX_ROUNDS) Float.NaN else p
        st.lastTarget = st.pos.target
        st.lastFocus = st.focusIndex
        st.lastW = contentW
        tabRow = -1
        var priority = 0
        for (k in kids) {
            val r = k as VirtualRow
            val action = r.children.singleOrNull()
            if ((action is ListRow || action is TableRow) && action.focusable && action.forced == null) {
                val rank = when {
                    r.index == focusEntry -> 4
                    action is ListRow && action.selected -> 3
                    r.index >= st.anchor -> 2
                    else -> 1
                }
                if (rank > priority) {
                    tabRow = r.index
                    priority = rank
                }
            }
            val y = contentY + st.heights.top(r.index)
            val h = st.heights[r.index] - g
            if (!relayout && r.placed && r.y == y && r.h == h && r.w == contentW) continue
            val moved = r.placed && !relayout
            placeChild(r, contentX, y, contentW, h, ctx)
            r.placed = true
            // Moved without a tree layout: its recorded drawing is at the old place.
            if (moved) redraw(r)
        }
    }

    /** Collects the row indices to build into [VirtualState.want], ascending: the view at [p], at [target], the focus. */
    private fun wanted(st: VirtualState, p: Float, target: Float): Long {
        st.wantSize = 0
        val visible = window(st, p)
        if (kotlin.math.abs(target - p) > 0.5f) window(st, target)
        if (st.focusIndex in 0 until count) addWant(st, st.focusIndex)
        if (focusEntry in 0 until count) addWant(st, focusEntry)
        if (requested >= 0) addWant(st, requested)
        // Sort and drop repeats (small: two windows and pinned rows).
        val a = st.want
        val n = st.wantSize
        java.util.Arrays.sort(a, 0, n)
        var m = 0
        for (i in 0 until n) if (m == 0 || a[m - 1] != a[i]) a[m++] = a[i]
        st.wantSize = m
        return visible
    }

    private fun window(st: VirtualState, p: Float): Long {
        val range = visibleRange(st.heights, p.toInt(), st.view, overscan)
        for (i in rangeFirst(range)..rangeLast(range)) addWant(st, i)
        return range
    }

    private fun addWant(st: VirtualState, i: Int) {
        if (st.wantSize == st.want.size) st.want = st.want.copyOf(st.want.size * 2)
        st.want[st.wantSize++] = i
    }

    /** Unmounts built rows not wanted, builds and mounts wanted rows not built; returns whether anything changed. */
    private fun reconcile(tree: KitTree, st: VirtualState): Boolean {
        val next = st.scratch
        next.clear()
        var changed = false
        var a = 0
        var b = 0
        val want = st.want
        val n = st.wantSize
        while (a < kids.size || b < n) {
            val ki = if (a < kids.size) (kids[a] as VirtualRow).index else Int.MAX_VALUE
            val wi = if (b < n) want[b] else Int.MAX_VALUE
            if (ki < wi) {
                tree.unmountLazy(kids[a])
                a++
                changed = true
            } else if (ki == wi) {
                next.add(kids[a])
                a++
                b++
            } else {
                val r = newRow(tree, wi)
                next.add(r)
                b++
                changed = true
            }
        }
        if (!changed) {
            next.clear()
            return false
        }
        kids.clear()
        kids.addAll(next)
        next.clear()
        for (k in kids) if (k.retained == null || k.tree == null) tree.mountLazy(k, this)
        return true
    }

    private fun redraw(n: Node) {
        n.drawVersion++
        val c = n.children
        for (i in c.indices) redraw(c[i])
    }

    // ---------------------------------------------------------------- keyboard

    /**
     * Focuses row [index] (clamped): builds it if it is not, scrolls it into view and focuses the first focusable node
     * in it, with the ring. Returns false when the row holds nothing focusable.
     */
    public fun focusRow(index: Int): Boolean {
        val t = tree ?: return false
        if (count == 0) return false
        val i = index.coerceIn(0, count - 1)
        val st = vs
        if (st.cacheWidth < 0) return false
        var r = builtRow(i)
        if (r == null) {
            requested = i
            fill(t.metrics, Motion.now(), false)
            requested = -1
            r = builtRow(i)
        }
        val target = firstFocusable(r ?: return false) ?: return false
        st.focusIndex = i
        t.setFocus(target, true)
        return true
    }

    /** Keep one row of overlap, using the actual heights around the focused row. */
    private fun page(i: Int, down: Boolean): Int {
        val heights = vs.heights
        return if (down) {
            val edge = heights.top(i) + vs.view + gap
            if (edge >= heights.total) count - 1 else maxOf(i + 1, heights.indexAt(edge) - 1)
        } else {
            val edge = heights.top(i + 1) - vs.view - gap
            if (edge <= 0) 0 else minOf(i - 1, heights.indexAt(edge - 1) + 1)
        }
    }

    /** The row index holding [n], or -1. */
    private fun indexOf(n: Node): Int {
        var p: Node? = n
        while (p != null && p.parent !== this) p = p.parent
        return (p as? VirtualRow)?.index ?: -1
    }

    private fun navigate(from: Node, key: Int): Boolean {
        val i = indexOf(from)
        if (i < 0) return false
        val to = when (key) {
            Keys.UP -> i - 1
            Keys.DOWN -> i + 1
            Keys.PAGE_DOWN -> page(i, true)
            Keys.PAGE_UP -> page(i, false)
            Keys.HOME -> 0
            Keys.END -> count - 1
            else -> return false
        }
        return focusRow(to)
    }

    /** Lookups shared by row components. */
    public companion object {
        /** Natural height of a list given no height. */
        public const val NATURAL_MAX: Int = 400
        private const val MAX_ROUNDS = 4

        /** Simple row actions form one Tab stop; independent controls inside custom rows stay reachable. */
        internal fun tabStop(candidate: Node, focused: Node?): Boolean {
            if (candidate !is TableRow && candidate !is ListRow) return true
            val row = candidate.parent as? VirtualRow ?: return true
            val list = row.parent as? VirtualList ?: return true
            if (row.children.size != 1 || candidate.children.any { firstFocusable(it) != null }) return true
            return focused?.parent?.parent !== list && row.index == list.tabRow
        }

        /**
         * Up/Down, Page Up/Down, Home and End for a focused node inside a [VirtualList] row (a row component calls it from its
         * [Node.key]): focuses the row that far away, building it first. False when [from] is in no list or the key is
         * another.
         */
        public fun handleKey(from: Node, key: Int): Boolean {
            if (key != Keys.UP && key != Keys.DOWN && key != Keys.PAGE_DOWN && key != Keys.PAGE_UP && key != Keys.HOME && key != Keys.END) return false
            var p = from.parent
            while (p != null) {
                if (p is VirtualList) return p.navigate(from, key)
                p = p.parent
            }
            return false
        }

        private fun firstFocusable(n: Node): Node? {
            if (n.focusable && n.forced == null) return n
            for (c in n.children) firstFocusable(c)?.let { return it }
            return null
        }
    }
}

/** The rows from [rangeFirst] to [rangeLast] a view of [view] px at [pos] shows, with [overscan] more on each side. */
internal fun visibleRange(heights: HeightIndex, pos: Int, view: Int, overscan: Int): Long {
    if (heights.size == 0) return -1L and 0xFFFFFFFFL
    val first = maxOf(0, heights.indexAt(pos) - overscan)
    val last = minOf(heights.size - 1, heights.indexAt(pos + maxOf(view, 1) - 1) + overscan)
    return (first.toLong() shl 32) or (last.toLong() and 0xFFFFFFFFL)
}

internal fun rangeFirst(range: Long): Int = (range ushr 32).toInt()

internal fun rangeLast(range: Long): Int = range.toInt()

/** One built row of a [VirtualList]: a column holding what the row builder declared. */
internal class VirtualRow(val index: Int) : Flex(false) {
    var measuredAt = -1
    var placed = false
}

/** What a [VirtualList] keeps across rebuilds: the scroll position, measured heights by key, the focused row. */
public class VirtualState : ScrollState() {
    internal val heights = HeightIndex()
    internal var cache = HashMap<Any, Int>()
    internal var cacheRoom = 0
    internal var cacheWidth = -1
    internal var focusIndex = -1
    internal var anchor = -1
    internal var lastPos = Float.NaN
    internal var lastW = -1
    internal var lastTarget = Float.NaN
    internal var lastFocus = -1
    internal var want = IntArray(64)
    internal var wantSize = 0
    internal val scratch = ArrayList<Node>()

    /** Rows measured so far (their heights are cached by key). */
    public val measured: Int get() = cache.size

    /** The list's estimated total height in px (measured rows exact). */
    public val total: Int get() = heights.total
}

/**
 * A virtualized list of [count] rows (see [VirtualList]): only rows in view are built. [key] gives row `i` its identity
 * (default: the index), [estimate] the height of rows not measured yet. [focusEntry] is the index to enter with Tab
 * (pass your selected index to reach it even offscreen). [empty] replaces the rows with a centered column at zero results.
 */
public fun KitBuilder.virtualList(
    count: Int,
    estimate: Int = 28,
    gap: Int = 0,
    overscan: Int = 2,
    key: (Int) -> Any = { it },
    focusEntry: Int = -1,
    empty: (KitBuilder.() -> Unit)? = null,
    row: KitBuilder.(Int) -> Unit,
): VirtualList = add(VirtualList(count, estimate, key, row).also {
    it.gap = gap
    it.overscan = overscan
    it.focusEntry = focusEntry
    it.emptySlot(empty)
})
