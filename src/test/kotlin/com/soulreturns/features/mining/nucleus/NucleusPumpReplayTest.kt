package com.soulreturns.features.mining.nucleus

import com.soulreturns.data.model.ChatMessage
import com.soulreturns.features.contests.NucleusProfitCapture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Replays recording `2026-11-28_19-31-59_nucleus-loot` (Hypixel, one whole run: Goblin Egg, Jungle Key,
 * Apparatus, loot bundle) the way the chat pump publishes it: `ChatMessage.raw` is the trimmed plain
 * text, which loses the four-space indent of the reward lines. Fed `raw`, the tracker and every contest
 * run read no loot at all (0.3.2 to 0.3.4: contest runs worth 0 coins); `ChatMessage.text` keeps it.
 */
class NucleusPumpReplayTest {
    private val codes = Regex("§#[0-9a-fA-F]{6}|§.")

    /** The recording's lines as published by `MessageHandler` (plain `Component.string`, trimmed `raw`). */
    private val messages: List<ChatMessage> by lazy {
        javaClass.getResource("/nucleus/2026-11-28_19-31-59.ndjson")!!.readText().lineSequence().filter { it.isNotBlank() }.map { line ->
            val legacy = Json.parseToJsonElement(line).jsonObject.getValue("chat").jsonPrimitive.content
            val component = Component.literal(legacy.replace(codes, ""))
            ChatMessage(component.string.trim(), ChatMessage.Source.SERVER, component)
        }.toList()
    }

    private fun events(): List<NucleusEvent> {
        val parser = NucleusChatParser()
        return messages.mapNotNull { parser.feed(it.text) }
    }

    @Test
    fun wholeRunFromThePump() {
        val events = events()
        val bundle = events.filterIsInstance<NucleusEvent.LootBundle>().single()
        assertEquals(
            listOf<NucleusEvent>(
                NucleusEvent.KitUsed(NucleusLines.GOBLIN_EGG_ANY),
                NucleusEvent.CrystalFound("Amber", 1, 5),
                NucleusEvent.CrystalFound("Topaz", 2, 5),
                NucleusEvent.KitUsed("Jungle Key"),
                NucleusEvent.CrystalFound("Amethyst", 3, 5),
                NucleusEvent.CrystalFound("Jade", 4, 5),
                NucleusEvent.CrystalFound("Sapphire", 5, 5),
                NucleusEvent.KitUsed("Precursor Apparatus"),
                NucleusEvent.CrystalPlaced("Sapphire"),
                NucleusEvent.CrystalPlaced("Jade"),
                NucleusEvent.CrystalPlaced("Topaz"),
                NucleusEvent.CrystalPlaced("Amethyst"),
                NucleusEvent.CrystalPlaced("Amber"),
                bundle,
            ),
            events,
        )
        assertEquals(
            listOf(
                NucleusLoot("Bob-omb", 20),
                NucleusLoot("Fine Amber Gemstone", 1),
                NucleusLoot("Fine Amethyst Gemstone", 1),
                NucleusLoot("Fine Jade Gemstone", 2),
                NucleusLoot("Fine Jasper Gemstone", 1),
                NucleusLoot("Fine Ruby Gemstone", 1),
                NucleusLoot("Fine Sapphire Gemstone", 1),
                NucleusLoot("Fine Topaz Gemstone", 1),
                NucleusLoot("Flawed Amethyst Gemstone", 12),
                NucleusLoot("Flawed Jade Gemstone", 24),
                NucleusLoot("Flawed Jasper Gemstone", 6),
                NucleusLoot("Flawed Ruby Gemstone", 42),
                NucleusLoot("Flawed Sapphire Gemstone", 36),
                NucleusLoot("Flawed Topaz Gemstone", 12),
                NucleusLoot("Wishing Compass", 3),
                NucleusLoot("Enchanted Book (Lapidary I)", 1),
                NucleusLoot("Mithril Powder", 4358),
            ),
            bundle.items,
        )
    }

    @Test
    fun contestUploadCarriesTheLoot() {
        val bundle = events().filterIsInstance<NucleusEvent.LootBundle>().single()
        val run = NucleusRunCapture.build(bundle.items, 1_795_890_846_934L, Triple(null, null, true), null) { null }
        val upload = NucleusProfitCapture.upload(run, "0".repeat(32), 0, "1".repeat(32))
        assertEquals(16, upload.items.size)
        assertEquals("Bob-omb", upload.items.first().name)
        assertEquals(20L, upload.items.first().count)
        assertEquals(mapOf("mithril" to 4358L), upload.powder)
    }
}
