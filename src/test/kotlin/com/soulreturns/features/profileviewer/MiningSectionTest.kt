package com.soulreturns.features.profileviewer

import net.minecraft.core.component.DataComponentMap
import net.minecraft.world.item.Items
import com.soulreturns.data.hypixel.HotmTree
import com.soulreturns.data.hypixel.HotmTreeSnapshot
import com.soulreturns.data.hypixel.PlayerIdentity
import com.soulreturns.data.hypixel.SkyblockProfiles
import com.soulreturns.data.hypixel.SoulStatsAnswer
import com.soulreturns.data.hypixel.SoulStatsClient
import com.soulreturns.data.hypixel.SoulStatsEnvelope
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.sections.MiningSection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Mining section built from the shared fixtures with the mining fragments merged into the viewed
 * member (`fragments/mining-<fixture>.json`), against the served tree (`fragments/hotm-tree.json`) or none.
 */
class MiningSectionTest {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @BeforeTest
    fun boot() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        // A real game binds item default components on the data pack load; a bare bootstrap leaves them unbound.
        for (item in listOf(Items.DIAMOND, Items.EMERALD, Items.COAL, Items.EMERALD_BLOCK, Items.COAL_BLOCK, Items.REDSTONE_BLOCK)) {
            val holder = item.builtInRegistryHolder()
            if (!holder.areComponentsBound()) holder.bindComponents(DataComponentMap.EMPTY)
        }
    }

    private fun resource(path: String) = javaClass.getResource(path)!!.readText()

    private val tree = HotmTree(json.decodeFromString(HotmTreeSnapshot.serializer(), resource("/profileviewer/fragments/hotm-tree.json")))

    /** [name]'s fixture with `fragments/mining-<name>.json` merged into the selected profile's member. */
    private fun fixture(name: String): JsonObject {
        val f = json.parseToJsonElement(resource("/profileviewer/fixtures/$name.json")).jsonObject
        val fragment = json.parseToJsonElement(resource("/profileviewer/fragments/mining-$name.json")).jsonObject
        val uuid = f["uuid"]!!.jsonPrimitive.content
        val wrap = f["profiles"]!!.jsonObject
        val profiles = JsonArray(
            wrap["profiles"]!!.jsonArray.map { p ->
                val profile = p.jsonObject
                if (profile["selected"]?.jsonPrimitive?.booleanOrNull != true) return@map profile
                val members = profile["members"]!!.jsonObject
                JsonObject(profile + ("members" to JsonObject(members + (uuid to JsonObject(members[uuid]!!.jsonObject + fragment)))))
            },
        )
        return SpvFixtures.resolveTimes(JsonObject(f + ("profiles" to JsonObject(wrap + ("profiles" to profiles)))), NOW).jsonObject
    }

    private fun context(name: String): ProfileContext {
        val f = fixture(name)
        val identity = PlayerIdentity(f["uuid"]!!.jsonPrimitive.content, f["name"]!!.jsonPrimitive.content)
        val profiles = SkyblockProfiles.from(f["profiles"]!!.jsonObject)
        val profile = profiles.pick(null)!!
        val soul = (f["soulStats"] as? JsonObject)?.let { spec ->
            val status = spec["status"]!!.jsonPrimitive.int
            if (status == 200) {
                SoulStatsAnswer(json.decodeFromJsonElement(SoulStatsEnvelope.serializer(), spec["body"]!!), SoulStatsClient.CODE_OK)
            } else {
                SoulStatsAnswer(null, if (status == 403) SoulStatsClient.CODE_NOT_SHARED else SoulStatsClient.CODE_NOT_A_USER)
            }
        }
        return ProfileContext(
            identity, profiles, profile, profile.member(identity.uuidUndashed)!!, isSelf = false,
            caps = null, capsLoaded = true, soulAnswer = soul, nowMs = NOW, opener = {}, looker = {},
        )
    }

    private fun render(fixture: String, tree: HotmTree = this.tree, w: Int = 969) =
        renderProfile(context(fixture), w) { ctx, ui -> MiningSection.build(ctx, ui, tree) }

    @Test
    fun `an endgame tree with its summary`() {
        val (c, _) = render("sam")
        val text = c.all()
        for (s in listOf(
            "Heart of the Mountain", "26 of 46 nodes", "Tier 10", "max tier", "25 spent · 0 to spend", "Level 10", "1,402,551",
            "Pickobulus", "Selected pickaxe ability", "Mithril", "431,207", "12.3M total · 11.8M spent", "Gemstone", "Glacite",
            "Maxed", "Leveling", "Not unlocked", "Ability",
        )) assertTrue(s in text, "missing '$s' in: $text")
        for (tier in 1..10) assertTrue(tier.toString() in c.texts, "tier label $tier")
        val perks = c.nodes.filter { it.kind == "ItemSlot" }
        assertTrue(perks.any { "182" in it.text && "Mole" in it.text })
        assertTrue(perks.any { "10" in it.text && "Core of the Mountain" in it.text })
        assertTrue(perks.any { "Pickobulus" in it.text && "selected" in it.text })
        assertEquals(51, perks.size, "46 nodes + the selected ability + 4 legend icons")
    }

    @Test
    fun `glacite, forge, nucleus and mineshaft cards`() {
        val text = render("sam").first.all()
        for (s in listOf(
            "Glacite", "Mineshafts entered", "412", "Lapis corpses looted", "380", "Vanguard corpses looted", "Fossils donated", "3", "Fossil dust", "23,411",
            "Forge", "times from the start time Hypixel reports", "Refined Mithril", "Mithril Plate", "Empty",
            "Crystal Nucleus", "203 crystals placed", "Jade", "placed", "Amber", "found", "Sapphire", "missing", "Topaz",
            "Mineshaft odds",
        )) assertTrue(s in text, "missing '$s' in: $text")
        assertTrue("Jasper" !in text, "only the five Nucleus crystals")
        assertTrue(text.indexOf("Lapis corpses") < text.indexOf("Umber corpses") && text.indexOf("Umber corpses") < text.indexOf("Tungsten corpses"))
        assertEquals(4, Regex("Empty").findAll(text).count(), "7 slots at tier 10, three busy")
    }

    @Test
    fun `mid tier with tokens to spend and a disabled perk`() {
        val text = render("joe").first.all()
        for (s in listOf("Tier 6", "53,000 / 150,000 XP to Tier 7", "11 spent · 1 to spend", "Level 3", "12 of 46 nodes", "Fisher_Joe doesn't use Soul")) {
            assertTrue(s in text, "missing '$s' in: $text")
        }
        assertEquals(6, Regex("Empty").findAll(text).count(), "6 Forge slots at tier 6, none busy")
    }

    @Test
    fun `no skill_tree in the response`() {
        val text = render("builder").first.all()
        for (s in listOf(
            "No Heart of the Mountain in the response", "Hypixel sent no skill_tree for Builder42 on this profile.",
            "Nothing from the Glacite Tunnels", "Forge not unlocked", "No Crystal Hollows data", "Builder42 hasn't shared their Soul stats",
        )) assertTrue(s in text, "missing '$s' in: $text")
    }

    @Test
    fun `without the tree table the levels are a plain list`() {
        val (c, _) = render("sam", tree = HotmTree(HotmTreeSnapshot()))
        val text = c.all()
        for (s in listOf(
            "Tree layout unavailable", "HOTM XP", "1,402,551", "Tokens spent", "25", "Core of the Mountain", "Level 10", "Selected ability", "Pickobulus",
            "Mole", "182", "Warm Heart", "50 off", "Mithril", "431,207", "Glacite",
        )) assertTrue(s in text, "missing '$s' in: $text")
        assertTrue(c.nodes.none { it.kind == "ItemSlot" }, "no tree, no node items")
        assertEquals(0, Regex("Empty").findAll(text).count(), "without the tree the Forge lists up to the last busy slot (1 to 3, all busy)")
    }

    @Test
    fun `summary beside the tree when wide, below it when narrow`() {
        val (wide, wideH) = render("sam", w = 969)
        val (narrow, narrowH) = render("sam", w = 476)
        val wideTier = wide.nodes.first { it.kind == "ListRow" && it.text.startsWith("Tier 10") }
        val widePerks = wide.nodes.filter { it.kind == "ItemSlot" && it.y < wideTier.y + wideTier.h }
        assertTrue(widePerks.maxOf { it.x + it.w } <= wideTier.x, "summary beside the tree")
        val narrowTier = narrow.nodes.first { it.kind == "ListRow" && it.text.startsWith("Tier 10") }
        assertEquals(46, narrow.nodes.count { it.kind == "ItemSlot" && it.y + it.h <= narrowTier.y }, "summary below all perks")
        assertTrue(narrowH > wideH)
        assertEquals(wideH, render("sam", w = 969).second, "deterministic")
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
