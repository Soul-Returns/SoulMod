package com.soulreturns.features.cosmetics

import com.soulreturns.config.CosmeticsConfig
import com.soulreturns.config.SoulConfig
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CosmeticsConfigTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun `show cosmetics defaults on`() {
        assertTrue(CosmeticsConfig().enabled)
        assertTrue(SoulConfig().cosmetics.enabled)
    }

    @Test
    fun `an existing config without the field loads as on and a stored off stays off`() {
        assertTrue(json.decodeFromString(SoulConfig.serializer(), """{"general":{}}""").cosmetics.enabled)
        assertFalse(json.decodeFromString(SoulConfig.serializer(), """{"cosmetics":{"enabled":false}}""").cosmetics.enabled)
    }
}
