package com.soulreturns.features.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageSearchHitsTest {
    private fun hits() = StorageSearchHits<Int, String>()
    private fun matcher(hits: StorageSearchHits<Int, String>): (String) -> Boolean = { it.contains(hits.query) }

    @Test
    fun aPageKeepsItsHitsWhenAMatchIsTakenOutUntilTheQueryChanges() {
        val hits = hits()
        hits.query("sword")
        val first = hits.of(1, listOf("sword", "", "bow", "sword"), matcher(hits))!!
        assertEquals(2, first.count)
        // The player takes the first sword out: the page keeps its count (it stays on the wall).
        val after = hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!
        assertEquals(2, after.count)
        assertFalse(after.lit(0, matchesNow = false), "a removed item must not leave a glowing slot")
        assertFalse(after.lit(2, matchesNow = true), "a new match in a previously unmatched slot is not part of this query")
        assertTrue(after.lit(3, matchesNow = true))

        hits.query("sword")
        assertEquals(2, hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!.count, "the same query keeps the hits")
        hits.query("bow")
        val bow = hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!
        assertEquals(1, bow.count)
        assertTrue(bow.lit(2, matchesNow = true))
    }

    @Test
    fun closingStartsOverAndUnknownPagesGetHitsOnceKnown() {
        val hits = hits()
        assertNull(hits.of(1, listOf("sword"), matcher(hits)), "no query, no hits")
        hits.query("sword")
        assertNull(hits.of(2, null, matcher(hits)))
        assertNull(hits.peek(2))
        assertEquals(1, hits.of(2, listOf("sword"), matcher(hits))!!.count)

        hits.of(1, listOf("sword", "sword"), matcher(hits))
        hits.clear()
        assertNull(hits.peek(1))
        assertEquals(0, hits.of(1, listOf("bow"), matcher(hits))!!.count)
        assertFalse(hits.of(1, listOf("bow"), matcher(hits))!!.lit(5, matchesNow = true), "slots past the page are never lit")
    }

    @Test
    fun anEmptiedPageStaysInSearchWhileAnUnknownPageIsNotTreatedAsEmpty() {
        val hits = hits()
        hits.query("sword")
        hits.of(1, listOf("sword"), matcher(hits))
        val emptied = hits.of(1, listOf(""), matcher(hits))!!
        assertTrue(showStoragePage(keep = false, showEmpty = false, knownEmpty = true, hits = emptied.count, hideMisses = true))
        hits.query("")
        assertFalse(showStoragePage(keep = false, showEmpty = false, knownEmpty = true, hits = hits.peek(1)?.count ?: 0, hideMisses = false))
        assertTrue(showStoragePage(keep = false, showEmpty = false, knownEmpty = false, hits = 0, hideMisses = false))
        assertFalse(showStoragePage(keep = false, showEmpty = true, knownEmpty = false, hits = 0, hideMisses = true))
        assertTrue(showStoragePage(keep = true, showEmpty = false, knownEmpty = true, hits = 0, hideMisses = true))
    }
}
