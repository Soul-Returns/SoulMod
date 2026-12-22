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
        val running = "0.4.0-beta.2.test.1+mc26.2"
        assertEquals("test", UpdatePolicy.channel("test", true, running))
        assertEquals("beta", UpdatePolicy.channel("test", false, running))
        assertEquals("beta", UpdatePolicy.channel("test", null, running))
        for (tester in listOf(true, false, null)) {
            assertEquals("beta", UpdatePolicy.channel("beta", tester, running))
            assertEquals("stable", UpdatePolicy.channel("stable", tester, running))
            assertEquals("stable", UpdatePolicy.channel("nightly", tester, running))
        }
    }

    @Test
    fun devUsesPublicUpdatesWithoutResettingTheTestPreference() {
        for (running in listOf("0.4.0-beta.2.dev+mc26.2", "0.4.0-beta.2.work.dev", "0.4.1-beta.0.work.dev+mc26.4")) {
            assertEquals("beta", UpdatePolicy.channel("test", true, running))
            assertEquals("beta", UpdatePolicy.channel("test", null, running))
            assertEquals("beta", UpdatePolicy.channel("beta", true, running))
            assertEquals("stable", UpdatePolicy.channel("stable", true, running))
        }
        assertNull(UpdatePolicy.channelReset("test", true))
        assertEquals("test", UpdatePolicy.channel("test", true, "0.4.0-beta.3+mc26.2"))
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
