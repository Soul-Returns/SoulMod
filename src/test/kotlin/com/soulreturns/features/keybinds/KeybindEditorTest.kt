package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.CommandKeybindsConfig
import com.soulreturns.config.PresetBinding
import com.soulreturns.config.SoulConfig
import com.soulreturns.features.keybinds.CommandKeybinds.Ref
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeybindEditorTest {
    private val initial = SoulConfig(
        commandBindings = listOf(CommandBinding("warp hub"), CommandBinding("warp home", "key.keyboard.v", enabled = false)),
        commandKeybinds = CommandKeybindsConfig(presets = mapOf("storage" to PresetBinding("key.keyboard.b", enabled = false))),
    )

    @Test
    fun `search and recording reveal an unbound preset without changing the saved list`() {
        val pets = Ref.Preset("pets")
        val saved = BindingList(initial, "", null)
        assertFalse(saved.rows.any { it.ref == pets })
        assertEquals(1, saved.count(BindingGroup.MENUS))
        assertEquals(2, saved.count(BindingGroup.COMMANDS))
        assertFalse(saved.rows.first { it.ref == Ref.Preset("storage") }.enabled)
        assertEquals(pets, BindingList(initial, " /PeTs ", null).rows.single().ref)
        assertEquals(2, BindingList(initial, "", pets).count(BindingGroup.MENUS))
        assertEquals(Ref.Custom(1), BindingList(initial, "warp home", null).rows.single().ref)
        assertTrue(initial.commandKeybinds.presets.keys == setOf("storage"))
    }

    @Test
    fun `undo after clearing shared commands restores disabled rows but keeps later master and feature changes`() {
        val previous = BindingUndo("Cleared", initial)
        val edited = initial.copy(commandBindings = emptyList(), commandKeybinds = CommandKeybindsConfig(enabled = false),
            islandChests = initial.islandChests.copy(searchKey = "key.keyboard.p"))
        val restored = previous.apply(edited)
        assertEquals(initial.commandBindings, restored.commandBindings)
        assertEquals(initial.commandKeybinds.presets, restored.commandKeybinds.presets)
        assertFalse(restored.commandKeybinds.enabled)
        assertEquals(edited.islandChests, restored.islandChests)
    }

    @Test
    fun `undo of a feature shortcut leaves the other feature and commands unchanged`() {
        val previous = BindingUndo("Removed", initial, Ref.IslandChests)
        val edited = initial.copy(commandBindings = emptyList(), general = initial.general.copy(toggleSprintKey = "key.keyboard.j"))
        assertEquals(edited, previous.apply(CommandKeybinds.rebind(edited, Ref.IslandChests, "key.mouse.5")))
    }
}
