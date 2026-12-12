package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** Parsing, formatting and clamping of the numbers a [NumberField] edits (pure, `Locale.ROOT`). */
public object KitNumber {
    /**
     * [text] as a number: an optional sign, digits and at most one `.` (no exponent, no grouping), surrounding spaces
     * ignored. Null for anything else, including "", "-" and ".".
     */
    public fun parse(text: String): Double? {
        val t = text.trim()
        if (t.isEmpty()) return null
        var i = 0
        if (t[0] == '-' || t[0] == '+') i++
        var digits = 0
        var dots = 0
        while (i < t.length) {
            val c = t[i]
            if (c in '0'..'9') digits++ else if (c == '.') dots++ else return null
            i++
        }
        if (digits == 0 || dots > 1) return null
        return t.toDoubleOrNull()
    }

    /** [value] with [decimals] digits after the point (none for 0), `Locale.ROOT`, never "-0". */
    public fun format(value: Double, decimals: Int): String {
        val d = decimals.coerceIn(0, 10)
        val s = String.format(Locale.ROOT, "%.${d}f", value)
        // -0.00 → 0.00
        return if (s.startsWith('-') && s.all { it == '-' || it == '0' || it == '.' }) s.substring(1) else s
    }

    /** [value] rounded to [decimals] digits (half away from zero). */
    public fun round(value: Double, decimals: Int): Double {
        val f = 10.0.pow(decimals.coerceIn(0, 10))
        val r = abs(value * f).roundToLong() / f
        return if (value < 0) -r else r
    }

    /** [value] rounded to [decimals] and kept within [min]..[max]. */
    public fun clamp(value: Double, min: Double, max: Double, decimals: Int): Double = round(value, decimals).coerceIn(min, max)

    /** [value] moved by [delta], rounded and clamped (an arrow key, a wheel notch, a stepper button). */
    public fun step(value: Double, delta: Double, min: Double, max: Double, decimals: Int): Double = clamp(value + delta, min, max, decimals)

    /** What is wrong with [text] as a number in [min]..[max], or null when it is fine. */
    public fun problem(text: String, min: Double, max: Double, decimals: Int): String? {
        if (text.isBlank()) return "Enter a number"
        val v = parse(text) ?: return "Not a number"
        if (v < min) return "At least ${format(min, decimals)}"
        if (v > max) return "At most ${format(max, decimals)}"
        return null
    }

    /** Whether [codepoint] can be part of a number with [decimals] digits after the point. */
    public fun accepts(codepoint: Int, decimals: Int): Boolean =
        codepoint in '0'.code..'9'.code || codepoint == '-'.code || codepoint == '+'.code || (decimals > 0 && codepoint == '.'.code)
}

/**
 * A number field with a stepper: a [TextField] for [number] with up and down buttons at its right. Up/Down arrows and
 * the buttons step by [step] (Shift: ten steps), as does the wheel while the field is focused; the value stays within
 * [min]..[max] and is rounded to [decimals] digits. Text that is not a number in range shows the error state and
 * reports nothing; Enter or leaving the field puts back a clean, clamped value.
 */
