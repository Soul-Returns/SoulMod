package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.abs
import kotlin.math.ceil

/**
 * A slider: a track with the part up to the value filled in the accent, a knob that grows on hover and press, and the
 * value as text at the right (made by [format]). Drag the knob, click the track to jump there, or use the keyboard:
 * arrows move one step (a hundredth of the range when continuous), PageUp/PageDown a tenth, Home/End the ends. All
 * values go through [SliderMath] (clamped to `min..max`, snapped to [step] except for [resetValue]).
 *
 * Values flow in ([value] of this build) and out ([onChange]). By default [onChange] fires while dragging, on every new
 * snapped value. With [applyOnRelease] the knob and the label follow the pointer but [onChange] fires once, when the
 * button is released (keyboard steps still fire at once): for a value whose change is costly (a font size, a world
 * setting). [ticks] marks the stops of a stepped slider under the track.
 */
public class Slider(
    value: Double,
    /** Smallest value. */
    public val min: Double,
    /** Largest value. */
    public val max: Double,
    /** Distance between stops; 0 or less is continuous. */
    public val step: Double,
    /** Makes the label text of a value. */
    public val format: (Double) -> String,
    /** Called with the new (clamped, snapped) value. */
    public val onChange: (Double) -> Unit,
) : Node() {
    /** Shows marks below a stepped slider; dense ranges show a subset of stops. */
    public var ticks: Boolean = false

    /** Fire [onChange] once on release instead of while dragging. */
    public var applyOnRelease: Boolean = false

    /** Whether the value is shown at the right. */
    public var showValue: Boolean = true

    /**
     * Optional reference marked on the track. Double-click or press Backspace to restore it, clamped to the range
     * but not rounded to [step]: the original value can be more precise than the control.
     */
    public var resetValue: Double? = null
        set(value) {
            field = value?.let { SliderMath.snap(it, min, max, 0.0) }
            drawVersion++
        }

    private val initial = value

    /** The state a bound slider shows (`slider(state, …)`); null shows this build's value. */
    internal var source: KitState<Double>? = null

    /** The value: this build's, or the bound state's current one. */
    public val value: Double get() = source?.peek() ?: initial

    private var labelW = 0

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun newState(): NodeState = SliderState(SliderMath.fraction(value, min, max))

    override fun accepts(state: NodeState): Boolean = state is SliderState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override val pressable: Boolean get() = enabled

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        labelW = if (showValue) ceil(maxOf(ctx.textWidth(format(min), TEXT), ctx.textWidth(format(max), TEXT), ctx.textWidth(format(value), TEXT))).toInt() else 0
        return size(minOf(NATURAL_W + labelW, maxW), ROW_H)
    }

    /** A slider can be as narrow as its knob travel plus the label. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int =
        minOf(natural, MIN_TRACK + if (showValue) labelW + LABEL_GAP else 0)

    private val trackWidth: Int get() = (w - if (showValue) labelW + LABEL_GAP else 0).coerceAtLeast(0)
    private val trackInset: Int get() = minOf(KNOB_MAX / 2 + 1, trackWidth / 2)
    private val trackX0: Int get() = x + trackInset
    private val trackX1: Int get() = x + trackWidth - trackInset

    private fun valueOf(px: Float): Double {
        val span = (trackX1 - trackX0).coerceAtLeast(1)
        return SliderMath.valueAt((px - trackX0) / span, min, max, step)
    }

    /** The value shown now: the dragged one while dragging, else this build's. */
    private fun shown(st: SliderState): Double = if (st.dragging) st.dragValue else currentValue()

    private fun currentValue(): Double {
        val v = value
        return if (v == resetValue) v else SliderMath.snap(v, min, max, step)
    }

    // ---------------------------------------------------------------- drawing

    override fun drawSelf(d: KitDraw) {
        val st = state as SliderState
        val now = d.now
        val t = d.theme
        val v = shown(st)
        if (!st.dragging) st.pos.to(SliderMath.fraction(v, min, max), Tokens.Motion.QUICK, Easings.OUT_CUBIC, now = now)
        val frac = st.pos.value(now)
        val hv = st.hover.value(now)
        val pr = st.press.value(now)
        val grab = if (st.dragging) maxOf(pr, 1f) else pr

        val x0 = trackX0
        val x1 = trackX1
        val hasTicks = ticks && step > 0.0 && max > min && x1 > x0
        val cy = y + h / 2 - if (hasTicks) TICK_LIFT else 0
        val kx = x0 + Math.round((x1 - x0) * frac)
        // Track and filled part.
        d.panel(x0 - KNOB_MAX / 2, cy - TRACK_H / 2, x1 + KNOB_MAX / 2, cy + TRACK_H / 2, SoulPanel.PILL, t.surfaceSwitchOff)
        val fillEnd = kx
        if (fillEnd > x0 - KNOB_MAX / 2) d.panel(x0 - KNOB_MAX / 2, cy - TRACK_H / 2, fillEnd, cy + TRACK_H / 2, SoulPanel.PILL, Lerp.color(t.accent, t.accentHover, hv))
        if (hasTicks) {
            val top = cy + KNOB_MAX / 2 + TICK_THUMB_GAP
            SliderMath.ticks(min, max, step, x1 - x0) { stop ->
                val tx = x0 + Math.round((x1 - x0) * SliderMath.fraction(stop, min, max))
                d.panel(tx, top, tx + 1, top + TICK_H, SoulPanel.PILL, if (tx <= kx) t.accent else t.textDim)
            }
        }
        resetValue?.let {
            val mark = x0 + Math.round((x1 - x0) * SliderMath.fraction(it, min, max))
            d.panel(mark, cy - 5, mark + 1, cy + 5, 0f, t.textSecondary)
        }
        // Knob: grows with hover and press, glows with the accent.
        val r = (KNOB_MIN + (KNOB_MAX - KNOB_MIN) * (0.55f * hv + 0.45f * grab)) / 2f
        val ir = Math.round(r)
        if (hv > 0.01f || grab > 0.01f) {
            d.glow(kx - ir, cy - ir, kx + ir, cy + ir, SoulPanel.PILL, 8f, d.color(t.accent, 0.45f * maxOf(hv * 0.6f, grab)))
        }
        d.panel(kx - ir, cy - ir, kx + ir, cy + ir, SoulPanel.PILL, Lerp.color(0xFFE8EAF0.toInt(), 0xFFFFFFFF.toInt(), maxOf(hv, grab)), Lerp.color(0x33000000, d.color(t.accent, 0.9f), grab))
        // Value label, cached while the value does not change.
        if (showValue) {
            if (st.labelFor != v || st.labelText == null) {
                st.labelFor = v
                st.labelText = format(v)
            }
            val text = st.labelText!!
            val tw = ceil(d.textWidth(text, TEXT)).toInt()
            d.text(text, (x + w - tw).toFloat(), y + (h - lineHeightOf(TEXT)) / 2f, TEXT, Lerp.color(t.textSecondary, t.textStrong, maxOf(hv, grab)))
        }
    }

    override fun narration(): String = (label ?: "") + ", slider, " + format(shown(state as SliderState))

    // ---------------------------------------------------------------- input

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        val st = state as SliderState
        val current = currentValue()
        val now = Motion.now()
        val reset = resetValue
        st.resetting = reset != null && now - st.clickAt in 0L..400L && abs(px - st.clickX) <= 4f && abs(py - st.clickY) <= 4f
        if (reset != null) {
            st.clickAt = if (st.resetting) Long.MIN_VALUE else now
            st.clickX = px
            st.clickY = py
            if (st.resetting) {
                st.dragging = true
                move(st, reset, true)
                return true
            }
        }
        val moving = st.pos.running(now)
        val fraction = if (moving) st.pos.value(now) else SliderMath.fraction(current, min, max)
        val center = trackX0 + Math.round((trackX1 - trackX0) * fraction)
        st.dragging = true
        st.grabbed = abs(px - center) <= KNOB_MAX / 2
        if (st.grabbed) {
            st.grabX = px
            st.grabValue = if (moving) min + fraction * (max - min) else current
            st.dragValue = current
            st.pos.snap(fraction)
        } else {
            move(st, valueOf(px), true)
        }
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val st = state as SliderState
        if (!st.dragging || st.resetting) return
        if (resetValue != null && (abs(px - st.clickX) > 4f || abs(py - st.clickY) > 4f)) st.clickAt = Long.MIN_VALUE
        val next = if (st.grabbed) {
            val delta = (px - st.grabX) * (max - min) / (trackX1 - trackX0).coerceAtLeast(1)
            SliderMath.snap(st.grabValue + delta, min, max, step)
        } else valueOf(px)
        move(st, next, false)
    }

    override fun pointerUp(px: Float, py: Float) {
        val st = state as SliderState
        if (!st.dragging) return
        st.dragging = false
        st.resetting = false
        drawVersion++
        if (applyOnRelease && st.dragValue != currentValue()) onChange(st.dragValue)
    }

    private fun move(st: SliderState, v: Double, first: Boolean) {
        val previous = if (first) currentValue() else st.dragValue
        st.dragValue = v
        st.pos.snap(SliderMath.fraction(v, min, max))
        drawVersion++
        if (!applyOnRelease && v != previous) onChange(v)
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        val small = SliderMath.smallStep(min, max, step)
        val big = SliderMath.bigStep(min, max, step)
        val next = if (key == Keys.LEFT || key == Keys.DOWN) SliderMath.moved(value, -small, min, max, step)
        else if (key == Keys.RIGHT || key == Keys.UP) SliderMath.moved(value, small, min, max, step)
        else if (key == Keys.PAGE_DOWN) SliderMath.moved(value, -big, min, max, step)
        else if (key == Keys.PAGE_UP) SliderMath.moved(value, big, min, max, step)
        else if (key == Keys.HOME) SliderMath.snap(min, min, max, step)
        else if (key == Keys.END) SliderMath.snap(max, min, max, step)
        else if (key == Keys.BACKSPACE) resetValue ?: return false
        else return false
        if (resetValue != null) (state as SliderState).clickAt = Long.MIN_VALUE
        if (next != currentValue()) onChange(next)
        return true
    }

    private companion object {
        val TEXT = TypeStyle(11f, 600, 0f, false, 14f)
        const val ROW_H = 22
        const val NATURAL_W = 160
        const val MIN_TRACK = 48
        const val LABEL_GAP = 12
        const val TRACK_H = 4
        const val KNOB_MIN = 12
        const val KNOB_MAX = 16
        const val TICK_H = 3
        const val TICK_THUMB_GAP = 2
        // Keep the marks in the existing row without reducing thumb travel or the hit area.
        const val TICK_LIFT = KNOB_MAX / 2 + TICK_THUMB_GAP + TICK_H - ROW_H / 2
    }
}

