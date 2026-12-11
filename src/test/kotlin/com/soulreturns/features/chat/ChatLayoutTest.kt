package com.soulreturns.features.chat

import com.soulreturns.ui.hud.movable.HudAnchor
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the open Soul chat card goes when it is wider than its box (timestamp column, padding). */
class ChatLayoutTest {
    private val wide = 10_000f

    @Test
    fun growsAwayFromTheAnchor() {
        // Box 440 wide, card 479: 39 extra.
        assertEquals(0, ChatLayout.left(HudAnchor.START, 440, 479, -wide, wide))
        assertEquals(-39, ChatLayout.left(HudAnchor.END, 440, 479, -wide, wide))
        assertEquals(-19, ChatLayout.left(HudAnchor.CENTER, 440, 479, -wide, wide))
    }

    @Test
    fun staysOnScreen() {
        // A left-anchored box 20 px from the right edge: the card grows right but stops at the edge.
        assertEquals(-19, ChatLayout.left(HudAnchor.START, 440, 479, -100f, 460f))
        // A right-anchored box 10 px from the left edge: growing left stops at the edge.
        assertEquals(-10, ChatLayout.left(HudAnchor.END, 440, 479, -10f, wide))
        // Wider than the screen: the left edge wins.
        assertEquals(-5, ChatLayout.left(HudAnchor.END, 440, 479, -5f, 400f))
    }

    @Test
    fun noGrowthWithoutExtraWidth() {
        assertEquals(0, ChatLayout.left(HudAnchor.END, 440, 440, -wide, wide))
        assertEquals(0, ChatLayout.left(HudAnchor.CENTER, 440, 440, -wide, wide))
    }

    @Test
    fun dividersAndCenteredMessages() {
        assertEquals(true, ChatLayout.isDivider("-----------------------------------------------------"))
        assertEquals(true, ChatLayout.isDivider("▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"))
        assertEquals(true, ChatLayout.isDivider("  ---------- "))
        assertEquals(false, ChatLayout.isDivider("-----"))
        assertEquals(false, ChatLayout.isDivider("--- Party ---"))
        assertEquals(false, ChatLayout.isDivider(""))

        // Title (27 spaces, ~100 px bold), the long body line (3 spaces, ~300 px), its short wrap (~55 px).
        assertEquals(true, ChatLayout.isCentered(27, 100))
        assertEquals(true, ChatLayout.isCentered(3, 300))
        assertEquals(true, ChatLayout.isCentered(32, 55))
        assertEquals(false, ChatLayout.isCentered(4, 50)) // "    +100 Coins"
        assertEquals(false, ChatLayout.isCentered(0, 300))
        assertEquals(false, ChatLayout.isCentered(40, 0))
    }
}
