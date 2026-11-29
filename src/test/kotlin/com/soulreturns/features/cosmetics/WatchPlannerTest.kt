package com.soulreturns.features.cosmetics

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchPlannerTest {
    private fun ids(n: Int, from: Int = 0): List<UUID> = (from until from + n).map { UUID(0x4000L, it.toLong()) }

    private fun planner() = WatchPlanner()

    @Test
    fun `nothing to do sends nothing`() {
        val p = planner()
        assertNull(p.next(0))
        p.setDesired(emptyList())
        assertNull(p.next(10_000))
    }

    @Test
    fun `new players go out in one request and are then watched`() {
        val p = planner()
        val a = ids(3)
        p.setDesired(a)
        val req = assertNotNull(p.next(0))
        assertEquals(a, req.add)
        assertTrue(req.remove.isEmpty())
        assertFalse(req.reset)
        assertTrue(p.succeeded(req))
        assertEquals(a.toSet(), p.watchedSnapshot())
        assertNull(p.next(5_000), "nothing changed")
    }

    @Test
    fun `at most one request per interval and never two in flight`() {
        val p = planner()
        p.setDesired(ids(1))
        val first = assertNotNull(p.next(1_000))
        p.setDesired(ids(2))
        assertNull(p.next(1_000 + 1_499), "still in flight")
        p.succeeded(first)
        assertNull(p.next(1_000 + 1_499), "inside the 1.5 s window")
        val second = assertNotNull(p.next(1_000 + 1_500))
        assertEquals(ids(1, from = 1), second.add)
    }

    @Test
    fun `batches of 100 adds and removes`() {
        val p = planner()
        p.setDesired(ids(250))
        val r1 = assertNotNull(p.next(0))
        assertEquals(100, r1.add.size)
        p.succeeded(r1)
        val r2 = assertNotNull(p.next(1_500))
        assertEquals(ids(100, from = 100), r2.add)
        p.succeeded(r2)
        val r3 = assertNotNull(p.next(3_000))
        assertEquals(50, r3.add.size)
        p.succeeded(r3)
        // everyone leaves
        p.setDesired(emptyList())
        val r4 = assertNotNull(p.next(4_500))
        assertEquals(100, r4.remove.size)
        assertTrue(r4.add.isEmpty())
        p.succeeded(r4)
        assertEquals(150, p.watchedSnapshot().size)
    }

    @Test
    fun `the watch set never exceeds 400 and the level comes first`() {
        val p = planner()
        // 450 candidates, most important first: the first 400 are wanted
        val candidates = ids(450)
        p.setDesired(candidates)
        var now = 0L
        repeat(4) {
            val req = assertNotNull(p.next(now))
            p.succeeded(req)
            now += 1_500
        }
        assertEquals(400, p.watchedSnapshot().size)
        assertEquals(candidates.take(400).toSet(), p.watchedSnapshot())
        assertNull(p.next(now), "the 50 beyond the cap are never added")
        // a more important player appears: someone is removed before anyone is added
        p.setDesired(listOf(UUID(0x4000L, 9999)) + candidates.take(399))
        val swap = assertNotNull(p.next(now))
        assertTrue(swap.add.isEmpty(), "no room until the removal is confirmed")
        assertEquals(listOf(candidates[399]), swap.remove)
        p.succeeded(swap)
        val add = assertNotNull(p.next(now + 1_500))
        assertEquals(listOf(UUID(0x4000L, 9999)), add.add)
    }

    @Test
    fun `a reset carries the first 100 and rebuilds the server set`() {
        val p = planner()
        p.setDesired(ids(3))
        p.succeeded(assertNotNull(p.next(0)))
        p.requestResync()
        p.setDesired(ids(150, from = 1))
        val req = assertNotNull(p.next(1_500))
        assertTrue(req.reset)
        assertEquals(100, req.add.size)
        p.succeeded(req)
        assertEquals(ids(100, from = 1).toSet(), p.watchedSnapshot(), "the old set is gone")
        val rest = assertNotNull(p.next(3_000))
        assertFalse(rest.reset)
        assertEquals(50, rest.add.size)
    }

    @Test
    fun `a world change resets only when the server may hold a set`() {
        val p = planner()
        p.worldChanged()
        p.setDesired(ids(2))
        val first = assertNotNull(p.next(0))
        assertFalse(first.reset, "a server that holds nothing needs no reset")
        p.succeeded(first)

        p.worldChanged()
        assertTrue(p.watchedSnapshot().isEmpty())
        p.setDesired(ids(1, from = 5))
        val second = assertNotNull(p.next(1_500))
        assertTrue(second.reset)
        assertEquals(ids(1, from = 5), second.add)
    }

    @Test
    fun `a reset with nobody around is sent once, an empty one never`() {
        val p = planner()
        p.requestResync()
        assertNull(p.next(0), "server holds nothing, nobody to add")
        p.setDesired(ids(1))
        p.succeeded(assertNotNull(p.next(1_500)))
        p.worldChanged()
        val clear = assertNotNull(p.next(3_000))
        assertTrue(clear.reset)
        assertTrue(clear.add.isEmpty())
        p.succeeded(clear)
        assertNull(p.next(10_000))
    }

    @Test
    fun `a request abandoned by a world change is ignored when it answers`() {
        val p = planner()
        p.setDesired(ids(2))
        val req = assertNotNull(p.next(0))
        p.worldChanged()
        assertFalse(p.succeeded(req))
        assertTrue(p.watchedSnapshot().isEmpty())
    }

    @Test
    fun `failures back off, double, cap at a minute and trigger a rebuild`() {
        val p = planner()
        p.setDesired(ids(2))
        var req = assertNotNull(p.next(0))
        p.failed(req, now = 100, retryAfterMs = null)
        assertNull(p.next(100 + 2_999))
        req = assertNotNull(p.next(100 + 3_000))
        assertTrue(req.reset, "the server's state is unknown after a failure")
        p.failed(req, now = 5_000, retryAfterMs = null)
        assertNull(p.next(5_000 + 5_999))
        req = assertNotNull(p.next(5_000 + 6_000))
        p.failed(req, now = 11_000, retryAfterMs = null)
        var now = 20_000L
        repeat(12) {
            val r = assertNotNull(p.next(now + 120_000))
            now += 120_000
            p.failed(r, now, null)
        }
        assertEquals(60_000, p.status(now).backoffMs)
        p.succeeded(assertNotNull(p.next(now + 60_000)).also { })
        assertEquals(0, p.status(now + 60_000).failures)
    }

    @Test
    fun `a 429 retry-after beats the backoff`() {
        val p = planner()
        p.setDesired(ids(1))
        val req = assertNotNull(p.next(0))
        p.failed(req, now = 0, retryAfterMs = 30_000)
        assertNull(p.next(29_999))
        assertNotNull(p.next(30_000))
    }

    @Test
    fun `isWatchedOrPending covers a request in flight`() {
        val p = planner()
        val a = ids(1)
        p.setDesired(a)
        assertFalse(p.isWatchedOrPending(a[0]))
        val req = assertNotNull(p.next(0))
        assertTrue(p.isWatchedOrPending(a[0]))
        p.succeeded(req)
        assertTrue(p.isWatchedOrPending(a[0]))
    }

    @Test
    fun `desired list is deduplicated before the cap`() {
        val p = planner()
        val a = ids(2)
        p.setDesired(a + a)
        assertEquals(a, assertNotNull(p.next(0)).add)
    }
}
