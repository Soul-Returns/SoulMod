package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** The three states of a [Checkbox]. */
public enum class CheckValue {
    /** Unchecked. */
    OFF,

    /** Checked. */
    ON,

    /** Some of what it stands for is on, some off (a "select all" over a partly chosen list): a dash. */
    MIXED,
}

/**
 * A checkbox with a label: a rounded box that fills with the accent while its check mark is stroked in from the left
 * (or a dash grows for [CheckValue.MIXED]); the label brightens on hover. A click, or Enter/Space, calls [onChange]
 * with the value the player asked for: a box that is not [CheckValue.ON] turns on, an `ON` one turns off.
 */
public class Checkbox(
    value: CheckValue,
    /** The label; empty for a bare box. */
    public val text: String,
    /** Called with true to turn on, false to turn off. */
    public val onChange: (Boolean) -> Unit,
) : Node() {
    private val initial = value

    /** The state a bound checkbox shows (`checkbox(state, …)`); null shows this build's value. */
    internal var source: KitState<Boolean>? = null

    /** The value: this build's, or the bound state's current one. */
    public val value: CheckValue
        get() {
            val s = source ?: return initial
            return if (s.peek()) CheckValue.ON else CheckValue.OFF
        }

    init {
        onClick = { onChange(this.value != CheckValue.ON) }
        if (text.isNotEmpty()) label = text
    }

    override val radius: Float get() = Tokens.Radius.KBD + 2f

    override fun newState(): NodeState = CheckboxState(value)

    override fun accepts(state: NodeState): Boolean = state is CheckboxState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val tw = if (text.isEmpty()) 0 else GAP + ceil(ctx.textWidth(text, TEXT)).toInt()
        return size(BOX + tw, ROW_H)
    }

    override fun drawSelf(d: KitDraw) {
        val st = state as CheckboxState
        val now = d.now
        val on = value == CheckValue.ON
        val mixed = value == CheckValue.MIXED
        st.fill.to(if (on || mixed) 1f else 0f, Tokens.Motion.QUICK, now = now)
        st.mark.to(if (on) 1f else 0f, Tokens.Motion.QUICK + 60, Easings.OUT_CUBIC, now = now)
        st.dash.to(if (mixed) 1f else 0f, Tokens.Motion.QUICK, Easings.OUT_CUBIC, now = now)
        val t = d.theme
        val hv = st.hover.value(now)
        val pr = st.press.value(now)
        val f = st.fill.value(now)
        val bx = x
        val by = y + (h - BOX) / 2
        val off = Lerp.color(t.surfaceControl, t.surfaceControlHover, hv)
        val onFill = Lerp.color(t.accent, t.accentHover, hv)
        val fill = Lerp.color(Lerp.color(off, 0x2EFFFFFF, pr), Lerp.color(onFill, t.accentDim, pr), f)
        val ring = Lerp.color(Lerp.color(t.borderControl, HOVER_RING, hv), t.accent, f)
        d.panel(bx, by, bx + BOX, by + BOX, BOX_RADIUS, fill, ring)

        val mark = st.mark.value(now)
        if (mark > 0.01f) {
            val outer = d.scissor
            // The stroke is revealed left to right: the box is clipped to the progress.
            val clip = if (mark < 0.999f) d.clipBox(bx, by, ceil(BOX * mark).toInt().coerceAtLeast(1), BOX) else outer
            if (mark >= 0.999f || clip != null) {
                d.scissor = clip
                d.icon(CHECK, bx + (BOX - MARK) / 2f, by + (BOX - MARK) / 2f, MARK.toFloat(), t.textOnAccent, MARK_STROKE)
            }
            d.scissor = outer
        }
        val dash = st.dash.value(now)
        if (dash > 0.01f) {
            val dw = (DASH_W * dash).toInt().coerceAtLeast(1)
            val cx = bx + BOX / 2 - dw / 2
            val cy = by + BOX / 2
            d.panel(cx, cy - 1, cx + dw, cy + 1, SoulPanel.PILL, Lerp.color(0, t.textOnAccent, dash))
        }
        if (text.isNotEmpty()) {
            d.text(text, (bx + BOX + GAP).toFloat(), y + (h - lineHeightOf(TEXT)) / 2f, TEXT, Lerp.color(t.textBody, t.textStrong, hv))
        }
    }

    override fun narration(): String {
        val current = value
        val status = if (current == CheckValue.ON) "checked" else if (current == CheckValue.MIXED) "partly checked" else "unchecked"
        return named(label ?: tooltip, "checkbox") + ", $status" + if (enabled) "" else ", disabled"
    }

    private companion object {
        val TEXT = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val CHECK: KitIcon by lazy { KitIcons["check"] }
        const val BOX = 16
        const val BOX_RADIUS = 5f
        const val GAP = 8
        const val ROW_H = 22
        const val MARK = 12
        const val MARK_STROKE = 2.4f
        const val DASH_W = 8
        const val HOVER_RING = 0x33FFFFFF
    }
}

