package com.soulreturns.features.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageSearchHitsTest {
    private fun hits() = StorageSearchHits<Int, String>(copy = { it })
    private fun matcher(hits: StorageSearchHits<Int, String>): (String) -> Boolean = { it.contains(hits.query) }

    @Test
    fun aMatchTakenOutStaysLitAndCountedUntilTheQueryChanges() {
        val hits = hits()
        hits.query("sword")
        val first = hits.of(1, listOf("sword", "", "bow", "sword"), matcher(hits))!!
        assertEquals(2, first.count)
        // The player takes the first sword out: the page still shows it as a hit, with its item as the ghost.
        val after = hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!
        assertEquals(2, after.count)
        assertTrue(after.lit(0))
        assertEquals("sword", after.stacks[0])
        assertFalse(after.lit(2))

        hits.query("sword")
        assertEquals(2, hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!.count, "the same query keeps the hits")
        hits.query("bow")
        val bow = hits.of(1, listOf("", "", "bow", "sword"), matcher(hits))!!
        assertEquals(1, bow.count)
        assertTrue(bow.lit(2))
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
        assertFalse(hits.of(1, listOf("bow"), matcher(hits))!!.lit(5), "slots past the page are never lit")
    }
}