/** A [Slider]'s retained knob position, drag and cached label. */
internal class SliderState(fraction: Float) : NodeState() {
    internal val pos = Tween(fraction)
    internal var dragging = false
    internal var dragValue = 0.0
    internal var grabbed = false
    internal var resetting = false
    internal var clickAt = Long.MIN_VALUE
    internal var clickX = 0f
    internal var clickY = 0f
    internal var grabX = 0f
    internal var grabValue = 0.0
    internal var labelFor = Double.NaN
    internal var labelText: String? = null

    override fun running(now: Long): Boolean = super.running(now) || pos.running(now)
}

/**
 * A slider over `min..max` showing [value]; [onChange] gets the new value (clamped, snapped to [step], 0 = continuous).
 * [format] makes the value label (default: [SliderMath.format]); [ticks] marks the stops; [applyOnRelease] defers
 * [onChange] to the end of a drag. [label] names it for the narrator.
 */
public fun KitBuilder.slider(
    value: Double,
    min: Double,
    max: Double,
    step: Double = 0.0,
    label: String? = null,
    ticks: Boolean = false,
    applyOnRelease: Boolean = false,
    format: (Double) -> String = SliderMath::format,
    onChange: (Double) -> Unit,
): Slider =
    add(Slider(value, min, max, step, format, onChange).also { it.label = label; it.ticks = ticks; it.applyOnRelease = applyOnRelease })

/**
 * A slider bound to [state]: it shows the state's value and writes every new value to it (then calls [onChange], if
 * given); with [applyOnRelease] the write comes at the end of a drag. The page around it does not rebuild while the
 * value changes; only the slider redraws. Other parameters as in the unbound [slider].
 */
public fun KitBuilder.slider(
    state: KitState<Double>,
    min: Double,
    max: Double,
    step: Double = 0.0,
    label: String? = null,
    ticks: Boolean = false,
    applyOnRelease: Boolean = false,
    format: (Double) -> String = SliderMath::format,
    onChange: ((Double) -> Unit)? = null,
): Slider {
    val s = Slider(state.peek(), min, max, step, format) { v -> state.value = v; onChange?.invoke(v) }
    s.label = label
    s.ticks = ticks
    s.applyOnRelease = applyOnRelease
    s.source = state
    s.bindState(state)
    return add(s)
}
