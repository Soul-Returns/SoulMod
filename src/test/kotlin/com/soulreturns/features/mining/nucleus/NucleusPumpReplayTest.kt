package com.soulreturns.features.mining.nucleus

import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.features.contests.NucleusProfitCapture
import com.soulreturns.util.MessageHandler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Replays recording `2026-11-28_19-31-59_nucleus-loot` (Hypixel) through the real chat pump
 * ([MessageHandler.receive]): one whole run (Goblin Egg, Jungle Key, Apparatus, loot bundle) and the
 * 19:29 bundle with three identical `Enchanted Book (Lapidary I)` lines.
 *
 * `ChatMessage.raw` is the trimmed plain text, which loses the four-space indent of the reward lines:
 * fed `raw`, the tracker and every contest run read no loot at all (0.3.2 to 0.3.4, contest runs worth
 * 0 coins); `ChatMessage.text` keeps it. The pump used to drop identical lines within 50 ms, which
 * counted the three books once.
 */
class NucleusPumpReplayTest {
    private val codes = Regex("§#[0-9a-fA-F]{6}|§.")

    /** The recorded lines as Fabric hands them to the pump: plain components (the recording is their legacy text). */
    private fun pump(resource: String): List<ChatMessage> {
        val lines = javaClass.getResource(resource)!!.readText().lineSequence().filter { it.isNotBlank() }.map { line ->
            Json.parseToJsonElement(line).jsonObject.getValue("chat").jsonPrimitive.content.replace(codes, "")
        }.toList()
        val out = ArrayList<ChatMessage>()
        sink = out
        try {
            lines.forEach { MessageHandler.receive(Component.literal(it)) }
        } finally {
            sink = null
        }
        assertEquals(lines.size, out.size, "every line reaches the bus once")
        return out
    }

    private fun events(resource: String): List<NucleusEvent> {
        val parser = NucleusChatParser()
        return pump(resource).mapNotNull { parser.feed(it.text) }
    }

    @Test
    fun wholeRunFromThePump() {
        val events = events(RUN)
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
    fun identicalLinesAllCount() {
        val bundle = events(BUNDLE_1929).filterIsInstance<NucleusEvent.LootBundle>().single()
        assertEquals(21, bundle.items.size)
        assertEquals(3, bundle.items.count { it == NucleusLoot("Enchanted Book (Lapidary I)", 1) })
    }

    @Test
    fun contestUploadCarriesTheLoot() {
        val bundle = events(BUNDLE_1929).filterIsInstance<NucleusEvent.LootBundle>().single()
        val run = NucleusRunCapture.build(bundle.items, 1_795_890_545_514L, Triple(null, null, true), null) { null }
        val upload = NucleusProfitCapture.upload(run, "0".repeat(32), 0, "1".repeat(32))
        assertEquals(20, upload.items.size)
        assertEquals(3, upload.items.filter { it.name == "Enchanted Book (Lapidary I)" }.sumOf { it.count })
        assertEquals("Treasurite", upload.items.first().name)
        assertEquals(5L, upload.items.first().count)
        assertEquals(mapOf("gemstone" to 4483L), upload.powder)
    }

    private companion object {
        const val RUN = "/nucleus/2026-11-28_19-31-59.ndjson"
        const val BUNDLE_1929 = "/nucleus/2026-11-28_19-29-05_bundle.ndjson"

        @Volatile var sink: MutableList<ChatMessage>? = null

        init {
            Events.subscribe<ChatMessage> { m -> sink?.add(m) }
        }
    }
}
