package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Spring
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.EdgeFade
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.ShadowStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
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
    /** The tint of a 5 px dot at the option's top right, or 0 for none. */
    public val dot: Int = 0,
    /** A short word in small caps on an accent wash after the label (NEW), or null. */
    public val tag: String? = null,
)

/** How an [OptionStrip] looks. */
public enum class StripStyle {
    /** A pill track holding the options, a raised pill marks the chosen one; options share spare width equally. */
    SEGMENTED,

    /** Labels on a hairline baseline, an accent underline marks the chosen one (it slides and resizes). */
    TABS,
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

    /** The option at [x] (content coordinates); outside the options the nearest end, -1 when there are none. */
    fun indexAt(x: Float, itemX: IntArray, itemW: IntArray, n: Int): Int {
        if (n <= 0) return -1
        if (x < itemX[0]) return 0
        for (i in 0 until n) if (x < itemX[i] + itemW[i] + (if (i + 1 < n) (itemX[i + 1] - itemX[i] - itemW[i]) / 2 else Int.MAX_VALUE / 2)) return i
        return n - 1
    }

    /** The next enabled option from [selected] in [direction] (+1/-1), or [selected] when there is none. */
    fun step(selected: Int, direction: Int, enabled: BooleanArray): Int {
        var i = selected + direction
        if (selected < 0) i = if (direction > 0) 0 else enabled.size - 1
        while (i in enabled.indices) {
            if (enabled[i]) return i
            i += direction
        }
        return selected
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
        val left = (itemX - pad).toFloat()
        val right = (itemX + itemW + pad).toFloat()
        val s = if (left < scroll) left else if (right > scroll + view) right - view else scroll
        return s.coerceIn(0f, max)
    }
}

