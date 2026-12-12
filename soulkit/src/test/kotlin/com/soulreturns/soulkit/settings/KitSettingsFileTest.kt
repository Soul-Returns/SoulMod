package com.soulreturns.soulkit.settings

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KitSettingsFileTest {
    private fun file() = KitSettingsFile(Files.createTempDirectory("soulkit").resolve("config.json"))

    private fun backups(f: KitSettingsFile): List<String> =
        Files.list(f.path.resolveSibling("backups")).use { s -> s.map { it.fileName.toString() }.toList() }

    @Test
    fun `settings round-trip with fonts by name`() {
        val f = file()
        val s = KitSettings(uiScale = 1.75f, hudFont = SoulFont.MINECRAFT, menuFont = SoulFont.NUNITO, chroma = ChromaSettings(ChromaSettings.TOGETHER, 3f))
        assertTrue(f.save(s))
        val text = Files.readString(f.path)
        assertTrue("\"minecraft\"" in text && "\"version\": 1" in text, text)
        assertEquals(s, KitSettingsFile(f.path).load())
    }

    @Test
    fun `a missing file reads as defaults with no scale chosen`() {
        val s = file().load()
        assertNull(s.uiScale)
        assertEquals(KitSettings(), s)
    }

    @Test
    fun `one broken value resets only that value and the file is backed up`() {
        val f = file()
        Files.writeString(f.path, """{"version":1,"uiScale":"big","hudFont":"inter","chroma":{"speed":4.0},"later":true}""")
        val s = f.load()
        assertNull(s.uiScale)
        assertEquals(SoulFont.INTER, s.hudFont)
        assertEquals(4f, s.chroma.speed)
        assertTrue(backups(f).any { "unreadable" in it })
    }

    @Test
    fun `an unknown font name reads as the default font`() {
        val f = file()
        Files.writeString(f.path, """{"version":1,"hudFont":"comic-sans","menuFont":"inter"}""")
        val s = f.load()
        assertEquals(SoulFont.BALOO2, s.hudFont)
        assertEquals(SoulFont.INTER, s.menuFont)
    }

    @Test
    fun `a newer file is backed up before it is used`() {
        val f = file()
        Files.writeString(f.path, """{"version":99,"uiScale":2.0}""")
        assertEquals(2f, f.load().uiScale)
        assertTrue(backups(f).any { "newer-v99" in it })
    }

    @Test
    fun `adopt takes only what the file does not hold`() {
        val f = file()
        Files.writeString(f.path, """{"version":1,"menuFont":"nunito"}""")
        val (s, saved) = f.adopt(f.load(), AdoptedSettings(uiScale = 2f, hudFont = SoulFont.INTER, menuFont = SoulFont.INTER))
        assertTrue(saved)
        assertEquals(2f, s.uiScale)
        assertEquals(SoulFont.INTER, s.hudFont)
        assertEquals(SoulFont.NUNITO, s.menuFont)
        assertEquals(s, KitSettingsFile(f.path).load())
    }

    @Test
    fun `reduceMotion round-trips, defaults off and a broken value resets only itself`() {
        val f = file()
        assertEquals(false, f.load().reduceMotion)
        assertTrue(f.save(KitSettings(reduceMotion = true)))
        assertEquals(true, KitSettingsFile(f.path).load().reduceMotion)
        Files.writeString(f.path, """{"version":1,"reduceMotion":"yes","uiScale":2.0}""")
        val s = f.load()
        assertEquals(false, s.reduceMotion)
        assertEquals(2f, s.uiScale)
        Files.writeString(f.path, """{"version":1,"uiScale":2.0}""")
        assertEquals(false, f.load().reduceMotion)
    }
}
