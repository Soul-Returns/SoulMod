package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong

/** How [TimeFormat] writes a duration. */
public enum class TimeStyle {
    /** `1:05:09`, `5:09`, `9s` (the dashboard's countdown). */
    COMPACT,

    /** `1:05:09`, `5:09`, `0:09` (a clock that never changes shape below an hour). */
    CLOCK,

    /** `2d 4h`, `1h 5m`, `5m 9s`, `9s`. */
    WORDS,
}

/** Durations as text and the seconds a countdown or count-up shows. Numbers in [Locale.ROOT]. */
public object TimeFormat {
    /** [seconds] (below 0 counts as 0) written in [style]. */
    public fun format(seconds: Long, style: TimeStyle = TimeStyle.COMPACT): String {
        val s = seconds.coerceAtLeast(0L)
        val h = s / 3600
        val m = s / 60 % 60
        val sec = s % 60
        if (style == TimeStyle.WORDS) {
            if (s >= 86400) return String.format(Locale.ROOT, "%dd %dh", s / 86400, h % 24)
            if (h > 0) return String.format(Locale.ROOT, "%dh %dm", h, m)
            if (m > 0) return String.format(Locale.ROOT, "%dm %ds", m, sec)
            return String.format(Locale.ROOT, "%ds", sec)
        }
        if (h > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
        if (m > 0 || style == TimeStyle.CLOCK) return String.format(Locale.ROOT, "%d:%02d", m, sec)
        return String.format(Locale.ROOT, "%ds", sec)
    }

    /** Whole seconds left until [targetMs] at [nowMs] (rounded up: "1s" until it is over), never below 0. */
    public fun remaining(targetMs: Long, nowMs: Long): Long {
        if (targetMs <= nowMs) return 0L
        val left = (targetMs - nowMs).toULong()
        return ((left - 1uL) / 1000uL + 1uL).toLong()
    }

    /** Whole seconds passed since [startMs] at [nowMs] (rounded down), never below 0. */
    public fun elapsed(startMs: Long, nowMs: Long): Long {
        if (nowMs <= startMs) return 0L
        return ((nowMs - startMs).toULong() / 1000uL).toLong()
    }
}

/** Numbers as text in [Locale.ROOT]. */
public object KitNumbers {
    /** `1,234,567`. */
    public fun grouped(value: Long): String = String.format(Locale.ROOT, "%,d", value)

    /** `999`, `742.3k`, `1.2M`, `3.4B`: one decimal from a thousand up, none when it is .0. */
    public fun compact(value: Long): String {
        val a = abs(value.toDouble())
        val sign = if (value < 0) "-" else ""
        if (a < 1000.0) return value.toString()
        var v = a / 1000.0
        var i = 0
        // Round first so 999,960 becomes 1M, not 1000k.
        while (i < UNITS.size - 1 && Math.round(v * 10.0) / 10.0 >= 1000.0) {
            v /= 1000.0
            i++
        }
        val tenths = (v * 10.0).roundToLong()
        val text = if (tenths % 10L == 0L) (tenths / 10L).toString() else String.format(Locale.ROOT, "%d.%d", tenths / 10L, tenths % 10L)
        return sign + text + UNITS[i]
    }

    private val UNITS = arrayOf("k", "M", "B", "T")
}

/**
 * Time to or since [targetMs] (epoch millis, [clock]'s time) as text: a countdown, or with [countUp] the time since.
 * It draws anew when the visible text changes, reserving room for digit changes in the same format. Reducing motion
 * does not stop the clock. A countdown stops at zero. Use [Node.label] for an optional narration name.
 */
public class TimerText(
    /** The moment counted to (or from, with [countUp]), epoch millis. */
    public val targetMs: Long,
    /** Counts the time since [targetMs] instead of the time left. */
    public val countUp: Boolean,
    /** How the duration is written. */
    public val timeStyle: TimeStyle,
    /** The type style. */
    public val style: TypeStyle,
    /** The color, or null for the style's level color. */
    public val color: Int?,
    /** The wall clock in epoch millis (tests pass their own). */
    public val clock: () -> Long = System::currentTimeMillis,
) : Node(), FrameSync {
    private var shownSecond = Long.MIN_VALUE
    private var shown = ""
    private var frameText: String? = null
    private var shape = ""
    private var reservedWidth = 0

    override val hoverable: Boolean get() = super.hoverable || label != null

    /** The seconds shown now. */
    public fun seconds(): Long = if (countUp) TimeFormat.elapsed(targetMs, clock()) else TimeFormat.remaining(targetMs, clock())

    /** The text shown now. */
    public fun currentText(): String {
        val seconds = seconds()
        val s = when {
            timeStyle != TimeStyle.WORDS -> seconds
            seconds >= 86400L -> seconds / 3600L * 3600L
            seconds >= 3600L -> seconds / 60L * 60L
            else -> seconds
        }
        if (s != shownSecond) {
            shownSecond = s
            shown = TimeFormat.format(s, timeStyle)
        }
        return shown
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val text = frameText ?: currentText()
        val digit = DIGITS.maxBy { ctx.textWidth(it, style) }[0]
        shape = CharArray(text.length) { i -> if (text[i] in '0'..'9') digit else text[i] }.concatToString()
        reservedWidth = ceil(maxOf(ctx.textWidth(shape, style), ctx.textWidth(text, style))).toInt() + 1
        return size(reservedWidth, lineHeightOf(style))
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val text = currentText()
        if (text == frameText) return
        frameText = text
        drawVersion++
        if (!sameShape(text) || ctx.textWidth(text, style) > reservedWidth) tree.requestLayout()
    }

    override fun drawSelf(d: KitDraw) {
        d.text(frameText ?: currentText(), contentX.toFloat(), contentY.toFloat(), style, color ?: d.theme.textColorOf(style))
    }

    override fun narration(): String = "${named(label, if (countUp) "elapsed time" else "countdown")}, ${currentText()}"

    private fun sameShape(text: String): Boolean {
        if (text.length != shape.length) return false
        for (i in text.indices) {
            if (text[i] != shape[i] && (text[i] !in '0'..'9' || shape[i] !in '0'..'9')) return false
        }
        return true
    }

    private companion object {
        val DIGITS = Array(10) { it.toString() }
    }
}

/** A [CountNumber]'s retained count: where it counts from and to, and how far it got. */
internal class CountState : NodeState() {
    private val progress = Tween(1f)

