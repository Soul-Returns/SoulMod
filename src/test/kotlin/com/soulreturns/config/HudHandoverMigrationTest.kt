package com.soulreturns.config

import com.soulreturns.soulkit.hud.HudEditorSettings
import com.soulreturns.soulkit.settings.KitSettingsFile
import com.soulreturns.soulkit.hud.HudPlacementData
import com.soulreturns.soulkit.hud.HudPlacementsFile
import com.soulreturns.soulkit.hud.HudTransform
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Version 26 hands every HUD placement, the action bar switch and the Move GUI settings to SoulKit's file; no placement may get lost. */
class HudHandoverMigrationTest {
    private fun resource(name: String): String = javaClass.getResource("/config/$name")!!.readText()

    private val old = resource("v23-hud-placements-2026-12-12.json")
    private val oldTree = ConfigCodec.json.parseToJsonElement(old).jsonObject

    /** Every place a HUD kept its transform, with the HUD that reads it now (modId, key). */
    private val mapping: List<Triple<List<String>, String, String>> =
        listOf(
            Triple(listOf("general", "actionBarTransform"), "soul", "action_bar"),
            Triple(listOf("general", "chatTransform"), "soul", "chat"),
            Triple(listOf("general", "alertTransform"), "soulkit", "alert"),
            Triple(listOf("general", "toggleSprintHudTransform"), "soul", "toggle_sprint"),
            Triple(listOf("combo", "hud"), "soul", "combo"),
            Triple(listOf("contests", "hudTransform"), "soul", "contest_hud"),
            Triple(listOf("contests", "toastTransform"), "soul", "contest_toasts"),
            Triple(listOf("dungeons", "mapHud"), "soul", "dungeon_map"),
            Triple(listOf("fishing", "trackerHudTransform"), "soul", "fishing_tracker"),
            Triple(listOf("mining", "commissions", "hudTransform"), "soul", "commissions"),
            Triple(listOf("mining", "metalDetector", "hudTransform"), "soul", "metal_detector_tracker"),
            Triple(listOf("mining", "metalDetector", "toolsCounterTransform"), "soul", "metal_detector_tools"),
            Triple(listOf("mining", "mineshaft", "corpsesHudTransform"), "soul", "mineshaft_corpses"),
            Triple(listOf("mining", "nucleus", "hudTransform"), "soul", "nucleus_tracker"),
            Triple(listOf("mining", "nucleus", "checklistTransform"), "soul", "nucleus_checklist"),
            Triple(listOf("mining", "nucleus", "balTransform"), "soul", "nucleus_bal"),
            Triple(listOf("combat", "mobHealth", "hud"), "soul", "mob_health"),
            Triple(listOf("combat", "dragons", "profitHudTransform"), "soul", "dragon_profit_tracker"),
            Triple(listOf("notifications", "hud"), "soul", "notifications"),
            Triple(listOf("petHud", "hud"), "soul", "pet_hud"),
            Triple(listOf("sacks", "hudTransform"), "soul", "sack_tracker"),
            Triple(listOf("scoreboard", "hud"), "soul", "scoreboard"),
            Triple(listOf("scoreboard", "activityPositions", "dungeon"), "soul", "scoreboard@dungeon"),
        )

    private fun at(root: JsonObject, path: List<String>): JsonElement? {
        var node: JsonElement? = root
        for (key in path) node = (node as? JsonObject)?.get(key)
        return node
    }

    private fun parse(json: String) = ConfigCodec.json.decodeFromString<HudTransform>(json)

    private fun transformAt(root: JsonObject, path: List<String>): HudTransform =
        ConfigCodec.json.decodeFromJsonElement(HudTransform.serializer(), at(root, path)!!)

    private val decoded = ConfigCodec.decode(old)

    private fun placement(modId: String, key: String): HudTransform? = decoded.hudHandover!!.placements[modId]?.get(key)

    /** The link rewrite the migration promises, spelled out on its own so the test does not call the code under test. */
    private fun retarget(target: String): String =
        when {
            !target.startsWith("hud:") -> target
            target.removePrefix("hud:").contains(':') -> target
            target == "hud:alert" -> "hud:soulkit:alert"
            else -> "hud:soul:" + target.removePrefix("hud:")
        }

    @Test
    fun `every placement of a real version 23 file arrives unchanged`() {
        assertEquals(emptyList(), decoded.notes)
        for ((path, modId, key) in mapping) {
            val stored = transformAt(oldTree, path)
            val arrived = assertNotNull(placement(modId, key), "$modId:$key from ${path.joinToString(".")}")
            // Links are the one thing that changes: hud:<id> names the mod now.
            val expected = stored.copy(link = stored.link?.let { l -> l.copy(target = retarget(l.target)) })
            assertEquals(expected, arrived, "$modId:$key")
        }
        assertEquals(mapping.size, decoded.hudHandover!!.placements.values.sumOf { it.size }, "nothing arrives that was not stored")
    }