public class NumberField(
    /** The value of this build. */
    public val number: Double,
    /** Smallest value. */
    public val min: Double,
    /** Largest value. */
    public val max: Double,
    /** What one step adds. */
    public val step: Double,
    /** Digits after the point. */
    public val decimals: Int,
    /** Called with each new valid value. */
    public val onValue: (Double) -> Unit,
) : TextField(KitNumber.format(number, decimals), {}) {
    init {
        allow = { KitNumber.accepts(it, decimals) }
        clearable = false
    }

    override fun represents(text: String): Boolean {
        val v = KitNumber.parse(text) ?: return false
        return KitNumber.format(v, decimals) == value
    }

    override fun edited(text: String) {
        val v = KitNumber.parse(text) ?: return
        if (v < min || v > max) return
        val r = KitNumber.round(v, decimals)
        if (r == number) return
        echo(KitNumber.format(r, decimals))
        onValue(r)
    }

    override fun problem(text: String): String? = error ?: KitNumber.problem(text, min, max, decimals) ?: validator?.invoke(text)

    private fun current(): Double = KitNumber.parse(model.text) ?: number

    /** Puts back a clean value: the typed one clamped and rounded, or the last good one when the text is no number. */
    private fun commit() {
        val v = KitNumber.parse(model.text)
        val c = if (v == null) number else KitNumber.clamp(v, min, max, decimals)
        val f = KitNumber.format(c, decimals)
        if (model.text != f) applyEdit { it.replaceAll(f) }
    }

    private fun stepBy(dir: Int, modifiers: Int) {
        val n = if (modifiers and Keys.SHIFT != 0) 10 else 1
        val v = KitNumber.step(current(), dir * step * n, min, max, decimals)
        val f = KitNumber.format(v, decimals)
        if (model.text != f) applyEdit { it.replaceAll(f) }
    }

    override fun blurred(): Unit = commit()

    override fun submitted(): Boolean {
        commit()
        return true
    }

    override fun stepKey(dir: Int, modifiers: Int): Boolean {
        stepBy(dir, modifiers)
        return true
    }

    override fun wheel(dy: Float): Boolean {
        if (!state.focused || dy == 0f) return false
        stepBy(if (dy > 0f) 1 else -1, 0)
        return true
    }

    override fun trailingWidth(): Int = STEPPER

    override fun drawTrailing(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int) {
        val t = d.theme
        val mid = (y0 + y1) / 2
        val v = current()
        val over = d.hasPointer && state.hovered && d.pointerX >= x0 && d.pointerX < x1 && d.pointerY >= y0 && d.pointerY < y1
        val upHot = over && d.pointerY < mid
        val downHot = over && d.pointerY >= mid
        if (upHot) d.panel(x0, y0 + 3, x1, mid, 4f, t.surfaceControlHover)
        if (downHot) d.panel(x0, mid, x1, y1 - 3, 4f, t.surfaceControlHover)
        d.panel(x0 + 3, mid, x1 - 3, mid + 1, 0f, t.borderControl)
        val upColor = if (!enabled || v >= max) t.textFaint else if (upHot) t.textStrong else t.textDim
        val downColor = if (!enabled || v <= min) t.textFaint else if (downHot) t.textStrong else t.textDim
        val s = ARROW
        val cx = (x0 + x1) / 2f - s / 2f
        d.icon(UP, cx, (y0 + mid) / 2f - s / 2f + 1f, s, upColor)
        d.icon(DOWN, cx, (mid + y1) / 2f - s / 2f - 1f, s, downColor)
    }

    override fun pressTrailing(px: Float, py: Float, x0: Int) {
        val mid = y + fieldHeight / 2f
        stepBy(if (py < mid) 1 else -1, tree?.pointerModifiers ?: 0)
    }

    override fun dynamic(now: Long): Boolean = super.dynamic(now) || state.hovered

    override fun narration(): String {
        val name = label ?: placeholder
        val err = currentError()
        return if (err == null) "$name, number field, ${model.text}" else "$name, number field, ${model.text}, $err"
    }

    private companion object {
        const val STEPPER = 18
        const val ARROW = 10f
        val UP: KitIcon by lazy { KitIcons["arrow_up"] }
        val DOWN: KitIcon by lazy { KitIcons["arrow_down"] }
    }
}

/**
 * A number field for [value] in [min]..[max], stepping by [step] and showing [decimals] digits; [onChange] hears each
 * new valid value.
 */
public fun KitBuilder.numberField(
    value: Double,
    min: Double = -Double.MAX_VALUE,
    max: Double = Double.MAX_VALUE,
    step: Double = 1.0,
    decimals: Int = 0,
    onChange: (Double) -> Unit,
): NumberField = add(NumberField(value, min, max, step, decimals, onChange).also { it.width = 120 })
