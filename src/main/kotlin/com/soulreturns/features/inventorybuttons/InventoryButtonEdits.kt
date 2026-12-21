package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButtonsConfig

internal class InventoryButtonEdits(val opening: InventoryButtonsConfig) {
    data class Position(val setId: String, val selection: String)
    enum class Field { COMMAND, NAME }

    private data class Step(val value: InventoryButtonsConfig, val position: Position)
    private data class FieldEdit(val field: Field, val position: Position)

    private val steps = ArrayDeque<Step>()
    private var editing: FieldEdit? = null

    var value: InventoryButtonsConfig = opening
        private set
    val canUndo: Boolean get() = steps.isNotEmpty()

    fun record(next: InventoryButtonsConfig, position: Position, field: Field? = null): Boolean {
        if (next == value) return false
        val edit = field?.let { FieldEdit(it, position) }
        if (edit == null || editing != edit) steps.addLast(Step(value, position))
        value = next
        editing = edit
        // Text-field undo can return to the start of this edit without using the editor's undo stack.
        if (edit != null && steps.last().value == value) {
            steps.removeLast()
            endField()
        }
        return true
    }

    fun endField(field: Field? = null) {
        if (field == null || editing?.field == field) editing = null
    }

    fun undo(): Position? {
        val step = steps.removeLastOrNull() ?: return null
        endField()
        value = step.value
        return step.position
    }
}
