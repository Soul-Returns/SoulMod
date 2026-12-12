package com.soulreturns.soulkit.motion

/**
 * An animated float: [to] starts an eased move from wherever the value is now. [value] is a pure function of the start state
 * and the timestamp, so it reads the same at any frame rate. Once the move has finished (or none ever started) [value] is the
 * stored [target] with no math. One thread (the render thread) owns a tween.
 */
public class Tween(initial: Float) {
    /** Where the value is heading, or rests. */
    public var target: Float = initial
        private set

    private var from = initial
    private var startMs = 0L
    private var endMs = 0L
    private var easing: Easing = Easings.STANDARD
    private var active = false

    /** The value at [now]. */
    public fun value(now: Long = Motion.now()): Float {
        if (!active || now >= endMs) return target
        val elapsed = now - startMs
        if (elapsed <= 0L) return from
        return from + (target - from) * easing.ease(elapsed.toFloat() / (endMs - startMs))
    }

    /**
     * Moves to [target] over [durationMs] after [delayMs], starting from the current value (no jump when it retargets mid-flight).
     * Does nothing when [target] is already the target; snaps when motion is reduced or both times are 0.
     */
    public fun to(target: Float, durationMs: Int, easing: Easing = Easings.STANDARD, delayMs: Int = 0, now: Long = Motion.now()) {
        if (target == this.target || target.isNaN()) return
        if (Motion.reduced || (durationMs <= 0 && delayMs <= 0)) {
            snap(target)
            return
        }
        from = value(now)
        this.target = target
        this.easing = easing
        startMs = now + maxOf(delayMs, 0)
        endMs = startMs + maxOf(durationMs, 0)
        active = true
    }

    /** Jumps to [value] and stops any move. */
    public fun snap(value: Float) {
        target = value
        from = value
        active = false
    }

    /** Whether a move (or its delay) is still going at [now]. */
    public fun running(now: Long = Motion.now()): Boolean = active && now < endMs
}
