package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.ButtonProfile
import com.soulreturns.config.InventoryButton
import com.soulreturns.config.InventoryButtonsConfig
import com.soulreturns.config.InventoryButtonsConfig.Companion.DEFAULT_ID
import com.soulreturns.features.inventorybuttons.InventoryButtonEdits.Field
import com.soulreturns.features.inventorybuttons.InventoryButtonEdits.Position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InventoryButtonEditsTest {
    private val button = InventoryButton(command = "sacks", label = "Sacks")
    private val opening = InventoryButtonsConfig(buttons = listOf(button))
    private val selected = Position(DEFAULT_ID, "b0")

    @Test
    fun typingInOneFocusSessionUndoesTheWholeFieldButRefocusingStartsAnotherStep() {
        val edits = InventoryButtonEdits(opening)
        fun command(text: String) = opening.copy(buttons = listOf(button.copy(command = text)))

        edits.record(command("st"), selected, Field.COMMAND)
        edits.record(command("storage"), selected, Field.COMMAND)
        edits.endField(Field.COMMAND)
        edits.record(command("wardrobe"), selected, Field.COMMAND)

        edits.undo()
        assertEquals(command("storage"), edits.value)
        edits.undo()
        assertEquals(opening, edits.value)
    }

    @Test
    fun erasingAnUncommittedNameRestoresThePrecedingDiscreteEditWithoutAnExtraUndo() {
        val edits = InventoryButtonEdits(opening)
        val moved = opening.copy(buttons = listOf(button.copy(spot = "G:2:0")))
        edits.record(moved, selected)
        edits.record(moved.copy(buttons = listOf(moved.buttons.single().copy(label = "Experiment"))), selected, Field.NAME)
        edits.record(moved, selected, Field.NAME)

        assertEquals(selected, edits.undo())
        assertEquals(opening, edits.value)
        assertNull(edits.undo())
    }

    @Test
    fun undoRevertAndDeleteRecoverTheSetItsPlacesAndSelection() {
        val edits = InventoryButtonEdits(opening)
        val mining = "mining"
        val miningSelection = Position(mining, "b0")
        val profile = ButtonProfile(mining, "Mining", listOf(button.copy(command = "hotm")))
        val edited = opening.copy(profiles = listOf(profile), activeByArea = mapOf("Mineshaft" to mining))
        edits.record(edited, selected)
        val deleted = InventoryButtonProfiles.withoutProfile(edited, mining)
        edits.record(deleted, miningSelection)

        assertEquals(miningSelection, edits.undo())
        assertEquals(edited, edits.value)
        edits.record(edited.copy(showOuterButtons = false), miningSelection)
        edits.record(opening, miningSelection)

        assertEquals(miningSelection, edits.undo())
        assertEquals(edited.copy(showOuterButtons = false), edits.value)
        assertEquals(mining, InventoryButtonProfiles.resolve(edits.value, "Mineshaft", false))
    }
}
