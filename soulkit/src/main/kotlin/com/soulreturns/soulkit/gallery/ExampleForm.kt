package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDialog
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.invalid
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.maxLength
import com.soulreturns.soulkit.ui.numberField
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.validate
import com.soulreturns.soulkit.ui.window
import net.minecraft.client.gui.screens.Screen

private val ROLES = listOf(
    DropdownOption("Mage", "Mage", icon("spark")),
    DropdownOption("Healer", "Healer", icon("heart")),
    DropdownOption("Tank", "Tank", icon("shield")),
    DropdownOption("Archer", "Archer", icon("target")),
    DropdownOption("Berserk", "Berserk", icon("sword")),
)
private val EMAIL = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}")
private const val LABEL_W = 84

/** A saved party profile. */
private class Profile(val name: String, val email: String, val size: Int, val role: String)

/**
 * The form example: a list of party profiles; New profile opens a modal dialog with a form (a required name, an
 * email-like field with a validator, a number field with a range, a dropdown and an "I agree" checkbox). Save stays
 * disabled until the form is valid, Enter in a field saves (or reveals what is missing), Esc cancels, and a toast
 * confirms. Rename opens a prompt: a dialog with one text field, built from [dialog] and [textField].
 */
internal class FormExample(back: Screen?) : ExampleScreen(back, "SoulKit form") {
    private val profiles = state(listOf(Profile("Main", "soul@example.com", 5, "Mage"), Profile("Ironman", "iron@example.com", 2, "Tank")))
    private val selected = state(0)

    // The form's fields, and whether Save was tried (it shows every problem) or a field was edited (it shows its own).
    private val name = state("")
    private val email = state("")
    private val size = state(4.0)
    private val role = state("Mage")
    private val agree = state(false)
    private val attempted = state(false)
    private val touched = state(emptySet<String>())
    private var form: KitDialog? = null

    // The prompt's text.
    private val rename = state("")

    override fun KitBuilder.build() {
        val list = profiles.value
        val sel = selected.value
        frame(560, 480) { w, h ->
            window(
                title = "Party profiles",
                icon = icon("users"),
                onClose = { onClose() },
                footer = {
                    text("${list.size} profiles", Tokens.Type.DETAIL)
                    spacer()
                    kbd("Enter")
                    text("save", Tokens.Type.DETAIL)
                    kbd("Esc")
                    text("cancel", Tokens.Type.DETAIL)
                },
            ) {
                text("Each profile keeps a party setup. New profile opens a form in a dialog; Rename asks for one name in a prompt.", Tokens.Type.BODY, wrap = true)
                row(gap = 8) {
                    button("New profile", icon("plus"), ButtonVariant.ACCENT) { openForm() }
                    button("Rename…", icon("page")) { openRename() }.enabled(sel in list.indices)
                    tintButton("Delete", icon = icon("trash")) { delete() }.enabled(sel in list.indices)
                }
                sectionHeader("Profiles")
                if (list.isEmpty()) {
                    emptyState(icon("users"), "No profiles", "Make one with New profile.", actionLabel = "New profile", actionIcon = icon("plus"), onAction = { openForm() })
                } else {
                    column(gap = 2) {
                        for ((i, p) in list.withIndex()) {
                            listRow(p.name, "${p.role} · party of ${p.size} · ${p.email}", icon("user"), selected = i == sel) { selected.value = i }.key("profile-$i")
                        }
                    }
                }
            }.sized(w, h).enter(Enter.WINDOW)
        }
    }

    // ---------------------------------------------------------------- the form

    private fun nameProblem(v: String): String? {
        val n = v.trim()
        if (n.isEmpty()) return "A name is required"
        if (n.length < 3) return "At least 3 characters"
        if (profiles.peek().any { it.name.equals(n, ignoreCase = true) }) return "A profile called $n exists"
        return null
    }

    private fun emailProblem(v: String): String? = if (v.isEmpty() || EMAIL.matches(v.trim())) null else "Use an address like name@example.com"

    private fun valid(): Boolean =
        nameProblem(name.value) == null && email.value.isNotBlank() && emailProblem(email.value) == null && agree.value

    /** Whether field [id] shows its problem: once it was edited, or after Save was tried. */
    private fun shows(id: String): Boolean = attempted.value || id in touched.value

    private fun touch(id: String) {
        touched.update { it + id }
    }

