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
            d.panel(cx, cy - 1, cx + dw, cy + 1, SoulPanel.PILL, d.color(t.textOnAccent, dash))
        }
        if (text.isNotEmpty()) {
            d.text(text, (bx + BOX + GAP).toFloat(), y + (h - lineHeightOf(TEXT)) / 2f, TEXT, Lerp.color(t.textBody, t.textStrong, hv))
        }
    }

    override fun narration(): String = (label ?: "") + (if (value == CheckValue.ON) ": checked" else if (value == CheckValue.MIXED) ": partly checked" else ": unchecked")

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
 * a click chooses. The chosen circle's dot grows in with a small overshoot. Vertical by default; [horizontal] puts the
 * options in a row. Values flow in ([selected] of this build), [onChange] gets the new index.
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
    private val itemX = IntArray(n)
    private val itemW = IntArray(n)

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun newState(): NodeState = RadioState()

    override fun accepts(state: NodeState): Boolean = state is RadioState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled && n > 0

    override val pressable: Boolean get() = enabled && n > 0

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var x = 0
        var widest = 0
        for (i in 0 until n) {
            val w = CIRCLE + GAP + ceil(ctx.textWidth(options[i], TEXT)).toInt()
            itemW[i] = w
            itemX[i] = if (horizontal) x else 0
            x += w + H_GAP
            widest = maxOf(widest, w)
        }
        if (horizontal) return size((x - H_GAP).coerceAtLeast(0), ITEM_H)
        return size(widest, n * ITEM_H + (n - 1).coerceAtLeast(0) * V_GAP)
    }

    private fun indexAt(px: Float, py: Float): Int {
        if (n <= 0) return -1
        if (horizontal) return StripMath.indexAt(px - x, itemX, itemW, n)
        return ((py - y) / (ITEM_H + V_GAP)).toInt().coerceIn(0, n - 1)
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
            st.itemHover[i].to(if (i == hi) 1f else 0f, Tokens.Motion.HOVER, now = now)
        }
        for (i in 0 until n) {
            val ix = if (horizontal) x + itemX[i] else x
            val iy = if (horizontal) y else y + i * (ITEM_H + V_GAP)
            val cy = iy + (ITEM_H - CIRCLE) / 2
            val hv = st.itemHover[i].value(now)
            val dot = st.dot[i].value(now)
            val sel = if (i == selected) 1f else 0f
            val on = st.dot[i].value(now).coerceIn(0f, 1f)
            val pr = press * hv
            val fill = Lerp.color(Lerp.color(Lerp.color(t.surfaceControl, t.surfaceControlHover, hv), 0x2EFFFFFF, pr), d.color(t.accent, 0.16f), on)
            val ring = Lerp.color(Lerp.color(t.borderControl, HOVER_RING, hv), t.accent, on)
            d.panel(ix, cy, ix + CIRCLE, cy + CIRCLE, SoulPanel.PILL, fill, ring)
            if (dot > 0.01f) {
                val r = DOT_R * dot
                val c = ix + CIRCLE / 2f
                val m = cy + CIRCLE / 2f
                d.panel(Math.round(c - r), Math.round(m - r), Math.round(c + r), Math.round(m + r), SoulPanel.PILL, d.color(t.accent, minOf(1f, dot)))
            }
            val textColor = Lerp.color(Lerp.color(t.textBody, t.textStrong, hv), t.textStrong, sel)
            d.text(options[i], (ix + CIRCLE + GAP).toFloat(), iy + (ITEM_H - lineHeightOf(TEXT)) / 2f, TEXT, textColor)
        }
    }

    override fun dynamic(now: Long): Boolean = state.hovered && forced == null

    override fun narration(): String =
        (label ?: "") + ", radio group" + if (selected in 0 until n) ", ${options[selected]}, ${selected + 1} of $n" else ""

    override fun key(key: Int, modifiers: Int): Boolean {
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
        if (i >= 0 && i == st.down && i != selected) onChange(i)
        st.down = -1
    }

    private companion object {
        val TEXT = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        const val CIRCLE = 16
        const val DOT_R = 4f
        const val GAP = 8
        const val ITEM_H = 22
        const val V_GAP = 2
        const val H_GAP = 18
        const val HOVER_RING = 0x33FFFFFF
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
