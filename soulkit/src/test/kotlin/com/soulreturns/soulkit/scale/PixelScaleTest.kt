package com.soulreturns.soulkit.scale

import kotlin.test.Test
import kotlin.test.assertEquals

/** Whole-pixel scales: rounding of the UI scale's quarter steps and snapping an origin onto a physical pixel. */
class PixelScaleTest {
    @Test
    fun `nearest rounds halves up and never goes below one`() {
        assertEquals(1, PixelScale.snap(1f))
        assertEquals(1, PixelScale.snap(1.25f))
        assertEquals(2, PixelScale.snap(1.5f))
        assertEquals(2, PixelScale.snap(1.75f))
        assertEquals(3, PixelScale.snap(2.5f))
        assertEquals(1, PixelScale.snap(0.4f))
        assertEquals(1, PixelScale.snap(0f))
        assertEquals(1, PixelScale.snap(Float.NaN))
    }

    @Test
    fun `down and up bound the scale and keep a whole scale`() {
        assertEquals(1, PixelScale.snap(1.75f, PixelRounding.DOWN))
        assertEquals(2, PixelScale.snap(1.25f, PixelRounding.UP))
        assertEquals(1, PixelScale.snap(0.5f, PixelRounding.DOWN))
        // A whole scale that float math left a hair off stays itself.
        assertEquals(2, PixelScale.snap(2.0000002f, PixelRounding.UP))
        assertEquals(2, PixelScale.snap(1.9999998f, PixelRounding.DOWN))
        assertEquals(3, PixelScale.snap(3f, PixelRounding.UP))
    }

    @Test
    fun `ratio is what the content grows by`() {
        assertEquals(1f, PixelScale.ratio(2f))
        assertEquals(2f / 1.5f, PixelScale.ratio(1.5f), 1e-6f)
        assertEquals(1f / 1.25f, PixelScale.ratio(1.25f), 1e-6f)
        assertEquals(1f / 1.75f, PixelScale.ratio(1.75f, PixelRounding.DOWN), 1e-6f)
        // Scale times ratio is always the whole number.
        for (q in 4..24) {
            val s = q / 4f
            assertEquals(PixelScale.snap(s).toFloat(), s * PixelScale.ratio(s), 1e-5f)
        }
    }

    @Test
    fun `an origin lands on a physical pixel edge`() {
        // GUI scale 3: physical = gui * 3.
        assertEquals(10f / 3f, PixelScale.originOnPixel(3.4f, 3f), 1e-6f)
        assertEquals(11f / 3f, PixelScale.originOnPixel(3.5f, 3f), 1e-6f)
        assertEquals(7f, PixelScale.originOnPixel(7f, 2f))
    }
}
