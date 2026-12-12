package com.soulreturns.soulkit.motion

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpringTest {
    /** One RK4 step of x'' = -k (x - target) - c x'. */
    private class Rk4(var x: Double, val k: Double, val c: Double) {
        var v = 0.0
        var target = 0.0

        fun step(dt: Double) {
            fun acc(x: Double, v: Double) = -k * (x - target) - c * v
            val k1x = v
            val k1v = acc(x, v)
            val k2x = v + 0.5 * dt * k1v
            val k2v = acc(x + 0.5 * dt * k1x, v + 0.5 * dt * k1v)
            val k3x = v + 0.5 * dt * k2v
            val k3v = acc(x + 0.5 * dt * k2x, v + 0.5 * dt * k2v)
            val k4x = v + dt * k3v
            val k4v = acc(x + dt * k3x, v + dt * k3v)
            x += dt / 6 * (k1x + 2 * k2x + 2 * k3x + k4x)
            v += dt / 6 * (k1v + 2 * k2v + 2 * k3v + k4v)
        }
    }

    /** Spring and reference both go 0 -> 1 at 0 ms, then retarget to [second] at 120 ms; compare every 10 ms up to 1.5 s. */
    private fun compareToIntegration(stiffness: Float, damping: Float, second: Float) {
        val s = Spring(0f, stiffness, damping)
        val ref = Rk4(0.0, stiffness.toDouble(), damping.toDouble())
        s.to(1f, 0)
        ref.target = 1.0
        val dt = 0.0001
        var ms = 0
        while (ms <= 1500) {
            if (ms == 120) {
                s.to(second, 120)
                ref.target = second.toDouble()
            }
            val want = ref.x.toFloat()
            // after the settle time the spring rests exactly, up to 1e-3 (the settle threshold) from the true curve
            val tolerance = if (s.running(ms.toLong())) 2e-4f else 1.1e-3f
            assertEquals(want, s.value(ms.toLong()), tolerance, "k=$stiffness c=$damping value at $ms ms")
            val vTolerance = if (s.running(ms.toLong())) 2e-3f + abs(ref.v.toFloat()) * 1e-3f else 1.1e-2f
            assertEquals(ref.v.toFloat(), s.velocity(ms.toLong()), vTolerance, "k=$stiffness c=$damping velocity at $ms ms")
            repeat(100) { ref.step(dt) }
            ms += 10
        }
    }

    @Test
    fun `underdamped spring matches numerical integration`() = compareToIntegration(200f, 6f, 0.4f)

    @Test
    fun `defaults match numerical integration`() = compareToIntegration(170f, 26f, 0.4f)

    @Test
    fun `critically damped spring matches numerical integration`() = compareToIntegration(100f, 20f, -0.5f)

    @Test
    fun `overdamped spring matches numerical integration`() = compareToIntegration(100f, 40f, 0.25f)

    @Test
    fun `the three regimes join without a seam at critical damping`() {
        fun at(damping: Float): List<Float> {
            val s = Spring(0f, 100f, damping)
            s.to(1f, 0)
            return (1..40).map { s.value(it * 25L) }
        }
        val under = at(19.999f)
        val exact = at(20f)
        val over = at(20.001f)
        for (i in exact.indices) {
            assertEquals(exact[i], under[i], 1e-3f, "under at ${(i + 1) * 25}")
            assertEquals(exact[i], over[i], 1e-3f, "over at ${(i + 1) * 25}")
        }
    }

    @Test
    fun `settles exactly on the target`() {
        for ((k, c) in listOf(170f to 26f, 100f to 20f, 100f to 40f, 200f to 6f, 400f to 8f)) {
            val s = Spring(0f, k, c)
            s.to(1f, 0)
            var ms = 0L
            while (s.running(ms)) {
                ms++
                assertTrue(ms < 60_000, "k=$k c=$c never settles")
            }
            assertEquals(1f, s.value(ms), 0f, "k=$k c=$c")
            assertEquals(0f, s.velocity(ms), 0f)
            assertEquals(1f, s.value(ms - 1), 2e-3f, "k=$k c=$c jump at the end")
            assertEquals(1f, s.value(ms + 100_000), 0f)
        }
    }

    @Test
    fun `defaults settle within a second`() {
        val s = Spring(0f)
        s.to(1f, 0)
        assertTrue(s.running(300))
        assertFalse(s.running(1000))
    }

    @Test
    fun `retargeting keeps value and velocity`() {
        val s = Spring(0f)
        s.to(1f, 0)
        val v = s.value(80)
        val vel = s.velocity(80)
        assertTrue(vel > 1f)
        s.to(-2f, 80)
        assertEquals(v, s.value(80), 1e-6f)
        assertEquals(vel, s.velocity(80), 1e-3f)
        assertEquals(v, s.value(81), 0.5f)
    }

    @Test
    fun `retargeting back and forth settles and a repeated target is ignored`() {
        val s = Spring(0f)
        s.to(1f, 0)
        s.to(1f, 50)
        val before = s.value(200)
        s.to(1f, 100)
        assertEquals(before, s.value(200), 0f)
        s.to(0f, 100)
        s.to(1f, 150)
        var ms = 150L
        while (s.running(ms)) ms++
        assertEquals(1f, s.value(ms), 0f)
    }

    @Test
    fun `snap rests at the value`() {
        val s = Spring(0f)
        s.to(1f, 0)
        s.snap(5f)
        assertEquals(5f, s.value(10), 0f)
        assertEquals(0f, s.velocity(10), 0f)
        assertFalse(s.running(10))
        s.to(5f, 10)
        assertFalse(s.running(10))
    }

    @Test
    fun `an idle spring is at its target`() {
        val s = Spring(3f)
        assertEquals(3f, s.value(0), 0f)
        assertEquals(3f, s.target, 0f)
        assertFalse(s.running(0))
    }

    @Test
    fun `a move too small to see settles immediately`() {
        val s = Spring(0f)
        s.to(0.00001f, 0)
        assertFalse(s.running(0))
        assertEquals(0.00001f, s.value(0), 0f)
        assertEquals(0.00001f, s.target, 0f)
    }
}
