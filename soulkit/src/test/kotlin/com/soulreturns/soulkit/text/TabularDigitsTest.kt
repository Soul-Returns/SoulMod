package com.soulreturns.soulkit.text

import net.minecraft.resources.Identifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TabularDigitsTest {
    private val font = MsdfFont("/assets/soulkit/msdf/baloo2_semibold.json", Identifier.fromNamespaceAndPath("soulkit", "t")).also { it.init() }

    @Test
    fun aCountdownKeepsItsWidthAndTheTextAfterItStaysPut() {
        assertTrue(font.loaded)
        // Proportional digits: "1" is narrower than "8", so the label changes width as it counts.
        assertNotEquals(font.widthF("1.1s", 14f), font.widthF("8.8s", 14f))
        val width = font.widthF("8.8s", 14f, tabular = true)
        for (t in listOf("0.0s", "1.1s", "4.7s", "7.1s", "9.9s")) assertEquals(width, font.widthF(t, 14f, tabular = true), 1e-4f, t)
        var sAt = 0f
        font.layout("1.1s", 14f, tabular = true) { g, _, pen, _ -> if (g.unicode == 's'.code) sAt = pen }
        var sAt8 = 0f
        font.layout("8.8s", 14f, tabular = true) { g, _, pen, _ -> if (g.unicode == 's'.code) sAt8 = pen }
        assertEquals(sAt8, sAt, 1e-4f)
    }
}