/** A [Checkbox]'s retained fades: the fill, the check stroke and the dash. */
internal class CheckboxState(value: CheckValue) : NodeState() {
    internal val fill = Tween(if (value == CheckValue.OFF) 0f else 1f)
    internal val mark = Tween(if (value == CheckValue.ON) 1f else 0f)
    internal val dash = Tween(if (value == CheckValue.MIXED) 1f else 0f)

    override fun running(now: Long): Boolean = super.running(now) || fill.running(now) || mark.running(now) || dash.running(now)
}

/** The pure choice logic of a [RadioGroup]. */
internal object RadioMath {
    /** The option an arrow key moves to from [selected] among [n]: [direction] +1/-1, wrapping; with none chosen, the first or last. */
    fun move(selected: Int, direction: Int, n: Int): Int {
        if (n <= 0) return -1
        if (selected !in 0 until n) return if (direction > 0) 0 else n - 1
        return Math.floorMod(selected + direction, n)
    }
}

/**
 * A group of radio buttons, one chosen, as one control: a single Tab stop, the arrow keys move the choice (wrapping),
 * a click chooses. Labels wrap, and the chosen option's row and circle are highlighted. Vertical by default;
 * [horizontal] puts the options in a row. Values flow in ([selected] of this build), [onChange] gets the new index.
 */