    private fun openForm() {
        name.value = ""
        email.value = ""
        size.value = 4.0
        role.value = "Mage"
        agree.value = false
        attempted.value = false
        touched.value = emptySet()
        form = tree.dialog(
            "New profile", "Name, email and the rules are required.", icon("plus"), width = 380, key = "form",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Save", DialogRole.PRIMARY, enabled = { valid() }) { save() },
            ),
        ) { formBody() }
    }

    private fun KitBuilder.field(label: String, block: KitBuilder.() -> Unit) {
        row(gap = 10, align = Align.START) {
            text(label, Tokens.Type.BODY, Tokens.Text.SECONDARY).pad(0, 7, 0, 0).fixedWidth(LABEL_W)
            block()
        }
    }

    private fun KitBuilder.formBody() {
        field("Name") {
            textField(name.value, "Profile name", icon("user")) { name.value = it; touch("name") }
                .maxLength(16)
                .invalid(if (shows("name")) nameProblem(name.value) else null)
                .onSubmit { submit() }
                .grow()
        }
        field("Email") {
            textField(email.value, "name@example.com") { email.value = it; touch("email") }
                .validate(::emailProblem)
                .invalid(if (attempted.value && email.value.isBlank()) "An email is required" else null)
                .onSubmit { submit() }
                .grow()
        }
        field("Party size") {
            numberField(size.value, 1.0, 5.0) { size.value = it }.onSubmit { submit() }.fixedWidth(96)
            text("1 to 5 players", Tokens.Type.DETAIL).pad(0, 7, 0, 0)
        }
        field("Role") {
            dropdown(role.value, ROLES, "Role") { role.value = it }
        }
        row(gap = 10) {
            gap(w = LABEL_W)
            checkbox(agree.value, "I agree to the party rules") { agree.value = it }
        }
        val hint = if (valid()) "Ready: Save or Enter." else if (attempted.value) "Fix the fields in red to save." else "Save turns on once every field is filled in."
        text(hint, Tokens.Type.SMALL, if (attempted.value && !valid()) Tokens.State.DANGER else Tokens.Text.DIM, wrap = true).pad(LABEL_W + 10, 0, 0, 0)
    }

    /** Enter in a field: saves and closes when valid, else shows every problem. */
    private fun submit() {
        if (save()) form?.close()
    }

    private fun save(): Boolean {
        attempted.value = true
        if (!valid()) return false
        val p = Profile(name.peek().trim(), email.peek().trim(), size.peek().toInt(), role.peek())
        profiles.update { it + p }
        selected.value = profiles.peek().size - 1
        toasts.push("Profile saved", "${p.name} · ${p.role} · party of ${p.size}", icon("check"), Tokens.State.OK)
        return true
    }

    // ---------------------------------------------------------------- the prompt

    private fun renameProblem(v: String, current: String): String? {
        val n = v.trim()
        if (n.isEmpty()) return null
        if (n.length < 3) return "At least 3 characters"
        if (!n.equals(current, ignoreCase = true) && profiles.peek().any { it.name.equals(n, ignoreCase = true) }) return "A profile called $n exists"
        return null
    }

    /** A prompt: the text lives in [rename], read by the field, by Rename's `enabled` and by its `run`. */
    private fun openRename() {
        val i = selected.peek()
        val p = profiles.peek().getOrNull(i) ?: return
        rename.value = p.name
        tree.dialog(
            "Rename profile", null, icon("page"), width = 320, key = "rename",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Rename", DialogRole.PRIMARY, enabled = { rename.value.isNotBlank() && renameProblem(rename.value, p.name) == null }) {
                    val n = rename.peek().trim()
                    profiles.update { list -> list.mapIndexed { k, q -> if (k == i) Profile(n, q.email, q.size, q.role) else q } }
                    toasts.push("Renamed to $n", "Was ${p.name}.", icon("page"))
                    true
                },
            ),
        ) {
            textField(rename.value, "Profile name") { rename.value = it }
                .maxLength(16)
                .invalid(renameProblem(rename.value, p.name))
        }
    }

    private fun delete() {
        val i = selected.peek()
        val p = profiles.peek().getOrNull(i) ?: return
        tree.confirm("Delete ${p.name}?", "The profile and its party setup go for good.", "Delete", danger = true) {
            profiles.update { list -> list.filterIndexed { k, _ -> k != i } }
            selected.value = (i - 1).coerceAtLeast(if (profiles.peek().isEmpty()) -1 else 0)
            toasts.push("Deleted ${p.name}", null, icon("trash"), Tokens.State.DANGER)
        }
    }
}
