package com.soulreturns.ui.hud.movable

import com.soulreturns.soulkit.hud.VanillaIds
import kotlin.test.Test
import kotlin.test.assertEquals

class VanillaHudLayoutTest {
    @Test
    fun soulActionBarHidesTheVanillaOne() {
        fun bar(hidden: Boolean) =
            VanillaHudLayout.build(480, 270, 1f, chat = intArrayOf(0, 0, 10, 10), scoreboard = null, bossShown = false, actionBarHidden = hidden)
                .getValue(VanillaIds.ACTION_BAR)
        assertEquals(false, bar(false).hidden)
        assertEquals(true, bar(true).hidden)
    }
}
