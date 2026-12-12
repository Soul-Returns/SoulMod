package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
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

/** What one number field's stepper keeps while held or while an arrow key repeats; outlives the node (a step rebuilds the tree). */
internal class StepHold {
    val timer = HoldRepeat()
    var path: String? = null
    var dir = 0
    var modifiers = 0
    var keyboard = false

    fun holding(p: String): Boolean = timer.active && path == p

    fun begin(p: String, d: Int, mods: Int, now: Long, keyboard: Boolean = false) {
        path = p
        dir = d
        modifiers = mods
        this.keyboard = keyboard
        timer.start(now)
    }

    fun stop() {
        timer.stop()
    }
}

/**
 * A number field with a stepper: a [TextField] for [number] with up and down buttons at its right. Up/Down arrows and
 * the buttons step by [step] (Shift: ten steps), as does the wheel while the field is focused; the value stays within
 * [min]..[max] and is rounded to [decimals] digits. Text that is not a number in range shows the error state and
 * reports nothing; Enter or leaving the field puts back a clean, clamped value. Holding a stepper button or an arrow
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
        val hold = holdOf(true)
        if (hold?.holding(path) == true && hold.keyboard && hold.dir == dir) return true
        stepBy(dir, modifiers)
        hold?.begin(path, dir, modifiers, Motion.now(), keyboard = true)
        return true
    }

    override fun keyUp(key: Int): Boolean {
        val hold = holdOf(false) ?: return false
        if (!hold.holding(path) || !hold.keyboard || key != (if (hold.dir > 0) Keys.UP else Keys.DOWN)) return false
        hold.stop()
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
        val dir = if (py < mid) 1 else -1
        val mods = tree?.pointerModifiers ?: 0
        stepBy(dir, mods)
        holdOf(true)?.begin(path, dir, mods, Motion.now())
    }

    /** A press on the stepper takes the drag, so the release (which ends the hold) reaches this field. */
    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        holdOf(false)?.stop()
        val took = super.pointerDown(px, py, button)
        return took || holdOf(false)?.holding(path) == true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val hold = holdOf(false)
        if (hold?.holding(path) == true && !hold.keyboard) {
            if (!onHeldButton(px, py, hold.dir)) hold.stop()
            return
        }
        super.pointerDrag(px, py)
    }

    override fun pointerUp(px: Float, py: Float) {
        holdOf(false)?.stop()
        super.pointerUp(px, py)
    }

    private fun holdOf(create: Boolean): StepHold? {
        val t = tree ?: return null
        return if (create) holds.getOrPut(t) { StepHold() } else holds[t]
    }

    override fun dynamic(now: Long): Boolean = super.dynamic(now) || state.hovered || holdOf(false)?.holding(path) == true

    private fun onHeldButton(px: Float, py: Float, dir: Int): Boolean {
        val x1 = x + w - if (bare) 0 else TextField.PAD_X
        val mid = y + fieldHeight / 2f
        return px >= x1 - STEPPER && px < x1 &&
            (if (dir > 0) py >= y && py < mid else py >= mid && py < y + fieldHeight)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val hold = holdOf(false) ?: return
        if (!hold.holding(path)) return
        val px = tree.pointerX
        val py = tree.pointerY + tree.scrollAbove(this)
        val onButton = tree.hasPointer && onHeldButton(px, py, hold.dir)
        if (!enabled || (if (hold.keyboard) tree.focused !== this else !onButton)) {
            hold.stop()
            return
        }
        repeat(hold.timer.poll(now)) { stepBy(hold.dir, hold.modifiers) }
    }

    override fun narration(): String {
        val name = label ?: placeholder
        val err = currentError()
        return if (err == null) "$name, number field, ${model.text}" else "$name, number field, ${model.text}, $err"
    }

    private companion object {
        val holds = java.util.WeakHashMap<KitTree, StepHold>()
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
