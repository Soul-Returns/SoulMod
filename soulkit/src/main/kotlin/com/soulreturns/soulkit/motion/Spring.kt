package com.soulreturns.soulkit.motion

import kotlin.math.E
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * An animated float driven by a damped spring (unit mass: `x'' = -stiffness * (x - target) - damping * x'`). Unlike a [Tween] it
 * keeps its velocity when the target changes, so retargeting mid-flight bends the motion instead of restarting it.
 *
 * The position is the closed-form solution (under-, critically or over-damped, whichever the numbers give) from the moment of
 * the last retarget, so [value] and [velocity] are pure functions of that start state and the timestamp: any frame pattern reads
 * the same curve. After the motion is smaller than 0.001 in value and 0.01 per second in speed it ends and [value] is exactly
 * the [target]. With the defaults (stiffness 170, damping 26) a move is nearly critically damped: no visible overshoot, about
 * half a second. One thread (the render thread) owns a spring.
 */
public class Spring(
    initial: Float,
    /** How hard the spring pulls toward the target (per second squared); more is faster. */
    public val stiffness: Float = 170f,
    /** How much it resists motion (per second); more is calmer. */
    public val damping: Float = 26f,
) {
    init {
        require(stiffness > 0f && damping > 0f) { "stiffness and damping must be positive" }
    }

    /** Where the value is heading, or rests. */
    public var target: Float = initial
        private set

    private val w0 = sqrt(stiffness.toDouble())
    private val zeta = damping / (2.0 * w0)
    private val mode = if (abs(zeta - 1.0) < CRITICAL_BAND) CRITICAL else if (zeta < 1.0) UNDER else OVER
    private val decay = zeta * w0
    private val wd = w0 * sqrt(maxOf(1.0 - zeta * zeta, 0.0))
    private val root = w0 * sqrt(maxOf(zeta * zeta - 1.0, 0.0))
    private val r1 = -(decay - root)
    private val r2 = -(decay + root)

    private var c1 = 0.0
    private var c2 = 0.0
    private var t0 = 0L
    private var settleAt = 0L
    private var active = false

    /** The value at [now]. */
    public fun value(now: Long = Motion.now()): Float {
        if (!active || now >= settleAt) return target
        return (target + displacement((now - t0) / 1000.0)).toFloat()
    }

    /** The speed (value units per second) at [now]; 0 at rest. */
    public fun velocity(now: Long = Motion.now()): Float {
        if (!active || now >= settleAt) return 0f
        return speed((now - t0) / 1000.0).toFloat()
    }

    /** Aims at [target] from the current value and velocity. Does nothing when it already is the target; snaps when motion is reduced. */
    public fun to(target: Float, now: Long = Motion.now()) {
        if (target == this.target || target.isNaN()) return
        if (Motion.reduced) {
            snap(target)
            return
        }
        var offset = this.target.toDouble() - target
        var v = 0.0
        if (active && now < settleAt) {
            val dt = (now - t0) / 1000.0
            offset += displacement(dt)
            v = speed(dt)
        }
        this.target = target
        begin(now, offset, v)
    }

    /** Jumps to [value] at rest and stops any motion. */
    public fun snap(value: Float) {
        target = value
        active = false
    }

    /** Whether the spring is still moving at [now]. */
    public fun running(now: Long = Motion.now()): Boolean = active && now < settleAt

    private fun begin(now: Long, offset: Double, v: Double) {
        t0 = now
        val amplitudeX: Double
        val amplitudeV: Double
        val rate: Double
        if (mode == UNDER) {
            c1 = offset
            c2 = (v + decay * offset) / wd
            amplitudeX = sqrt(c1 * c1 + c2 * c2)
            amplitudeV = amplitudeX * w0
            rate = decay
        } else if (mode == CRITICAL) {
            c1 = offset
            c2 = v + w0 * offset
            // t * e^(-w t) <= e^(-0.9 w t) / (e * 0.1 * w): a plain exponential bound for the settle time
            amplitudeX = abs(c1) + abs(c2) / (E * LOOSEN * w0)
            amplitudeV = abs(c2) + w0 * abs(c1) + abs(c2) / (E * LOOSEN)
            rate = (1.0 - LOOSEN) * w0
        } else {
            val b = (v - r1 * offset) / (r2 - r1)
            c1 = offset - b
            c2 = b
            amplitudeX = abs(c1) + abs(c2)
            amplitudeV = abs(c1 * r1) + abs(c2 * r2)
            rate = -r1
        }
        val seconds = maxOf(ln(amplitudeX / EPS_X), ln(amplitudeV / EPS_V), 0.0) / rate
        settleAt = now + Math.ceil(minOf(seconds, MAX_SECONDS) * 1000.0).toLong()
        active = true
    }

    private fun displacement(dt: Double): Double {
        if (mode == UNDER) return exp(-decay * dt) * (c1 * cos(wd * dt) + c2 * sin(wd * dt))
        if (mode == CRITICAL) return exp(-w0 * dt) * (c1 + c2 * dt)
        return c1 * exp(r1 * dt) + c2 * exp(r2 * dt)
    }

    private fun speed(dt: Double): Double {
        if (mode == UNDER) {
            val cs = cos(wd * dt)
            val sn = sin(wd * dt)
            return exp(-decay * dt) * (-decay * (c1 * cs + c2 * sn) + wd * (c2 * cs - c1 * sn))
        }
        if (mode == CRITICAL) return exp(-w0 * dt) * (c2 - w0 * (c1 + c2 * dt))
        return c1 * r1 * exp(r1 * dt) + c2 * r2 * exp(r2 * dt)
    }

    private companion object {
        const val UNDER = 0
        const val CRITICAL = 1
        const val OVER = 2
        const val CRITICAL_BAND = 1e-6
        const val LOOSEN = 0.1
        const val EPS_X = 1e-3
        const val EPS_V = 1e-2
        const val MAX_SECONDS = 3600.0
    }
}
