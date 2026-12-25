package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.CosmeticSlots
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WardrobeTurntableTest {
    @Test
    fun `a late cape slot turns to the back but does not interrupt an active drag`() {
        val view = WardrobeTurntable()
        view.advance(0L, reduced = false)
        val front = view.yaw
        view.press(0f, 0f, 100L)
        view.drag(50f, 0f)
        view.open(CosmeticSlots.CAPE)
        view.release()
        view.advance(150L, reduced = true)
        assertEquals(front - 40f, view.yaw, 0.001f)
        view.reset()
        view.advance(200L, reduced = true)
        assertEquals(180f, abs(view.yaw - front), 0.001f)
    }

    @Test
    fun `a reset after several rotations takes the short way home`() {
        val view = WardrobeTurntable()
        val front = view.yaw
        view.press(0f, 0f, 0L)
        view.drag(-1375f, 0f)
        view.advance(10L, reduced = true)
        val turned = view.yaw
        view.release()
        view.reset()
        view.advance(80L, reduced = false)
        assertTrue(turned - view.yaw in 1f..20f)
        view.advance(100L, reduced = true)
        assertEquals(front, view.yaw, 0.001f)
    }

    @Test
    fun `cancelling a drag restores both axes and double click resets without another drag`() {
        val view = WardrobeTurntable()
        val front = view.yaw
        val level = view.tilt
        view.turn(30f, -100f)
        view.advance(0L, reduced = true)
        assertEquals(-10f, view.tilt)
        view.press(20f, 10f, 100L)
        view.drag(90f, 200f)
        view.advance(110L, reduced = true)
        assertEquals(25f, view.tilt)
        assertTrue(view.cancel())
        view.advance(120L, reduced = true)
        assertEquals(front + 30f, view.yaw, 0.001f)
        assertEquals(-10f, view.tilt)
        view.press(20f, 10f, 200L)
        view.release()
        view.press(22f, 10f, 300L)
        view.drag(100f, 110f)
        assertFalse(view.cancel())
        view.advance(320L, reduced = true)
        assertEquals(front, view.yaw, 0.001f)
        assertEquals(level, view.tilt, 0.001f)
    }
}
