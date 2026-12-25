package com.soulreturns.features.profileviewer

import com.soulreturns.data.hypixel.HotmTreeClient
import com.soulreturns.data.hypixel.HotmTreeSnapshot
import com.soulreturns.data.hypixel.PlayerIdentity
import com.soulreturns.data.hypixel.SkillCapsClient
import com.soulreturns.data.hypixel.SkillCapsEnvelope
import com.soulreturns.data.hypixel.SkyblockProfiles
import com.soulreturns.data.hypixel.SoulStatsAnswer
import com.soulreturns.data.hypixel.SoulStatsClient
import com.soulreturns.data.hypixel.SoulStatsEnvelope
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSections
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.soulreturns.features.profileviewer.gui.ProfileItems
import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.data.registries.VanillaRegistries
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.ItemStack
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SectionBuildTest {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Sections build real vanilla [ItemStack]s (decoded items, node icons): the registries must exist, and
     * item default components bound (a real game binds them on the data pack load; a bare bootstrap does not).
     */
    @BeforeTest
    fun boot() {
        bindItemComponents
        ProfileItems.synchronous = true
    }

    internal companion object {
        val bindItemComponents: Unit by lazy {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            //? if >=26.3 {
            /*val lookup = VanillaRegistries.createReloadableLookup(VanillaRegistries.createWorldLookup())
            *///?} else {
            val lookup = VanillaRegistries.createLookup()
            //?}
            BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup).forEach { it.apply() }
        }
    }

    private fun fixture(name: String): JsonObject =
        json.parseToJsonElement(javaClass.getResource("/profileviewer/fixtures/$name.json")!!.readText()).jsonObject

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
        val caps = (f["caps"] as? JsonObject)?.let { SkillCapsClient.fromEnvelope(json.decodeFromJsonElement(SkillCapsEnvelope.serializer(), it)) }
        return ProfileContext(
            identity, profiles, profile, profile.member(identity.uuidUndashed)!!, isSelf = false,
            caps = caps?.forProfile(profile.profileId, profile.selected), capsLoaded = true, soulAnswer = soul,
            nowMs = 1_800_000_000_000L, opener = {}, looker = {},
        )
    }

    private fun render(fixture: String, sectionId: String, w: Int = 969) =
        renderProfile(context(fixture), w, build = ProfileSections.byId(sectionId)!!::build)

    @Test
    fun `every section builds for every fixture at both widths`() {
        for (fixture in listOf("sam", "joe", "builder")) {
            val ctx = context(fixture)
            for (section in ProfileSections.ALL) {
                if (!section.visible(ctx)) continue
                for (w in listOf(969, 476)) {
                    val (_, h) = render(fixture, section.id, w)
                    assertTrue(h > 0, "$fixture/${section.id} at $w is empty")
                }
            }
        }
    }

    @Test
    fun `slayers lists every boss with its level`() {
        val text = render("sam", "slayers").first.all()
        for (boss in listOf("Revenant Horror", "Tarantula Broodfather", "Sven Packmaster", "Voidgloom Seraph", "Inferno Demonlord", "Riftstalker Bloodfiend")) {
            assertTrue(boss in text, "missing $boss")
        }
    }

    @Test
    fun `skills and dungeons read the fixture`() {
        val skills = render("sam", "skills").first.all()
        assertTrue("Farming" in skills && "Runecrafting" in skills)
        val dungeons = render("sam", "dungeons").first.all()
        assertTrue("Catacombs" in dungeons)
        assertTrue("Floor 7" in dungeons || "F7" in dungeons)
    }

    @Test
    fun `skills api off shows the notice, not zeros`() {
        val text = render("builder", "skills").first.all()
        assertTrue("Skills API" in text, text)
        assertTrue("Farming" !in text)
    }

    @Test
    fun `soul section distinguishes shared, private and not a user`() {
        assertTrue("Mineshaft" in render("sam", "soul").first.all())
        assertTrue("Builder42 hasn't shared their Soul stats" in render("builder", "soul").first.all())
        assertTrue("Fisher_Joe doesn't use Soul" in render("joe", "soul").first.all())
    }

    @Test
    fun `overview shows gear, the active pet, the market value block and the highlights`() {
        HotmTreeClient.preview(json.decodeFromString(HotmTreeSnapshot.serializer(), javaClass.getResource("/profileviewer/fragments/hotm-tree.json")!!.readText()))
        try {
            val sam = render("sam", "overview").first.all()
            for (want in listOf("Equipped", "All gear", "Golden Dragon", "Holding", "Market value", "Breakdown", "HOTM", "Tier", "Fairy Souls")) {
                assertTrue(want in sam, "missing '$want' in $sam")
            }
            val builder = render("builder", "overview").first.all()
            for (want in listOf("Inventory API off", "Rabbit", "No pet item", "Banking API off")) {
                assertTrue(want in builder, "missing '$want' in $builder")
            }
        } finally {
            HotmTreeClient.preview(HotmTreeSnapshot())
        }
    }

    @Test
    fun `layout is deterministic and narrower means taller`() {
        val (_, wide) = render("sam", "slayers", 969)
        val (_, again) = render("sam", "slayers", 969)
        val (_, narrow) = render("sam", "slayers", 476)
        assertEquals(wide, again)
        assertTrue(narrow > wide, "narrow $narrow should exceed wide $wide")
    }

}
