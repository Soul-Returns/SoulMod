package com.soulreturns.soulkit.ui

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * The pure arithmetic of a [Slider]: a value in `min..max` that optionally snaps to a `step` grid starting at `min`.
 * A `step` of 0 (or less) is continuous. When `max - min` is not a multiple of the step, `max` is still a stop: it is
 * reached from the upper half of the last gap, so the end of the track always means the maximum.
 */
internal object SliderMath {
    /** [value] clamped into `min..max` and snapped to the step grid (the maximum counts as a stop). */
    public fun snap(value: Double, min: Double, max: Double, step: Double): Double {
        if (max <= min) return min
        if (value.isNaN()) return min
        val v = value.coerceIn(min, max)
        if (step <= 0.0) return v
        val n = floor((max - min) / step + EPS)
        val last = min + n * step
        if (last < max - EPS * step && v >= (last + max) / 2.0) return max
        val k = Math.round((v - min) / step).toDouble().coerceAtMost(n)
        return clean(min + k * step).coerceIn(min, max)
    }

    /** Where [value] sits on the track, 0 at [min] and 1 at [max] (0 for an empty range). */
    public fun fraction(value: Double, min: Double, max: Double): Float {
        if (max <= min) return 0f
        return ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
    }

    /** The snapped value at [fraction] (0..1) of the track. */
    public fun valueAt(fraction: Float, min: Double, max: Double, step: Double): Double {
        val f = if (fraction.isNaN()) 0.0 else fraction.toDouble().coerceIn(0.0, 1.0)
        return snap(min + f * (max - min), min, max, step)
    }

    /** What an arrow key moves: one [step], or a hundredth of the range for a continuous slider. */
    public fun smallStep(min: Double, max: Double, step: Double): Double = if (step > 0.0) step else (max - min) / 100.0

    /** What PageUp/PageDown move: a tenth of the range, as a whole number of steps for a stepped slider (at least one). */
    public fun bigStep(min: Double, max: Double, step: Double): Double {
        if (step <= 0.0) return (max - min) / 10.0
        val steps = Math.round((max - min) / step / 10.0).coerceAtLeast(1L)
        return steps * step
    }

    /** [value] moved by [delta] and snapped (keyboard steps). An off-grid maximum counts as one step past the last stop, so a step back from it lands on that stop. */
    public fun moved(value: Double, delta: Double, min: Double, max: Double, step: Double): Double {
        val v = snap(value, min, max, step)
        if (step <= 0.0 || max <= min) return snap(v + delta, min, max, step)
        val last = min + floor((max - min) / step + EPS) * step
        val base = if (last < max - EPS * step && v >= max) last + step else v
        return snap(base + delta, min, max, step)
    }

    /** The stops of a stepped slider, minimum to maximum (empty for a continuous one); what ticks mark. */
    public fun stops(min: Double, max: Double, step: Double): List<Double> {
        if (step <= 0.0 || max <= min) return emptyList()
        val out = ArrayList<Double>()
        val n = floor((max - min) / step + EPS).toInt()
        for (i in 0..n) out += clean(min + i * step).coerceAtMost(max)
        if (out[out.size - 1] < max - EPS * step) out += max
        return out
    }

    /** The default value label: whole numbers plain, others with up to two decimals (`Locale.ROOT`). */
    public fun format(value: Double): String {
        if (abs(value - Math.rint(value)) < 0.005) return Math.rint(value).toLong().toString()
        return String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    }

    // 0.1 * 3 is 0.30000000000000004: values are cleaned to nine decimals so they compare and print as typed.
    private fun clean(v: Double): Double = if (abs(v) < 1e9) (v * 1e9).roundToLong() / 1e9 else v

    private const val EPS = 1e-9
}
