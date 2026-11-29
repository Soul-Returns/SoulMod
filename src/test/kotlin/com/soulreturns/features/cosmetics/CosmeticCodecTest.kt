package com.soulreturns.features.cosmetics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CosmeticCodecTest {
    private val sha = "a".repeat(64)

    private val catalog = """
    {"version": 7, "future": true, "cosmetics": [
      {"id":"glint_ender","kind":"name_glint","slot":"name_effect","name":"Ender Glint","description":"A band.",
       "params":{"base":"#B36BFF","highlight":"#FFE9FF","periodMs":2400,"pauseMs":600,"bandWidth":3.5},"assets":{}},
      {"id":"badge_dev","kind":"badge","slot":"badge","name":"Developer","description":"",
       "params":{"image":"image"},"assets":{"image":{"sha256":"$sha","size":1234}}},
      {"id":"companion_scatha","kind":"head_chain_companion","slot":"companion","name":"Scatha","description":"x",
       "params":{"head":"h","body":"b","segments":6,"scale":0.25,"spacing":0.5,"offset":[0.75,1.35,-0.2],"wiggle":{"amplitude":0.4,"periodMs":1600,"phasePerSegment":0.6}},"assets":{}},
      {"id":"hat_wizard","kind":"hat_3d","slot":"hat","name":"Wizard hat","params":{"model":"x"}, "newField": 1},
      {"id":"BAD ID","kind":"badge","slot":"badge","name":"x"},
      {"id":"big_asset","kind":"badge","slot":"badge","name":"x","assets":{"image":{"sha256":"$sha","size":99999}}},
      {"id":"no_hash","kind":"badge","slot":"badge","name":"x","assets":{"image":{"sha256":"zz","size":10}}},
      {"kind":"badge"},
      "not an object"
    ]}
    """

    @Test
    fun `catalog decodes, keeps unknown kinds and slots, skips only broken rows`() {
        val parsed = CosmeticCodec.parseCatalog(catalog)
        assertEquals(7, parsed.version)
        assertEquals(listOf("glint_ender", "badge_dev", "companion_scatha", "hat_wizard"), parsed.entries.map { it.id })
        assertEquals(5, parsed.rejected)
        val hat = parsed.entries.last()
        assertEquals("hat_3d", hat.kind)
        assertEquals("hat", hat.slot)
        assertEquals("", hat.description)
        assertTrue(hat.assets.isEmpty())
        val badge = parsed.entries[1]
        assertEquals(CosmeticAsset(sha, 1234), badge.assets["image"])
        val chain = parsed.entries[2]
        assertEquals(6, chain.params["segments"]?.toString()?.toInt())
        assertEquals(3, (chain.params["offset"] as kotlinx.serialization.json.JsonArray).size)
    }

    @Test
    fun `an empty or absent catalog is empty`() {
        assertTrue(CosmeticCodec.parseCatalog("""{"version":1,"cosmetics":[]}""").entries.isEmpty())
        assertTrue(CosmeticCodec.parseCatalog("""{}""").entries.isEmpty())
    }

    @Test
    fun `unlock line is optional`() {
        val parsed = CosmeticCodec.parseCatalog(
            """{"version":1,"cosmetics":[
              {"id":"glint_ruby","kind":"name_glint","slot":"name_effect","name":"Ruby Glint","unlock":"Find a Perfect Ruby Gemstone"},
              {"id":"glint_ender","kind":"name_glint","slot":"name_effect","name":"Ender Glint","unlock":null},
              {"id":"badge_dev","kind":"badge","slot":"badge","name":"Developer"}
            ]}""",
        )
        assertEquals(listOf("Find a Perfect Ruby Gemstone", null, null), parsed.entries.map { it.unlock })
        assertEquals(0, parsed.rejected)
    }

    @Test
    fun `me decodes with defaults`() {
        val me = CosmeticCodec.parseMe("""{"owned":["a","b"],"equipped":{"badge":"a"},"more":1}""")
        assertEquals(listOf("a", "b"), me.owned)
        assertEquals(mapOf("badge" to "a"), me.equipped)
        assertTrue(CosmeticCodec.parseMe("{}").owned.isEmpty())
    }

    @Test
    fun `watch response maps undashed uuids and skips junk`() {
        val a = UUID.fromString("11111111-2222-4333-8444-555555555555")
        val body = Json.parseToJsonElement(
            """{"loadouts":{"11111111222243338444555555555555":{"badge":"badge_dev","name_effect":"glint_ender","bad":7},"nope":{"badge":"x"},"22222222222243338444555555555555":{}}}""",
        ).jsonObject
        val parsed = CosmeticCodec.parseLoadouts(body)
        assertEquals(2, parsed.size)
        assertEquals(mapOf("badge" to "badge_dev", "name_effect" to "glint_ender"), parsed[a])
        assertEquals(emptyMap(), parsed[UUID.fromString("22222222-2222-4333-8444-555555555555")])
        assertTrue(CosmeticCodec.parseLoadouts(Json.parseToJsonElement("""{"loadouts":[]}""").jsonObject).isEmpty())
    }

    @Test
    fun `equip answer and loadout event`() {
        assertEquals(mapOf("badge" to "badge_dev"), CosmeticCodec.parseEquipped(Json.parseToJsonElement("""{"equipped":{"badge":"badge_dev"}}""").jsonObject))
        assertNull(CosmeticCodec.parseEquipped(Json.parseToJsonElement("""{"x":1}""").jsonObject))
        val event = CosmeticCodec.parseLoadoutEvent(Json.parseToJsonElement("""{"uuid":"11111111222243338444555555555555","equipped":{}}""").jsonObject)
        assertNotNull(event)
        assertEquals(UUID.fromString("11111111-2222-4333-8444-555555555555"), event.first)
        assertTrue(event.second.isEmpty())
        assertNull(CosmeticCodec.parseLoadoutEvent(Json.parseToJsonElement("""{"uuid":"x","equipped":{}}""").jsonObject))
        assertNull(CosmeticCodec.parseLoadoutEvent(Json.parseToJsonElement("""{"uuid":"11111111222243338444555555555555"}""").jsonObject))
    }

    @Test
    fun `requests encode with explicit nulls and empty lists`() {
        assertEquals("""{"slot":"badge","id":null}""", CosmeticCodec.json.encodeToString(EquipRequest.serializer(), EquipRequest("badge", null)))
        assertEquals(
            """{"add":["a"],"remove":[],"reset":true}""",
            CosmeticCodec.json.encodeToString(WatchRequest.serializer(), WatchRequest(listOf("a"), emptyList(), true)),
        )
    }

    @Test
    fun `known players order the level first and keep real uuids only`() {
        val real1 = UUID(0x4000L, 1)
        val real2 = UUID(0x4000L, 2)
        val real3 = UUID(0x4000L, 3)
        val npc = UUID(0x2000L, 4)
        val offlineSelf = UUID(0x3000L, 5)
        val known = KnownPlayers(
            inLevel = linkedMapOf(real2 to "Two", npc to "Npc", offlineSelf to "Me"),
            tabOnly = linkedMapOf(real3 to "Three", real1 to "One"),
            self = offlineSelf,
            selfName = "Me",
        )
        assertEquals(listOf(real2, real3, real1), known.watchOrder())
        assertEquals(mapOf("Two" to real2, "Three" to real3, "One" to real1, "Me" to offlineSelf), known.nameIndex())
        assertEquals(npc, known.anyByName("NPC"))
    }
}
