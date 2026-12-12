package com.soulreturns.soulkit.motion

import kotlin.math.abs

/** A timing curve: maps progress `t` in 0..1 to the eased progress (0 at 0, 1 at 1; may overshoot in between). */
public fun interface Easing {
    /** The eased progress for [t]. Inputs outside 0..1 clamp to the end points. */
    public fun ease(t: Float): Float
}

/**
 * A CSS `cubic-bezier(x1, y1, x2, y2)` timing function. [x1] and [x2] must lie in 0..1 (as in CSS) so time stays a function of
 * the curve parameter; [y1] and [y2] may leave 0..1 to overshoot. Solving allocates nothing: Newton iterations from `t`, with a
 * bisection fallback where the slope is flat.
 */
public class CubicBezier(
    /** The first control point's x. */
    public val x1: Float,
    /** The first control point's y. */
    public val y1: Float,
    /** The second control point's x. */
    public val x2: Float,
    /** The second control point's y. */
    public val y2: Float,
) : Easing {
    init {
        require(x1 in 0f..1f && x2 in 0f..1f) { "x1 and x2 must be within 0..1" }
    }

    private val cx = 3.0 * x1
    private val bx = 3.0 * (x2 - x1) - cx
    private val ax = 1.0 - cx - bx
    private val cy = 3.0 * y1
    private val by = 3.0 * (y2 - y1) - cy
    private val ay = 1.0 - cy - by

    private fun x(s: Double): Double = ((ax * s + bx) * s + cx) * s

    private fun dx(s: Double): Double = (3.0 * ax * s + 2.0 * bx) * s + cx

    private fun y(s: Double): Double = ((ay * s + by) * s + cy) * s

    override fun ease(t: Float): Float {
        if (!(t > 0f)) return 0f
        if (t >= 1f) return 1f
        val target = t.toDouble()
        var s = target
        var i = 0
        while (i < NEWTON_STEPS) {
            val err = x(s) - target
            if (abs(err) < TOLERANCE) return y(s).toFloat()
            val slope = dx(s)
            if (abs(slope) < MIN_SLOPE) break
            s -= err / slope
            if (s < 0.0 || s > 1.0) break
            i++
        }
        var lo = 0.0
        var hi = 1.0
        s = target
        i = 0
        while (i < BISECT_STEPS) {
            val err = x(s) - target
            if (abs(err) < TOLERANCE) break
            if (err > 0.0) hi = s else lo = s
            s = (lo + hi) * 0.5
            i++
        }
        return y(s).toFloat()
    }

    private companion object {
        const val NEWTON_STEPS = 8
        const val BISECT_STEPS = 60
        const val TOLERANCE = 1e-7
        const val MIN_SLOPE = 1e-6
    }
}

/** The timing curves SoulKit animates with. */
public object Easings {
    /** SoulKit's house curve, the mock's `--ease`: `cubic-bezier(.2, .8, .2, 1)`, a fast start that settles softly. */
    public val STANDARD: Easing = CubicBezier(0.2f, 0.8f, 0.2f, 1f)

    /** No easing. */
    public val LINEAR: Easing = Easing { t -> if (t <= 0f) 0f else if (t >= 1f) 1f else t }

    /** Cubic ease-out: `1 - (1 - t)^3`. */
    public val OUT_CUBIC: Easing = Easing { t ->
        if (t <= 0f) 0f else if (t >= 1f) 1f else {
            val u = 1f - t
            1f - u * u * u
        }
    }

    /** Cubic ease-in-out: slow at both ends. */
    public val IN_OUT_CUBIC: Easing = Easing { t ->
        if (t <= 0f) 0f else if (t >= 1f) 1f else if (t < 0.5f) 4f * t * t * t else {
            val u = -2f * t + 2f
            1f - u * u * u * 0.5f
        }
    }

    /** CSS `ease`: `cubic-bezier(.25, .1, .25, 1)`. */
    public val EASE: Easing = CubicBezier(0.25f, 0.1f, 0.25f, 1f)

    /** CSS `ease-out`: `cubic-bezier(0, 0, .58, 1)`. */
    public val EASE_OUT: Easing = CubicBezier(0f, 0f, 0.58f, 1f)

    /** CSS `ease-in-out`: `cubic-bezier(.42, 0, .58, 1)`. */
    public val EASE_IN_OUT: Easing = CubicBezier(0.42f, 0f, 0.58f, 1f)

    /**
     * The mock's `pop` keyframes (`from scale(0)`, `60% scale(1.25)`, `to scale(1)`): 0 up to 1.25 at 60 % of the time, then back
     * to 1, each half eased with [STANDARD] as CSS does between keyframes. Overshoots 1 on purpose; use it for scale and offsets,
     * not for colors.
     */
    public val POP: Easing = Easing { t ->
        if (t <= 0f) 0f else if (t >= 1f) 1f
        else if (t < 0.6f) 1.25f * STANDARD.ease(t / 0.6f)
        else 1.25f - 0.25f * STANDARD.ease((t - 0.6f) / 0.4f)
    }
}
