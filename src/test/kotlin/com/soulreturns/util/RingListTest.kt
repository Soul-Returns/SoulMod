package com.soulreturns.util

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** The chat's line list must behave exactly like the ArrayList it replaces, across wrap-around and growth. */
class RingListTest {
    @Test
    fun matchesArrayListUnderMixedEdits() {
        val random = Random(7)
        val ring = RingList<Int>()
        val reference = ArrayList<Int>()
        repeat(20_000) { n ->
            when (random.nextInt(7)) {
                0, 1 -> { ring.addFirst(n); reference.add(0, n) }
                2 -> { ring.add(n); reference.add(n) }
                3 -> if (reference.isNotEmpty()) { ring.removeLast(); reference.removeAt(reference.size - 1) }
                4 -> { val i = random.nextInt(reference.size + 1); ring.add(i, n); reference.add(i, n) }
                5 -> if (reference.isNotEmpty()) { val i = random.nextInt(reference.size); assertEquals(reference.removeAt(i), ring.removeAt(i)) }
                else -> if (reference.size > 3) {
                    val from = random.nextInt(reference.size - 3)
                    ring.subList(from, from + 3).clear()
                    reference.subList(from, from + 3).clear()
                }
            }
        }
        assertEquals<List<Int>>(reference, ring)
        ring.clear()
        ring.addFirst(1)
        assertEquals<List<Int>>(listOf(1), ring)
    }
}
