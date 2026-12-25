package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.hud.EndRevealTimeline as T
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContestsLayoutTest {
    @Test
    fun podiumScheduleMatchesEndfx() {
        val s = T.schedule(T.PODIUM, 5)
        assertContentEquals(longArrayOf(3760, 2460, 1510, 980, 700), s.at)
        assertEquals(4210L, s.burst)
        assertEquals(5360L, s.settled)
        assertEquals(15360L, s.close)
        assertEquals(15360L + T.FADE_OUT_MS, s.end)
    }

    @Test
    fun framesAtFixedTimes() {
        val s = T.schedule(T.PODIUM, 5)
        // Before a place's moment its block is empty; 450 ms later it is full height.
        assertEquals(0.0, T.blockHeight(0, 3000, s))
        assertEquals(T.POD_HEIGHT[0].toDouble(), T.blockHeight(0, 3760 + 450, s), 1e-9)
        // Title fades in over 120..570 ms.
        assertEquals(0.0, T.titleAlpha(100, s), 1e-9)
        assertEquals(1.0, T.titleAlpha(570, s), 1e-9)
        // Countdown after settling, then the fade-out.
        assertEquals(10, T.secondsLeft(5360, s))
        assertEquals(1, T.secondsLeft(14500, s))
        assertEquals(0.0, T.out(15360 + T.FADE_OUT_MS, s), 1e-9)
        // No confetti before the burst, some right after.
        assertTrue(T.confetti(4000, s.burst, 640.0, 200.0, 1.0).isEmpty())
        assertTrue(T.confetti(4400, s.burst, 640.0, 200.0, 1.0).isNotEmpty())
    }

    @Test
    fun bannerHasNoBurst() {
        val s = T.schedule(T.BANNER, 4)
        assertNull(s.burst)
        assertTrue(s.close > s.settled)
    }

    @Test
    fun goalStepperWalksOneFiveTen() {
        assertEquals(listOf(5, 10, 15), generateSequence(1) { goalStep(it, up = true) }.drop(1).take(3).toList())
        assertEquals(listOf(10, 5, 1, 1), generateSequence(15) { goalStep(it, up = false) }.drop(1).take(4).toList())
        assertEquals(10, goalStep(7, up = true))
        assertEquals(5, goalStep(7, up = false))
    }
}
