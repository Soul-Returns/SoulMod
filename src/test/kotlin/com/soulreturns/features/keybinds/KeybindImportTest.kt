package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.CommandKeybindsConfig
import com.soulreturns.config.PresetBinding
import com.soulreturns.config.SoulConfig
import com.soulreturns.features.keybinds.KeybindImport.Change
import kotlin.test.Test
import kotlin.test.assertEquals

class KeybindImportTest {
    private val mine = SoulConfig(
        commandBindings = listOf(CommandBinding("/hotm", "key.keyboard.h"), CommandBinding("warp garden", "key.keyboard.g")),
        commandKeybinds = CommandKeybindsConfig(presets = mapOf("storage" to PresetBinding("key.keyboard.r"), "pets" to PresetBinding("key.keyboard.p"))),
    )
    private val theirs = CommandKeybindShare(
        listOf(CommandBinding("hotm", "key.keyboard.j"), CommandBinding("warp kuudra", "key.keyboard.k")),
        mapOf("storage" to PresetBinding("key.mouse.4"), "bazaar" to PresetBinding("key.keyboard.b")),
    )

    @Test
    fun addToMineKeepsYourKeysAndAddsOnlyWhatYouLack() {
        val merged = KeybindImport.addToMine(mine, theirs)
        assertEquals(
            listOf(CommandBinding("/hotm", "key.keyboard.h"), CommandBinding("warp garden", "key.keyboard.g"), CommandBinding("warp kuudra", "key.keyboard.k")),
            merged.commandBindings,
        )
        assertEquals(
            mapOf("storage" to PresetBinding("key.keyboard.r"), "pets" to PresetBinding("key.keyboard.p"), "bazaar" to PresetBinding("key.keyboard.b")),
            merged.commandKeybinds.presets,
        )
    }

    @Test
    fun anOldCodeWithoutPresetsLeavesPresetsAloneEitherWay() {
        val old = CommandKeybindShare(listOf(CommandBinding("p warp", "key.keyboard.y")), null)
        assertEquals(mine.commandKeybinds, KeybindImport.replaceAll(mine, old).commandKeybinds)
        assertEquals(listOf(CommandBinding("p warp", "key.keyboard.y")), KeybindImport.replaceAll(mine, old).commandBindings)
        assertEquals(mine.commandKeybinds, KeybindImport.addToMine(mine, old).commandKeybinds)
    }

    @Test
    fun diffNamesAddedChangedAndRemovedEntries() {
        val diff = KeybindImport.diff(mine.commandBindings, mine.commandKeybinds.presets, theirs)
        assertEquals(
            listOf(
                KeybindImport.Line(Change.CHANGE, "storage", null, "key.mouse.4", "key.keyboard.r"),
                KeybindImport.Line(Change.REMOVE, "pets", null, "key.keyboard.p"),
                KeybindImport.Line(Change.ADD, "bazaar", null, "key.keyboard.b"),
                KeybindImport.Line(Change.CHANGE, null, "hotm", "key.keyboard.j", "key.keyboard.h"),
                KeybindImport.Line(Change.ADD, null, "warp kuudra", "key.keyboard.k"),
                KeybindImport.Line(Change.REMOVE, null, "warp garden", "key.keyboard.g"),
            ),
            diff.lines,
        )
        assertEquals(0, diff.unchanged)
    }
}