    @Test
    fun `scale anchors fonts shadows and links keep their values`() {
        val sack = placement("soul", "sack_tracker")!!
        assertEquals(1.25f, sack.scale)
        assertFalse(sack.autoAnchor)
        assertEquals(-20f, sack.offsetX)
        assertEquals(-30f, sack.offsetY)
        val alert = placement("soulkit", "alert")!!
        assertEquals(2f, alert.scale)
        assertEquals(3, alert.fontChoice)
        assertEquals(2, alert.textShadowMode)
        assertEquals(2, placement("soul", "contest_hud")!!.fontMode)
        assertEquals(1.2f, placement("soul", "scoreboard@dungeon")!!.scale)
        assertEquals(0.9f, placement("soul", "scoreboard")!!.scale)
        // Links to another HUD name its mod now; links to vanilla stay.
        assertEquals("hud:soul:sack_tracker", placement("soul", "pet_hud")!!.link!!.target)
        assertEquals("hud:soul:metal_detector_tracker", placement("soul", "metal_detector_tools")!!.link!!.target)
        assertEquals("vanilla:hotbar", placement("soul", "toggle_sprint")!!.link!!.target)
    }

    @Test
    fun `a link to the alert names soulkit`() {
        val h = ConfigCodec.decode(
            """{"configVersion":25,"general":{"actionBarTransform":{"link":{"target":"hud:alert","h":1,"v":3}},
               "chatTransform":{"link":{"target":"hud:soul:pet_hud","h":1,"v":3}}}}""",
        ).hudHandover!!
        assertEquals("hud:soulkit:alert", h.placements["soul"]!!["action_bar"]!!.link!!.target)
        assertEquals("hud:soul:pet_hud", h.placements["soul"]!!["chat"]!!.link!!.target, "an already named target stays")
    }

    @Test
    fun `options and editor settings arrive`() {
        val h = decoded.hudHandover!!
        assertEquals(mapOf("soul" to mapOf("action_bar" to mapOf("customPosition" to "false"))), h.options)
        assertEquals(HudEditorSettings(edgeSnap = 8f, linkGap = 5f, confirmDetach = true, openOnSelect = false, barPinned = false, controlsOpen = true, controlsAdvanced = false), h.editor)
        val moved = ConfigCodec.decode("""{"configVersion":25,"general":{"actionBarCustomPosition":true,"moveGui":{"linkGap":9.5,"openOnSelect":true,"controlsAdvanced":true}}}""").hudHandover!!
        assertEquals("true", moved.options["soul"]!!["action_bar"]!!["customPosition"])
        assertEquals(HudEditorSettings(linkGap = 9.5f, openOnSelect = true, controlsAdvanced = true), moved.editor)
    }

    @Test
    fun `soul's tree no longer has any of them`() {
        val written = ConfigCodec.json.parseToJsonElement(ConfigCodec.encode(decoded.config)).jsonObject
        for ((path, _, _) in mapping) assertNull(at(written, path), path.joinToString("."))
        assertNull(at(written, listOf("scoreboard", "activityPositions")))
        assertNull(at(written, listOf("general", "actionBarCustomPosition")))
        assertNull(at(written, listOf("general", "moveGui")))
        val leftovers = ArrayList<String>()
        fun walk(e: JsonElement, path: String) {
            if (e is JsonObject) {
                if ("hAnchor" in e || "autoAnchor" in e) leftovers += path
                e.forEach { (k, v) -> walk(v, "$path.$k") }
            }
        }
        walk(written, "")
        assertEquals(emptyList(), leftovers, "transforms Soul's file still carries")
    }

    @Test
    fun `a field that does not decode keeps nothing for that HUD`() {
        val h = ConfigCodec.decode(
            """{"configVersion":25,"sacks":{"hudTransform":"banana"},"combo":{"hud":{"scale":{}}},
               "petHud":{"hud":{"link":{}}},
               "notifications":{"hud":{"hAnchor":2,"offsetY":65.0}},"general":{"moveGui":"nope"}}""",
        )
        assertEquals(emptyList(), h.notes)
        val placements = h.hudHandover!!.placements
        assertEquals(setOf("notifications"), placements["soul"]!!.keys)
        assertEquals(parse("""{"hAnchor":2,"offsetY":65.0}"""), placements["soul"]!!["notifications"])
        assertNull(h.hudHandover!!.editor)
    }

