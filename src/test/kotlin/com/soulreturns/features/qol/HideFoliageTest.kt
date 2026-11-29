package com.soulreturns.features.qol

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HideFoliageTest {
    @Test
    fun offWhenDisabled() {
        assertFalse(HideFoliage.activeInArea(false, "Hub", true, true))
    }

    @Test
    fun hidesEverywhereElse() {
        assertTrue(HideFoliage.activeInArea(true, "Hub", false, false))
        assertTrue(HideFoliage.activeInArea(true, null, false, false))
    }

    @Test
    fun crimsonIsleAndRiftNeedTheirToggle() {
        assertFalse(HideFoliage.activeInArea(true, "Crimson Isle", false, true))
        assertTrue(HideFoliage.activeInArea(true, "Crimson Isle", true, false))
        assertFalse(HideFoliage.activeInArea(true, "The Rift", true, false))
        assertTrue(HideFoliage.activeInArea(true, "The Rift", false, true))
    }
}
