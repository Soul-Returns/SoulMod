package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDialog
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.integerField
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.validate
import net.minecraft.client.Minecraft

private const val NOTE_LIMIT = 50
private const val LEVEL_ERROR = "Enter a whole level from 0 to 50."

private val FinderField.minimum get() = this == FinderField.CLASS_MIN || this == FinderField.DUNGEON_MIN
private val FinderField.maximum get() = this == FinderField.CLASS_MAX || this == FinderField.DUNGEON_MAX

internal fun FinderPrompt.error(value: String): String? {
    if (field == FinderField.SEARCH) return null
    if (field == FinderField.NOTE) return if (value.length > NOTE_LIMIT) "Use at most $NOTE_LIMIT characters." else null
    if (value.any { it !in '0'..'9' }) return LEVEL_ERROR
    val n = value.toIntOrNull() ?: return LEVEL_ERROR
    return when {
        n !in 0..50 -> LEVEL_ERROR
        field.minimum && n > high -> "Minimum can’t exceed $high."
        field.maximum && n < low -> "Maximum must be at least $low."
        else -> null
    }
}

internal class FinderEditor(
    val prompt: FinderPrompt,
    private val fits: (String) -> Boolean,
    private val change: (String) -> Unit,
    private val submit: (String) -> Unit,
    private val cancel: () -> Unit,
) {
    private val draft = state(prompt.value)
    private val field = prompt.field
    private val note = field == FinderField.NOTE
    private val textInput = note || field == FinderField.SEARCH
    private val range = field.minimum || field.maximum
    private var dialog: KitDialog? = null

    fun close() {
        dialog?.close()
    }

    private fun problem(raw: String): String? {
        if (!textInput) return prompt.error(raw)
        val value = raw.trim()
        return prompt.error(value) ?: if (fits(value)) null else "Text is too long or contains unsupported characters."
    }

    fun build(ui: KitBuilder, ready: () -> Boolean) {
        if (dialog != null) return
        val tree = checkNotNull(KitTree.building)
        val classLevel = field == FinderField.CLASS_MIN || field == FinderField.CLASS_MAX || field == FinderField.CLASS_REQUIRED
        val title = when {
            note -> "Party note"
            textInput -> "Search party notes"
            else -> (if (field.maximum) "Maximum" else "Minimum") + if (classLevel) " class level" else " dungeon level"
        }
        val symbol = if (note) "chat" else if (textInput) "search" else if (classLevel) "shield" else "sword"
        val action = when {
            note -> "Save note"
            textInput -> "Apply search"
            field.minimum -> "Set minimum"
            field.maximum -> "Set maximum"
            else -> "Save requirement"
        }
        dialog = tree.dialog(
            title, icon = icon(symbol), width = if (textInput) 374 else 376, key = "finder-editor",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL) { cancel(); true },
                DialogAction(action, DialogRole.PRIMARY, enabled = { ready() && draft.select { problem(it) == null } }) {
                    val raw = draft.peek()
                    if (ready() && problem(raw) == null) submit(if (textInput) raw.trim() else raw.toInt().toString())
                    // The host closes this dialog only after accepting the server-side result.
                    false
                },
            ),
        ) {
            if (textInput) textEditor(tree.theme) else levelEditor(tree.theme)
        }
    }

    private fun KitBuilder.textEditor(theme: KitTheme) {
        val label = if (note) "What are you planning?" else "Keywords"
        val hint = if (note) null else "Leave blank to show parties with any note."
        val placeholder = if (note) "S+ runs, looking for a tank" else "S+, chill, no dupes…"
        formField(label, hint) {
            textField(draft, placeholder) { raw ->
                if (note && problem(raw) == null) change(raw.trim())
            }.validate(::problem).also {
                if (note) {
                    it.maxLength = NOTE_LIMIT
                    it.showLength = true
                }
            }
        }
        if (!note) return
        surface(SurfaceStyle.FIELD, gap = 8) {
            row(gap = 9) {
                face(Minecraft.getInstance().gameProfile, 26)
                column(gap = 1) {
                    text("Your party", Tokens.Type.LABEL)
                    text("${prompt.dungeon} · ${prompt.floor}", Tokens.Type.DETAIL)
                }.grow()
            }
            scope {
                val preview = draft.value.trim()
                text(preview.ifEmpty { "No party note" }, color = if (preview.isEmpty()) theme.textDim else theme.textPrimary, wrap = true)
                    .breakAnywhere = true
            }
        }.pad(12)
    }

    private fun KitBuilder.levelEditor(theme: KitTheme) {
        val label = if (field.maximum) "Maximum" else if (range) "Minimum" else "Required level"
        text(if (range) "Current range: ${prompt.low}–${prompt.high}" else "Who can join your party?", Tokens.Type.DETAIL)
        column(gap = 6) {
            formField(label) {
                integerField(draft, 0, 50).validate(prompt::error).also { it.externalError = true }
            }
            scope {
                val level = draft.value.toIntOrNull()?.coerceIn(0, 50) ?: 0
                slider(level.toDouble(), 0.0, 50.0, 1.0, label, ticks = true) { draft.value = it.toInt().toString() }.showValue = false
            }
        }
        row(gap = 8) {
            button(if (field.maximum) "Set to 50" else "No minimum", icon("restart"), ButtonVariant.GHOST) {
                draft.value = if (field.maximum) "50" else "0"
            }
            spacer()
            scope {
                val value = draft.value
                val error = prompt.error(value)
                if (error != null) text(error, Tokens.Type.DETAIL, theme.stateDanger, wrap = true)
                else text(levelSummary(value.toInt()), Tokens.Type.LABEL, theme.accentLight)
            }
        }.fixedHeight(28)
    }

    private fun levelSummary(level: Int): String {
        if (!range) return if (level == 0) "All levels" else "Level $level and up"
        val from = if (field.minimum) level else prompt.low
        val to = if (field.maximum) level else prompt.high
        return if (from == to) "Level $from only" else "Levels $from–$to"
    }
}
