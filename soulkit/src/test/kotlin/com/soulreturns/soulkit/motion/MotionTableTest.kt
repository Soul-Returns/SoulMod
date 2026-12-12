package com.soulreturns.soulkit.motion

import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Writes the curves the owner judges by to `build/motion-table.txt`, and pins the shape of both. */
class MotionTableTest {
    @Test
    fun `tween and spring tables`() {
        val tw = Tween(0f)
        tw.to(1f, 500, now = 0)
        val sp = Spring(0f)
        sp.to(1f, 0)

        val lines = ArrayList<String>()
        lines += "STANDARD tween 0 -> 1 over 500 ms (cubic-bezier .2 .8 .2 1)"
        lines += "ms    value"
        var last = -1f
        for (ms in 0..500 step 50) {
            val v = tw.value(ms.toLong())
            assertTrue(v >= last, "tween not monotonic at $ms")
            last = v
            lines += String.format(Locale.ROOT, "%-5d %.4f", ms, v)
        }
        lines += ""
        lines += "Spring 0 -> 1, stiffness 170, damping 26"
        lines += "ms    value    velocity"
        var peak = 0f
        for (ms in 0..1000 step 50) {
            val v = sp.value(ms.toLong())
            peak = maxOf(peak, v)
            lines += String.format(Locale.ROOT, "%-5d %.4f  %8.4f", ms, v, sp.velocity(ms.toLong()))
        }
        var settle = 0L
        while (sp.running(settle)) settle++
        lines += "settled (exactly 1) from $settle ms; peak ${String.format(Locale.ROOT, "%.4f", peak)}"
        File("build/motion-table.txt").apply { parentFile.mkdirs() }.writeText(lines.joinToString("\n") + "\n")

        assertEquals(0f, tw.value(0), 0f)
        assertEquals(1f, tw.value(500), 0f)
        assertEquals(1f, sp.value(1000), 0f)
        assertTrue(peak < 1.01f, "the defaults should not visibly overshoot: $peak")
    }
}
