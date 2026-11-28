package com.soulreturns.features.search

import com.soulreturns.data.skyblock.SkyblockRarity
import com.soulreturns.features.inventorybuttons.InventoryButtonIcons.ItemLook
import com.soulreturns.features.islandchests.ChestPos
import com.soulreturns.features.islandchests.IslandChestBucket
import com.soulreturns.features.islandchests.IslandChestSearchIndex
import com.soulreturns.features.islandchests.StoredChestItem
import com.soulreturns.features.islandchests.StoredIslandChest
import com.soulreturns.features.islandchests.groupKey
import com.soulreturns.features.islandchests.searchColor
import com.soulreturns.features.islandchests.searchName
import com.soulreturns.features.sacks.SackCount
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Items are one search row by SkyBlock id + name without colors. The fixture `search/jaderald-chest.json` is cut
 * from a live capture (2026-11-28) of a chest full of Jaderalds from four generations of Hypixel's item data
 * (slots 0-8: player heads, rare, 2025 and 2026; slots 72-74: today's paper with an item model, epic) next to the
 * nine Lapidary I books and a few other items.
 */
class ItemGroupingTest {
    private val capture: Map<Int, StoredChestItem> = Json.parseToJsonElement(javaClass.getResource("/search/jaderald-chest.json")!!.readText())
        .jsonObject.getValue("slots").jsonArray.associate { slot ->
            val item = slot.jsonObject.getValue("item").jsonObject
            fun text(key: String) = item[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            val components = item.getValue("components") as JsonObject
            val model = components["model"]?.jsonPrimitive?.content
            val look = if (model != null) ItemLook(text("id")!!, model = model) else ItemLook(text("id")!!, skin = components["texture"]?.jsonPrimitive?.content.orEmpty())
            slot.jsonObject.getValue("slot").jsonPrimitive.int to StoredChestItem(
                text("id")!!, text("sb_id"), text("name"), item.getValue("lore").jsonArray.map { it.jsonPrimitive.content },
                item.getValue("count").jsonPrimitive.int, look, text("custom_data")?.let { Regex("timestamp:(\\d+)L").find(it)?.groupValues?.get(1)?.toLong() },
            )
        }

    private fun item(slot: Int) = capture.getValue(slot)
    private val oldJaderalds = listOf(0, 1, 2, 3, 6, 7, 8).map(::item)
    private val newJaderalds = listOf(72, 73, 74).map(::item)
    private val books = listOf(54, 75, 76, 77, 78, 79, 83, 84, 85).map(::item)

    private fun chest(x: Int, observedAt: Long, vararg items: StoredChestItem) = StoredIslandChest(
        "$x,64,0", listOf(ChestPos(x, 64, 0)), "minecraft:chest", items.toList(), "observer", observedAt = observedAt,
    )

    private fun rows(vararg chests: StoredIslandChest) = rows(listOf("island" to chests.map { SearchEntry(IslandChestSource.Place(it), it.slots) }))
    private fun rows(sources: List<Pair<String, List<SearchEntry>>>) = SearchIndex.build(sources)

    @Test
    fun theFixtureHoldsTheFourGenerationsOfOneItem() {
        assertEquals(10, oldJaderalds.size + newJaderalds.size)
        assertEquals(setOf("JADERALD"), (oldJaderalds + newJaderalds).map { it.skyblockId }.toSet())
        assertEquals(setOf("minecraft:player_head", "minecraft:paper"), (oldJaderalds + newJaderalds).map { it.material }.toSet())
        assertEquals(setOf("§r§9Jaderald", "§r§5Jaderald"), (oldJaderalds + newJaderalds).map { it.displayNameRaw }.toSet())
        assertEquals(10, (oldJaderalds + newJaderalds).map { it.timestamp }.toSet().size)
        assertTrue((oldJaderalds + newJaderalds).map { it.loreLines }.toSet().size > 1)
    }

    @Test
    fun tenJaderaldsAreOneEntryShowingTheNewestForm() {
        val rows = rows(chest(1, 1_000, *oldJaderalds.toTypedArray()), chest(2, 2_000, newJaderalds[0], newJaderalds[1]), chest(3, 1_500, newJaderalds[2]))
        val row = rows.single { it.item.skyblockId == "JADERALD" }
        assertEquals(10L, row.total(listOf("island")))
        assertEquals("Jaderald", row.name)
        assertEquals("minecraft:paper", row.item.material)
        assertEquals("hypixel_skyblock:item/reforge_stones/jaderald", row.item.look?.model)
        assertEquals(SkyblockRarity.EPIC.color, row.item.searchColor())
        assertEquals(item(73).timestamp, row.item.timestamp, "the copy with the highest custom-data timestamp")
    }

    @Test
    fun everyChestHoldingAnyVariantStaysReachableFromTheEntry() {
        val chests = listOf(chest(1, 1_000, *oldJaderalds.toTypedArray()), chest(2, 2_000, newJaderalds[0], newJaderalds[1]), chest(3, 1_500, newJaderalds[2]))
        val row = rows(*chests.toTypedArray()).single()
        val hits = row.hitsIn("island")
        assertEquals(listOf("1,64,0" to 7L, "2,64,0" to 2L, "3,64,0" to 1L), hits.map { it.place.key to it.count })
        assertEquals(listOf(7, 2, 1), hits.map { it.stacks })
        assertEquals(setOf(row.key), (oldJaderalds + newJaderalds).map { it.groupKey() }.toSet())

        val located = IslandChestSearchIndex().search(chests, "jaderald").single()
        assertEquals(row.key, located.key, "the locator and the search list agree on the entry")
        assertEquals(10L, located.count)
        assertEquals(listOf("1,64,0", "2,64,0", "3,64,0"), located.matches.map { it.chest.key })
        assertEquals(listOf(7L, 2L, 1L), located.matches.map { it.count })
        assertEquals("minecraft:paper", located.item.material)
    }

    @Test
    fun copiesFromAnotherSourceJoinTheSameEntry() {
        class Page(override val key: String) : SearchPlace
        val storage = SearchEntry(Page("ender:1"), oldJaderalds.take(2))
        val island = SearchEntry(IslandChestSource.Place(chest(1, 5_000, newJaderalds[0])), listOf(newJaderalds[0]))
        val row = rows(listOf("island" to listOf(island), "storage" to listOf(storage))).single()
        assertEquals(3L, row.total(listOf("island", "storage")))
        assertEquals(1L, row.total(listOf("island")))
        assertEquals(2L, row.total(listOf("storage")))
    }

    @Test
    fun withoutTimestampsTheMostRecentlyObservedPlaceSuppliesTheLook() {
        val old = oldJaderalds.map { it.copy(timestamp = null) }
        val fresh = newJaderalds.map { it.copy(timestamp = null) }
        assertEquals("minecraft:player_head", rows(chest(1, 9_000, old[0]), chest(2, 2_000, fresh[0])).single().item.material)
        assertEquals("minecraft:paper", rows(chest(1, 1_000, old[0]), chest(2, 2_000, fresh[0])).single().item.material)
        assertEquals("minecraft:player_head", rows(chest(1, 2_000, old[0]), chest(2, 2_000, fresh[0])).single().item.material, "a tie keeps the first seen")
        // A copy that carries a timestamp outranks one without, however recently the other's chest was opened.
        assertEquals("minecraft:paper", rows(chest(1, 9_000, old[0]), chest(2, 2_000, newJaderalds[0])).single().item.material)
    }

    @Test
    fun enchantedBooksMergeOnlyWithTheSameEnchantAndLevel() {
        assertEquals(setOf("Lapidary I"), books.map { it.searchName() }.toSet())
        val sameEnchantOtherGeneration = books[0].copy(displayNameRaw = "§r§9Enchanted Book", material = "minecraft:paper", timestamp = 1,
            loreLines = books[0].loreLines.map { it.replace("Combinable in Anvil", "Combinable in Reforge Anvil") })
        val levelTwo = books[0].copy(loreLines = books[0].loreLines.map { it.replace("Lapidary I", "Lapidary II") })
        val otherEnchant = books[0].copy(loreLines = books[0].loreLines.map { it.replace("Lapidary I", "Sharpness V") })
        val rows = rows(chest(1, 1_000, *books.toTypedArray(), sameEnchantOtherGeneration, levelTwo, otherEnchant))
        assertEquals(listOf("Lapidary I", "Lapidary II", "Sharpness V"), rows.map { it.name })
        assertEquals(listOf(10L, 1L, 1L), rows.map { it.total(listOf("island")) })
    }

    @Test
    fun aBookWithNoReadableEnchantmentKeepsItsLoreApart() {
        val plain = books[0].copy(loreLines = listOf("§7Some future description"))
        val other = books[0].copy(loreLines = listOf("§7Another description"))
        assertNotEquals(plain.groupKey(), other.groupKey())
        assertEquals(plain.groupKey(), plain.copy(loreLines = listOf("§9§7Some future description"), timestamp = 5).groupKey())
    }

    @Test
    fun whatThePlayerTellsApartStaysApart() {
        val pet = item(62)
        val legendaryPet = pet.copy(loreLines = pet.loreLines.map { it.replace("§5§lEPIC PET", "§6§lLEGENDARY PET") })
        val levelTwoPet = pet.copy(displayNameRaw = pet.displayNameRaw!!.replace("Lvl 1", "Lvl 2"))
        assertNotEquals(pet.groupKey(), legendaryPet.groupKey(), "a pet's tier is not in its name")
        assertNotEquals(pet.groupKey(), levelTwoPet.groupKey(), "a pet's level is")
        assertEquals(pet.groupKey(), pet.copy(timestamp = 7, look = null, material = "minecraft:paper").groupKey())

        val juju = item(82)
        assertNotEquals(juju.groupKey(), juju.copy(displayNameRaw = juju.displayNameRaw!!.replace("Precise", "Fabled")).groupKey(), "a reforge is in the name")
        assertNotEquals(juju.groupKey(), juju.copy(displayNameRaw = juju.displayNameRaw.replace("✪✪✪✪✪", "✪✪✪")).groupKey(), "so are the stars")
        assertEquals(juju.groupKey(), juju.copy(loreLines = juju.loreLines.map { it.replace("Piercing I", "Piercing II") }, material = "minecraft:paper").groupKey(), "enchants are not")

        val drill = item(86)
        val recombobulated = drill.loreLines.last { it.contains("§k") }
        val plainDrill = drill.copy(loreLines = drill.loreLines.map { if (it == recombobulated) it.replace("§k", "") else it })
        assertNotEquals(drill.groupKey(), plainDrill.groupKey(), "recombobulated copies are their own item")
        assertEquals(drill.groupKey(), drill.copy(material = "minecraft:paper", timestamp = 3, look = null).groupKey())

        val potion = StoredChestItem("minecraft:potion", "POTION", "§rSpeed Potion", listOf("§7Speed I (3:00)", "", "§f§lCOMMON"), 1)
        assertNotEquals(potion.groupKey(), potion.copy(loreLines = listOf("§7Speed II (3:00)", "", "§f§lCOMMON")).groupKey())
        assertEquals(potion.groupKey(), potion.copy(displayNameRaw = "§aSpeed Potion", material = "minecraft:paper", timestamp = 9).groupKey())

        val rune = StoredChestItem("minecraft:player_head", "RUNE", "§d◆ Rainbow Rune I", listOf("§7Rainbow"), 1)
        assertNotEquals(rune.groupKey(), rune.copy(loreLines = listOf("§7Something else")).groupKey())

        val shard = StoredChestItem("minecraft:player_head", "ATTRIBUTE_SHARD", "§9Attribute Shard", listOf("§9Mana Pool I"), 1)
        assertNotEquals(shard.groupKey(), shard.copy(loreLines = listOf("§9Mana Regeneration I")).groupKey())

        val stone = StoredChestItem("minecraft:stone", null, "§fStone", count = 1)
        assertNotEquals(stone.groupKey(), stone.copy(material = "minecraft:andesite").groupKey(), "without a SkyBlock id the vanilla item counts")
        assertEquals(stone.groupKey(), stone.copy(displayNameRaw = "§aStone", loreLines = listOf("§7New lore")).groupKey())
        assertNotEquals(item(60).groupKey(), item(60).copy(skyblockId = "OTHER").groupKey())
    }

    @Test
    fun anItemWhoseLoreAndColorWereRewrittenIsStillOneEntry() {
        val recall = listOf(item(60), item(63))
        val reshaped = item(63).copy(material = "minecraft:paper", displayNameRaw = "§r§6Recall Potion", loreLines = listOf("§7Brand new text"),
            look = ItemLook("minecraft:paper", model = "hypixel_skyblock:item/x"), timestamp = 1)
        assertEquals(recall[0].groupKey(), reshaped.groupKey())
        assertEquals(3L, rows(chest(1, 10, recall[0], recall[1]), chest(2, 20, reshaped)).single { it.item.skyblockId == "RECALL_POTION" }.total(listOf("island")))
    }

    @Test
    fun sackCountsJoinTheMergedEntryWhenItsIdHasOneRow() {
        val sack = SackSearchEntries.build(mapOf("JADERALD" to SackCount(25L))) { SackItemInfo("Jaderald", "minecraft:player_head", null) }
        val everything = oldJaderalds + newJaderalds
        val island = SearchEntry(IslandChestSource.Place(chest(1, 1, *everything.toTypedArray())), everything)
        val row = rows(listOf("island" to listOf(island), "sacks" to sack)).single()
        assertEquals(10L, row.total(listOf("island")))
        assertEquals(25L, row.total(listOf("sacks")))
        assertEquals("minecraft:paper", row.item.material, "a sack's id-only item never replaces a real copy's look")
    }

    @Test
    fun aDownloadedSnapshotTakesIconAndTimestampBackFromTheLocalCopyOfTheSameVariant() {
        val local = chest(1, 1_000, newJaderalds[1])
        val downloaded = chest(1, 1_000, newJaderalds[1].copy(look = null, timestamp = null)).copy(revision = 4)
        val reconciled = IslandChestBucket(shared = listOf(local)).reconcile(4, listOf(downloaded))
        assertEquals(newJaderalds[1], reconciled.shared.single().slots.single())
        assertNull(IslandChestBucket().reconcile(4, listOf(downloaded)).shared.single().slots.single()!!.timestamp)
    }

    @Test
    fun storedChestsFromBeforeTheTimestampFieldStillLoad() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = """{"material":"minecraft:player_head","skyblockId":"JADERALD","displayNameRaw":"§r§9Jaderald","loreLines":["§r§8Reforge Stone"],"count":1,"look":null}"""
        val item = json.decodeFromString(StoredChestItem.serializer(), old)
        assertNull(item.timestamp)
        assertEquals(item, json.decodeFromString(StoredChestItem.serializer(), json.encodeToString(StoredChestItem.serializer(), item)))
        val stamped = item.copy(timestamp = 1_776_620_386_823)
        assertEquals(stamped, json.decodeFromString(StoredChestItem.serializer(), json.encodeToString(StoredChestItem.serializer(), stamped)))
    }
}
