package com.soulreturns.features.scoreboard

import com.soulreturns.config.ScoreboardEntry
import com.soulreturns.features.scoreboard.gui.ScoreboardPreview
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ScoreboardPresetsTest {
    @Test
    fun everyPresetLineIsAKnownType() {
        for (p in ScoreboardDefaults.presets) {
            for (id in p.ids) assertNotNull(ScoreboardCatalog.type(id), "${p.name}: no line type \"$id\"")
        }
    }

    /** Applying a preset swaps the lines only: the Header's and Footer's settings and lines of a newer Soul stay. */
    @Test
    fun applyKeepsHeaderFooterAndUnknownEntries() {
        val header = ScoreboardEntry("header", options = JsonObject(mapOf("text" to JsonPrimitive("§aMine"))))
        val footer = ScoreboardEntry("footer", hidden = true)
        val future = ScoreboardEntry("fromANewerSoul")
        val current = listOf(header, ScoreboardEntry("purse"), future, ScoreboardEntry("bank"), footer)
        val minimal = ScoreboardDefaults.presets.first { it.name == "Minimal" }
        val out = minimal.applyTo(current)
        assertEquals(listOf("header", "area", "time", "purse", "bits", "fromANewerSoul", "footer"), out.map { it.type })
        assertEquals(header, out.first())
        assertEquals(footer, out.last())
        assertEquals(4, minimal.lineCount)
    }

    @Test
    fun rowValueIsTheTextAfterTheLabel() {
        assertEquals("1,193,004,241 (+5)", ScoreboardPreview.rowValue(listOf("Purse: §61,193,004,241 §e(+5)")))
        assertEquals("Objective", ScoreboardPreview.rowValue(listOf("Objective", "§eReach the Crystal Hollows")))
        assertEquals("2,988,324", ScoreboardPreview.rowValue(listOf("Powder", " §2᠅ §fMithril: §22,988,324")))
        assertEquals("⏣ Village", ScoreboardPreview.rowValue(listOf(" §7⏣ §bVillage")))
    }
}
