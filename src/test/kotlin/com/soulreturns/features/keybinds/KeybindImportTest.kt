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
    fun switchedBindingsAreChangesEvenWhenTheirKeysMatch() {
        val incoming = CommandKeybindShare(
            mine.commandBindings.map { it.copy(enabled = false) },
            mine.commandKeybinds.presets.mapValues { it.value.copy(enabled = false) },
        )
        val preview = KeybindImport.diff(mine.commandBindings, mine.commandKeybinds.presets, incoming)
        assertEquals(4, preview.lines.size)
        for (line in preview.lines) {
            assertEquals(Change.CHANGE, line.change)
            assertEquals(line.key, line.oldKey)
            assertEquals(true, line.oldEnabled)
            assertEquals(false, line.enabled)
        }
        assertEquals(mine, KeybindImport.addToMine(mine, incoming))
        val replaced = KeybindImport.replaceAll(mine, incoming)
        assertEquals(incoming.bindings, replaced.commandBindings)
        assertEquals(incoming.presets, replaced.commandKeybinds.presets)
    }

    @Test
    fun mergePairsExactDuplicatesBeforeChangesAndAddsOnlyTheExcess() {
        val first = CommandBinding("hotm", "key.keyboard.j")
        val kept = CommandBinding("/hotm", "key.keyboard.h")
        val extra = CommandBinding("/hotm", "key.mouse.4", enabled = false)
        val local = mine.copy(commandBindings = listOf(first, kept))
        val incoming = CommandKeybindShare(
            listOf(CommandBinding("hotm", "key.keyboard.x"), first.copy(command = "/hotm"), extra, extra), null,
        )
        val preview = KeybindImport.diff(local.commandBindings, local.commandKeybinds.presets, incoming)
        assertEquals(1, preview.unchanged)
        assertEquals(
            listOf(
                KeybindImport.Line(Change.CHANGE, null, "hotm", "key.keyboard.x", "key.keyboard.h"),
                KeybindImport.Line(Change.ADD, null, "hotm", extra.key, enabled = false),
                KeybindImport.Line(Change.ADD, null, "hotm", extra.key, enabled = false),
            ),
            preview.lines,
        )
        val merged = KeybindImport.addToMine(local, incoming)
        assertEquals(listOf(first, kept, extra, extra), merged.commandBindings)
        assertEquals(merged, KeybindImport.addToMine(merged, incoming))
        val again = KeybindImport.diff(merged.commandBindings, merged.commandKeybinds.presets, incoming)
        assertEquals(3, again.unchanged)
        assertEquals(listOf(preview.lines.first()), again.lines)
    }

    @Test
    fun emptyLegacyCodeRemovesEveryCustomOccurrenceButKeepsMenus() {
        val off = CommandBinding("p warp", "", enabled = false)
        val local = mine.copy(commandBindings = listOf(off, off))
        val empty = CommandKeybindShare(emptyList(), null)
        val preview = KeybindImport.diff(local.commandBindings, local.commandKeybinds.presets, empty)
        assertEquals(List(2) { KeybindImport.Line(Change.REMOVE, null, "p warp", "", enabled = false) }, preview.lines)
        val cleared = KeybindImport.replaceAll(local, empty)
        assertEquals(local.copy(commandBindings = emptyList()), cleared)
        assertEquals(emptyList(), KeybindImport.diff(cleared.commandBindings, cleared.commandKeybinds.presets, empty).lines)
    }

    @Test
    fun clearingCurrentCodeKeepsUnrecognizedLocalPresetsOutsideThePreview() {
        val unknown = mapOf("future-menu" to PresetBinding("key.keyboard.q"))
        val settings = mine.commandKeybinds.copy(presets = mine.commandKeybinds.presets + unknown, enabled = false)
        val local = mine.copy(commandKeybinds = settings)
        val empty = CommandKeybindShare(emptyList(), emptyMap())
        val diff = KeybindImport.diff(local.commandBindings, settings.presets, empty)
        assertEquals(setOf("storage", "pets"), diff.lines.mapNotNull { it.presetId }.toSet())
        assertEquals(local.copy(commandBindings = emptyList(), commandKeybinds = settings.copy(presets = unknown)), KeybindImport.replaceAll(local, empty))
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
