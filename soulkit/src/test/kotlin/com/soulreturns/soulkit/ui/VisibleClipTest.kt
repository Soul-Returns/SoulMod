package com.soulreturns.soulkit.ui

import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A clip that shows nothing is null, never a zero-size scissor (the GUI renderer throws on one) or the unclipped box. */
class VisibleClipTest {
    @Test
    fun emptyOrOutsideIsNothingElseTheOverlap() {
        val outer = ScreenRectangle(0, 0, 100, 100)
        // A box squeezed to 0 px while the window resizes.
        assertNull(visibleClip(outer, ScreenRectangle(10, 10, 0, 30)))
        assertNull(visibleClip(null, ScreenRectangle(10, 10, 40, 0)))
        // Entirely outside the outer clip: nothing, not the box unclipped.
        assertNull(visibleClip(outer, ScreenRectangle(200, 10, 40, 30)))
        assertEquals(ScreenRectangle(50, 50, 50, 50), visibleClip(outer, ScreenRectangle(50, 50, 80, 80)))
        assertEquals(ScreenRectangle(5, 5, 10, 10), visibleClip(null, ScreenRectangle(5, 5, 10, 10)))
    }
}
