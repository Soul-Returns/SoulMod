package com.soulreturns.platform.updater

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatePolicyTest {
    @Test
    fun developmentRunsNeverActAutomatically() {
        assertFalse(UpdatePolicy.automatic(isDevelopment = true))
        assertTrue(UpdatePolicy.automatic(isDevelopment = false))
    }

    @Test
    fun sameNotionAsTheInstallTarget() {
        val game = Path.of("/game").toAbsolutePath()
        val jar = game.resolve("mods/soul-1.0.0.jar")
        for (dev in listOf(true, false)) {
            val target = ModsFolder.locate(dev, "PATH", listOf(jar), game, null)
            assertEquals(!UpdatePolicy.automatic(dev), target is InstallTarget.Unsupported)
        }
        assertIs<InstallTarget.Folder>(ModsFolder.locate(false, "PATH", listOf(jar), game, null))
    }

    @Test
    fun testChannelOnlyForAConfirmedTester() {
        assertEquals("test", UpdatePolicy.channel("test", tester = true))
        // Not a tester, or not known yet this session: behaves as Beta.
        assertEquals("beta", UpdatePolicy.channel("test", tester = false))
        assertEquals("beta", UpdatePolicy.channel("test", tester = null))
        for (tester in listOf(true, false, null)) {
            assertEquals("beta", UpdatePolicy.channel("beta", tester))
            assertEquals("stable", UpdatePolicy.channel("stable", tester))
            assertEquals("stable", UpdatePolicy.channel("nightly", tester))
        }
    }

    @Test
    fun aStoredTestChannelFallsBackToBetaOnceTheBackendSaysNo() {
        assertEquals("beta", UpdatePolicy.channelReset("test", tester = false))
        // Unknown (offline, older backend not yet asked) keeps the stored value.
        assertNull(UpdatePolicy.channelReset("test", tester = null))
        assertNull(UpdatePolicy.channelReset("test", tester = true))
        for (stored in listOf("stable", "beta")) assertNull(UpdatePolicy.channelReset(stored, tester = false))
    }
}
