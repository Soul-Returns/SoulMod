package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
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
        val left = targetMs - nowMs
        return if (left <= 0L) 0L else (left + 999L) / 1000L
    }

    /** Whole seconds passed since [startMs] at [nowMs] (rounded down), never below 0. */
    public fun elapsed(startMs: Long, nowMs: Long): Long {
        val passed = nowMs - startMs
        return if (passed <= 0L) 0L else passed / 1000L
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
 * It draws anew only when the shown text changes (once a second), never every frame, and lays out again only when the
 * text's shape changes (`10:00` to `9:59`). A countdown stops at zero.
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
) : Node() {
    private var shownSecond = Long.MIN_VALUE
    private var shown = ""
    private var shape = ""

    /** The seconds shown now. */
    public fun seconds(): Long = if (countUp) TimeFormat.elapsed(targetMs, clock()) else TimeFormat.remaining(targetMs, clock())

    /** The text shown now. */
    public fun currentText(): String {
        val s = seconds()
        if (s != shownSecond) {
            shownSecond = s
            shown = TimeFormat.format(s, timeStyle)
        }
        return shown
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        shape = shapeOf(currentText())
        // Measured with every digit a zero, so the width holds while the digits change.
        return size(ceil(ctx.textWidth(shape, style)).toInt() + 1, lineHeightOf(style))
    }

    override fun dynamic(now: Long): Boolean = seconds() != shownSecond

    override fun drawSelf(d: KitDraw) {
        val text = currentText()
        val s = shapeOf(text)
        if (s != shape) {
            shape = s
            tree?.requestLayout()
        }
        d.text(text, contentX.toFloat(), contentY.toFloat(), style, color ?: d.theme.textColorOf(style))
    }

    override fun narration(): String = (label?.let { "$it " } ?: "") + currentText()

    private fun shapeOf(text: String): String {
        var same = true
        for (c in text) if (c in '1'..'9') same = false
        if (same) return text
        val chars = text.toCharArray()
        for (i in chars.indices) if (chars[i] in '1'..'9') chars[i] = '0'
        return String(chars)
    }
}

/** A [CountNumber]'s retained count: where it counts from and to, and how far it got. */
internal class CountState : NodeState() {
    /** 0..1 along the current count. */
    public val progress: Tween = Tween(1f)

    internal var from = 0L
    internal var to = 0L
    internal var mounted = false

    override fun running(now: Long): Boolean = super.running(now) || progress.running(now)

    /** The number shown at [now]. */
    public fun shown(now: Long): Long {
        val p = progress.value(now)
        if (p >= 1f) return to
        return from + Math.round((to - from).toDouble() * p)
    }

    internal fun follow(value: Long, fromZero: Boolean, now: Long) {
        if (!mounted) {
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
    }
}

/**
 * A number that counts to [value] (the mock's stat counters): from 0 when it first shows ([fromZero]), then from
 * whatever it shows to each new value. Written by [format]; the text is made only when the shown number changes. Laid
 * out at the width of the final value. Motion reduced: the value straight away.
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

    override fun newState(): NodeState = CountState()

    override fun accepts(state: NodeState): Boolean = state is CountState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(finalText, style)).toInt(), lineHeightOf(style))

    override fun drawSelf(d: KitDraw) {
        val st = state as CountState
        st.follow(value, fromZero, d.now)
        val n = st.shown(d.now)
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
