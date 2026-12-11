package com.soulreturns.features.chat

import com.soulreturns.config.ChatHider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MessageHidersTest {
    private val on = listOf(ChatHider("teleport_blocked"))

    @Test
    fun hidesOnlyTheExactLineOfAnEnabledHider() {
        assertEquals("teleport_blocked", MessageHiders.matching(on, "There are blocks in the way!"))
        assertEquals("teleport_blocked", MessageHiders.matching(on, "§cThere are blocks in the way! "))
        assertNull(MessageHiders.matching(on, "Kaeso: There are blocks in the way!"))
        assertNull(MessageHiders.matching(on, "There are blocks in the way"))
        assertNull(MessageHiders.matching(listOf(ChatHider("teleport_blocked", enabled = false)), "There are blocks in the way!"))
        assertNull(MessageHiders.matching(emptyList(), "There are blocks in the way!"))
    }

    @Test
    fun countsStartOverOnANewDay() {
        val first = MessageHiders.counted(MessageHiders.Today(), "teleport_blocked", "2026-12-11")
        val second = MessageHiders.counted(first, "teleport_blocked", "2026-12-11")
        assertEquals(MessageHiders.Today("2026-12-11", mapOf("teleport_blocked" to 2)), second)
        assertEquals(MessageHiders.Today("2026-12-12", mapOf("teleport_blocked" to 1)), MessageHiders.counted(second, "teleport_blocked", "2026-12-12"))
    }
}
