package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens

/** A labelled shortcut field with inline recording, conflict recovery, Clear and one-step Undo. */
public class ShortcutCapture internal constructor(
    private val source: KitState<KitKeyCombo?>,
    private val name: String,
    private val conflict: (KitKeyCombo) -> String?,
    private val onChange: ((KitKeyCombo?) -> Unit)?,
) : Flex(false), FrameSync {
    private lateinit var record: KeyCapture
    private var cancelButton: Button? = null
    private val session: ShortcutSession get() = state as ShortcutSession

    internal val isListening: Boolean get() = session.listening

    override fun newState(): NodeState = ShortcutSession(source)

    override fun accepts(state: NodeState): Boolean = state is ShortcutSession && state.source === source

    override fun beforeMount(tree: KitTree) {
        kids.clear()
        kids.addAll(tree.buildLazy { scope(gap = 6) { content(tree.theme) } })
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        if (!isListening) return
        val focused = tree.focused
        if (!enabled || focused !== record && (focused == null || focused !== cancelButton)) cancel()
    }

    private fun KitBuilder.content(theme: KitTheme) {
        val s = session
        s.revision.value
        s.observe(source.value)
        val rejected = s.rejection
        val current = s.committed
        val editable = enabled
        val status = when {
            rejected != null -> "Already used by ${rejected.owner}. Current shortcut: ${current?.label() ?: "None"}."
            s.listening -> "Press a key or mouse button here. Esc cancels."
            current != null -> "Assigned: ${current.label()}"
            else -> "No shortcut assigned."
        }
        caption(name, theme.textSecondary)
        flow(gap = 6) {
            record = add(KeyCapture(rejected?.candidate ?: current, ::propose).also {
                it.shortcut = this@ShortcutCapture
                it.shortcutStatus = status
                it.shortcutWarning = rejected != null
                it.label = name
                it.tooltip = null
            }).enabled(editable).key("record")
            cancelButton = if (s.listening) {
                button("Cancel", variant = ButtonVariant.GHOST) {
                    focusRecord()
                    cancel()
                }.enabled(editable).key("cancel")
            } else {
                button("Clear", variant = ButtonVariant.GHOST, onClick = ::clear)
                    .enabled(editable && current != null && rejected == null).key("clear")
                if (rejected == null && s.undo != null) {
                    button("Undo", variant = ButtonVariant.GHOST, onClick = ::undo).enabled(editable).key("undo")
                }
                null
            }
        }
        text(status, Tokens.Type.DETAIL, if (rejected == null) theme.textSecondary else theme.tintAmber, wrap = true)
            .also { it.breakAnywhere = true }
        if (rejected != null) {
            flow(gap = 6) {
                button("Try another") {
                    focusRecord()
                    start()
                }.enabled(editable)
                button("Keep current", variant = ButtonVariant.GHOST) {
                    focusRecord()
                    s.rejection = null
                    s.refresh()
                }.enabled(editable)
            }
        }
    }

    internal fun start() {
        val s = session
        s.observe(source.peek())
        if (s.listening) return
        s.listening = true
        s.rejection = null
        record.resetInput()
        s.refresh()
    }

    internal fun cancel() {
        val s = session
        if (!s.listening) return
        s.listening = false
        record.resetInput()
        s.refresh()
    }

    private fun propose(candidate: KitKeyCombo?) {
        val s = session
        s.observe(source.peek())
        if (!s.listening) return
        s.listening = false
        apply(candidate)
    }

    private fun clear() {
        val s = session
        s.observe(source.peek())
        focusRecord()
        if (!s.listening && s.rejection == null) apply(null)
    }

    private fun undo() {
        val s = session
        s.observe(source.peek())
        focusRecord()
        if (s.listening || s.rejection != null) return
        val undo = s.undo ?: return
        apply(undo.value, undoing = true)
    }

    private fun apply(candidate: KitKeyCombo?, undoing: Boolean = false) {
        val s = session
        if (candidate == s.committed) {
            s.refresh()
            return
        }
        if (candidate != null) {
            val owner = conflict(candidate)
            if (owner != null) {
                s.rejection = ShortcutRejection(candidate, owner)
                s.refresh()
                return
            }
        }
        s.undo = if (undoing) null else ShortcutUndo(s.committed)
        s.committed = candidate
        source.value = candidate
        onChange?.invoke(candidate)
    }

    private fun focusRecord() {
        val t = tree ?: return
        t.setFocus(record, t.focusVisible)
    }
}

private class ShortcutSession(val source: KitState<KitKeyCombo?>) : NodeState() {
    val revision = state(0)
    var committed: KitKeyCombo? = source.peek()
    var listening = false
    var rejection: ShortcutRejection? = null
    var undo: ShortcutUndo? = null

    fun observe(next: KitKeyCombo?) {
        if (next == committed) return
        committed = next
        listening = false
        rejection = null
        undo = null
    }

    fun refresh() {
        revision.update { it + 1 }
    }
}

private class ShortcutRejection(val candidate: KitKeyCombo, val owner: String)
private class ShortcutUndo(val value: KitKeyCombo?)

/**
 * Edits [value], where null is unbound. [conflict] returns the display name of the action already using a candidate,
 * or null if available; a conflict leaves [value] intact, including when a previously available shortcut is taken
 * before Undo. [onChange] runs after a successful change, Clear or Undo. External updates replace local edit history.
 * Esc cancels recording. Tab/Shift+Tab can reach the Cancel button without assigning Tab.
 */
public fun KitBuilder.shortcutCapture(
    value: KitState<KitKeyCombo?>,
    label: String,
    conflict: (KitKeyCombo) -> String? = { null },
    enabled: Boolean = true,
    onChange: ((KitKeyCombo?) -> Unit)? = null,
): ShortcutCapture = add(ShortcutCapture(value, label, conflict, onChange).enabled(enabled))
