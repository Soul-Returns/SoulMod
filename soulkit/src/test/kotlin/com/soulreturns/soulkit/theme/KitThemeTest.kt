package com.soulreturns.soulkit.theme

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KitThemeTest {
    /** Per-channel tolerance (0..255) between a derived accent color and the mock's hand-picked value. */
    private val tolerance = 4

    private fun assertNear(expected: Int, actual: Int, what: String) {
        for (shift in intArrayOf(16, 8, 0)) {
            val e = expected shr shift and 0xFF
            val a = actual shr shift and 0xFF
            assertTrue(abs(e - a) <= tolerance, "$what: expected #%08X, got #%08X".format(expected, actual))
        }
        assertEquals(expected ushr 24, actual ushr 24, "$what alpha")
    }

    @Test
    fun accentDerivationMatchesTheMock() {
        val t = KitTheme.DEFAULT.withAccent(0xFF3B82F6.toInt())
        assertEquals(0xFF3B82F6.toInt(), t.accent)
        assertNear(Tokens.Accent.LIGHT, t.accentLight, "light")
        assertNear(Tokens.Accent.LABEL, t.accentLabel, "label")
        assertNear(Tokens.Accent.HOVER, t.accentHover, "hover")
        assertNear(Tokens.Accent.DIM, t.accentDim, "dim")
    }

    @Test
    fun otherAccentsStayOrderedAndKeepAlpha() {
        for (hue in intArrayOf(0xFFEF4444.toInt(), 0xFF34D399.toInt(), 0x80A78BFA.toInt())) {
            val t = KitTheme.DEFAULT.withAccent(hue)
            fun lum(c: Int) = (c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)
            assertTrue(lum(t.accentLight) > lum(t.accentLabel), "light brighter than label for #%08X".format(hue))
            assertTrue(lum(t.accentDim) < lum(hue), "dim darker for #%08X".format(hue))
            assertEquals(hue ushr 24, t.accentDim ushr 24)
            assertEquals(Tokens.Surface.WINDOW, t.surfaceWindow)
        }
    }

    @Test
    fun defaultEqualsTheTokens() {
        val d = KitTheme.DEFAULT
        assertEquals(Tokens.Surface.WINDOW, d.surfaceWindow)
        assertEquals(Tokens.Surface.SWITCH_KNOB_OFF, d.surfaceSwitchKnobOff)
        assertEquals(Tokens.Border.RING_SEPARATOR, d.borderRingSeparator)
        assertEquals(Tokens.Text.ON_BADGE, d.textOnBadge)
        assertEquals(Tokens.Accent.BASE, d.accent)
        assertEquals(Tokens.Accent.DIM, d.accentDim)
        assertEquals(Tokens.Tint.ALL, d.tints)
        assertEquals(Tokens.State.DANGER, d.stateDanger)
    }

    @Test
    fun typeSizeFollowsTheLegacyEm() {
        assertEquals(9f * com.soulreturns.soulkit.text.MsdfFont.LEGACY_EM, Tokens.Type.CAPTION.size)
        assertEquals(600, Tokens.Type.DISPLAY.weight)
        assertEquals(6, Tokens.Tint.ALL.size)
        assertEquals(10, Tokens.Space.ALL.size)
    }
}
