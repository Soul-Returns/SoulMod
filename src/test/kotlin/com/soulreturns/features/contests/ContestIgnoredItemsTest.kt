package com.soulreturns.features.contests

import com.soulreturns.data.prices.ItemPrice
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.data.prices.PriceSource
import com.soulreturns.features.contests.gui.ContestsFormat
import com.soulreturns.features.contests.model.Run
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Untradeable items (Jasper Crystal, 2026-11-28): the loot tracker values them with `ItemPrice.best`, the
 * server's contest scoring with `UntradeableItems` (SkyBackend), one rule over the same `/items` flag:
 * a lowest BIN never counts for an item that is not auctionable and not a bazaar product; its NPC price
 * does, else it is worth 0 and the server marks the line `ignored`. The cases match the backend's
 * `ContestPricingTest::testUntradeableItemsAreIgnoredNotUnpriced`.
 */
class ContestIgnoredItemsTest {
    @Test
    fun trackerRuleMatchesTheServer() {
        // Production 2026-11-28: no NPC price, a 777 777 777 BIN from the lowest-BIN mirror.
        val jasper = ItemPrice("JASPER_CRYSTAL", bazaar = null, lowestBin = 777_777_777, auctionable = false, npcSell = null)
        assertNull(jasper.best(PriceSource.BAZAAR_INSTANT_BUY), "ignored: 0 coins")
        val saddle = ItemPrice("TEST_SADDLE", bazaar = null, lowestBin = 30_000_000, auctionable = false, npcSell = 5)
        assertEquals(5L, saddle.best(PriceSource.BAZAAR_INSTANT_BUY), "untradeable with an NPC price: the NPC price")
        val cookie = ItemPrice("TEST_COOKIE", PriceCache.BazaarPrices(9_000_000, 8_000_000), lowestBin = null, auctionable = false, npcSell = null)
        assertEquals(9_000_000L, cookie.best(PriceSource.BAZAAR_INSTANT_BUY), "a bazaar product keeps its bazaar price")
    }

    @Test
    fun ignoredLinesAreNotWithoutAPrice() {
        val run = ContestsApi.json.decodeFromString(
            Run.serializer(),
            """{"runId":"a","value":52000,"unpriced":1,"items":[
              {"name":"Jasper Crystal","id":"JASPER_CRYSTAL","count":1,"unitPrice":0,"value":0,"ignored":true},
              {"name":"Helix Fossil","id":"HELIX","count":1,"unitPrice":52000,"value":52000},
              {"name":"Mystery Thing","id":null,"count":2,"unitPrice":null,"value":0}]}""",
        )
        assertTrue(run.items[0].ignored)
        assertFalse(run.items[1].ignored, "absent = false (servers before 2026-11-28)")
        val split = ContestsFormat.splitLoot(run.items)
        assertEquals(listOf("Helix Fossil"), split.priced.map { it.name })
        assertEquals(listOf("Mystery Thing"), split.unpriced.map { it.name })
        assertEquals(listOf("Jasper Crystal"), split.ignored.map { it.name })
    }
}
