package com.soulreturns.soulkit.theme

import kotlin.math.abs
import kotlin.math.pow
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

    private fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val v = (color ushr shift and 255) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return channel(16) * 0.2126 + channel(8) * 0.7152 + channel(0) * 0.0722
    }

    @Test
    fun hintsAndKeyboardFocusStayVisibleOverABrightWorld() {
        val window = KitTheme.DEFAULT.surfaceWindow
        val alpha = window ushr 24
        fun overWhite(shift: Int) = (255 - alpha + ((window ushr shift and 255) * alpha + 127) / 255) shl shift
        val bg = luminance(overWhite(16) or overWhite(8) or overWhite(0))
        for (color in Tokens.Tint.ALL + listOf(0x80181820.toInt(), 0xFF000000.toInt())) {
            val theme = KitTheme.DEFAULT.withAccent(color)
            for (fg in listOf(theme.textSecondary, theme.textDim)) {
                assertTrue((luminance(fg) + 0.05) / (bg + 0.05) >= 4.5)
            }
            assertEquals(255, theme.focusRing ushr 24)
            assertTrue((luminance(theme.focusRing) + 0.05) / (bg + 0.05) >= 3)
        }
    }

    @Test
    fun primaryLabelsStayReadableAcrossAccentThemes() {
        for (color in Tokens.Tint.ALL + listOf(0xFFFFFFFF.toInt(), 0xFF181820.toInt())) {
            val t = KitTheme.DEFAULT.withAccent(color)
            for (fill in listOf(t.buttonAccent, t.buttonAccentHover)) {
                val contrast = (luminance(t.textOnAccent) + 0.05) / (luminance(fill) + 0.05)
                assertTrue(contrast >= 4.5, "Contrast $contrast for ${color.toUInt().toString(16)}")
            }
            assertTrue(luminance(t.buttonAccentHover) > luminance(t.buttonAccent))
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
