package com.soulreturns.soulkit.hud

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HudPlacementsTest {
    private fun file(): HudPlacementsFile = HudPlacementsFile(Files.createTempDirectory("huds").resolve("huds.json"))

    private val linked =
        HudTransform(
            hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.END, offsetX = -138f, offsetY = -22f, autoAnchor = false, scale = 1.25f,
            fontMode = HudFontMode.BOLD, fontChoice = 3, textShadowMode = HudTextShadowMode.OFF,
            link = HudLink(HudTargets.vanilla(VanillaIds.HOTBAR), h = HudPlace.OUT_START, v = HudPlace.END, offsetX = -5f, follow = true, auto = false, whenHidden = HudLinkHidden.TAKE_PLACE),
        )

    @Test
    fun roundTripKeepsEveryValue() {
        val f = file()
        val data = HudPlacementData(
            placements = mapOf("soul" to mapOf("toggle_sprint" to linked, "scoreboard@dungeon" to HudTransform(offsetX = 4.5f)), "soulkit" to mapOf("alert" to HudTransform(scale = 1.5f))),
            options = mapOf("soul" to mapOf("action_bar" to mapOf("customPosition" to "true"))),
            editor = HudEditorSettings(edgeSnap = 8f, linkGap = 3f, confirmDetach = false, openOnSelect = true, barPinned = false, controlsOpen = false, controlsAdvanced = true),
        )
        assertTrue(f.save(data))
        assertEquals(data, HudPlacementsFile(f.path).load())
    }

    @Test
    fun unknownKeysAreIgnored() {
        val f = file()
        Files.createDirectories(f.path.parent)
        f.path.writeText(
            """{ "version": 1, "future": 3,
               "placements": { "soul": { "combo": { "offsetX": 7.0, "glow": true } } },
               "editor": { "edgeSnap": 2.0, "magnet": "on" } }""",
        )
        val d = f.load()
        assertEquals(7f, d.placements["soul"]?.get("combo")?.offsetX)
        assertEquals(2f, d.editor.edgeSnap)
        assertTrue(f.path.parent.resolve("backups").let { !Files.exists(it) || it.listDirectoryEntries().isEmpty() })
    }

    @Test
    fun unreadableFileIsBackedUpBeforeItIsReplaced() {
        val f = file()
        Files.createDirectories(f.path.parent)
        f.path.writeText("{ this is not json")
        assertEquals(HudPlacementData(), f.load())
        val backups = f.path.parent.resolve("backups").listDirectoryEntries()
        assertEquals(1, backups.size)
        assertEquals("{ this is not json", backups[0].readText())
    }

    @Test
    fun aBrokenPlacementIsDroppedAloneAndTheFileBackedUp() {
        val f = file()
        Files.createDirectories(f.path.parent)
        f.path.writeText("""{ "version": 1, "placements": { "soul": { "combo": { "offsetX": 7.0 }, "chat": { "scale": "big" } } } }""")
        val d = f.load()
        assertEquals(7f, d.placements["soul"]?.get("combo")?.offsetX)
        assertNull(d.placements["soul"]?.get("chat"))
        assertEquals(1, f.path.parent.resolve("backups").listDirectoryEntries().size)
    }

    @Test
    fun adoptOnlyFillsGaps() {
        val f = file()
        val mine = HudPlacementData(
            placements = mapOf("soul" to mapOf("combo" to HudTransform(offsetX = 1f))),
            options = mapOf("soul" to mapOf("action_bar" to mapOf("customPosition" to "false"))),
            editor = HudEditorSettings(edgeSnap = 9f),
        )
        assertTrue(f.save(mine))
        val current = f.load()
        val handover = HudHandover(
            placements = mapOf("soul" to mapOf("combo" to HudTransform(offsetX = 2f), "chat" to linked), "soulkit" to mapOf("alert" to HudTransform(scale = 2f))),
            options = mapOf("soul" to mapOf("action_bar" to mapOf("customPosition" to "true", "other" to "x"))),
            editor = HudEditorSettings(edgeSnap = 1f),
        )
        val (adopted, saved) = f.adopt(current, handover)
        assertTrue(saved)
        assertEquals(1f, adopted.placements["soul"]?.get("combo")?.offsetX)
        assertEquals(linked, adopted.placements["soul"]?.get("chat"))
        assertEquals(2f, adopted.placements["soulkit"]?.get("alert")?.scale)
        assertEquals(mapOf("customPosition" to "false", "other" to "x"), adopted.options["soul"]?.get("action_bar"))
        assertEquals(9f, adopted.editor.edgeSnap)
        assertEquals(adopted, HudPlacementsFile(f.path).load())
        // A second run (a crash before the mod saved its own file) changes nothing.
        assertEquals(adopted, f.adopt(f.load(), handover).first)
    }

    @Test
    fun adoptTakesTheEditorWhenTheFileHasNone() {
        val f = file()
        val (adopted, saved) = f.adopt(f.load(), HudHandover(editor = HudEditorSettings(linkGap = 12f)))
        assertTrue(saved)
        assertEquals(12f, adopted.editor.linkGap)
    }

    @Test
    fun adoptReportsAFailedSave() {
        val dir = Files.createTempDirectory("huds")
        // The file's parent is a regular file: the directory cannot be created, so nothing can be written.
        val blocker: Path = dir.resolve("blocker").also { it.writeText("x") }
        val f = HudPlacementsFile(blocker.resolve("huds.json"))
        val (_, saved) = f.adopt(f.load(), HudHandover(placements = mapOf("soul" to mapOf("combo" to linked))))
        assertFalse(saved)
    }

    @Test
    fun failedBackupNeverOverwritesThePlayersFile() {
        val f = file()
        val broken = "{broken"
        f.path.writeText(broken)
        f.path.resolveSibling("backups").writeText("blocks backup directory")
        val current = f.load()
        val (_, saved) = f.adopt(current, HudHandover(placements = mapOf("soul" to mapOf("combo" to linked))))
        assertFalse(saved)
        assertEquals(broken, f.path.readText())
    }
}