    private var from = 0L
    private var to = 0L
    private var mounted = false

    override fun running(now: Long): Boolean = super.running(now) || progress.running(now)

    private fun shown(now: Long): Long {
        val p = progress.value(now)
        if (p <= 0f) return from
        if (p >= 1f) return to
        val delta = to - from
        // Opposite signs can put the distance outside Long's range.
        return if (((to xor from) and (to xor delta)) < 0L) {
            (from * (1.0 - p) + to.toDouble() * p).roundToLong()
        } else {
            from + (delta.toDouble() * p).roundToLong()
        }
    }

    internal fun follow(value: Long, fromZero: Boolean, now: Long, reduced: Boolean = Motion.reduced): Long {
        if (reduced) {
            mounted = true
            from = value
            to = value
            progress.snap(1f)
        } else if (!mounted) {
            mounted = true
            from = if (fromZero) 0L else value
            to = value
            progress.snap(if (from == to) 1f else 0f)
            progress.to(1f, Tokens.Motion.COUNT, Easings.OUT_CUBIC, Tokens.Motion.COUNT_DELAY, now)
        } else if (value != to) {
            from = shown(now)
            to = value
            progress.snap(0f)
            progress.to(1f, Tokens.Motion.COUNT, Easings.OUT_CUBIC, now = now)
        }
        return shown(now)
    }
}

/**
 * A number that counts to [value] (the mock's stat counters): from 0 when it first shows ([fromZero]), then from
 * whatever it shows to each new value. Written by [format]; the text is made only when the shown number changes. Laid
 * out at the width of the final value. Motion reduced: the value straight away. Use [Node.label] to name the count.
 */
public class CountNumber(
    /** The number to show. */
    public val value: Long,
    /** Writes a number. */
    public val format: (Long) -> String,
    /** The type style. */
    public val style: TypeStyle,
    /** The color, or null for the style's level color. */
    public val color: Int?,
    /** Whether the first show counts up from 0. */
    public val fromZero: Boolean,
) : Node() {
    private val finalText = format(value)
    private var cachedValue = value
    private var cachedText = finalText

    init {
        label = finalText
    }

    override val hoverable: Boolean get() = super.hoverable || (label != null && label != finalText)

    override fun newState(): NodeState = CountState()

    override fun accepts(state: NodeState): Boolean = state is CountState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(finalText, style)).toInt(), lineHeightOf(style))

    override fun dynamic(now: Long): Boolean = cachedValue != value

    override fun narration(): String = named(label?.takeUnless { it == finalText }, finalText)

    override fun drawSelf(d: KitDraw) {
        val n = (state as CountState).follow(value, fromZero, d.now)
        if (n != cachedValue) {
            cachedValue = n
            cachedText = format(n)
        }
        d.text(cachedText, contentX.toFloat(), contentY.toFloat(), style, color ?: d.theme.textColorOf(style))
    }
}

/**
 * A countdown to [targetMs] (epoch millis): `1:05:09`, `5:09`, `9s` in [timeStyle]; redraws only when the text changes.
 */
public fun KitBuilder.countdown(
    targetMs: Long,
    timeStyle: TimeStyle = TimeStyle.COMPACT,
    style: TypeStyle = Tokens.Type.DETAIL,
    color: Int? = null,
): TimerText = add(TimerText(targetMs, false, timeStyle, style, color))

/** The time since [startMs] (epoch millis), counting up; redraws only when the text changes. */
public fun KitBuilder.elapsedTime(
    startMs: Long,
    timeStyle: TimeStyle = TimeStyle.COMPACT,
    style: TypeStyle = Tokens.Type.DETAIL,
    color: Int? = null,
): TimerText = add(TimerText(startMs, true, timeStyle, style, color))

/** [value] counting up when it first shows and gliding to each new value, written by [format] (grouped by default). */
public fun KitBuilder.countNumber(
    value: Long,
    style: TypeStyle = Tokens.Type.DISPLAY,
    color: Int? = null,
    fromZero: Boolean = true,
    format: (Long) -> String = KitNumbers::grouped,
): CountNumber = add(CountNumber(value, format, style, color, fromZero))
