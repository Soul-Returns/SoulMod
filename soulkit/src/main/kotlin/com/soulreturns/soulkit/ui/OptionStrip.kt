package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.EdgeFade
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.fade
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.abs
import kotlin.math.ceil

/**
 * One option of an [OptionStrip] (a segment or a tab): its [text], an optional [icon] before it, a [count] badge and a
 * [tag] (NEW) after it, and a small [dot] at its top right (a "you are here" mark).
 */
public class StripItem(
    /** The label. */
    public val text: String,
    /** An icon before the label, or null. */
    public val icon: KitIcon? = null,
    /** A count shown as a small badge after the label (tabs), or null. */
    public val count: Int? = null,
    /** Whether this option can be chosen; a disabled one is dimmed and skipped by the arrow keys. */
    public val enabled: Boolean = true,
    /** The tint of a small dot at the option's top right, or 0 for none. */
    public val dot: Int = 0,
    /** A short word on an accent wash after the label, or null. */
    public val tag: String? = null,
    /** What the dot means in narration, for example "New activity". */
    public val dotLabel: String? = null,
)

/** How an [OptionStrip] looks. */
public enum class StripStyle {
    /** A pill track holding the options, a raised pill marks the chosen one; options share spare width equally. */
    SEGMENTED,

    /** Labels on a hairline baseline, an accent underline marks the chosen one (it slides and resizes). */
    TABS,

    /** Compact horizontal navigation: an accent wash and underline mark the chosen option. */
    NAV,
}

/**
 * The shared pure arithmetic of [OptionStrip]: where options sit, which one a pointer is over, the next one an arrow
 * key picks, how far the strip scrolls to show one.
 */
internal object StripMath {
    /**
     * Places [n] options of [natural] widths from [start] with [gap] between, writing their left edges and widths to
     * [outX]/[outW]; with [stretch] and room to spare ([avail] wider than the options need) the spare is shared equally.
     * Returns the content length (the larger of what the options need and, when stretching, [avail]).
     */
    fun layout(natural: IntArray, n: Int, avail: Int, start: Int, gap: Int, stretch: Boolean, outX: IntArray, outW: IntArray): Int {
        var sum = 0
        for (i in 0 until n) sum += natural[i]
        val total = start * 2 + sum + gap * (n - 1).coerceAtLeast(0)
        val extra = if (stretch && n > 0 && avail > total) avail - total else 0
        var x = start
        for (i in 0 until n) {
            val share = if (extra > 0) extra / n + (if (i < extra % n) 1 else 0) else 0
            outX[i] = x
            outW[i] = natural[i] + share
            x += outW[i] + gap
        }
        return total + extra
    }

    /** The option under [x] (content coordinates), or -1 in a gap or outside the options. */
    fun indexAt(x: Float, itemX: IntArray, itemW: IntArray, n: Int): Int {
        for (i in 0 until n) {
            if (x < itemX[i]) return -1
            if (x < itemX[i] + itemW[i]) return i
        }
        return -1
    }

    /** The next enabled option from [selected] in [direction] (+1/-1), or [selected] when there is none. */
    fun step(selected: Int, direction: Int, enabled: BooleanArray): Int {
        var i = if (selected in enabled.indices) selected + direction else if (direction > 0) 0 else enabled.lastIndex
        while (i in enabled.indices) {
            if (enabled[i]) return i
            i += direction
        }
        return if (selected in enabled.indices) selected else -1
    }

    /** The first ([last] false) or last enabled option, or -1. */
    fun edge(enabled: BooleanArray, last: Boolean): Int {
        if (last) {
            for (i in enabled.indices.reversed()) if (enabled[i]) return i
        } else {
            for (i in enabled.indices) if (enabled[i]) return i
        }
        return -1
    }

    /** The scroll position that shows the option [itemX]..[itemX]+[itemW] with [pad] to spare, moving [scroll] the least. */
    fun reveal(scroll: Float, itemX: Int, itemW: Int, view: Int, content: Int, pad: Int): Float {
        val max = (content - view).coerceAtLeast(0).toFloat()
        if (max <= 0f) return 0f
        if (view <= 0) return scroll.coerceIn(0f, max)
        if (itemW >= view) return itemX.toFloat().coerceIn(0f, max)
        val inset = minOf(pad, (view - itemW) / 2)
        val left = (itemX - inset).toFloat()
        val right = (itemX + itemW + inset).toFloat()
        return scroll.coerceIn(right - view, left).coerceIn(0f, max)
    }
}

