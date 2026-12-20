package com.soulreturns.soulkit.hud.alert

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlertQueueTest {
    private val queue = AlertQueue()

    @Test
    fun `a higher priority timed alert preempts then reveals the persistent warning`() {
        persistent("Section locked", now = 100L)
        timed("bal", priority = 20, now = 200L, duration = 4_000L)
        timed("other", priority = 0, now = 300L, duration = 1_000L)

        assertView(300L, "bal", 2)
        assertEquals(listOf("bal", "section", "other"), queue.active(300L).map { it.id })
        assertView(1_299L, "bal", 2)
        assertView(1_300L, "bal", 1) // A hidden alert's deadline updates the count before the next tick.
        assertView(4_199L, "bal", 1)
        assertView(4_200L, "section", 0)

        queue.dismissPersistent("section")
        assertView(4_200L, null, 0)
        assertTrue(queue.active(4_200L).isEmpty())
    }

    @Test
    fun `dismissing the only alert or reaching its exact deadline leaves no badge`() {
        assertView(0L, null, 0)
        timed("a", priority = 0, now = 100L, duration = 500L)
        assertView(599L, "a", 0)
        assertView(600L, null, 0)
        timed("b", priority = 0, now = 600L, duration = 500L)
        queue.expire(600L)
        assertView(600L, "b", 0)
        queue.dismissTimed("b")
        assertView(600L, null, 0)
    }

    @Test
    fun `same tick arrivals use actual arrival order and live refreshes do not jump the queue or replay a sound`() {
        assertTrue(persistent("Section locked", now = 100L))
        assertTrue(timed("first", priority = 5, now = 100L, duration = 1_000L))
        assertTrue(timed("second", priority = 5, now = 100L, duration = 1_000L))
        assertFalse(queue.showTimed("first", "Refreshed", null, Alerts.RED, 5, 800L, 1_000L))
        assertFalse(persistent("One terminal left", now = 800L))
        assertView(1_099L, "second", 2)
        assertView(1_100L, "first", 1)
        assertEquals("Refreshed", queue.view(1_100L).top?.title)
        assertView(1_799L, "first", 1)
        assertView(1_800L, "section", 0)
        assertEquals("One terminal left", queue.view(1_800L).top?.title)

        assertTrue(timed("first", priority = 5, now = 1_800L, duration = 1_000L))
        assertView(1_800L, "first", 1)
        queue.dismissPersistent("section")
        assertTrue(persistent("Section locked", now = 1_801L))
        assertView(1_801L, "section", 1)
    }

    @Test
    fun `reduce motion keeps the warning opaque without changing its deadline`() {
        timed("a", priority = 0, now = 0L, duration = 4_000L)
        assertEquals(1f, queue.view(3_500L).opacity(3_500L, reducedMotion = false))
        val fading = queue.view(3_750L)
        assertEquals(0.5f, fading.opacity(3_750L, reducedMotion = false))
        assertEquals(1f, fading.opacity(3_750L, reducedMotion = true))
        assertEquals(1f, queue.view(3_999L).opacity(3_999L, reducedMotion = true))
        val expired = queue.view(4_000L)
        assertNull(expired.top)
        assertEquals(0f, expired.opacity(4_000L, reducedMotion = true))
    }

    private fun assertView(now: Long, id: String?, more: Int) {
        val view = queue.view(now)
        assertEquals(id, view.top?.id)
        assertEquals(more, view.more)
    }

    private fun persistent(title: String, now: Long) =
        queue.showPersistent("section", title, null, Alerts.RED, priority = 5, now = now)

    private fun timed(id: String, priority: Int, now: Long, duration: Long) =
        queue.showTimed(id, id, null, Alerts.RED, priority, now, duration)
}
