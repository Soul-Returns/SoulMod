package com.soulreturns.features.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DmCommandsTest {
    @Test
    fun everyMessageVerbWithANameAndTextIsAMessage() {
        assertEquals(DmCommand.To("Kaeso", "you around?"), DmCommands.parse("msg Kaeso you around?"))
        assertEquals(DmCommand.To("Kaeso", "hi"), DmCommands.parse("w Kaeso hi"))
        assertEquals(DmCommand.To("Kaeso", "hi"), DmCommands.parse("tell Kaeso hi"))
        assertEquals(DmCommand.To("Kaeso", "hi"), DmCommands.parse("message Kaeso hi"))
        assertEquals(DmCommand.To("Kaeso", "hi"), DmCommands.parse("MSG Kaeso hi"))
        assertEquals(DmCommand.To("Kaeso", "hi"), DmCommands.parse("/msg Kaeso hi"))
    }

    @Test
    fun theTextKeepsItsInnerSpacesAndLinks() {
        assertEquals(DmCommand.To("lumi_2", "see  https://sky.shiiyu.moe/stats/Kaeso now"), DmCommands.parse("msg  lumi_2   see  https://sky.shiiyu.moe/stats/Kaeso now  "))
    }

    @Test
    fun replyTakesItsText() {
        assertEquals(DmCommand.Reply("thanks!"), DmCommands.parse("r thanks!"))
        assertEquals(DmCommand.Reply("ok"), DmCommands.parse("R   ok "))
    }

    @Test
    fun anythingElseGoesToTheServerUntouched() {
        assertNull(DmCommands.parse("msg Kaeso"), "no text")
        assertNull(DmCommands.parse("msg Kaeso    "), "blank text")
        assertNull(DmCommands.parse("msg"), "no name")
        assertNull(DmCommands.parse("r"), "no reply text")
        assertNull(DmCommands.parse("r    "), "blank reply")
        assertNull(DmCommands.parse("msg not-a-name hi"), "invalid name")
        assertNull(DmCommands.parse("msg ThisNameIsTooLong17 hi"), "name over 16 characters")
        assertNull(DmCommands.parse("pc hello"), "party chat")
        assertNull(DmCommands.parse("whisper Kaeso hi"), "not one of the routed verbs")
        assertNull(DmCommands.parse("reply hi"), "not /r")
        assertNull(DmCommands.parse("msgx Kaeso hi"), "a longer verb")
        assertNull(DmCommands.parse("minecraft:msg Kaeso hi"), "namespaced")
    }
}
