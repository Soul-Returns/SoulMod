package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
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
        return t.toDoubleOrNull()?.takeIf { it.isFinite() }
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
 * Hold-to-repeat timing of a number field's stepper button: the first repeat comes [FIRST_DELAY_MS] after the press,
 * then one every [START_INTERVAL_MS] shrinking by [ACCEL_MS] per repeat down to [MIN_INTERVAL_MS]. Pure: the caller
 * passes the time, so a test drives it with a fake clock. A frame that arrives late gets the steps it missed, at most
 * [MAX_CATCH_UP] of them.
 */
internal class HoldRepeat {
    /** Whether a button is being held. */
    var active: Boolean = false
        private set

    private var nextAt = 0L
    private var count = 0

    /** Repeats fired since [start]. */
    val repeats: Int get() = count

    /** The button went down at [now] (its own immediate step is the caller's). */
    fun start(now: Long) {
        active = true
        count = 0
        nextAt = now + FIRST_DELAY_MS
    }

    /** The button came up or the pointer left it. */
    fun stop() {
        active = false
    }

    /** The gap after the [k]th repeat. */
    fun interval(k: Int): Long = maxOf(MIN_INTERVAL_MS, START_INTERVAL_MS - ACCEL_MS * k)

    /** How many steps are due at [now] (0 while not held or before the next one is due); advances the schedule. */
    fun poll(now: Long): Int {
        if (!active) return 0
        var n = 0
        while (now >= nextAt && n < MAX_CATCH_UP) {
            n++
            count++
            nextAt += interval(count - 1)
        }
        if (now >= nextAt) nextAt = now + interval(count)
        return n
    }

    companion object {
        const val FIRST_DELAY_MS = 400L
        const val START_INTERVAL_MS = 60L
        const val MIN_INTERVAL_MS = 20L
        const val ACCEL_MS = 2L
        const val MAX_CATCH_UP = 8
    }
}

private class NumberState(var applied: Double, var formatted: String) : TextFieldState() {
    var showProblem = false
    val repeat = HoldRepeat()
    var dir = 0
    var modifiers = 0
    var keyboard = false

    fun begin(direction: Int, mods: Int, fromKey: Boolean) {
        dir = direction
        modifiers = mods
        keyboard = fromKey
        repeat.start(Motion.now())
    }
}

