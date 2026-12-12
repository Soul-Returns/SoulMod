package com.soulreturns.config

import com.soulreturns.soulkit.settings.ChromaSettings
import com.soulreturns.soulkit.settings.KitSettings
import com.soulreturns.soulkit.settings.KitSettingsFile
import com.soulreturns.soulkit.settings.SoulFont
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Version 25 hands the UI scale, fonts and chroma to SoulKit's file; nothing a player set may get lost on the way. */
class SoulKitHandoffTest {
    private fun kitFile(): KitSettingsFile = KitSettingsFile(Files.createTempDirectory("soulkit").resolve("config.json"))

    /** What Soul does on load: decode, hand over, read SoulKit's file back as the next start would. */
    private fun upgrade(soulJson: String, kit: KitSettingsFile = kitFile()): Pair<SoulConfig, KitSettings> {
        val decoded = ConfigCodec.decode(soulJson)
        val handoff = decoded.handoff!!
        val (_, saved) = kit.adopt(kit.load(), handoff)
        assertTrue(saved)
        return decoded.config to KitSettingsFile(kit.path).load()
    }

    private val v24 =
        """{"configVersion":24,"general":{"uiScale":2.5,"fontChoice":2,"menuFontChoice":1,"hudBoldFont":true},
           "chroma":{"motion":"together","speed":9.5}}"""

    @Test
    fun `chosen values arrive in soulkit and leave soul's file`() {
        val (soul, kit) = upgrade(v24)
        assertEquals(2.5f, kit.uiScale)
        assertEquals(SoulFont.INTER, kit.hudFont)
        assertEquals(SoulFont.NUNITO, kit.menuFont)
        assertEquals(ChromaSettings(ChromaSettings.TOGETHER, 9.5f), kit.chroma)
        assertTrue(soul.general.hudBoldFont, "settings that stay in Soul stay")
        val written = ConfigCodec.json.parseToJsonElement(ConfigCodec.encode(soul)).jsonObject
        assertFalse("chroma" in written)
        val general = written.getValue("general").jsonObject
        for (key in listOf("uiScale", "fontChoice", "menuFontChoice")) assertFalse(key in general, key)
    }

    @Test
    fun `every real fixture's values arrive`() {
        val fixtures = File(javaClass.getResource("/config")!!.toURI()).listFiles { f -> f.extension == "json" }!!
        for (fixture in fixtures) {
            val root = ConfigCodec.json.parseToJsonElement(fixture.readText()).jsonObject
            if (((root["configVersion"] as? JsonPrimitive)?.intOrNull ?: 0) >= 25) continue
            val general = root["general"] as? JsonObject
            val (_, kit) = upgrade(fixture.readText())
            assertEquals((general?.get("uiScale") as? JsonPrimitive)?.floatOrNull, kit.uiScale, fixture.name)
            (general?.get("fontChoice") as? JsonPrimitive)?.intOrNull?.let { assertEquals(it, kit.hudFont.ordinal, fixture.name) }
            (general?.get("menuFontChoice") as? JsonPrimitive)?.intOrNull?.let { assertEquals(it, kit.menuFont.ordinal, fixture.name) }
            (root["chroma"] as? JsonObject)?.let { c ->
                assertEquals((c["speed"] as JsonPrimitive).floatOrNull, kit.chroma.speed, fixture.name)
                assertEquals((c["motion"] as JsonPrimitive).content, kit.chroma.motion, fixture.name)
            }
        }
    }

    @Test
    fun `a value soulkit already has is kept`() {
        val kit = kitFile()
        Files.writeString(kit.path, """{"version":1,"uiScale":3.0,"chroma":{"speed":2.0}}""")
        val (_, after) = upgrade(v24, kit)
        assertEquals(3.0f, after.uiScale)
        assertEquals(2.0f, after.chroma.speed)
        assertEquals(ChromaSettings.TOGETHER, after.chroma.motion, "what SoulKit's file lacked still arrives")
        assertEquals(SoulFont.INTER, after.hudFont)
    }

    @Test
    fun `an unchosen ui scale stays unchosen`() {
        for (general in listOf("""{"fontChoice":1}""", """{"uiScale":null,"fontChoice":1}""")) {
            val (_, kit) = upgrade("""{"configVersion":24,"general":$general}""")
            assertNull(kit.uiScale, general)
            assertEquals(SoulFont.NUNITO, kit.hudFont)
        }
    }

    @Test
    fun `repeating the handover after a crash changes nothing`() {
        val kit = kitFile()
        val (_, first) = upgrade(v24, kit)
        // Soul's file was never saved, so the next start hands the same version-24 values over again.
        val (_, second) = upgrade(v24, kit)
        assertEquals(first, second)
    }

    @Test
    fun `an unreadable soulkit file is backed up and replaced`() {
        val kit = kitFile()
        Files.writeString(kit.path, "{ not json")
        val (_, after) = upgrade(v24, kit)
        assertEquals(2.5f, after.uiScale)
        val backups: Path = kit.path.resolveSibling("backups")
        assertTrue(Files.list(backups).use { s -> s.anyMatch { "unreadable" in it.fileName.toString() } })
    }

    @Test
    fun `a current file hands nothing over`() {
        val current = ConfigCodec.encode(SoulConfig())
        assertNull(ConfigCodec.decode(current).handoff)
    }
}
