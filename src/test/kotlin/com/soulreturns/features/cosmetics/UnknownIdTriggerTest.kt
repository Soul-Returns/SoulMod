package com.soulreturns.features.cosmetics

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnknownIdTriggerTest {
    private var now = 1_000_000L
    private fun trigger() = UnknownIdTrigger({ now })

    @Test
    fun `an empty set never triggers`() {
        assertFalse(trigger().shouldRefetch(emptySet()))
    }

    @Test
    fun `the first sighting triggers and the same set waits a minute`() {
        val t = trigger()
        assertTrue(t.shouldRefetch(setOf("cape_ender")))
        now += 30_000
        assertFalse(t.shouldRefetch(setOf("cape_ender")), "a truly gone cosmetic must not loop")
        now += 29_999
        assertFalse(t.shouldRefetch(setOf("cape_ender")))
        now += 2
        assertTrue(t.shouldRefetch(setOf("cape_ender")))
    }

    @Test
    fun `different sets are held to one refetch per ten seconds overall`() {
        val t = trigger()
        assertTrue(t.shouldRefetch(setOf("a")))
        now += 9_999
        assertFalse(t.shouldRefetch(setOf("b")))
        now += 2
        assertTrue(t.shouldRefetch(setOf("b")))
        now += 10_000
        assertFalse(t.shouldRefetch(setOf("b")), "b was asked 10 s ago, its own minute is not over")
    }

    @Test
    fun `an old set may trigger again after clear and the memory is bounded`() {
        val t = UnknownIdTrigger({ now }, maxSets = 3)
        for (i in 0 until 10) {
            assertTrue(t.shouldRefetch(setOf("id$i")))
            now += 10_000
        }
        now += 60_000
        assertTrue(t.shouldRefetch(setOf("id9")))
        t.clear()
        assertTrue(t.shouldRefetch(setOf("id9")))
    }
}