/**
 * Options in a row, one chosen: the segmented control ([StripStyle.SEGMENTED]) and the tab row ([StripStyle.TABS]) are
 * this one node. The chosen option's marker slides (a spring) and, for tabs, resizes to the new option; arrow keys move
 * the choice while focused; a click or tap chooses. When the options need more width than the node has, the row
 * scrolls: the wheel and a drag move it and the chosen option is kept in view.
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
    private val n = items.size
    private val natural = IntArray(n)
    private val itemX = IntArray(n)
    private val itemW = IntArray(n)
    private val enabledMask = BooleanArray(n) { items[it].enabled }
    private var contentLen = 0

    init {
        shrink = true
    }

    override val radius: Float get() = if (tabs) Tokens.Radius.CONTROL else SoulPanel.PILL

    override fun newState(): NodeState = StripState()

    override fun accepts(state: NodeState): Boolean = state is StripState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled && enabledMask.any { it }

    override val pressable: Boolean get() = enabled

    private val pad: Int get() = if (tabs) 0 else TRACK_PAD
    private val gap: Int get() = if (tabs) TAB_GAP else 0
    private val rowH: Int get() = if (tabs) TAB_H else SEG_H
    private val itemPadX: Int get() = if (tabs) TAB_PAD_X else SEG_PAD_X

    private fun itemNatural(i: Int, ctx: LayoutContext): Int {
        val it = items[i]
        var w = itemPadX * 2 + ceil(ctx.textWidth(it.text, TEXT)).toInt()
        if (it.icon != null) w += ICON + if (it.text.isEmpty()) 0 else ICON_GAP
        val c = it.count
        if (c != null) w += COUNT_GAP + ceil(ctx.textWidth(c.toString(), COUNT)).toInt() + COUNT_PAD * 2
        val tag = it.tag
        if (tag != null) w += COUNT_GAP + ceil(ctx.textWidth(tag, COUNT)).toInt() + COUNT_PAD * 2
        return w
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var sum = 0
        for (i in 0 until n) {
            natural[i] = itemNatural(i, ctx)
            sum += natural[i]
        }
        val total = pad * 2 + sum + gap * (n - 1).coerceAtLeast(0)
        return size(minOf(total, maxW), rowH)
    }

    /** A strip can always give up width and scroll. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minOf(natural, MIN_VIEW)

    override fun layoutContent(ctx: LayoutContext) {
        val view = contentW
        contentLen = StripMath.layout(natural, n, view, pad, gap, !tabs, itemX, itemW)
        val st = state as StripState
        st.maxScroll = (contentLen - view).coerceAtLeast(0)
        if (!st.placed) {
            val sel = selected
            st.scroll.snap(if (sel in 0 until n) StripMath.reveal(0f, itemX[sel], itemW[sel], view, contentLen, REVEAL_PAD) else 0f)
        } else if (st.scroll.target > st.maxScroll) {
            st.scroll.snap(st.maxScroll.toFloat())
        }
    }

    // ---------------------------------------------------------------- drawing

    private fun markerX(i: Int): Float = (if (tabs) itemX[i] + itemPadX else itemX[i] + MARK_INSET).toFloat()

    private fun markerW(i: Int): Float = (if (tabs) itemW[i] - itemPadX * 2 else itemW[i] - MARK_INSET * 2).toFloat()

    private fun sync(st: StripState, now: Long) {
        val first = !st.placed
        st.itemHover.ensure(n, -1)
        st.sel.ensure(n, selected)
        val has = selected in 0 until n
        if (has) {
            if (first) {
                st.markX.snap(markerX(selected))
                st.markW.snap(markerW(selected))
                st.markA.snap(1f)
            } else {
                st.markX.to(markerX(selected), now)
                st.markW.to(markerW(selected), now)
                st.markA.to(1f, Tokens.Motion.QUICK, now = now)
            }
        } else {
            st.markA.to(0f, Tokens.Motion.QUICK, now = now)
        }
        for (i in 0 until n) st.sel[i].to(if (i == selected) 1f else 0f, Tokens.Motion.QUICK, now = now)
        if (st.lastSel != selected) {
            st.lastSel = selected
            if (!first && has && st.maxScroll > 0) {
                st.scroll.to(StripMath.reveal(st.scroll.target, itemX[selected], itemW[selected], contentW, contentLen, REVEAL_PAD), SCROLL_MS, Easings.OUT_CUBIC, now = now)
            }
        }
        st.placed = true
    }

    override fun drawSelf(d: KitDraw) {
        val st = state as StripState
        val now = d.now
        sync(st, now)
        val t = d.theme
        val off = Math.round(st.scroll.value(now))
        val overflow = st.maxScroll > 0
        val outerClip = d.scissor
        if (!tabs) d.panel(x, y, x + w, y + h, SoulPanel.PILL, t.surfaceField, t.borderControl)
        else d.panel(x, y + h - 1, x + w, y + h, 0f, t.borderControl)
        if (overflow) {
            d.scissor = d.clipBox(x, y, w, h) ?: return
            // Labels past the edges fade out instead of ending mid-letter; each side only while there is more beyond it.
            // Clear FADE_END in from the clip: text alpha is per glyph corner, so a glyph across the edge still ends at 0.
            d.fade = EdgeFade(
                x + FADE_END, x + w - FADE_END, FADE,
                (off / FADE).coerceIn(0f, 1f), ((st.maxScroll - off) / FADE).coerceIn(0f, 1f),
            )
        }
        val fade = d.fade

        val px = pointerXOn(d, this)
        val hi = if (px == null || !enabled) -1 else StripMath.indexAt(px - x + off, itemX, itemW, n)
        for (i in 0 until n) st.itemHover[i].to(if (i == hi && enabledMask[i]) 1f else 0f, Tokens.Motion.HOVER, now = now)
        val press = st.press.value(now)

        // Marker: under the labels.
        val ma = st.markA.value(now)
        if (ma > 0.01f) {
            val mx = x + Math.round(st.markX.value(now)) - off
            val mw = Math.round(st.markW.value(now))
            val fa = ma * (fade?.alpha(mx + mw / 2f) ?: 1f)
            if (tabs) {
                val y1 = y + h
                d.glow(mx, y1 - 2, mx + mw, y1, SoulPanel.PILL, 7f, d.color(t.accent, 0.35f * fa))
                d.panel(mx, y1 - 2, mx + mw, y1, SoulPanel.PILL, d.color(t.accent, fa))
            } else {
                val y0 = y + MARK_INSET
                val y1 = y + h - MARK_INSET
                d.shadow(mx, y0, mx + mw, y1, SoulPanel.PILL, MARK_SHADOW, fa)
                d.panel(mx, y0, mx + mw, y1, SoulPanel.PILL, d.color(t.surfaceControlHover, fa), d.color(t.borderWindowHighlight, fa))
            }
        }

        for (i in 0 until n) {
            val ix = x + itemX[i] - off
            val iw = itemW[i]
            if (ix + iw < x || ix > x + w) continue
            val it = items[i]
            val hv = st.itemHover[i].value(now)
            val sv = st.sel[i].value(now)
            if (hv > 0.01f) {
                val fa = fade?.alpha(ix + iw / 2f) ?: 1f
                val lit = d.color(t.surfaceRowHover, hv * (1f - sv) * fa)
                val pressed = d.color(PRESS_WASH, hv * press * fa)
                if (tabs) {
                    d.panel(ix, y + 3, ix + iw, y + h - 6, Tokens.Radius.ROW, lit)
                    d.panel(ix, y + 3, ix + iw, y + h - 6, Tokens.Radius.ROW, pressed)
                } else {
                    // Inset like the marker on every side, so the pill keeps clear of the track's ends.
                    d.panel(ix + MARK_INSET, y + MARK_INSET, ix + iw - MARK_INSET, y + h - MARK_INSET, SoulPanel.PILL, lit)
                    d.panel(ix + MARK_INSET, y + MARK_INSET, ix + iw - MARK_INSET, y + h - MARK_INSET, SoulPanel.PILL, pressed)
                }
            }
            val color = if (!enabledMask[i]) t.textFaint else Lerp.color(Lerp.color(t.textDim, t.textBody, hv), t.textStrong, sv)
            var cx = ix + itemPadX.toFloat() + (iw - natural[i]) / 2f
            val ty = y + ((if (tabs) h - 2 else h) - lineHeightOf(TEXT)) / 2f
            val ic = it.icon
            if (ic != null) {
                d.icon(ic, cx, y + ((if (tabs) h - 2 else h) - ICON) / 2f, ICON.toFloat(), color)
                cx += ICON + if (it.text.isEmpty()) 0 else ICON_GAP
            }
            d.text(it.text, cx, ty, TEXT, color)
            var bx = (cx + ceil(d.textWidth(it.text, TEXT)).toInt() + COUNT_GAP).toInt()
            val by = y + ((if (tabs) h - 2 else h) - COUNT_H) / 2
            val c = it.count
            if (c != null) {
                val label = c.toString()
                val bw = ceil(d.textWidth(label, COUNT)).toInt() + COUNT_PAD * 2
                val bc = Lerp.color(COUNT_WASH, d.color(t.accent, 0.25f), sv)
                d.panel(bx, by, bx + bw, by + COUNT_H, SoulPanel.PILL, if (fade == null) bc else fade.apply(bc, bx + bw / 2f))
                d.text(label, bx + COUNT_PAD.toFloat(), by + (COUNT_H - lineHeightOf(COUNT)) / 2f, COUNT, Lerp.color(t.textDim, t.accentLight, sv))
                bx += bw + COUNT_GAP
            }
            val tag = it.tag
            if (tag != null) {
                val bw = ceil(d.textWidth(tag, COUNT)).toInt() + COUNT_PAD * 2
                val bc = d.color(t.accent, 0.2f)
                d.panel(bx, by, bx + bw, by + COUNT_H, SoulPanel.PILL, if (fade == null) bc else fade.apply(bc, bx + bw / 2f))
                d.text(tag, bx + COUNT_PAD.toFloat(), by + (COUNT_H - lineHeightOf(COUNT)) / 2f, COUNT, t.accentLight)
            }
            if (it.dot != 0) {
                val dx = ix + iw - DOT_INSET - DOT
                val dy = y + (if (tabs) 4 else MARK_INSET + 2)
                val dc = d.color(it.dot, fade?.alpha(dx.toFloat()) ?: 1f)
                d.panel(dx, dy, dx + DOT, dy + DOT, SoulPanel.PILL, dc)
            }
        }
        d.scissor = outerClip
        d.fade = null
    }

    override fun dynamic(now: Long): Boolean = state.hovered && forced == null

    override fun narration(): String {
        val sel = if (selected in 0 until n) ", ${items[selected].text}, ${selected + 1} of $n" else ""
        return (label ?: "") + (if (tabs) ", tabs" else ", options") + sel
    }

    // ---------------------------------------------------------------- input

    override fun key(key: Int, modifiers: Int): Boolean {
        val next = if (key == Keys.LEFT) StripMath.step(selected, -1, enabledMask)
        else if (key == Keys.RIGHT) StripMath.step(selected, 1, enabledMask)
        else if (key == Keys.HOME) StripMath.edge(enabledMask, false)
        else if (key == Keys.END) StripMath.edge(enabledMask, true)
        else return false
        if (next < 0 || next == selected) return false
        onChange(next)
        return true
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val st = state as StripState
        if (st.maxScroll <= 0) return false
        val target = (st.scroll.target + (dx - dy) * WHEEL).coerceIn(0f, st.maxScroll.toFloat())
        if (target == st.scroll.target) return false
        st.scroll.to(target, SCROLL_MS, Easings.OUT_CUBIC)
        return true
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        val st = state as StripState
        st.downX = px
        st.downScroll = st.scroll.value()
        st.moved = false
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val st = state as StripState
        if (st.maxScroll <= 0) return
        if (!st.moved && kotlin.math.abs(px - st.downX) < DRAG_SLOP) return
        st.moved = true
        st.scroll.snap((st.downScroll - (px - st.downX)).coerceIn(0f, st.maxScroll.toFloat()))
        drawVersion++
    }

    override fun pointerUp(px: Float, py: Float) {
        val st = state as StripState
        if (st.moved) {
            st.moved = false
            return
        }
        val i = StripMath.indexAt(px - x + st.scroll.value(), itemX, itemW, n)
        if (i >= 0 && i != selected && enabledMask[i]) onChange(i)
    }

    private companion object {
        val TEXT = TypeStyle(11.5f, 600, 0f, false, 14f)
        val COUNT = TypeStyle(9.5f, 600, 0f, false, 12f)
        val MARK_SHADOW = ShadowStyle(1f, 6f, 0x66000000)
        const val PRESS_WASH = 0x1AFFFFFF
        const val COUNT_WASH = 0x14FFFFFF
        const val SEG_H = 28
        const val TAB_H = 30
        const val TRACK_PAD = 0
        const val MARK_INSET = 3
        const val SEG_PAD_X = 13
        const val TAB_PAD_X = 10
        const val TAB_GAP = 4
        const val ICON = 12
        const val ICON_GAP = 6
        const val COUNT_GAP = 6
        const val COUNT_PAD = 5
        const val COUNT_H = 14
        const val DOT = 5
        const val DOT_INSET = 6
        const val MIN_VIEW = 56
        const val REVEAL_PAD = 12
        const val SCROLL_MS = 220
        const val WHEEL = 36f
        const val DRAG_SLOP = 3f
        const val FADE = 36f
        const val FADE_END = 6f
    }
}

/** What an [OptionStrip] keeps across rebuilds: the marker's springs, the scroll position, per-option hover and selection fades. */
internal class StripState : NodeState() {
    internal val scroll = Tween(0f)
    internal val markX = Spring(0f)
    internal val markW = Spring(0f)
    internal val markA = Tween(0f)
    internal val itemHover = ItemTweens()
    internal val sel = ItemTweens()
    internal var placed = false
    internal var lastSel = -2
    internal var maxScroll = 0
    internal var downX = 0f
    internal var downScroll = 0f
    internal var moved = false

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
