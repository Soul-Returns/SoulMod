package com.soulreturns.features.chat

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatMessagesPanelTest {
    @Test
    fun acceptsOnlyFourToEightAsciiDigitsIncludingLeadingZeros() {
        assertTrue(ChatMessagesPanel.validPin("0001"))
        assertTrue(ChatMessagesPanel.validPin("12345678"))
        for (invalid in listOf("", "123", "123456789", " 1234", "123a", "１２３４")) {
            assertFalse(ChatMessagesPanel.validPin(invalid))
        }
    }
}