    @Test
    fun `activity positions migrate independently including unknown activities`() {
        val result = ConfigCodec.decode(
            """{"configVersion":25,"scoreboard":{"activityPositions":{"future.island":{"scale":1.75,"offsetX":42.5},"broken":{"scale":{}},"dungeon":{"hAnchor":2,"vAnchor":1}}}}""",
        )
        assertEquals(emptyList(), result.notes)
        val positions = result.hudHandover!!.placements["soul"]!!
        assertEquals(setOf("scoreboard@future.island", "scoreboard@dungeon"), positions.keys)
        assertEquals(HudTransform(scale = 1.75f, offsetX = 42.5f), positions["scoreboard@future.island"])
        assertEquals(HudTransform(hAnchor = 2, vAnchor = 1), positions["scoreboard@dungeon"])
    }

    @Test
    fun `a file of version 26 hands nothing over`() {
        assertNull(ConfigCodec.decode(ConfigCodec.encode(SoulConfig())).hudHandover)
        val v26 = ConfigCodec.decode(resource("v26-hud-handover-2026-12-12.json"))
        assertEquals(emptyList(), v26.notes)
        assertNull(v26.hudHandover)
        assertFalse(v26.migrated)
    }

    private fun huds() = HudPlacementsFile(Files.createTempDirectory("soulkit").resolve("huds.json"))

    @Test
    fun `adopting writes everything to soulkit's file and repeating changes nothing`() {
        val file = huds()
        val handover = decoded.hudHandover!!
        val (first, saved) = file.adopt(file.load(), handover)
        assertTrue(saved)
        assertEquals(handover.placements, first.placements)
        assertEquals(handover.options, first.options)
        assertEquals(handover.editor, first.editor)
        assertEquals(first, HudPlacementsFile(file.path).load())
        // Soul's file was never saved (a crash): the next start hands the same values over again.
        val again = file.adopt(file.load(), ConfigCodec.decode(old).hudHandover!!)
        assertEquals(first, again.first)
    }

    @Test
    fun `placements soulkit already has are kept`() {
        val file = huds()
        val own = HudTransform(scale = 3f)
        file.save(HudPlacementData(placements = mapOf("soul" to mapOf("sack_tracker" to own)), editor = HudEditorSettings(edgeSnap = 2f)))
        val (after, saved) = file.adopt(file.load(), decoded.hudHandover!!)
        assertTrue(saved)
        assertEquals(own, after.placements["soul"]!!["sack_tracker"])
        assertNotNull(after.placements["soul"]!!["pet_hud"], "what SoulKit's file lacked still arrives")
        assertEquals(2f, after.editor.edgeSnap)
    }

    @Test
    fun `failed startup adoption guards later config edits until a successful retry`() {
        for (failing in listOf("hud", "settings")) {
            val source = Files.createTempDirectory("soul-handover").resolve("config.json")
            Files.writeString(source, old)
            val blocker = Files.createTempFile("soulkit", ".file")
            val settings = KitSettingsFile(if (failing == "settings") blocker.resolve("config.json") else source.resolveSibling("kit-settings.json"))
            val huds = HudPlacementsFile(if (failing == "hud") blocker.resolve("huds.json") else source.resolveSibling("huds.json"))
            val file = ConfigFile(
                source,
                { settings.adopt(settings.load(), it).second },
                { huds.adopt(huds.load(), it).second },
                { path, reason -> DataBackups.backupTo(path, reason) { path.resolveSibling("backups") } },
            )
            val loaded = file.load()
            assertEquals(old, Files.readString(source), "$failing adopt failed: startup must keep the original file byte-for-byte")
            val edited = loaded.copy(general = loaded.general.copy(darkUi = !loaded.general.darkUi))
            assertFalse(file.save(edited))
            assertEquals(old, Files.readString(source), "$failing adopt still fails: editing a setting must not drop the source placements")
            assertTrue(Files.list(source.resolveSibling("backups")).use { files ->
                files.anyMatch { Files.readString(it) == old }
            }, "the original player file is backed up")

            // The folder becomes writable in this same run: saving the latest edit must retry the pending handover.
            Files.delete(blocker)
            Files.createDirectory(blocker)
            assertTrue(file.save(edited))
            val after = huds.load()
            assertEquals(decoded.hudHandover!!.placements, after.placements)
            assertEquals(decoded.hudHandover!!.options, after.options)
            assertEquals(decoded.hudHandover!!.editor, after.editor)
            assertEquals(ConfigCodec.encode(edited), Files.readString(source))
            assertEquals(edited, ConfigCodec.decode(Files.readString(source)).config)
            assertNull(ConfigCodec.decode(Files.readString(source)).hudHandover)
        }
    }
}
