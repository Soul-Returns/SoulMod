package com.soulreturns.soulkit.motion

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EasingTest {
    /** Independent reference: Bernstein form, 100 bisection steps in double. */
    private fun reference(x1: Double, y1: Double, x2: Double, y2: Double, t: Double): Double {
        fun bx(s: Double) = 3 * (1 - s) * (1 - s) * s * x1 + 3 * (1 - s) * s * s * x2 + s * s * s
        fun by(s: Double) = 3 * (1 - s) * (1 - s) * s * y1 + 3 * (1 - s) * s * s * y2 + s * s * s
        var lo = 0.0
        var hi = 1.0
        repeat(100) {
            val mid = (lo + hi) / 2
            if (bx(mid) < t) lo = mid else hi = mid
        }
        return by((lo + hi) / 2)
    }

    private val all = mapOf(
        "STANDARD" to Easings.STANDARD, "LINEAR" to Easings.LINEAR, "OUT_CUBIC" to Easings.OUT_CUBIC,
        "IN_OUT_CUBIC" to Easings.IN_OUT_CUBIC, "EASE" to Easings.EASE, "EASE_OUT" to Easings.EASE_OUT,
        "EASE_IN_OUT" to Easings.EASE_IN_OUT, "POP" to Easings.POP,
    )

    @Test
    fun `every easing starts at 0 ends at 1 and clamps outside`() {
        for ((name, e) in all) {
            assertEquals(0f, e.ease(0f), "$name(0)")
            assertEquals(1f, e.ease(1f), "$name(1)")
            assertEquals(0f, e.ease(-3f), "$name(-3)")
            assertEquals(1f, e.ease(7f), "$name(7)")
        }
    }

    @Test
    fun `every easing but pop is monotonic and stays within 0 to 1`() {
        for ((name, e) in all) {
            if (name == "POP") continue
            var last = 0f
            for (i in 0..2000) {
                val v = e.ease(i / 2000f)
                assertTrue(v >= last - 1e-6f, "$name not monotonic at ${i / 2000f}: $v < $last")
                assertTrue(v in -1e-6f..1f + 1e-6f, "$name left 0..1 at ${i / 2000f}: $v")
                last = v
            }
        }
    }

    @Test
    fun `css ease matches the published values`() {
        assertEquals(0.4085f, Easings.EASE.ease(0.25f), 1e-3f)
        assertEquals(0.8024f, Easings.EASE.ease(0.5f), 1e-3f)
    }

    @Test
    fun `bezier solves like an independent bisection`() {
        val curves = listOf(
            Triple(Easings.STANDARD, doubleArrayOf(0.2, 0.8, 0.2, 1.0), "standard"),
            Triple(Easings.EASE, doubleArrayOf(0.25, 0.1, 0.25, 1.0), "ease"),
            Triple(Easings.EASE_OUT, doubleArrayOf(0.0, 0.0, 0.58, 1.0), "ease-out"),
            Triple(Easings.EASE_IN_OUT, doubleArrayOf(0.42, 0.0, 0.58, 1.0), "ease-in-out"),
            Triple(CubicBezier(0.1f, -0.6f, 0.2f, 1.6f) as Easing, doubleArrayOf(0.1f.toDouble(), -0.6f.toDouble(), 0.2f.toDouble(), 1.6f.toDouble()), "overshoot"),
            Triple(CubicBezier(0f, 1f, 1f, 0f) as Easing, doubleArrayOf(0.0, 1.0, 1.0, 0.0), "steep"),
            Triple(CubicBezier(0f, 0f, 0f, 1f) as Easing, doubleArrayOf(0.0, 0.0, 0.0, 1.0), "flat start"),
            Triple(CubicBezier(1f, 0f, 1f, 1f) as Easing, doubleArrayOf(1.0, 0.0, 1.0, 1.0), "flat end"),
        )
        for ((easing, p, name) in curves) {
            for (i in 1 until 1000) {
                val t = i / 1000f
                val want = reference(p[0], p[1], p[2], p[3], t.toDouble())
                assertEquals(want.toFloat(), easing.ease(t), 2e-4f, "$name at $t")
            }
        }
    }

    @Test
    fun `a linear bezier is the identity and a symmetric one hits the middle`() {
        val linear = CubicBezier(0f, 0f, 1f, 1f)
        for (i in 0..100) assertEquals(i / 100f, linear.ease(i / 100f), 1e-5f)
        assertEquals(0.5f, Easings.EASE_IN_OUT.ease(0.5f), 1e-5f)
    }

    @Test
    fun `bezier rejects an x outside 0 to 1`() {
        assertFailsWith<IllegalArgumentException> { CubicBezier(-0.1f, 0f, 0.5f, 1f) }
        assertFailsWith<IllegalArgumentException> { CubicBezier(0.1f, 0f, 1.5f, 1f) }
    }

    @Test
    fun `pop peaks at 1 25 after 60 percent and settles at 1`() {
        assertEquals(1.25f, Easings.POP.ease(0.6f), 1e-5f)
        var peak = 0f
        for (i in 0..1000) peak = maxOf(peak, Easings.POP.ease(i / 1000f))
        assertEquals(1.25f, peak, 1e-4f)
        assertTrue(Easings.POP.ease(0.3f) in 0f..1.25f)
        assertTrue(abs(Easings.POP.ease(0.99f) - 1f) < 0.01f)
    }

    @Test
    fun `cubic curves match their formulas`() {
        assertEquals(1f - 0.5f * 0.5f * 0.5f, Easings.OUT_CUBIC.ease(0.5f), 1e-6f)
        assertEquals(0.5f, Easings.IN_OUT_CUBIC.ease(0.5f), 1e-6f)
        assertEquals(4f * 0.2f * 0.2f * 0.2f, Easings.IN_OUT_CUBIC.ease(0.2f), 1e-6f)
        assertEquals(0.37f, Easings.LINEAR.ease(0.37f), 0f)
    }
}