/**
 * Options in a row, one chosen: the segmented control ([StripStyle.SEGMENTED]) and the tab row ([StripStyle.TABS]) are
 * this one node. The marker slides and resizes, and the arrow, Home and End keys choose among enabled options.
 * When the options need more width than the node has, the wheel or a drag pans the strip. A new selection or resize
 * reveals the chosen option.
 *
 * Values flow in: the [selected] index and [items] of this build; [onChange] gets the index the player chose. Put it in a
 * row with [shrinks] (the DSL does) or give it a width for it to scroll when narrow.
 */
public class OptionStrip(
    /** The options. */
    public val items: List<StripItem>,
    /** The chosen option's index in this build (out of range: none). */
    public val selected: Int,
    /** The look. */
    public val style: StripStyle,
    /** Called with the index of the option the player chose. */
    public val onChange: (Int) -> Unit,
) : Node() {
    private val tabs = style == StripStyle.TABS
    private val nav = style == StripStyle.NAV
    private val segmented = style == StripStyle.SEGMENTED
    private val n = items.size
    private val natural = IntArray(n)
    private val itemX = IntArray(n)
    private val itemW = IntArray(n)
    private val textW = IntArray(n)
    private val countW = IntArray(n)
    private val tagW = IntArray(n)
    private val counts = Array(n) { items[it].count?.toString() }
    private val enabledMask = BooleanArray(n) { items[it].enabled }
    private val firstEnabled = StripMath.edge(enabledMask, false)
    private val lastEnabled = StripMath.edge(enabledMask, true)
    private val focusItem = if (selected in enabledMask.indices && enabledMask[selected]) selected else firstEnabled
    private var contentLen = 0
    private var clipCache: ClipCache? = null
    private var drawnHover = -1
    private var drawnFocus = false
    private var animatingWhenDrawn = false
    private var downIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var downScroll = 0f
    private var moved = false
    private var panning = false

    init {
        shrink = true
    }

    override val radius: Float get() = if (segmented) SoulPanel.PILL else Tokens.Radius.ROW

    override fun newState(): NodeState = StripState()

    override fun accepts(state: NodeState): Boolean = state is StripState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled && firstEnabled >= 0

    override val pressable: Boolean
        get() = enabled && (firstEnabled >= 0 || ((retained as? StripState)?.maxScroll ?: 0) > 0)

    override val drawsFocusRing: Boolean get() = false

    private val gap: Int get() = if (segmented) 0 else TAB_GAP
    private val rowH: Int get() = if (nav) NAV_H else if (tabs) TAB_H else SEG_H
    private val itemPadX: Int get() = if (nav) NAV_PAD_X else if (tabs) TAB_PAD_X else SEG_PAD_X
    private val itemGap: Int get() = if (nav) NAV_ITEM_GAP else ITEM_GAP

    private fun itemNatural(i: Int, ctx: LayoutContext): Int {
        val item = items[i]
        textW[i] = ceil(ctx.textWidth(item.text, TEXT)).toInt()
        countW[i] = pillWidth(counts[i], ctx)
        tagW[i] = pillWidth(item.tag, ctx)
        var width = textW[i]
        if (item.icon != null) width += ICON + if (width > 0) itemGap else 0
        if (countW[i] > 0) width += countW[i] + if (width > 0) itemGap else 0
        if (tagW[i] > 0) width += tagW[i] + if (width > 0) itemGap else 0
        return itemPadX * 2 + width
    }

    private fun pillWidth(text: String?, ctx: LayoutContext): Int =
        if (text.isNullOrEmpty()) 0 else ceil(ctx.textWidth(text, COUNT)).toInt() + COUNT_PAD * 2

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var sum = 0
        for (i in 0 until n) {
            natural[i] = itemNatural(i, ctx)
            sum += natural[i]
        }
        val total = sum + gap * (n - 1).coerceAtLeast(0)
        return size(minOf(total, maxW), minOf(rowH, maxH))
    }

    /** A strip can always give up width and scroll. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        val view = contentW
        contentLen = StripMath.layout(natural, n, view, 0, gap, !tabs, itemX, itemW)
        val st = state as StripState
        val now = Motion.now()
        val oldView = st.view
        st.view = view
        st.maxScroll = (contentLen - view).coerceAtLeast(0)
        val current = st.scroll.value(now)
        val clamped = current.coerceIn(0f, st.maxScroll.toFloat())
        if (current != clamped || st.scroll.target > st.maxScroll) st.scroll.snap(clamped)
        st.itemHover.ensure(n, -1)
        st.sel.ensure(n, selected)
        val first = oldView < 0
        val changed = selected != st.lastSel
        val has = selected in itemX.indices
        if (has) {
            val inset = when {
                segmented -> MARK_INSET
                nav -> minOf(TAB_PAD_X, (itemW[selected] - DOT).coerceAtLeast(0) / 2)
                else -> TAB_PAD_X
            }
            val mx = (itemX[selected] + inset).toFloat()
            val mw = (itemW[selected] - inset * 2).toFloat()
            val geometryChanged = mx != st.markX.target || mw != st.markW.target
            if (first || oldView != view || changed || geometryChanged) {
                reveal(st, selected, now, snap = first)
            }
            if (first || st.markA.target == 0f) {
                st.markX.snap(mx)
                st.markW.snap(mw)
            } else {
                st.markX.to(mx, MARK_MS, now = now)
                st.markW.to(mw, MARK_MS, now = now)
            }
        }
        if (first) st.markA.snap(if (has) 1f else 0f)
        else st.markA.to(if (has) 1f else 0f, Tokens.Motion.QUICK, now = now)
        for (i in 0 until n) st.sel[i].to(if (i == selected) 1f else 0f, Tokens.Motion.QUICK, now = now)
        st.lastSel = selected
    }

    private fun reveal(st: StripState, index: Int, now: Long, snap: Boolean = false) {
        val target = StripMath.reveal(st.scroll.target, itemX[index], itemW[index], contentW, contentLen, REVEAL_PAD)
        if (snap) st.scroll.snap(target) else st.scroll.to(target, SCROLL_MS, Easings.OUT_CUBIC, now = now)
    }

    // ---------------------------------------------------------------- drawing

    override fun drawSelf(d: KitDraw) {
        val st = state as StripState
        val now = d.now
        val keyboardFocus = keyboardFocus()
        if (keyboardFocus && !st.hadKeyboardFocus && focusItem >= 0) reveal(st, focusItem, now)
        st.hadKeyboardFocus = keyboardFocus
        drawnFocus = keyboardFocus
        if (Motion.reduced && st.running(now)) st.finishMotion(n)
        val off = Math.round(st.scroll.value(now))
        val hi = hoveredIndex(off)
        drawnHover = hi
        for (i in 0 until n) st.itemHover[i].to(if (i == hi) 1f else 0f, Tokens.Motion.HOVER, now = now)
        animatingWhenDrawn = st.running(now)
        val t = d.theme
        val x = contentX
        val y = contentY
        val w = contentW
        val h = contentH
        if (w == 0 || h == 0) return
        val overflow = st.maxScroll > 0
        val outerClip = d.scissor
        val outerFade = d.fade
        if (overflow || h < rowH) {
            val clip = clipCache ?: ClipCache().also { clipCache = it }
            d.scissor = clip.clip(d, x, y, w, h, outerClip) ?: return
        }
        if (segmented) d.panel(x, y, x + w, y + h, SoulPanel.PILL, t.surfaceField, t.borderControl)
        else if (tabs) d.panel(x, y + h - 1, x + w, y + h, 0f, t.borderControl)
        val edge = if (overflow) EdgeFade(
            x.toFloat(), (x + w).toFloat(), minOf(FADE, w / 2f),
            if (off > 0) 1f else 0f, if (off < st.maxScroll) 1f else 0f,
        ) else null
        if (edge != null) d.fade = edge
        val press = st.press.value(now)

        val ma = st.markA.value(now)
        val mx = x + Math.round(st.markX.value(now)) - off
        val mw = Math.round(st.markW.value(now))
        if (ma > 0.01f && mw > 0 && mx + mw > x && mx < x + w) {
            val a = ma * edgeAlpha(edge, x, w, mx, mw)
            if (!segmented) {
                val y1 = y + h - if (nav) 1 else 0
                d.glow(mx, y1 - 2, mx + mw, y1, SoulPanel.PILL, 7f, fade(t.accent, 0.4f * a))
                d.panel(mx, y1 - 2, mx + mw, y1, SoulPanel.PILL, fade(t.accent, a))
            } else if (h > MARK_INSET * 2) {
                d.panel(mx, y + MARK_INSET, mx + mw, y + h - MARK_INSET, SoulPanel.PILL,
                    fade(t.surfaceControlHover, a), fade(t.borderWindowHighlight, a))
            }
        }

        for (i in 0 until n) {
            val ix = x + itemX[i] - off
            val iw = itemW[i]
            if (ix + iw <= x || ix >= x + w) continue
            val item = items[i]
            val hv = st.itemHover[i].value(now)
            val sv = st.sel[i].value(now)
            val pressed = hv * press
            if (pressed > 0.01f || (nav && sv > 0.01f)) {
                val opacity = edgeAlpha(edge, x, w, ix, iw)
                val wash = if (pressed > 0.01f) fade(t.surfaceRowHover, pressed * opacity) else fade(t.accent, 0.16f * sv * opacity)
                d.panel(ix, y, ix + iw, y + h, radius, wash)
            }
            val color = if (!enabledMask[i]) t.textFaint else Lerp.color(Lerp.color(t.textDim, t.textBody, hv), t.textStrong, maxOf(sv, pressed))
            val start = ix + itemPadX + (iw - natural[i]) / 2f
            var cx = start
            val ic = item.icon
            if (ic != null) {
                d.icon(ic, cx, y + (h - ICON) / 2f, ICON.toFloat(), color)
                cx += ICON + if (textW[i] > 0) itemGap else 0
            }
            if (textW[i] > 0) {
                d.text(item.text, cx, y + (h - lineHeightOf(TEXT)) / 2f, TEXT, color)
                cx += textW[i]
            }
            val by = y + (h - COUNT_H) / 2
            val count = counts[i]
            if (count != null) {
                if (cx > start) cx += itemGap
                val tint = if (enabledMask[i]) Lerp.color(t.textDim, t.accentLight, sv) else t.textFaint
                drawPill(d, count, cx, by, countW[i], tint, 0.16f)
                cx += countW[i]
            }
            val tag = item.tag
            if (!tag.isNullOrEmpty()) {
                if (cx > start) cx += itemGap
                val tint = if (enabledMask[i]) t.accent else t.textFaint
                drawPill(d, tag, cx, by, tagW[i], tint, 0.15f)
            }
            if (item.dot != 0) {
                val dx = ix + iw - DOT_INSET - DOT
                val dy = y + DOT_TOP
                d.panel(dx, dy, dx + DOT, dy + DOT, SoulPanel.PILL, edge?.apply(item.dot, dx + DOT / 2f) ?: item.dot)
            }
        }
        if (keyboardFocus && focusItem >= 0) {
            val ix = x + itemX[focusItem] - off
            val left = maxOf(x, ix) + FOCUS_INSET
            val right = minOf(x + w, ix + itemW[focusItem]) - FOCUS_INSET
            if (w > FOCUS_INSET * 2 && h > FOCUS_INSET * 2) {
                val ring = fade(t.accent, 0.85f * st.focus.value(now))
                d.panel(if (right > left) left else x + FOCUS_INSET, y + FOCUS_INSET,
                    if (right > left) right else x + w - FOCUS_INSET, y + h - FOCUS_INSET,
                    SoulPanel.inner(radius, FOCUS_INSET.toFloat()), 0, ring)
            }
        }
        d.scissor = outerClip
        d.fade = outerFade
    }

    private fun drawPill(d: KitDraw, text: String, x: Float, y: Int, w: Int, tint: Int, wash: Float) {
        val left = Math.round(x)
        val fill = fade(tint, wash * (d.fade?.alpha(left + w / 2f) ?: 1f))
        d.panel(left, y, left + w, y + COUNT_H, SoulPanel.PILL, fill)
        d.text(text, left + COUNT_PAD.toFloat(), y + (COUNT_H - lineHeightOf(COUNT)) / 2f, COUNT, tint)
    }

    private fun edgeAlpha(edge: EdgeFade?, x: Int, w: Int, left: Int, width: Int): Float =
        edge?.alpha((maxOf(x, left) + minOf(x + w, left + width)) / 2f) ?: 1f

    private fun keyboardFocus(): Boolean =
        forced?.focus ?: (tree?.let { it.focused === this && it.focusVisible } == true)

    private fun hoveredIndex(off: Int): Int {
        val f = forced
        val tree = tree
        val i = when {
            !enabled || moved -> -1
            f != null && (f.hover || f.press) -> indexAt(x + f.pointerX * w, y + f.pointerY * h, off)
            f == null && state.hovered && tree != null ->
                indexAt(tree.pointerX, tree.pointerY + tree.scrollAbove(this), off)
            else -> -1
        }
        return if (i >= 0 && enabledMask[i]) i else -1
    }

    override fun dynamic(now: Long): Boolean = animatingWhenDrawn || drawnFocus != keyboardFocus() ||
        drawnHover != hoveredIndex(Math.round((state as StripState).scroll.value(now)))

    override fun narration(): String = buildString {
        label?.takeIf { it.isNotBlank() }?.let { append(it).append(", ") }
        append(if (segmented) "options" else "tabs")
        if (selected in items.indices) {
            val item = items[selected]
            if (item.text.isNotBlank()) append(", ").append(item.text)
            item.count?.let { append(", count ").append(it) }
            item.tag?.takeIf { it.isNotBlank() }?.let { append(", ").append(it) }
            if (item.dot != 0) append(", ").append(item.dotLabel?.takeIf { it.isNotBlank() } ?: "marked")
            append(", ").append(selected + 1).append(" of ").append(n)
            if (!item.enabled) append(", unavailable")
        }
    }

    // ---------------------------------------------------------------- input

    override fun key(key: Int, modifiers: Int): Boolean {
        if (!focusable) return false
        val next = when (key) {
            Keys.LEFT -> StripMath.step(selected, -1, enabledMask)
            Keys.RIGHT -> StripMath.step(selected, 1, enabledMask)
            Keys.HOME -> firstEnabled
            Keys.END -> lastEnabled
            else -> return false
        }
        if (next < 0 || (next == selected && (key == Keys.LEFT || key == Keys.RIGHT))) return false
        showKeyboardFocus()
        if (next != selected) onChange(next)
        else {
            reveal(state as StripState, next, Motion.now())
            drawVersion++
        }
        return true
    }

    override fun activate(): Boolean {
        if (super.activate()) return true
        if (!focusable || focusItem == selected) return false
        showKeyboardFocus()
        onChange(focusItem)
        return true
    }

    private fun showKeyboardFocus() {
        val owner = tree
        if (owner != null && owner.focused === this && !owner.focusVisible) owner.setFocus(this, true)
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val st = state as StripState
        if (st.maxScroll <= 0) return false
        val delta = if (dx != 0f) dx else -dy
        val before = st.scroll.target
        val target = (before + delta * WHEEL).coerceIn(0f, st.maxScroll.toFloat())
        if (target == before) return false
        st.scroll.to(target, SCROLL_MS, Easings.OUT_CUBIC)
        drawVersion++
        return true
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        val off = Math.round((state as StripState).scroll.value())
        downX = px
        downY = py
        downScroll = off.toFloat()
        downIndex = indexAt(px, py, off)
        moved = false
        panning = false
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val dx = px - downX
        val dy = py - downY
        val st = state as StripState
        if (!moved && beyondClickSlop(dx, dy)) {
            moved = true
            panning = st.maxScroll > 0 && abs(dx) >= abs(dy)
        }
        if (panning) {
            st.scroll.snap((downScroll - dx).coerceIn(0f, st.maxScroll.toFloat()))
            drawVersion++
        }
    }

    override fun pointerUp(px: Float, py: Float) {
        val pressed = downIndex
        downIndex = -1
        val dragged = moved || beyondClickSlop(px - downX, py - downY)
        moved = false
        panning = false
        if (dragged || !enabled || pressed < 0 || pressed == selected || !enabledMask[pressed]) return
        val off = Math.round((state as StripState).scroll.value())
        if (indexAt(px, py, off) != pressed) return
        var localY = py
        var ancestor = parent
        while (ancestor != null) {
            localY -= ancestor.scrollOffsetY
            if (ancestor.clips && !ancestor.contains(px, localY)) return
            ancestor = ancestor.parent
        }
        onChange(pressed)
    }

    private fun indexAt(px: Float, py: Float, off: Int): Int =
        if (px >= contentX && px < contentX + contentW && py >= contentY && py < contentY + contentH)
            StripMath.indexAt(px - contentX + off, itemX, itemW, n) else -1

    private fun beyondClickSlop(dx: Float, dy: Float): Boolean = dx * dx + dy * dy >= DRAG_SLOP * DRAG_SLOP

    private companion object {
        val TEXT = TypeStyle(11.5f, 600, 0f, false, 14f)
        val COUNT = TypeStyle(9f, 600, 0f, false, 12f)
        const val SEG_H = 28
        const val TAB_H = 30
        const val NAV_H = 32
        const val NAV_PAD_X = 6
        const val NAV_ITEM_GAP = 5
        const val MARK_INSET = 3
        const val SEG_PAD_X = 13
        const val TAB_PAD_X = 10
        const val TAB_GAP = 4
        const val ICON = 12
        const val ITEM_GAP = 6
        const val COUNT_PAD = 5
        const val COUNT_H = 14
        const val DOT = 4
        const val DOT_TOP = 3
        const val DOT_INSET = 4
        const val FOCUS_INSET = 2
        const val REVEAL_PAD = 12
        const val MARK_MS = 180
        const val SCROLL_MS = 220
        const val WHEEL = 36f
        const val DRAG_SLOP = 4f
        const val FADE = 16f
    }
}

/** What an [OptionStrip] keeps across rebuilds: the marker, scroll position, and per-option hover and selection fades. */
internal class StripState : NodeState() {
    internal val scroll = Tween(0f)
    internal val markX = Tween(0f)
    internal val markW = Tween(0f)
    internal val markA = Tween(0f)
    internal val itemHover = ItemTweens()
    internal val sel = ItemTweens()
    internal var view = -1
    internal var lastSel = -2
    internal var maxScroll = 0
    internal var hadKeyboardFocus = false

