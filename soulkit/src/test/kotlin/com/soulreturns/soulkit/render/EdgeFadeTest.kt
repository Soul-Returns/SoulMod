package com.soulreturns.soulkit.render

import kotlin.test.Test
import kotlin.test.assertEquals

class EdgeFadeTest {
    @Test
    fun fadesOnlyTowardEdgesWithMoreBeyond() {
        val f = EdgeFade(100f, 300f, 20f, 0f, 1f)
        assertEquals(1f, f.alpha(100f), "nothing scrolled past the left edge")
        assertEquals(1f, f.alpha(200f))
        assertEquals(1f, f.alpha(280f), "the fade starts its width in from the edge")
        assertEquals(0.5f, f.alpha(290f), 1e-4f)
        assertEquals(0f, f.alpha(300f), "a label cut by the clip ends invisible")
    }

    @Test
    fun partialAmountAndAlpha() {
        val f = EdgeFade(0f, 100f, 10f, 0.5f, 0f)
        assertEquals(0.5f, f.alpha(0f), 1e-4f)
        assertEquals(0x80FFFFFF.toInt(), f.apply(0xFFFFFFFF.toInt(), 0f))
    }
}
