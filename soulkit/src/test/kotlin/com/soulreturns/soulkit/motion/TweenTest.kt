package com.soulreturns.soulkit.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TweenTest {
    @Test
    fun `value follows the easing over the duration`() {
        val tw = Tween(0f)
        tw.to(1f, 500, now = 1000)
        for (ms in 0..500 step 25) {
            assertEquals(Easings.STANDARD.ease(ms / 500f), tw.value(1000L + ms), 1e-6f, "at $ms ms")
        }
        assertEquals(1f, tw.value(1500), 0f)
        assertEquals(1f, tw.value(99_999), 0f)
    }

    @Test
    fun `a tween eases between any two values`() {
        val tw = Tween(10f)
        tw.to(-30f, 200, Easings.LINEAR, now = 0)
        assertEquals(-10f, tw.value(100), 1e-5f)
        assertEquals(-30f, tw.value(200), 0f)
    }

    @Test
    fun `running covers the delay and the move only`() {
        val tw = Tween(0f)
        assertFalse(tw.running(0))
        tw.to(1f, 100, Easings.LINEAR, delayMs = 50, now = 0)
        assertTrue(tw.running(0))
        assertEquals(0f, tw.value(25), 0f)
        assertEquals(0f, tw.value(50), 0f)
        assertEquals(0.5f, tw.value(100), 1e-5f)
        assertTrue(tw.running(149))
        assertFalse(tw.running(150))
        assertEquals(1f, tw.value(150), 0f)
    }

    @Test
    fun `retargeting mid flight starts from the current value without a jump`() {
        val tw = Tween(0f)
        tw.to(1f, 400, Easings.LINEAR, now = 0)
        val at = tw.value(100)
        assertEquals(0.25f, at, 1e-6f)
        tw.to(-1f, 400, Easings.LINEAR, now = 100)
        assertEquals(at, tw.value(100), 0f)
        assertEquals(at + (-1f - at) * 0.25f, tw.value(200), 1e-6f)
        assertEquals(-1f, tw.value(500), 0f)
    }

    @Test
    fun `retargeting during the delay keeps the value where it is`() {
        val tw = Tween(0f)
        tw.to(1f, 100, Easings.LINEAR, delayMs = 100, now = 0)
        tw.to(2f, 100, Easings.LINEAR, now = 50)
        assertEquals(0f, tw.value(50), 0f)
        assertEquals(1f, tw.value(100), 1e-6f)
    }

    @Test
    fun `the same target again changes nothing`() {
        val tw = Tween(0f)
        tw.to(1f, 400, Easings.LINEAR, now = 0)
        tw.to(1f, 9999, Easings.LINEAR, now = 200)
        assertEquals(1f, tw.value(400), 0f)
        tw.to(0f, 100, now = 1000)
        tw.to(0f, 100, now = 1000)
        val idle = Tween(5f)
        idle.to(5f, 300, now = 0)
        assertFalse(idle.running(0))
    }

    @Test
    fun `zero duration and zero delay snaps and snap stops a move`() {
        val tw = Tween(0f)
        tw.to(3f, 0, now = 0)
        assertEquals(3f, tw.value(0), 0f)
        assertFalse(tw.running(0))
        tw.to(4f, 100, now = 0)
        tw.snap(9f)
        assertEquals(9f, tw.value(10), 0f)
        assertEquals(9f, tw.target, 0f)
        assertFalse(tw.running(10))
    }

    @Test
    fun `a zero duration with a delay jumps when the delay ends`() {
        val tw = Tween(0f)
        tw.to(1f, 0, delayMs = 100, now = 0)
        assertEquals(0f, tw.value(99), 0f)
        assertEquals(1f, tw.value(100), 0f)
    }

    @Test
    fun `color tween blends the target in and rests exactly on it`() {
        val c = ColorTween(0xFF000000.toInt())
        c.to(0xFFFFFFFF.toInt(), 100, Easings.LINEAR, now = 0)
        assertEquals(0xFF808080.toInt(), c.value(50))
        assertEquals(0xFFFFFFFF.toInt(), c.value(100))
        assertTrue(c.running(99))
        assertFalse(c.running(100))
        c.to(0xFFFFFFFF.toInt(), 100, now = 100)
        assertFalse(c.running(100))
    }

    @Test
    fun `color tween retargets from the shown color`() {
        val c = ColorTween(0xFF000000.toInt())
        c.to(0xFFFFFFFF.toInt(), 100, Easings.LINEAR, now = 0)
        val shown = c.value(50)
        c.to(0xFF0000FF.toInt(), 100, Easings.LINEAR, now = 50)
        assertEquals(shown, c.value(50))
        assertEquals(0xFF0000FF.toInt(), c.value(150))
    }
}
