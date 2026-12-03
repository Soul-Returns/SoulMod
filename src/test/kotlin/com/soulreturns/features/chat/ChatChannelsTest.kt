package com.soulreturns.features.chat

import kotlin.test.Test
import kotlin.test.assertEquals

/** Which Soul chat tab a line lands in (S-92), from Hypixel's channel prefixes. */
class ChatChannelsTest {
    @Test
    fun hypixelChannelPrefixes() {
        assertEquals(ChatChannels.GUILD, ChatChannels.of("§2Guild > §b[MVP§c+§b] Kaeso §e[Officer]§f: anyone got a carry for m7?"))
        assertEquals(ChatChannels.PARTY, ChatChannels.of("§9Party §8> §a[VIP] Lumi§f: ready"))
        assertEquals(ChatChannels.MESSAGES, ChatChannels.of("§dFrom §b[MVP§d+§b] Kaeso§7: you around?"))
        assertEquals(ChatChannels.MESSAGES, ChatChannels.of("§dTo §a[VIP] Lumi§7: on my way"))
    }

    @Test
    fun everythingElseIsOnlyInAll() {
        assertEquals(ChatChannels.ALL, ChatChannels.of("§eYou have §a3 §eunclaimed §6Bazaar §eorders."))
        assertEquals(ChatChannels.ALL, ChatChannels.of("§6§lRARE DROP! §5Shard of the Shredded"))
        // The prefix must start the line: a player quoting a channel is not that channel.
        assertEquals(ChatChannels.ALL, ChatChannels.of("§7[NPC] Kat§f: Party > is not a channel here"))
        assertEquals(ChatChannels.ALL, ChatChannels.of("Tomorrow at 5"))
        assertEquals(ChatChannels.ALL, ChatChannels.of("Fromage"))
        assertEquals(ChatChannels.ALL, ChatChannels.of(""))
    }
}
