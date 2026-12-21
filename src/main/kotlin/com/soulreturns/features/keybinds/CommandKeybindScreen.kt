package com.soulreturns.features.keybinds

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.CommandBinding
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.features.keybinds.BindingRow.Companion.NEW
import com.soulreturns.features.keybinds.CommandKeybinds.Ref
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRanker
import com.soulreturns.soulkit.ui.PaletteRanking
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.shortcutButton
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.util.KeyCombo
import com.soulreturns.util.KeyComboCapture
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

class CommandKeybindScreen(private val parent: Screen? = null) : KitScreen(Component.literal("Command Keybinds")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(CommandKeybindScreen(parent)) }
        }
    }

    override val minLayoutWidth: Int get() = 760

    private class Proposal(val row: BindingRow, val key: String, val collisions: List<String>, val alternatives: List<String>)

    private val group = state(BindingGroup.ALL)
    private val query = state("")
    private val revision = state(0)
    private val share = state<KeybindShareView?>(null)
    private val undo = state<BindingUndo?>(null)
    private val editing = state<Ref.Custom?>(null)
    private val command = state("")
    private val error = state<String?>(null)
    private val draft = state(CommandBinding())
    private val recording = state<BindingRow?>(null)
    private val held = state<String?>(null)
    private val proposal = state<Proposal?>(null)
    private var capture = KeyComboCapture()
    private val conflicts = HashMap<Ref, List<String>>()

    init {
        tree.replayIfFresh = true
    }

    private fun change(previous: BindingUndo? = null, block: SoulConfig.() -> SoulConfig) {
        ConfigManager.update(block)
        conflicts.clear()
        undo.value = previous
        revision.update { it + 1 }
    }

    private fun stopRecording() {
        recording.value = null
        held.value = null
        proposal.value = null
    }

    private fun stopEditing() {
        stopRecording()
        editing.value = null
    }

    private fun select(section: BindingGroup) {
        stopEditing()
        group.value = section
    }

    private fun edit(ref: Ref.Custom, value: String) {
        stopRecording()
        command.value = value
        error.value = null
        editing.value = ref
        tree.requestFocus("command")
    }

    private fun cancelEdit() {
        val ref = editing.peek() ?: return
        stopEditing()
        tree.requestFocus(if (ref == NEW) "add" else "edit:$ref")
    }

    private fun save(ref: Ref.Custom) {
        val name = command.peek().trim().trimStart('/').trimStart()
        if (name.isEmpty()) {
            error.value = "Enter a command, or cancel."
            tree.requestFocus("command")
            return
        }
        stopEditing()
        if (ref == NEW) {
            val entry = draft.peek().copy(command = name)
            change { copy(commandBindings = commandBindings + entry) }
            tree.requestFocus(Ref.Custom(cfg.commandBindings.lastIndex))
        } else {
            change { editBinding(ref) { copy(command = name) } }
            tree.requestFocus("edit:$ref")
        }
    }

    private fun SoulConfig.editBinding(ref: Ref.Custom, block: CommandBinding.() -> CommandBinding): SoulConfig {
        val next = commandBindings.toMutableList()
        next[ref.index] = next[ref.index].block()
        return copy(commandBindings = next)
    }

    private fun remove(row: BindingRow, ref: Ref.Custom) {
        stopEditing()
        change(BindingUndo("Removed ${row.name}", cfg)) {
            copy(commandBindings = commandBindings.toMutableList().apply { removeAt(ref.index) })
        }
        tree.requestFocus("undo")
    }

    private fun setEnabled(ref: Ref, on: Boolean) {
        stopRecording()
        if (ref == NEW) {
            draft.update { it.copy(enabled = on) }
        } else if (ref is Ref.Custom) {
            change { editBinding(ref) { copy(enabled = on) } }
        } else if (ref is Ref.Preset) {
            change {
                val presets = commandKeybinds.presets
                val binding = presets.getValue(ref.id).copy(enabled = on)
                copy(commandKeybinds = commandKeybinds.copy(presets = presets + (ref.id to binding)))
            }
        }
    }

    private fun setMaster(on: Boolean) {
        ConfigManager.update { copy(commandKeybinds = commandKeybinds.copy(enabled = on)) }
        revision.update { it + 1 }
    }

    private fun applyShare(incoming: CommandKeybindShare, replace: Boolean, message: String) {
        change(BindingUndo(message, cfg)) {
            if (replace) KeybindImport.replaceAll(this, incoming) else KeybindImport.addToMine(this, incoming)
        }
        select(BindingGroup.ALL)
        query.value = ""
        share.value = null
        tree.requestFocus("undo")
    }

    private fun backFromShare() {
        share.value = null
        tree.requestFocus("share")
    }

    private fun startCapture(row: BindingRow) {
        capture = KeyComboCapture()
        held.value = null
        proposal.value = null
        recording.value = row
        tree.requestFocus(row.ref)
    }

    private fun cancelCapture(row: BindingRow) {
        stopRecording()
        val disappears = row.ref is Ref.Preset && row.key.isBlank() && query.peek().isBlank()
        tree.requestFocus(if (disappears) "add" else row.ref)
    }

    private fun finishCapture(key: String) {
        val row = recording.peek() ?: return
        val collisions = if (row.enabled && key != row.key) CommandKeybinds.conflicts(key, row.ref) else emptyList()
        if (collisions.isEmpty()) {
            assign(row, key)
        } else {
            val alternatives = CommandKeybinds.freeKeysNear(key) { it == row.key || CommandKeybinds.conflicts(it, row.ref).isNotEmpty() }
            stopRecording()
            proposal.value = Proposal(row, key, collisions, alternatives)
            tree.requestFocus("keep-current", true)
        }
    }

    private fun assign(row: BindingRow, key: String) {
        stopRecording()
        val ref = row.ref
        if (key == row.key) return
        if (ref == NEW) {
            conflicts.remove(NEW)
            draft.update { it.copy(key = key) }
        } else {
            val verb = if (key.isEmpty()) "Cleared" else "Changed"
            val previous = if (row.key.isBlank()) null else BindingUndo("$verb shortcut for ${row.name}", cfg, ref)
            change(previous) { CommandKeybinds.rebind(this, ref, key) }
        }
        tree.requestFocus(if (ref is Ref.Preset && key.isEmpty()) "undo" else ref)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (!tree.hasOverlay && share.peek() == null) {
            if (recording.peek() != null && event.key() != InputConstants.KEY_ESCAPE) {
                capture.keyPressed(event)
                held.value = capture.pending()
                return true
            }
            if (event.key() == InputConstants.KEY_F && KitInput.mods(event.modifiers()) and (Keys.CTRL or Keys.SUPER) != 0) {
                tree.requestFocus("filter", true)
                return true
            }
        }
        return super.keyPressed(event)
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        val taken = super.keyReleased(event)
        if (recording.peek() == null) return taken
        capture.keyReleased(event)?.let(::finishCapture)
        return true
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val before = recording.peek()
        val taken = super.mouseClicked(click, doubleClick)
        if (before != null && recording.peek() === before && tree.focused?.key != before.ref && tree.focused?.key != "cancel:${before.ref}") {
            stopRecording()
        }
        return taken
    }

    override fun onClose() {
        val active = recording.peek() ?: proposal.peek()?.row
        when {
            active != null -> cancelCapture(active)
            share.peek() != null -> backFromShare()
            editing.peek() != null -> cancelEdit()
            else -> close()
        }
    }

    private fun close() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }

    override fun KitBuilder.build() {
        val w = (tree.width - 24).coerceIn(1, 960)
        val h = (tree.height - 24).coerceIn(1, 600)
        center {
            val view = share.value
            if (view != null) {
                view.render(this, w, h)
            } else {
                surface {
                    scope {
                        revision.value
                        header(cfg.commandKeybinds.enabled)
                    }
                    scope {
                        revision.value
                        val active = recording.select { it?.ref as? Ref.Preset } ?: proposal.select { it?.row?.ref as? Ref.Preset }
                        val list = BindingList(cfg, query.value, active)
                        row(gap = 14, align = Align.STRETCH) {
                            categories(list)
                            column(gap = 8) {
                                row(gap = 6) {
                                    textField(query, "Search names or commands", icon("search")) { stopEditing() }
                                        .grow().label("Search bindings").key("filter")
                                    button("Add", icon("plus"), ButtonVariant.ACCENT) { openPicker() }.key("add")
                                }
                                bindings(list)
                            }.grow()
                        }.pad(16, 14, 16, 16).grow()
                    }.grow()
                }.pad(0).sized(w, h).key("bindings").enter(Enter.WINDOW)
            }
        }
    }

    private fun KitBuilder.header(enabled: Boolean) {
        row(gap = 8) {
            text("Command Keybinds", Tokens.Type.PAGE_TITLE).grow()
            text(if (enabled) "Commands on" else "Paused", Tokens.Type.DETAIL)
            toggle(enabled, "Enable command keybinds", ::setMaster)
            button("Share", icon("upload")) {
                stopEditing()
                share.value = KeybindShareView(tree, ::backFromShare, ::applyShare)
            }.key("share")
            button("Done", variant = ButtonVariant.GHOST) { close() }
        }.pad(16, 12, 16, 12)
        separator()
        if (!enabled) {
            box(0f, wash(Tokens.State.WARN), gap = 6) {
                icon(icon("info"), 16, Tokens.State.WARN)
                text("Commands paused. Feature keys still work.", Tokens.Type.DETAIL).grow()
                button("Turn on", variant = ButtonVariant.GHOST) { setMaster(true) }
            }.pad(12, 4, 12, 4)
        }
        undo.value?.let { previous ->
            box(0f, wash(Tokens.Tint.GREEN), gap = 8) {
                icon(icon("check"), 16, Tokens.Tint.GREEN)
                text(previous.message, Tokens.Type.LABEL).grow().shrinks()
                button("Undo") {
                    stopEditing()
                    change { previous.apply(this) }
                    tree.requestFocus("filter")
                }.key("undo")
                iconButton(icon("close"), "Dismiss") { undo.value = null }.sized(24, 24)
            }.pad(12, 4, 12, 4)
        }
    }

    private fun wash(color: Int): Int = (color and 0xFFFFFF) or 0x14000000

    private fun KitBuilder.categories(list: BindingList) {
        surface(SurfaceStyle.TILE) {
            scroll {
                column(gap = 4) {
                    for (section in BindingGroup.entries) {
                        val chosen = section == group.value
                        railItem(section.title, icon(section.icon), selected = chosen, trailing = {
                            badge(list.count(section), if (chosen) Tokens.Accent.LIGHT else Tokens.Text.SECONDARY, solid = false)
                        }) { select(section) }.fixedHeight(32).key(section)
                    }
                }.pad(10)
            }.grow()
            column(gap = 6) {
                separator()
                button("Settings", icon("left"), ButtonVariant.GHOST) {
                    minecraft?.setScreenAndShow(if (parent is SoulConfigScreen) parent else SoulConfigScreen.forFeature(parent, "cmdkeys"))
                }
            }.pad(10, 0, 10, 8)
        }.pad(0).fixedWidth(184)
    }

    private fun KitBuilder.bindings(list: BindingList) {
        val section = group.value
        val adding = editing.select { it == NEW }
        scroll {
            column(gap = 3) {
                var previous: BindingGroup? = null
                fun heading(next: BindingGroup) {
                    if (next != previous) caption(next.title.uppercase()).pad(8, 6, 0, 2).key(next)
                    previous = next
                }
                if (adding) {
                    heading(BindingGroup.COMMANDS)
                    binding(BindingRow.command(-1, draft.value))
                }
                for (row in list.rows) {
                    if (section != BindingGroup.ALL && section != row.group) continue
                    heading(row.group)
                    binding(row)
                }
                if (previous == null) {
                    val searching = query.value.isNotBlank()
                    column(gap = 8, align = Align.CENTER) {
                        text(if (searching) "No matching shortcuts" else "No bindings in this group", Tokens.Type.LABEL)
                        button(if (searching) "Clear search" else "Add binding") {
                            if (searching) query.value = "" else openPicker()
                        }
                    }.pad(10)
                }
            }.pad(2, 2, 6, 4)
        }.grow().key("rows:$section:${query.value}")
    }

    private fun KitBuilder.binding(row: BindingRow) {
        val ref = row.ref
        val other = if (row.key.isBlank() || !row.enabled) emptyList() else
            conflicts.getOrPut(ref) { CommandKeybinds.conflicts(row.key, ref) }
        scope {
            val active = editing.select { it == ref }
            val listening = recording.select { it?.ref == ref }
            val pending = proposal.select { it?.takeIf { clash -> clash.row.ref == ref } }
            val key = if (listening) held.value.orEmpty() else pending?.key ?: row.key
            val warning = if (listening) key.isNotEmpty() && row.enabled && CommandKeybinds.conflicts(key, ref).isNotEmpty()
                else pending != null || other.isNotEmpty()
            box(8f, Tokens.Surface.TILE, horizontal = false, gap = 5) {
                row(gap = 6) {
                    if (active) {
                        text("Shortcut", Tokens.Type.LABEL).pad(8, 0, 8, 0).grow()
                    } else {
                        listRow(row.name, row.detail, icon(row.icon), onClick = if (ref is Ref.Custom) ({
                            edit(ref, CommandKeybinds.normalize(cfg.commandBindings[ref.index].command))
                        }) else null).grow().shrinks().key("edit:$ref").tooltip(if (ref is Ref.Custom) row.name else row.detail)
                    }
                    shortcutButton(parts(key), "Shortcut for ${row.name}", listening, warning, !row.enabled,
                        onMouse = { finishCapture(capture.mouseClicked(KitInput.minecraftButton(it))) },
                        onClick = { startCapture(row) },
                    ).key(ref)
                    if (listening || pending != null) {
                        iconButton(icon("close"), "Cancel shortcut") { cancelCapture(row) }.sized(26, 26).key("cancel:$ref")
                    } else if (row.key.isNotBlank()) {
                        iconButton(icon("close"), "Clear shortcut for ${row.name}") { assign(row, "") }.sized(26, 26)
                    } else gap(w = 26)
                    if (row.group != BindingGroup.FEATURES && row.key.isNotBlank()) {
                        toggle(row.enabled, "Enable ${row.name}") { setEnabled(ref, it) }
                    } else gap(w = 24)
                }.limits(minH = 40)
                if (pending != null) {
                    conflictActions(pending)
                } else if (other.isNotEmpty()) {
                    text("Also used by ${other.joinToString()}. Both actions can fire.", Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true)
                        .pad(8, 0, 8, 5).breakAnywhere = true
                }
                if (active && ref is Ref.Custom) commandEditor(row, ref)
            }.pad(8, 3, 8, 3)
        }.key("row:$ref")
    }

    private fun KitBuilder.conflictActions(p: Proposal) {
        val current = if (p.row.key.isEmpty()) "Not assigned." else "Current shortcut: ${label(p.row.key)}."
        column(gap = 5) {
            text("${label(p.key)} is already used by ${p.collisions.joinToString()}. $current", Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true)
                .breakAnywhere = true
            flow(gap = 5) {
                for (key in p.alternatives) button(label(key)) { assign(p.row, key) }
                button("Try another", variant = ButtonVariant.GHOST) { startCapture(p.row) }
                button("Keep current") { cancelCapture(p.row) }.key("keep-current")
                button("Keep both", variant = ButtonVariant.GHOST) { assign(p.row, p.key) }
            }
        }.pad(8, 0, 8, 6)
    }

    private fun KitBuilder.commandEditor(row: BindingRow, ref: Ref.Custom) {
        column(gap = 6) {
            formField(if (ref == NEW) "New command" else "Edit command") {
                textField(command, "warp hub") { error.value = null }.also {
                    it.prefix = "/"
                    it.error = error.value
                }.onSubmit { save(ref) }.key("command")
            }
            row(gap = 4) {
                if (ref != NEW) button("Remove", icon("trash"), ButtonVariant.GHOST) { remove(row, ref) }
                spacer()
                button("Cancel", variant = ButtonVariant.GHOST) { cancelEdit() }
                button(if (ref == NEW) "Add command" else "Save", variant = ButtonVariant.ACCENT) { save(ref) }
            }
        }.pad(2, 4, 2, 6)
    }

    private fun parts(key: String): List<String> = if (key.isBlank()) emptyList() else KeyCombo.cached(key)?.shortParts() ?: listOf("Invalid key")
    private fun label(key: String): String = parts(key).joinToString(" + ")

    private fun openPicker() {
        stopEditing()
        val ranker = PaletteRanker { q, item -> if (item.group == BindingGroup.COMMANDS.title) 0 else PaletteRanking.DEFAULT.score(q, item) }
        tree.openPalette("Find a preset or type a command", ranker, width = 640, listHeight = (tree.height - 142).coerceIn(80, 400)) { raw ->
            val typed = raw.trim().trimStart('/').trimStart()
            buildList {
                add(PaletteItem(if (typed.isEmpty()) "New command" else "/$typed", BindingGroup.COMMANDS.title,
                    icon = icon("chat"), detail = if (typed.isEmpty()) "Enter any command and its arguments" else "Add as a custom command",
                    verb = "Edit command") {
                    select(BindingGroup.COMMANDS)
                    query.value = ""
                    conflicts.remove(NEW)
                    draft.value = CommandBinding(command = typed)
                    edit(NEW, typed)
                })
                for (preset in CommandPresets.all) {
                    val stored = cfg.commandKeybinds.presets[preset.id]
                    add(PaletteItem(preset.name, preset.group.title, keywords = "/${preset.command} ${preset.purpose}",
                        detail = "/${preset.command} · ${preset.purpose}", note = stored?.key?.takeIf { it.isNotBlank() }?.let(::label),
                        stack = preset.icon, verb = "Set shortcut") {
                        select(preset.group)
                        query.value = ""
                        startCapture(BindingRow.preset(preset, cfg))
                    })
                }
            }
        }
    }
}
