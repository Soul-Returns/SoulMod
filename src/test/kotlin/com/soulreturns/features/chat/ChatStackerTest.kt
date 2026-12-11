package com.soulreturns.features.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Compact chat's stacking: repeats replace their earlier copy, dividers never stack and leave with their block. */
class ChatStackerTest {
    private val chat = ArrayList<String>()
    private var next = 0
    private val stacker = ChatStacker<String, String> { chat.remove(it) }

    /** Sends [text] at [now] seconds; returns its count. */
    private fun send(text: String, now: Long = 0, windowS: Long = 60): Int {
        val seen = stacker.arrive(text, ChatStacker.isDivider(text), now * 1000, windowS * 1000)
        val shown = "${next++}:$text" + if (seen > 1) " ($seen)" else ""
        chat += shown
        stacker.shown(shown)
        return seen
    }

    private fun texts() = chat.map { it.substringAfter(':') }

    @Test
    fun repeatsReplaceTheirEarlierCopyWithACounter() {
        assertEquals(1, send("Sold 64 Coal"))
        send("Something else")
        assertEquals(2, send("Sold 64 Coal"))
        assertEquals(3, send("Sold 64 Coal"))
        assertEquals(listOf("Something else", "Sold 64 Coal (3)"), texts())
    }

    @Test
    fun aRepeatAfterTheWindowStartsOver() {
        send("Sold 64 Coal", now = 0)
        assertEquals(1, send("Sold 64 Coal", now = 61))
        assertEquals(listOf("Sold 64 Coal", "Sold 64 Coal"), texts())
    }

    @Test
    fun aRepeatedBlockTakesItsEarlierFrameAlong() {
        val bar = "-----------------------------------------------------"
        repeat(3) {
            send(bar)
            send("Soul has invited you to join their party!")
            send("You have 60 seconds to accept. Click here to join!")
            send(bar)
        }
        assertEquals(
            listOf(bar, "Soul has invited you to join their party! (3)", "You have 60 seconds to accept. Click here to join! (3)", bar),
            texts(),
        )
    }

    @Test
    fun differentBlocksKeepTheirDividers() {
        val bar = "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"
        send(bar)
        send("SKILL LEVEL UP Mining XXV")
        send(bar)
        send(bar)
        send("SKILL LEVEL UP Mining XXVI")
        send(bar)
        assertEquals(6, chat.size)
        assertEquals(listOf(bar, bar, bar, bar), texts().filter { it == bar })
    }

    @Test
    fun dividersAreRecognizedOnlyWhenTheLineIsAllDashes() {
        assertTrue(ChatStacker.isDivider("------"))
        assertTrue(ChatStacker.isDivider("=========="))
        assertFalse(ChatStacker.isDivider("-----"))
        assertFalse(ChatStacker.isDivider("--- Party ---"))
    }
}