/**
 * A number field with a stepper: a [TextField] for [number] with up and down buttons at its right. Up/Down arrows and
 * the buttons step by [step] (Shift: ten steps), as does the wheel while the field is focused; the value stays within
 * [min]..[max] and is rounded to [decimals] digits. Text that is not a number in range shows the error state and
 * reports nothing. Enter or leaving the field formats valid text but keeps invalid drafts for correction; Escape or
 * the inline restore action puts back the last applied value. [steppedField] also checks the slider's stops and waits
 * until Enter or blur to apply typed values. Holding a stepper button or an arrow
 * key repeats it (first repeat after 400 ms, then every 60 ms, speeding up to 20 ms). Release, loss of focus, or leaving
 * the held stepper button stops the repeat.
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
) : TextField(KitNumber.format(number, decimals), {}), FrameSync {
    init {
        allow = { KitNumber.accepts(it, decimals) }
        clearable = false
    }

    private val numeric: NumberState get() = state as NumberState
    private var gridError: String? = null
    private var unit = ""
    private var suffix = ""
    private var suffixWidth = 0
    private var buttonsWidth = STEPPER

    internal fun useGrid(unit: String, correction: String) {
        this.unit = unit
        gridError = correction
        // Filtering a paste like "1.25" into "125" would silently apply a different stop.
        allow = null
    }

    override fun newState(): NodeState = NumberState(number, value)

    override fun accepts(state: NodeState): Boolean = state is NumberState

    override fun represents(text: String): Boolean {
        numeric.applied = number
        numeric.formatted = value
        numeric.showProblem = false
        return text == value
    }

    private var parsedFor: String? = null
    private var parsed: Double? = null

    private fun valid(text: String): Double? {
        if (text !== parsedFor) {
            parsedFor = text
            parsed = KitNumber.parse(text)?.takeIf {
                it in min..max && (gridError == null || SliderMath.snap(it, min, max, step) == it)
            }
        }
        return parsed
    }

    override fun edited(text: String) {
        val draft = source
        if (draft != null) {
            echo(text)
            draft.value = text
            if (currentError() == null) onValue(text.toInt().toDouble())
            return
        }
        if (gridError != null) return
        val v = valid(text) ?: return
        val rounded = KitNumber.round(v, decimals)
        if (rounded != numeric.applied) publish(rounded, KitNumber.format(rounded, decimals))
    }

    private fun publish(v: Double, formatted: String) {
        if (v == numeric.applied) return
        numeric.applied = v
        numeric.formatted = formatted
        echo(formatted)
        onValue(v)
    }

    override fun problem(text: String): String? {
        if (source != null) {
            val n = text.toIntOrNull()
            return error ?: validator?.invoke(text) ?: if (n != null && n.toDouble() in min..max) null
            else "Enter a whole number from ${min.toInt()} to ${max.toInt()}."
        }
        val issue = if (gridError == null) KitNumber.problem(text, min, max, decimals)
        else if (numeric.showProblem && valid(text) == null) gridError else null
        return error ?: issue ?: validator?.invoke(text)
    }

    override fun recoveryLabel(): String? =
        if (source != null || model.text == numeric.formatted || valid(numeric.formatted) == null) null else "Use ${numeric.formatted}$unit"

    override fun recover() {
        numeric.showProblem = false
        applyEdit { it.replaceAll(numeric.formatted) }
    }

    override val capturesKeys: Boolean get() = enabled && source == null && model.text != numeric.formatted

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.TAB) return false
        if (key != Keys.ESCAPE || !capturesKeys) return super.key(key, modifiers)
        recover()
        return true
    }

    private fun current(): Double = if (source == null) valid(model.text) ?: numeric.applied
    else model.text.toIntOrNull()?.toDouble()?.coerceIn(min, max) ?: min

    private fun applyNumber(v: Double) {
        numeric.showProblem = false
        val formatted = if (v == numeric.applied) numeric.formatted else KitNumber.format(v, decimals)
        if (model.text != formatted) applyEdit { it.replaceAll(formatted) }
        if (gridError != null) publish(v, formatted)
    }

    private fun commit() {
        if (source != null) return
        val v = valid(model.text)
        if (v == null) {
            if (gridError != null && !numeric.showProblem) {
                numeric.showProblem = true
                refreshProblem()
            }
        } else if (model.text != numeric.formatted && currentError() == null) {
            applyNumber(v)
        }
    }

    private fun stepBy(dir: Int, modifiers: Int) {
        val delta = dir * step * if (modifiers and Keys.SHIFT != 0) 10 else 1
        val v = if (gridError == null) KitNumber.step(current(), delta, min, max, decimals)
        else SliderMath.moved(current(), delta, min, max, step)
        if (source == null) applyNumber(v) else applyEdit { it.replaceAll(v.toInt().toString()) }
    }

    override fun blurred() {
        numeric.repeat.stop()
        commit()
    }

    override fun submitted(): Boolean {
        if (source != null) return false
        commit()
        return true
    }

    override fun stepKey(dir: Int, modifiers: Int): Boolean {
        val s = numeric
        if (s.repeat.active && s.keyboard && s.dir == dir) return true
        stepBy(dir, modifiers)
        s.begin(dir, modifiers, fromKey = true)
        return true
    }

    override fun keyUp(key: Int): Boolean {
        val s = numeric
        if (!s.repeat.active || !s.keyboard || key != (if (s.dir > 0) Keys.UP else Keys.DOWN)) return false
        s.repeat.stop()
        return true
    }

    override fun wheel(dy: Float): Boolean {
        if (!state.focused || dy == 0f) return false
        stepBy(if (dy > 0f) 1 else -1, 0)
        return true
    }

    override fun layoutContent(ctx: LayoutContext) {
        super.layoutContent(ctx)
        if (gridError == null && source == null) return
        val room = w - (if (bare) 0 else TextField.PAD_X * 2) - 4
        suffix = if (unit.isEmpty()) "" else Wrap.ellipsize(unit, room - STEPPER - 24, style, ctx)
        suffixWidth = if (suffix.isEmpty()) 0 else ceil(ctx.textWidth(suffix, style)).toInt() + 6
        buttonsWidth = if (room - suffixWidth >= PAIR + 32) PAIR else STEPPER
    }

    override fun trailingWidth(): Int = buttonsWidth + suffixWidth

    private val buttonEnd: Int get() = x + w - if (bare) 0 else TextField.PAD_X

    private fun buttonAt(px: Float, py: Float): Int {
        val left = buttonEnd - buttonsWidth
        if (px < left || px >= buttonEnd || py < y || py >= y + fieldHeight) return 0
        if (buttonsWidth == STEPPER) return if (py < y + fieldHeight / 2) 1 else -1
        if (py < y + 3 || py >= y + fieldHeight - 3) return 0
        return if (px < left + BUTTON) -1 else if (px >= buttonEnd - BUTTON) 1 else 0
    }

    override fun drawTrailing(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int) {
        val t = d.theme
        val mid = (y0 + y1) / 2
        val v = current()
        val hot = if (d.hasPointer && state.hovered) buttonAt(d.pointerX, d.pointerY) else 0
        val left = x1 - buttonsWidth
        if (suffix.isNotEmpty()) d.text(suffix, x0.toFloat(), mid - lineHeightOf(style) / 2f, style, t.textSecondary)
        if (buttonsWidth == PAIR) {
            drawStep(d, left, y0 + 3, left + BUTTON, y1 - 3, DOWN, v > min, hot == -1)
            drawStep(d, x1 - BUTTON, y0 + 3, x1, y1 - 3, UP, v < max, hot == 1)
        } else {
            drawStep(d, left, y0 + 3, x1, mid, UP, v < max, hot == 1)
            drawStep(d, left, mid, x1, y1 - 3, DOWN, v > min, hot == -1)
            d.panel(left + 3, mid, x1 - 3, mid + 1, 0f, t.borderControl)
        }
    }

    private fun drawStep(d: KitDraw, l: Int, top: Int, r: Int, bottom: Int, icon: KitIcon, available: Boolean, hot: Boolean) {
        val t = d.theme
        val active = available && enabled
        val paired = buttonsWidth == PAIR
        val size = if (paired) 12f else 10f
        if (active && hot || paired) {
            d.panel(l, top, r, bottom, if (paired) 6f else 4f, if (active && hot) t.surfaceControlHover else t.surfaceControl)
        }
        val color = if (!active) t.textFaint else if (hot) t.textStrong else if (paired) t.textPrimary else t.textDim
        d.icon(icon, (l + r - size) / 2f, (top + bottom - size) / 2f, size, color)
    }

    override fun pressTrailing(px: Float, py: Float, x0: Int) {
        val dir = buttonAt(px, py)
        if (dir == 0 || (if (dir > 0) current() >= max else current() <= min)) return
        val mods = tree?.pointerModifiers ?: 0
        stepBy(dir, mods)
        numeric.begin(dir, mods, fromKey = false)
    }

    /** A press on the stepper takes the drag, so the release (which ends the hold) reaches this field. */
    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        numeric.repeat.stop()
        return super.pointerDown(px, py, button) || numeric.repeat.active
    }

    override fun pointerDrag(px: Float, py: Float) {
        val s = numeric
        if (s.repeat.active && !s.keyboard) {
            if (buttonAt(px, py) != s.dir) s.repeat.stop()
            return
        }
        super.pointerDrag(px, py)
    }

    override fun pointerUp(px: Float, py: Float) {
        numeric.repeat.stop()
        super.pointerUp(px, py)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val s = numeric
        if (!s.repeat.active) return
        if (!enabled || tree.focused !== this ||
            !s.keyboard && (!tree.hasPointer || buttonAt(tree.pointerX, tree.pointerY + tree.scrollAbove(this)) != s.dir)
        ) {
            s.repeat.stop()
            return
        }
        repeat(s.repeat.poll(now)) { stepBy(s.dir, s.modifiers) }
    }

    override fun narration(): String {
        val description = named(label ?: placeholder, "number field") + ", ${model.text}$unit"
        val help = currentError() ?: hint ?: return description
        return "$description, $help"
    }

    private companion object {
        const val STEPPER = 18
        const val BUTTON = 25
        const val PAIR = BUTTON * 2 + 2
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

/**
 * An integer stepper bound to the exact [draft], including blank and invalid input. [onValue] hears valid edits
 * only. Nothing is rounded or committed on blur; [TextField.onSubmit] gets valid text on Enter, and Escape passes
 * to the enclosing dialog. Steps stay in [min]..[max] and replace a malformed draft starting from [min].
 */
public fun KitBuilder.integerField(
    draft: KitState<String>,
    min: Int,
    max: Int,
    onValue: ((Int) -> Unit)? = null,
): NumberField {
    require(min <= max)
    val start = draft.peek().toIntOrNull()?.coerceIn(min, max) ?: min
    val field = NumberField(start.toDouble(), min.toDouble(), max.toDouble(), 1.0, 0) { onValue?.invoke(it.toInt()) }
    field.allow = null
    field.source = draft
    field.bindState(draft)
    return add(field)
}

private fun places(v: Double): Int = if (v == Math.rint(v)) 0 else BigDecimal.valueOf(v).stripTrailingZeros().scale()

/**
 * A labeled exact input with a ticked slider bound to [state]. Both use stops spaced by [step] from [min], plus [max].
 * Typed values apply on Enter or blur; an invalid draft stays editable without moving the slider. Escape or the inline
 * action restores the applied value. [unit] is displayed, never edited. [decimals] defaults to the grid's precision
 * (up to ten places). [onChange] runs after the state changes.
 */
public fun KitBuilder.steppedField(
    state: KitState<Double>,
    min: Double,
    max: Double,
    step: Double,
    label: String,
    unit: String = "",
    decimals: Int = maxOf(places(min), places(max), places(step)),
    enabled: Boolean = true,
    onChange: ((Double) -> Unit)? = null,
): Flex {
    require(step > 0 && step.isFinite() && min <= max && (max - min).isFinite())
    require(decimals in 0..10 && decimals >= maxOf(places(min), places(max), places(step))) {
        "The step and both bounds must fit the displayed precision (up to ten decimal places)"
    }
    val start = KitNumber.format(min, decimals)
    val end = KitNumber.format(max, decimals)
    val range = if (min < 0) "$start to $end$unit" else "$start-$end$unit"
    val stops = "in steps of ${KitNumber.format(step, decimals)}$unit"
    val help = "$range, $stops"
    val correction = "Use $range $stops."
    val apply: (Double) -> Unit = { state.value = it; onChange?.invoke(it) }
    return column(gap = 7) {
        scope {
            formField(label, help) {
                val field = NumberField(state.value, min, max, step, decimals, apply)
                field.useGrid(unit, correction)
                add(field).enabled(enabled)
            }
        }
        slider(state, min, max, step, label, ticks = true, format = { KitNumber.format(it, decimals) + unit }, onChange = onChange)
            .enabled(enabled).showValue = false
    }
}
