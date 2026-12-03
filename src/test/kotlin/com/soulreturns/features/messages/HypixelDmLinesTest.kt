package com.soulreturns.features.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HypixelDmLinesTest {
    @Test
    fun incomingLineKeepsTheRankColors() {
        val dm = HypixelDmLines.parse("§dFrom §r§b[MVP§r§c+§r§b] Kaeso§r§7: §r§7you around? need a mage§r")
        assertEquals(HypixelDm(outgoing = false, name = "Kaeso", display = "§b[MVP§c+§b] Kaeso", text = "you around? need a mage"), dm)
    }

    @Test
    fun outgoingLineOfAPlayerWithoutRank() {
        assertEquals(HypixelDm(outgoing = true, name = "Bramble", display = "§7Bramble", text = "np"), HypixelDmLines.parse("§dTo §r§7Bramble§r§7: §r§7np§r"))
    }

    @Test
    fun colonsInTheTextStayInTheText() {
        assertEquals("time: 18:07", HypixelDmLines.parse("From Kaeso: time: 18:07")?.text)
    }

    @Test
    fun otherLinesAreNotMessages() {
        assertNull(HypixelDmLines.parse("§9Party §8> §a[VIP] Lumi§f: ready"))
        assertNull(HypixelDmLines.parse("§e[NPC] From the shop: hello"))
        assertNull(HypixelDmLines.parse("From the depths, a sea creature rises!"))
    }

    @Test
    fun partyAndGuildSendersGiveTheirRankName() {
        assertEquals("Lumi" to "§a[VIP] Lumi", HypixelDmLines.chatDisplay("§9Party §8> §a[VIP] Lumi§f: ready"))
        assertEquals("Kaeso" to "§b[MVP§c+§b] Kaeso", HypixelDmLines.chatDisplay("§2Guild > §b[MVP§c+§b] Kaeso §e[Officer]§f: anyone got a carry"))
        assertNull(HypixelDmLines.chatDisplay("§aYou sold §fEnchanted Mithril"))
    }
}
