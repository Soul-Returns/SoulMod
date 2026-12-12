package com.soulreturns.soulkit.motion

/**
 * A number that counts from 0 up to [target] (the mock's stat counters). Reads 0 until [start] is called; the count begins
 * [delayMs] after it and takes [durationMs]. Shows [target] straight away when motion is reduced.
 */
public class CountUp(
    /** The number it counts to. */
    public val target: Long,
    /** How long the count takes. */
    public val durationMs: Int = 700,
    /** The wait between [start] and the first step. */
    public val delayMs: Int = 300,
    /** The counting curve. */
    public val easing: Easing = Easings.OUT_CUBIC,
) {
    private var startMs = 0L
    private var started = false

    /** Starts (or restarts) the count at [now]. */
    public fun start(now: Long = Motion.now()) {
        startMs = now
        started = true
    }

    /** The number to show at [now], always between 0 and [target]. */
    public fun value(now: Long = Motion.now()): Long {
        if (Motion.reduced) return target
        if (!started) return 0L
        val elapsed = now - startMs - maxOf(delayMs, 0)
        if (elapsed <= 0L) return 0L
        if (elapsed >= durationMs) return target
        val shown = Math.round(target.toDouble() * easing.ease(elapsed.toFloat() / durationMs))
        return if (target >= 0L) shown.coerceIn(0L, target) else shown.coerceIn(target, 0L)
    }

    /** Whether the count (or its delay) is still going at [now]. */
    public fun running(now: Long = Motion.now()): Boolean =
        started && !Motion.reduced && now - startMs < maxOf(delayMs, 0) + durationMs
}
