package com.soulreturns.soulkit.motion

/** A [Tween] for an ARGB color: [to] fades from the current color to a new one, alpha-weighted ([Lerp.color]). */
public class ColorTween(initial: Int) {
    /** The color it is heading to, or rests at. */
    public var target: Int = initial
        private set

    private var from = initial
    private var startMs = 0L
    private var endMs = 0L
    private var easing: Easing = Easings.STANDARD
    private var active = false

    /** The color at [now]. */
    public fun value(now: Long = Motion.now()): Int {
        if (!active || now >= endMs) return target
        val elapsed = now - startMs
        if (elapsed <= 0L) return from
        return Lerp.color(from, target, easing.ease(elapsed.toFloat() / (endMs - startMs)))
    }

    /**
     * Fades to [argb] over [durationMs] after [delayMs], from the current color. Does nothing when [argb] is already the
     * target; snaps when motion is reduced or both times are 0.
     */
    public fun to(argb: Int, durationMs: Int, easing: Easing = Easings.STANDARD, delayMs: Int = 0, now: Long = Motion.now()) {
        if (argb == target) return
        if (Motion.reduced || (durationMs <= 0 && delayMs <= 0)) {
            snap(argb)
            return
        }
        from = value(now)
        target = argb
        this.easing = easing
        startMs = now + maxOf(delayMs, 0)
        endMs = startMs + maxOf(durationMs, 0)
        active = true
    }

    /** Jumps to [argb] and stops any fade. */
    public fun snap(argb: Int) {
        target = argb
        from = argb
        active = false
    }

    /** Whether a fade (or its delay) is still going at [now]. */
    public fun running(now: Long = Motion.now()): Boolean = active && now < endMs
}
