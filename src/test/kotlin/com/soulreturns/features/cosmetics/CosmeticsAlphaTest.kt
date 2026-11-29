package com.soulreturns.features.cosmetics

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.platform.http.AlphaGate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CosmeticsAlphaTest {
    @AfterTest
    fun reset() = HypixelNetwork.reset()

    @Test
    fun `no cosmetics endpoint is on the Alpha allowlist`() {
        for (path in listOf("/cosmetics/catalog", "/cosmetics/me", "/cosmetics/assets/" + "a".repeat(64))) assertFalse(AlphaGate.allows("GET", path), path)
        for (path in listOf("/cosmetics/equip", "/cosmetics/watch")) assertFalse(AlphaGate.allows("POST", path), path)
    }

    @Test
    fun `the tracker's network gate is closed on Alpha and until production is confirmed`() {
        HypixelNetwork.reset()
        assertTrue(CosmeticsSync.networkReady(), "off Hypixel (test server) it is open")
        HypixelNetwork.onAddress("mc.hypixel.net")
        assertFalse(CosmeticsSync.networkReady(), "Hypixel, footer not read yet")
        HypixelNetwork.onSidebar(listOf("§ewww.hypixel.net"))
        assertTrue(CosmeticsSync.networkReady())
        HypixelNetwork.reset()
        HypixelNetwork.onAddress("alpha.hypixel.net")
        assertFalse(CosmeticsSync.networkReady())
        assertFalse(Cosmetics.enabled(), "renderers see nothing on Alpha")
        assertEquals(null, Cosmetics.equipped(java.util.UUID(0x4000L, 1), "badge"))
    }
}

class WatchGateTest {
    private fun allows(network: String, confirmed: Boolean = false, testBearer: Boolean = false, dev: Boolean = false) =
        WatchGate.allows(network, confirmed, testBearer, dev)

    @Test
    fun `Hypixel needs the production footer`() {
        assertTrue(allows(HypixelNetwork.PRODUCTION, confirmed = true))
        assertFalse(allows(HypixelNetwork.PRODUCTION, confirmed = false))
    }

    @Test
    fun `other servers name nobody, Alpha included`() {
        assertFalse(allows(HypixelNetwork.NONE, confirmed = true))
        assertFalse(allows(HypixelNetwork.ALPHA, confirmed = true))
    }

    @Test
    fun `the test bearer and a development environment open it anywhere`() {
        assertTrue(allows(HypixelNetwork.NONE, testBearer = true))
        assertTrue(allows(HypixelNetwork.NONE, dev = true))
    }
}
