package com.soulreturns.config.gui.render

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** Nested corner radii: exact offsets of one surface, and separate shapes with a gap ([SoulPanel.nested]). */
class SoulPanelTest {
    private fun near(want: Float, got: Float, what: String) = assertTrue(abs(got - want) < 1e-3f, "$what: $got, want $want")

    @Test
    fun `a nested shape is concentric, then holds half the outer radius, then returns to its own`() {
        // Outer radius 12, own radius 12: the curve of Ariakit's nested-frame rule.
        val want = mapOf(0f to 12f, 4f to 8f, 6f to 6f, 11f to 6f, 15f to 6f, 18f to 8f, 24f to 12f, 40f to 12f)
        for ((gap, r) in want) near(r, SoulPanel.nested(12f, gap), "gap $gap")
    }

    @Test
    fun `the gap counts padding and border`() {
        near(8f, SoulPanel.nested(12f, 1f + 3f), "border 1 + padding 3")
    }

    @Test
    fun `a smaller own radius caps the floor but never the concentric radius`() {
        near(4f, SoulPanel.nested(12f, 10f, own = 4f), "far: own radius")
        near(9f, SoulPanel.nested(12f, 3f, own = 4f), "close: concentric")
    }

    @Test
    fun `a shape in a square box keeps its own radius and a pill stays a pill`() {
        near(5f, SoulPanel.nested(0f, 3f, own = 5f), "square box")
        near(SoulPanel.PILL, SoulPanel.nested(SoulPanel.PILL, 3f), "pill")
    }

    @Test
    fun `the inner offset of the same surface stays exact`() {
        near(1f, SoulPanel.inner(SoulPanel.SMALL, 3f), "fill 3 px inside a ring")
        near(0f, SoulPanel.inner(SoulPanel.SMALL, 6f), "never below 0")
    }
}
