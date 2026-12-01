package com.soulreturns.util

import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pump next to other mods' Fabric listeners, delivered the way Fabric's `ChatListenerMixin` does:
 * `ALLOW_GAME`, then `MODIFY_GAME` + `GAME`, or `GAME_CANCELED` with the untouched message.
 *
 * Recorded 2026-12-01 on Hypixel with SkyOcean's stylized chat prefixes on: `GAME` carried
 * `GUILD > [MVP+] Name [Shrimp]: me`, and the Vanguard guild call invited nobody.
 */
class MessageHandlerTest {
    private fun deliver(line: String, mode: String): List<String> {
        val out = ArrayList<ChatMessage>()
        sink = out
        other = mode
        try {
            val message = Component.literal(line)
            if (ClientReceiveMessageEvents.ALLOW_GAME.invoker().allowReceiveGameMessage(message, false)) {
                val modified = ClientReceiveMessageEvents.MODIFY_GAME.invoker().modifyReceivedGameMessage(message, false)
                ClientReceiveMessageEvents.GAME.invoker().onReceiveGameMessage(modified, false)
            } else {
                ClientReceiveMessageEvents.GAME_CANCELED.invoker().onReceiveGameMessageCanceled(message, false)
            }
        } finally {
            sink = null
            other = ""
        }
        return out.map { it.raw }
    }

    @Test
    fun aRewrittenLineIsReadAsSent() {
        assertEquals(listOf(LINE), deliver(LINE, "rewrite"))
    }

    @Test
    fun aCanceledLineIsReadOnce() {
        assertEquals(listOf(LINE), deliver(LINE, "cancel"))
    }

    @Test
    fun aLineCanceledAheadOfThePumpIsReadOnce() {
        assertEquals(listOf(LINE), deliver(LINE, "cancel-early"))
        assertEquals(listOf(LINE), deliver(LINE, ""), "the next line is not taken for the canceled one")
    }

    private companion object {
        const val LINE = "Guild > [MVP+] Lokaa [Shrimp]: me"

        @Volatile var sink: MutableList<ChatMessage>? = null

        /** What the other mod does to the line under test; empty outside a test, so its listeners stay inert. */
        @Volatile var other = ""

        init {
            MessageHandler.register()
            Events.subscribe<ChatMessage> { m -> sink?.add(m) }
            val early = Identifier.fromNamespaceAndPath("soultest", "early")
            ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(early, Identifier.fromNamespaceAndPath("soul", "first"))
            ClientReceiveMessageEvents.ALLOW_GAME.register(early, ClientReceiveMessageEvents.AllowGame { _, _ -> other != "cancel-early" })
            ClientReceiveMessageEvents.ALLOW_GAME.register { _, _ -> other != "cancel" }
            ClientReceiveMessageEvents.MODIFY_GAME.register { message, _ ->
                if (other == "rewrite") Component.literal(message.string.replace("Guild >", "GUILD >")) else message
            }
        }
    }
}
