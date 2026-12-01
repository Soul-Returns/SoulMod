package com.soulreturns.platform.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LimiterTest {
    @Test
    fun `a 429 without the header is the backend's own limit, as older backends send it`() {
        assertEquals(Limiter.TOKEN, Limiter.of(429, null))
        assertEquals(Limiter.TOKEN, Limiter.of(429, "token"))
        assertEquals(Limiter.TOKEN, Limiter.of(429, "something-new"))
    }

    @Test
    fun `hypixel names Hypixel on a 429 and on a 503`() {
        assertEquals(Limiter.HYPIXEL, Limiter.of(429, "hypixel"))
        assertEquals(Limiter.HYPIXEL, Limiter.of(503, " Hypixel "))
    }

    @Test
    fun `other failures are no limit`() {
        assertNull(Limiter.of(503, null))
        assertNull(Limiter.of(500, "token"))
        assertNull(Limiter.of(401, ""))
    }
}