    internal fun finishMotion(n: Int) {
        scroll.snap(scroll.target)
        markX.snap(markX.target)
        markW.snap(markW.target)
        markA.snap(markA.target)
        focus.snap(focus.target)
        press.snap(press.target)
        for (i in 0 until n) {
            itemHover[i].snap(itemHover[i].target)
            sel[i].snap(sel[i].target)
        }
    }

    override fun running(now: Long): Boolean =
        super.running(now) || scroll.running(now) || markX.running(now) || markW.running(now) || markA.running(now) || itemHover.running(now) || sel.running(now)
}

/**
 * A segmented control: a pill track with [options], the chosen one marked by a raised pill that slides between them.
 * Arrow keys move the choice while it is focused; too many options for the width scroll (wheel, drag). [onChange]
 * gets the new index; keep it in a [KitState] and pass it back as [selected].
 */
public fun KitBuilder.segmented(options: List<String>, selected: Int, label: String? = null, onChange: (Int) -> Unit): OptionStrip =
    segmentedItems(options.map { StripItem(it) }, selected, label, onChange)

/** [segmented] with full [StripItem]s (icons, disabled options). */
public fun KitBuilder.segmentedItems(items: List<StripItem>, selected: Int, label: String? = null, onChange: (Int) -> Unit): OptionStrip =
    add(OptionStrip(items, selected, StripStyle.SEGMENTED, onChange).also { it.label = label })

/**
 * A tab row: labels (with optional icon and count badge) on a hairline, an accent underline under the chosen one that
 * slides and resizes. Scrolls when the tabs do not fit, like [segmented].
 */
public fun KitBuilder.tabs(items: List<StripItem>, selected: Int, label: String? = null, onChange: (Int) -> Unit): OptionStrip =
    add(OptionStrip(items, selected, StripStyle.TABS, onChange).also { it.label = label })

/** [tabs] of plain [labels]. */
public fun KitBuilder.tabLabels(labels: List<String>, selected: Int, label: String? = null, onChange: (Int) -> Unit): OptionStrip =
    tabs(labels.map { StripItem(it) }, selected, label, onChange)
