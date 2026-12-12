package com.soulreturns.soulkit.motion

import kotlin.test.Test
import kotlin.test.assertEquals

class LerpTest {
    @Test
    fun `float lerp is linear and not clamped`() {
        assertEquals(5f, Lerp.float(0f, 10f, 0.5f), 1e-6f)
        assertEquals(15f, Lerp.float(0f, 10f, 1.5f), 1e-6f)
    }

    @Test
    fun `opaque colors blend per channel with exact end points`() {
        val a = 0xFF102030.toInt()
        val b = 0xFF506070.toInt()
        assertEquals(a, Lerp.color(a, b, 0f))
        assertEquals(b, Lerp.color(a, b, 1f))
        assertEquals(0xFF304050.toInt(), Lerp.color(a, b, 0.5f))
        assertEquals(b, Lerp.color(a, b, 3f))
        assertEquals(a, Lerp.color(a, b, -1f))
    }

    @Test
    fun `fading from transparent keeps the target hue`() {
        val half = Lerp.color(0x00000000, 0xFF3B82F6.toInt(), 0.5f)
        assertEquals(0x80, half ushr 24)
        assertEquals(0x3B, half shr 16 and 0xFF)
        assertEquals(0x82, half shr 8 and 0xFF)
        assertEquals(0xF6, half and 0xFF)
    }

    @Test
    fun `alpha blends linearly between translucent colors`() {
        val c = Lerp.color(0x40FF0000, 0xC0FF0000.toInt(), 0.5f)
        assertEquals(0x80, c ushr 24)
        assertEquals(0xFF, c shr 16 and 0xFF)
    }

    @Test
    fun `two fully transparent colors stay transparent`() {
        assertEquals(0, Lerp.color(0x00112233, 0x00445566, 0.25f) ushr 24)
    }
}
