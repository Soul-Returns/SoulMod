package com.soulreturns.config

import kotlin.test.Test
import kotlin.test.assertEquals

/** A fresh install starts on the update channel of the jar the player downloaded. */
class FreshChannelTest {
    @Test
    fun channelFollowsTheJar() {
        assertEquals("beta", ConfigManager.channelFor("0.3.6-beta.3+mc26.2"))
        assertEquals("beta", ConfigManager.channelFor("0.3.7-beta.0.work.dev+mc26.3"))
        assertEquals("stable", ConfigManager.channelFor("0.3.6+mc26.2"))
        assertEquals("stable", ConfigManager.channelFor("0.3.6+mc26.2-pre"))
        assertEquals("stable", ConfigManager.channelFor(""))
    }
}
