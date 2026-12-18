package com.soulreturns.features.mining

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WormCooldownTest {
    private val message = "You hear the sound of something approaching..."

    @Test
    fun countdownRoundsUpAndExpiresOnce() {
        val timer = WormCooldown()
        assertFalse(timer.approach("Party > Miner: $message", 0))
        assertTrue(timer.approach("§e$message", 100))
        assertEquals(30, timer.seconds)
        assertFalse(timer.expired(30_099))
        assertEquals(1, timer.seconds)
        assertTrue(timer.expired(30_100))
        assertEquals(0, timer.seconds)
        assertFalse(timer.expired(30_150))
    }

    @Test
    fun newApproachReplacesDeadlineAndLeavingCancelsIt() {
        val timer = WormCooldown()
        timer.approach(message, 0)
        timer.approach(message, 12_000)
        assertFalse(timer.expired(30_000))
        assertEquals(12, timer.seconds)
        timer.reset()
        assertFalse(timer.expired(42_000))
    }
}