public class RadioGroup(
    /** The option labels. */
    public val options: List<String>,
    /** The chosen option's index in this build (out of range: none). */
    public val selected: Int,
    /** Whether the options sit in a row instead of a column. */
    public val horizontal: Boolean,
    /** Called with the index the player chose. */
    public val onChange: (Int) -> Unit,
) : Node() {
    private val n = options.size
    private val naturalWidths = IntArray(n)
    private val minimumWidths = IntArray(n)
    private val itemX = IntArray(n)
    private val itemY = IntArray(n)
    private val itemW = IntArray(n)
    private val itemH = IntArray(n)
    private val lines = arrayOfNulls<List<String>>(n)
    private var naturalWidth = 0
    private var minimumWidth = 0
    private var arrangedWidth = -1

    init {
        shrink = true
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override val drawsFocusRing: Boolean get() = false

    override fun newState(): NodeState = RadioState()

    override fun accepts(state: NodeState): Boolean = state is RadioState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled && n > 0

    override val pressable: Boolean get() = enabled && n > 0

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val gaps = if (horizontal) H_GAP * (n - 1).coerceAtLeast(0) else 0
        naturalWidth = gaps
        minimumWidth = gaps
        for (i in 0 until n) {
            val text = options[i]
            val multiline = '\n' in text
            val labelWidth = if (multiline) text.lineSequence().maxOf { ctx.textWidth(it, TEXT) } else ctx.textWidth(text, TEXT)
            val wordWidth = if (multiline || ' ' in text) text.splitToSequence(' ', '\n').maxOf { ctx.textWidth(it, TEXT) } else labelWidth
            val natural = CHROME + ceil(maxOf(labelWidth, wordWidth)).toInt()
            val minimum = CHROME + ceil(wordWidth).toInt()
            naturalWidths[i] = natural
            minimumWidths[i] = minimum
            naturalWidth = if (horizontal) naturalWidth + natural else maxOf(naturalWidth, natural)
            minimumWidth = if (horizontal) minimumWidth + minimum else maxOf(minimumWidth, minimum)
        }
        val measured = if (width >= 0 && !horizontal) maxW else minOf(naturalWidth, maxW).coerceAtLeast(minimumWidth)
        return size(measured, arrange(measured, ctx))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minimumWidth

    override fun layoutContent(ctx: LayoutContext) {
        if (arrangedWidth != contentW) arrange(contentW, ctx)
    }

    private fun arrange(width: Int, ctx: LayoutContext): Int {
        arrangedWidth = width
        val flexible = naturalWidth - minimumWidth
        val over = if (horizontal) (naturalWidth - width).coerceIn(0, flexible) else 0
        var usedFlex = 0
        var cut = 0
        var pos = 0
        var tallest = 0
        for (i in 0 until n) {
            val natural = naturalWidths[i]
            val iw = if (!horizontal) width else if (over == 0) natural else {
                // Remove space in proportion to what each option can give up, carrying the rounding across the row.
                usedFlex += natural - minimumWidths[i]
                val nextCut = (usedFlex.toLong() * over / flexible).toInt()
                val widthAfterCut = natural - (nextCut - cut)
                cut = nextCut
                widthAfterCut
            }
            val text = options[i]
            val wrapped = if (iw >= natural && '\n' !in text) null else Wrap.lines(text, (iw - CHROME).coerceAtLeast(1), TEXT, ctx)
            lines[i] = wrapped
            val ih = maxOf(ITEM_H, (wrapped?.size ?: 1) * LINE_H + 2 * PAD_Y)
            itemX[i] = if (horizontal) pos else 0
            itemY[i] = if (horizontal) 0 else pos
            itemW[i] = iw
            itemH[i] = ih
            pos += if (horizontal) iw + H_GAP else ih + V_GAP
            tallest = maxOf(tallest, ih)
        }
        if (horizontal) {
            for (i in 0 until n) itemH[i] = tallest
            return tallest
        }
        return (pos - V_GAP).coerceAtLeast(0)
    }

    private fun indexAt(px: Float, py: Float): Int {
        if (!contains(px, py)) return -1
        val rx = px - contentX
        val ry = py - contentY
        for (i in 0 until n) {
            val left = itemX[i]
            val top = itemY[i]
            if (rx >= left && rx < left + itemW[i] && ry >= top && ry < top + itemH[i]) return i
        }
        return -1
    }

    override fun drawSelf(d: KitDraw) {
        val st = state as RadioState
        val now = d.now
        val t = d.theme
        st.dot.ensure(n, selected)
        st.itemHover.ensure(n, -1)
        val px = pointerXOn(d, this)
        val py = pointerYOn(d, this)
        val hi = if (px == null || py == null || !enabled) -1 else indexAt(px, py)
        val press = st.press.value(now)
        for (i in 0 until n) {
            st.dot[i].to(if (i == selected) 1f else 0f, Tokens.Motion.QUICK + 100, if (i == selected) Easings.POP else Easings.OUT_CUBIC, now = now)
            val hover = if (i == hi) 1f else 0f
            if (forced == null) st.itemHover[i].to(hover, Tokens.Motion.HOVER, now = now) else st.itemHover[i].snap(hover)
        }
        for (i in 0 until n) {
            val ix = contentX + itemX[i]
            val iy = contentY + itemY[i]
            val ih = itemH[i]
            val cx = ix + PAD_X
            val cy = iy + (ih - CIRCLE) / 2
            val hv = st.itemHover[i].value(now)
            val dot = st.dot[i].value(now)
            val on = dot.coerceIn(0f, 1f)
            val atPress = if (i == st.down || forced?.press == true) press * hv else 0f
            val highlight = maxOf(on, hv)
            if (highlight > 0f) {
                d.panel(ix, iy, ix + itemW[i], iy + ih, radius, Lerp.color(0, t.surfaceRowHover, highlight))
            }
            val fill = Lerp.color(t.surfaceField, t.surfaceControlHover, atPress)
            val ring = Lerp.color(t.textDim, t.accentLight, on)
            d.panel(cx, cy, cx + CIRCLE, cy + CIRCLE, SoulPanel.PILL, fill, ring)
            if (dot > 0.01f) {
                val r = DOT_R * dot
                val c = cx + CIRCLE / 2f
                val m = cy + CIRCLE / 2f
                val left = Math.round(c - r)
                val right = Math.round(c + r)
                if (right > left) {
                    d.panel(left, Math.round(m - r), right, Math.round(m + r), SoulPanel.PILL, Lerp.color(0, t.accentLight, on))
                }
            }
            val color = Lerp.color(t.textBody, t.textStrong, highlight)
            val tx = (cx + CIRCLE + GAP).toFloat()
            val wrapped = lines[i]
            if (wrapped == null) {
                d.text(options[i], tx, iy + (ih - LINE_H) / 2f, TEXT, color)
            } else {
                val top = iy + (ih - wrapped.size * LINE_H) / 2f
                for (line in wrapped.indices) d.text(wrapped[line], tx, top + line * LINE_H, TEXT, color)
            }
        }
    }

    override fun drawChildren(d: KitDraw) {
        // The row's focus ring is independent of the cached selection drawing, like the tree's focus ring.
        if (d.tree.focused !== this && forced?.focus != true) return
        val focus = state.focus.value(d.now)
        if (n == 0 || focus <= 0.01f) return
        val i = if (selected in 0 until n) selected else 0
        val x0 = contentX + itemX[i]
        val y0 = contentY + itemY[i]
        d.panel(x0 - 1, y0 - 1, x0 + itemW[i] + 1, y0 + itemH[i] + 1, SoulPanel.outer(radius, 1f),
            0, Lerp.color(0, d.theme.accentLight, focus), Tokens.Stroke.HAIRLINE * 2f)
    }

    override fun dynamic(now: Long): Boolean = state.hovered && forced == null

    override fun narration(): String =
        named(label, "radio group") + (if (selected in 0 until n) ", ${options[selected]}, ${selected + 1} of $n" else ", none selected") +
            if (enabled) "" else ", disabled"

    override fun key(key: Int, modifiers: Int): Boolean {
        if (!enabled || n == 0) return false
        if (key == Keys.SPACE) {
            if (selected !in 0 until n) onChange(0)
            return true
        }
        val dir = if (key == Keys.LEFT || key == Keys.UP) -1 else if (key == Keys.RIGHT || key == Keys.DOWN) 1 else return false
        val next = RadioMath.move(selected, dir, n)
        if (next >= 0 && next != selected) onChange(next)
        return true
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        (state as RadioState).down = indexAt(px, py)
        return true
    }

    override fun pointerUp(px: Float, py: Float) {
        val st = state as RadioState
        val i = indexAt(px, py)
        val down = st.down
        st.down = -1
        if (enabled && i >= 0 && i == down && i != selected) onChange(i)
    }

    private companion object {
        val TEXT = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val LINE_H = lineHeightOf(TEXT)
        const val CIRCLE = 16
        const val DOT_R = 4f
        const val GAP = 8
        const val PAD_X = 6
        const val PAD_Y = 3
        const val CHROME = 2 * PAD_X + CIRCLE + GAP
        const val ITEM_H = 28
        const val V_GAP = 4
        const val H_GAP = 6
    }
}

/** A [RadioGroup]'s retained dots and hover fades. */
internal class RadioState : NodeState() {
    internal val dot = ItemTweens()
    internal val itemHover = ItemTweens()
    internal var down = -1

    override fun running(now: Long): Boolean = super.running(now) || dot.running(now) || itemHover.running(now)
}

/** A checkbox with [label], on when [checked]; [onChange] gets the new value. */
public fun KitBuilder.checkbox(checked: Boolean, label: String, onChange: (Boolean) -> Unit): Checkbox =
    add(Checkbox(if (checked) CheckValue.ON else CheckValue.OFF, label, onChange))

/**
 * A checkbox bound to [state]: it shows the state's value and a click writes it (then calls [onChange], if given). The
 * page around it does not rebuild when the value changes; only the box redraws.
 */
public fun KitBuilder.checkbox(state: KitState<Boolean>, label: String, onChange: ((Boolean) -> Unit)? = null): Checkbox {
    val c = Checkbox(if (state.peek()) CheckValue.ON else CheckValue.OFF, label) { v -> state.value = v; onChange?.invoke(v) }
    c.source = state
    c.bindState(state)
    return add(c)
}

/** A checkbox that can show [CheckValue.MIXED]; [onChange] gets true when the player turns it on (from off or mixed). */
public fun KitBuilder.checkbox(value: CheckValue, label: String, onChange: (Boolean) -> Unit): Checkbox =
    add(Checkbox(value, label, onChange))

/** A radio group of [options] with option [selected] chosen; [horizontal] lays it out in a row. */
public fun KitBuilder.radioGroup(options: List<String>, selected: Int, horizontal: Boolean = false, label: String? = null, onChange: (Int) -> Unit): RadioGroup =
    add(RadioGroup(options, selected, horizontal, onChange).also { it.label = label })
