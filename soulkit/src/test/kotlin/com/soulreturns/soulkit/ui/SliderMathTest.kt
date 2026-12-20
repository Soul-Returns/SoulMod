package com.soulreturns.soulkit.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The slider's clamp, snap and step arithmetic. */
class SliderMathTest {
    @Test
    fun `values clamp into the range`() {
        assertEquals(0.0, SliderMath.snap(-5.0, 0.0, 10.0, 0.0))
        assertEquals(10.0, SliderMath.snap(99.0, 0.0, 10.0, 0.0))
        assertEquals(3.7, SliderMath.snap(3.7, 0.0, 10.0, 0.0))
        assertEquals(2.0, SliderMath.snap(Double.NaN, 2.0, 10.0, 0.0))
        assertEquals(5.0, SliderMath.snap(7.0, 5.0, 5.0, 1.0), "an empty range is its one value")
    }

    @Test
    fun `values snap to the grid from the minimum`() {
        assertEquals(20.0, SliderMath.snap(23.0, 0.0, 100.0, 10.0))
        assertEquals(30.0, SliderMath.snap(25.0, 0.0, 100.0, 10.0))
        assertEquals(13.0, SliderMath.snap(12.4, 3.0, 23.0, 5.0), "grid starts at min: 3, 8, 13, 18, 23")
        assertEquals(0.3, SliderMath.snap(0.29, 0.0, 1.0, 0.1), "no float dust: 0.30000000000000004 is cleaned")
        assertEquals(0.7, SliderMath.snap(0.7000001, 0.0, 1.0, 0.1))
    }

    @Test
    fun `the maximum stays reachable when the step does not divide the range`() {
        // 0, 3, 6, 9 and the end 10
        assertEquals(9.0, SliderMath.snap(9.4, 0.0, 10.0, 3.0))
        assertEquals(10.0, SliderMath.snap(9.6, 0.0, 10.0, 3.0))
        assertEquals(10.0, SliderMath.snap(10.0, 0.0, 10.0, 3.0))
        assertEquals(listOf(0.0, 3.0, 6.0, 9.0, 10.0), ticks(10.0, 3.0, 100))
        assertEquals(listOf(0.0, 3.0, 6.0, 10.0), ticks(10.0, 3.0, 50), "short final gap leaves room for the endpoint")
        assertEquals(listOf(0.0, 0.5, 1.0), ticks(1.0, 0.5, 100))
        assertTrue(ticks(1.0, 0.0, 100).isEmpty())
    }

    private fun ticks(max: Double, step: Double, span: Int, min: Double = 0.0): List<Double> = buildList {
        SliderMath.ticks(min, max, step, span) { add(it) }
    }

    @Test
    fun `dense ticks stay on stops and include both ends on a narrow track`() {
        assertEquals(listOf(0.0, 10.0), ticks(10.0, 3.0, 5))
        assertTrue(ticks(10.0, 3.0, 0).isEmpty())
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.0), ticks(1.0, 0.0000000001, 24))
        assertEquals(0.0000000003, SliderMath.snap(0.00000000031, 0.0, 1.0, 0.0000000001))
    }

    @Test
    fun `dense percentage range retains real stops across a 200 pixel control`() {
        val span = 150 // Knob insets and the value label leave about this much travel.
        val stops = ticks(400.0, 5.0, span, min = 25.0)
        assertEquals(25.0, stops.first())
        assertEquals(400.0, stops.last())
        assertTrue(stops.any { it in 175.0..225.0 })
        assertTrue(stops.all { (it - 25.0) % 5.0 == 0.0 })
        assertTrue(stops.zipWithNext().all { (a, b) -> (b - a) * span / 375.0 >= 6.0 })
    }

    @Test
    fun `fraction and value are inverse and clamped`() {
        assertEquals(0.25f, SliderMath.fraction(25.0, 0.0, 100.0))
        assertEquals(0f, SliderMath.fraction(-4.0, 0.0, 100.0))
        assertEquals(1f, SliderMath.fraction(400.0, 0.0, 100.0))
        assertEquals(0f, SliderMath.fraction(3.0, 5.0, 5.0))
        assertEquals(40.0, SliderMath.valueAt(0.4f, 0.0, 100.0, 5.0))
        assertEquals(45.0, SliderMath.valueAt(0.43f, 0.0, 100.0, 5.0))
        assertEquals(100.0, SliderMath.valueAt(1.7f, 0.0, 100.0, 5.0))
        assertEquals(0.0, SliderMath.valueAt(-1f, 0.0, 100.0, 5.0))
    }

    @Test
    fun `keyboard steps are one step, a tenth for pages, a hundredth when continuous`() {
        assertEquals(5.0, SliderMath.smallStep(0.0, 100.0, 5.0))
        assertEquals(1.0, SliderMath.smallStep(0.0, 100.0, 0.0))
        assertEquals(10.0, SliderMath.bigStep(0.0, 100.0, 0.0))
        assertEquals(10.0, SliderMath.bigStep(0.0, 100.0, 5.0), "two steps")
        assertEquals(1.0, SliderMath.bigStep(0.0, 4.0, 1.0), "never less than one step")
        assertEquals(45.0, SliderMath.moved(40.0, 5.0, 0.0, 100.0, 5.0))
        assertEquals(100.0, SliderMath.moved(98.0, 10.0, 0.0, 100.0, 5.0), "clamped at the end")
        assertEquals(0.0, SliderMath.moved(2.0, -10.0, 0.0, 100.0, 5.0), "clamped at the start")
        assertEquals(9.0, SliderMath.moved(10.0, -3.0, 0.0, 10.0, 3.0), "off the grid maximum steps back to the grid")
    }

    @Test
    fun `labels print whole numbers plain and others to two decimals in any locale`() {
        val old = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.GERMANY)
        try {
            assertEquals("40", SliderMath.format(40.0))
            assertEquals("0.5", SliderMath.format(0.5))
            assertEquals("0.33", SliderMath.format(1.0 / 3.0))
            assertEquals("-2", SliderMath.format(-2.0))
        } finally {
            java.util.Locale.setDefault(old)
        }
    }
}
