package com.soulreturns.features.dungeons.boss

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FireFreezeTimingTest {
    /**
     * M3 2026-12-07 run 2 (arrival ticks): line 5077, barrier to air 5238, click 5157 → first charge sound 5159
     * (round trip 2) → freeze 5261. The click for a freeze one tick after the barrier: 5135 (charge 5137, freeze 5239).
     */
    @Test
    fun clickLandsTheFreezeOneTickAfterTheBarrier() {
        val t = FireFreezeTiming()
        t.onLine(5077.0)
        assertEquals(5135.0, t.castAt(2.0))
        assertEquals(5238.0 + 1, t.castAt(2.0)!! + 2 + FireFreezeTiming.FREEZE)
    }

    @Test
    fun countdownThenNowThenNothingUntilTheFreezeLands() {
        val t = FireFreezeTiming()
        assertNull(t.view(5000.0, 2.0), "no line yet")
        t.onLine(5077.0)
        assertEquals(58.0, t.view(5077.0, 2.0)!!.left)
        assertEquals(-10.0, t.view(5145.0, 2.0)!!.left, "NOW stays 10 ticks")
        assertNull(t.view(5146.0, 2.0))
    }

    /** Run 2's own freeze landed 23 ticks after the barrier, run 3's 9 (line 6157, freeze 6327). */
    @Test
    fun ownFreezeShowsWhereItLandedForThreeSeconds() {
        val t = FireFreezeTiming()
        t.onLine(5077.0)
        t.onFreeze(5261.0)
        assertEquals(23.0, t.view(5261.0, 2.0)!!.landed)
        assertNull(t.view(5261.0, 2.0)!!.left)
        assertNull(t.view(5322.0, 2.0))
        t.onLine(6157.0)
        assertEquals(58.0, t.view(6157.0, 2.0)!!.left, "a new fight starts over")
        t.onFreeze(6327.0)
        assertEquals(9.0, t.view(6330.0, 2.0)!!.landed)
    }

    @Test
    fun freezeFarFromTheBarrierIsNotThisFight() {
        val t = FireFreezeTiming()
        t.onLine(5077.0)
        t.onFreeze(5077.0 + 161 + 400)
        assertEquals(-10.0, t.view(5145.0, 2.0)!!.left)
    }
}
