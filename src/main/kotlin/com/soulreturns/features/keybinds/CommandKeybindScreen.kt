package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.features.keybinds.CommandKeybinds.Ref
import com.soulreturns.features.keybinds.KeybindImport.Change
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KeyCapsLook
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRanker
import com.soulreturns.soulkit.ui.PaletteRanking
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyCaps
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.util.KeyCombo
import com.soulreturns.util.KeyComboCapture
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.min

/**
 * `/soul keybinds` (spec `mocks/command-keybinds/`, design "Window"; behavior rule://keybinds): the Settings window
 * family. A rail (back to Settings, the master switch, the groups All / Hypixel menus / Soul screens / Your commands /
 * Soul features), a page with the bound entries of the group and an inspector for the selected one: its key (captured
 * in place, set on release; a key that is already used offers free ones), its command, on/off, remove. "+ Add" binds a
 * menu at once on a suggested free key; "Share" copies your code and takes a friend's (Add to mine or Replace all).
 * Every edit applies at once through [ConfigManager.update].
 */
class CommandKeybindScreen(private val parent: Screen? = null) : KitScreen(Component.literal("Command Keybinds")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(CommandKeybindScreen(parent)) }
        }

        private const val WIDE = 1160
        private const val TALL = 648
        private const val MARGIN = 12
        private const val RAIL_W = 200
        private const val INSPECTOR_W = 320
        private const val SHARE_KEY = "share"

        private const val ALL = "all"
        private const val MENUS = "menu"
        private const val SCREENS = "screen"
        private const val COMMANDS = "cmd"
        private const val FEATURES = "feat"
        private val GROUPS = listOf(MENUS to "Hypixel menus", SCREENS to "Soul screens", COMMANDS to "Your commands", FEATURES to "Soul features")

        /** The new command being written; saved once it has a command. */
        private val NEW = Ref.Custom(-1)

        private val COMMAND_ICON: ItemStack by lazy { ItemStack(Items.COMMAND_BLOCK) }
        private val SEARCH_ICON: ItemStack by lazy { ItemStack(Items.COMPASS) }
        private val SPRINT_ICON: ItemStack by lazy { ItemStack(Items.SUGAR) }

        private fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

        private fun parts(key: String): List<String> = KeyCombo.cached(key)?.shortParts() ?: listOf("Invalid key")

        private fun shortLabel(key: String): String = parts(key).joinToString(" + ")

        private fun refKey(ref: Ref): String = when (ref) {
            is Ref.Custom -> "c${ref.index}"
            is Ref.Preset -> "p:${ref.id}"
            Ref.IslandChests -> "search"
            Ref.ToggleSprint -> "sprint"
        }
    }

    /** One binding as listed: what it is, how it shows and the group it belongs to. */
    private class Entry(val ref: Ref, val group: String, val name: String, val sub: String, val stack: ItemStack, val desc: String?)

    // ---------------------------------------------------------------- state

    /** Bumped after every config write: scopes that show bindings rebuild. */
    private val rev = state(0)
    private val section = state(ALL)
    private val sel = state<Ref?>(null)
    private val query = state("")

    /** The binding whose key is being captured, and what letting go would set (null until a key is held). */
    private val capturing = state<Ref?>(null)
    private val held = state<String?>(null)
    private var capture = KeyComboCapture()

    /** `ref|key` whose conflict box was answered with Keep. */
    private val kept = state("")

    /** The selected command's text in its field, and its error. */
    private val cmdText = state("")
    private val cmdError = state<String?>(null)
    private var draftKey = ""

    private val toasts = KitToasts()

    init {
        tree.replayIfFresh = true
    }

    private fun changed() = rev.update { it + 1 }

    private fun update(block: SoulConfig.() -> SoulConfig) {
        ConfigManager.update(block)
        changed()
    }

    // ---------------------------------------------------------------- model

    private fun entryOf(ref: Ref): Entry? = when (ref) {
        is Ref.Preset -> CommandPresets.byId(ref.id)?.let { p ->
            Entry(ref, if (p.screen != null) SCREENS else MENUS, p.name, "/${p.command}", p.icon, p.purpose)
        }
        is Ref.Custom -> {
            if (ref.index < 0) {
                Entry(ref, COMMANDS, "New command", "Your command", COMMAND_ICON, null)
            } else {
                cfg.commandBindings.getOrNull(ref.index)?.let { b ->
                    val c = CommandKeybinds.normalize(b.command)
                    Entry(ref, COMMANDS, if (c.isEmpty()) "(empty command)" else "/$c", "Your command", COMMAND_ICON, null)
                }
            }
        }
        Ref.IslandChests -> Entry(
            ref, FEATURES, "Search everywhere", "Soul feature", SEARCH_ICON,
            "Opens search over your chests, storage and sacks, or returns to it while locating. The same key as in its Settings card; needs Island chests or Storage overlay on. Not part of share codes, and keeps working while command keybinds are paused.",
        )
        Ref.ToggleSprint -> Entry(
            ref, FEATURES, "Toggle sprint", "Soul feature", SPRINT_ICON,
            "Switches Toggle sprint on and off in game. The same key as in General › Toggle sprint. Not part of share codes, and keeps working while command keybinds are paused.",
        )
    }

    /** Everything listed: bound presets (every preset matching a search), all commands, the two feature keys. */
    private fun entries(q: String = ""): List<Entry> {
        val out = ArrayList<Entry>()
        val presets = cfg.commandKeybinds.presets
        for (p in CommandPresets.all) {
            val bound = presets[p.id]?.key?.isNotBlank() == true
            if (bound || q.isNotEmpty()) entryOf(Ref.Preset(p.id))?.let(out::add)
        }
        for (i in cfg.commandBindings.indices) entryOf(Ref.Custom(i))?.let(out::add)
        if (sel.peek() == NEW) entryOf(NEW)?.let(out::add)
        entryOf(Ref.IslandChests)?.let(out::add)
        entryOf(Ref.ToggleSprint)?.let(out::add)
        if (q.isEmpty()) return out
        return out.filter { it.name.lowercase().contains(q) || it.sub.lowercase().removePrefix("/").contains(q) || (it.desc?.lowercase()?.contains(q) == true) }
    }

    private fun keyOf(ref: Ref): String = when (ref) {
        is Ref.Custom -> if (ref.index < 0) draftKey else cfg.commandBindings.getOrNull(ref.index)?.key.orEmpty()
        is Ref.Preset -> cfg.commandKeybinds.presets[ref.id]?.key.orEmpty()
        Ref.IslandChests -> cfg.islandChests.searchKey
        Ref.ToggleSprint -> cfg.general.toggleSprintKey
    }

    private fun isOn(ref: Ref): Boolean = when (ref) {
        is Ref.Custom -> cfg.commandBindings.getOrNull(ref.index)?.enabled ?: true
        is Ref.Preset -> cfg.commandKeybinds.presets[ref.id]?.enabled != false
        else -> true
    }

    private fun switchable(ref: Ref): Boolean = ref is Ref.Preset || (ref is Ref.Custom && ref.index >= 0)

    private fun selfOf(ref: Ref): Ref? = if (ref == NEW) null else ref

    private fun conflicts(ref: Ref, key: String = keyOf(ref)): List<String> =
        if (key.isBlank() || !isOn(ref)) emptyList() else CommandKeybinds.conflicts(key, selfOf(ref))

    // ---------------------------------------------------------------- edits

    private fun select(ref: Ref?) {
        if (sel.peek() == ref) return
        commitCommand(submit = false)
        capturing.value = null
        held.value = null
        cmdError.value = null
        if (ref is Ref.Custom) cmdText.value = if (ref.index < 0) "" else cfg.commandBindings.getOrNull(ref.index)?.let { CommandKeybinds.normalize(it.command) }.orEmpty()
        sel.value = ref
    }

    private fun setKey(ref: Ref, key: String) {
        if (ref == NEW) {
            draftKey = key
            changed()
            return
        }
        update { CommandKeybinds.rebind(this, ref, key) }
        if (ref is Ref.Preset && key.isBlank() && sel.peek() == ref) sel.value = null
    }

    private fun setOn(ref: Ref, on: Boolean) = when (ref) {
        is Ref.Preset -> update {
            val b = commandKeybinds.presets[ref.id]
            if (b == null) this else copy(commandKeybinds = commandKeybinds.copy(presets = commandKeybinds.presets + (ref.id to b.copy(enabled = on))))
        }
        is Ref.Custom -> update { copy(commandBindings = commandBindings.mapIndexed { i, b -> if (i == ref.index) b.copy(enabled = on) else b }) }
        else -> Unit
    }

    private fun setMaster(on: Boolean) = update { copy(commandKeybinds = commandKeybinds.copy(enabled = on)) }

    /**
     * Saves the selected command's field. [submit] (Enter, Add) refuses an empty command with an error; leaving the
     * field any other way keeps the stored command (and drops an empty new one).
     */
    private fun commitCommand(submit: Boolean): Boolean {
        val ref = sel.peek() as? Ref.Custom ?: return true
        val command = CommandKeybinds.normalize(cmdText.peek())
        if (command.isEmpty()) {
            if (submit) cmdError.value = "Enter a command, or remove it." else if (ref == NEW) draftKey = ""
            return !submit
        }
        if (ref == NEW) {
            update { copy(commandBindings = commandBindings + CommandBinding(command, draftKey)) }
            draftKey = ""
            if (submit) {
                cmdError.value = null
                sel.value = Ref.Custom(cfg.commandBindings.lastIndex)
            }
            return true
        }
        val current = cfg.commandBindings.getOrNull(ref.index) ?: return true
        if (CommandKeybinds.normalize(current.command) != command) {
            update { copy(commandBindings = commandBindings.mapIndexed { i, b -> if (i == ref.index) b.copy(command = command) else b }) }
        }
        cmdError.value = null
        return true
    }

    private fun newCommand(text: String = "") {
        select(null)
        draftKey = ""
        cmdText.value = CommandKeybinds.normalize(text)
        cmdError.value = null
        sel.value = NEW
        showGroup(COMMANDS)
    }

    private fun removeCommand(index: Int) {
        sel.value = null
        cmdError.value = null
        if (index < 0) {
            draftKey = ""
            changed()
            return
        }
        val removed = cfg.commandBindings.getOrNull(index) ?: return
        update { copy(commandBindings = commandBindings.filterIndexed { i, _ -> i != index }) }
        toasts.push("Command removed", "/" + CommandKeybinds.normalize(removed.command), icon("trash"), action = com.soulreturns.soulkit.ui.ToastAction("Undo") {
            update { copy(commandBindings = commandBindings.toMutableList().apply { add(min(index, size), removed) }) }
            select(Ref.Custom(min(index, cfg.commandBindings.lastIndex)))
        })
    }

    private fun bindPreset(id: String, key: String?) {
        val ref = Ref.Preset(id)
        if (key != null) update { CommandKeybinds.rebind(this, ref, key) }
        select(ref)
        entryOf(ref)?.let { showGroup(it.group) }
        if (key == null) startCapture(ref)
    }

    /** Leaves a group filter that would hide [group]. */
    private fun showGroup(group: String) {
        val s = section.peek()
        if (s != ALL && s != group) section.value = group
    }

    // ---------------------------------------------------------------- capture

    private fun startCapture(ref: Ref) {
        if (sel.peek() != ref) select(ref)
        capture = KeyComboCapture()
        held.value = null
        capturing.value = ref
        tree.setFocus(null, false)
    }

    private fun finishCapture(result: String) {
        val ref = capturing.peek() ?: return
        capturing.value = null
        held.value = null
        kept.value = ""
        setKey(ref, result)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (capturing.peek() != null && !tree.hasOverlay) {
            val result = capture.keyPressed(event)
            if (result != null) finishCapture(result) else held.value = capture.pending()
            return true
        }
        return super.keyPressed(event)
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        if (capturing.peek() != null && !tree.hasOverlay) {
            capture.keyReleased(event)?.let { finishCapture(it) }
            return true
        }
        return super.keyReleased(event)
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (capturing.peek() != null && !tree.hasOverlay) {
            finishCapture(capture.mouseClicked(click.button()))
            return true
        }
        return super.mouseClicked(click, doubleClick)
    }

    // ---------------------------------------------------------------- frame

    override fun KitBuilder.build() {
        val winW = min(WIDE, tree.width - 2 * MARGIN).coerceAtLeast(640)
        val winH = min(TALL, tree.height - 2 * MARGIN).coerceAtLeast(360)
        stack {
            center {
                surface(SurfaceStyle.WINDOW) {
                    row(align = Align.STRETCH) {
                        windowRail(RAIL_W) { scope { rail() }.pad(10, 14, 10, 10).grow() }
                        column {
                            scope { header() }
                            scope { paused() }
                            row(gap = 14, align = Align.STRETCH) {
                                scope { list() }.grow()
                                box(12f, 0x08FFFFFF, 0x0FFFFFFF, horizontal = false) {
                                    scope { inspector() }.grow()
                                }.fixedWidth(INSPECTOR_W)
                            }.grow().pad(0, 12, 0, 0)
                            keysHint()
                        }.pad(22, 18, 22, 12).grow()
                    }.grow()
                }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    // ---------------------------------------------------------------- rail

    private fun KitBuilder.rail() {
        rev.value
        val current = section.value
        val all = entries()
        column(gap = 2) {
            button("Settings", icon("left"), ButtonVariant.GHOST) { backToSettings() }.label("Back to Settings").alignSelf(Align.START)
            gap(h = 10)
            row(gap = 9) {
                box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.18f)) { icon(icon("keys"), 15, Tokens.Accent.LIGHT) }.sized(30, 30).pad(7)
                column(gap = 1) {
                    text("Keybinds", Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                    text("Keys run commands", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                }.grow().shrinks()
                toggle(cfg.commandKeybinds.enabled, "Command keybinds") { setMaster(it) }
                    .tooltip("Off pauses every command keybind; their keys stay bound")
            }.pad(4, 0, 4, 0)
            gap(h = 6)
            railGroup("Show")
            val rows = listOf(Triple(ALL, "All bindings", all.size)) + GROUPS.map { (id, name) -> Triple(id, name, all.count { it.group == id }) }
            for ((id, name, count) in rows) {
                railItem(name, null, selected = current == id, trailing = { text("$count", Tokens.Type.SMALL, Tokens.Text.SECONDARY) }) {
                    section.value = id
                }.key("nav:$id").label("$name, $count")
            }
            spacer()
        }.grow()
    }

    private fun backToSettings() {
        commitCommand(submit = false)
        val back = parent
        minecraft?.setScreenAndShow(if (back is SoulConfigScreen) back else SoulConfigScreen.forFeature(back, "cmdkeys"))
    }

    // ---------------------------------------------------------------- page

    private fun KitBuilder.header() {
        val s = section.value
        row(gap = 8) {
            column(gap = 2) {
                text(if (s == ALL) "All bindings" else GROUPS.first { it.first == s }.second, Tokens.Type.PAGE_TITLE, Tokens.Text.STRONG).shrinks()
                text("Command keybinds", Tokens.Type.DETAIL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            textField(query, "Search keys and menus", icon("search")).fixedWidth(190).key("search")
            button("Share", icon("upload")) { openShare() }
            button("Add", icon("plus"), ButtonVariant.ACCENT) { openAdd() }
            button("Done") { close() }
        }
    }

    private fun KitBuilder.paused() {
        rev.value
        if (cfg.commandKeybinds.enabled) return
        gap(h = 10)
        box(10f, alpha(Tokens.Tint.AMBER, 0.1f), alpha(Tokens.Tint.AMBER, 0.35f), gap = 10) {
            icon(icon("keys"), 14, Tokens.Tint.AMBER)
            rich(
                listOf(Run("Command keybinds are paused.", Tokens.Text.STRONG, bold = true), Run(" Nothing fires until you turn them back on.")),
                Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = false,
            ).grow().shrinks()
            button("Turn on", variant = ButtonVariant.ACCENT) { setMaster(true) }
        }.fixedHeight(36).pad(12, 0, 6, 0).key("paused")
    }

    private fun KitBuilder.keysHint() {
        row(gap = 5) {
            kbd("Click")
            text("a key cap to rebind", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
            gap(w = 4)
            kbd("Esc")
            text("while binding unbinds", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
            gap(w = 4)
            bangMark()
            text("also used by something else", Tokens.Type.SMALL, Tokens.Text.SECONDARY).shrinks()
        }.fixedHeight(24).pad(0, 8, 0, 0)
    }

    private fun KitBuilder.bangMark() =
        box(8f, alpha(Tokens.Tint.AMBER, 0.2f)) {
            spacer()
            text("!", Tokens.Type.SMALL, Tokens.Tint.AMBER)
            spacer()
        }.sized(16, 16).pad(0)

    // ---------------------------------------------------------------- list

    private fun KitBuilder.list() {
        rev.value
        val s = section.value
        val selected = sel.value
        val cap = capturing.value
        val live = held.value
        val q = query.value.trim().lowercase().removePrefix("/")
        val shown = entries(q)
        val presets = cfg.commandKeybinds.presets
        scroll {
            column(gap = 0) {
                var any = false
                for ((group, title) in GROUPS) {
                    if (s != ALL && s != group) continue
                    val rows = shown.filter { it.group == group }
                    if (rows.isEmpty() && q.isNotEmpty()) continue
                    any = true
                    row(gap = 5) {
                        caption(title.uppercase())
                        text("${rows.size}", Tokens.Type.SMALL, Tokens.Text.DIM)
                    }.pad(8, 12, 0, 4).key("cap:$group")
                    for (e in rows) entryRow(e, e.ref == selected, if (cap == e.ref) live ?: "" else null)
                    if (q.isNotEmpty()) continue
                    when (group) {
                        COMMANDS -> moreRow("Add a command", "more:cmd") { newCommand() }
                        MENUS, SCREENS -> {
                            val n = CommandPresets.all.count { (it.screen != null) == (group == SCREENS) && presets[it.id]?.key?.isNotBlank() != true }
                            if (n > 0) {
                                val what = if (group == MENUS) (if (n == 1) "menu" else "menus") else if (n == 1) "Soul screen" else "Soul screens"
                                moreRow("$n more $what to bind", "more:$group") { openAdd() }
                            }
                        }
                    }
                }
                if (!any) text("Nothing matches \u201c${query.peek().trim()}\u201d", Tokens.Type.BODY, Tokens.Text.DIM).pad(8, 12, 8, 0)
            }.pad(0, 0, 8, 8)
        }
    }

    /** [capturingKey] non-null while this row's key is being captured: what letting go would set ("" until a key is held). */
    private fun KitBuilder.entryRow(e: Entry, selected: Boolean, capturingKey: String?) {
        val key = keyOf(e.ref)
        val on = isOn(e.ref)
        val cl = conflicts(e.ref)
        box(
            8f, if (selected) alpha(Tokens.Accent.BASE, 0.16f) else 0, if (selected) alpha(Tokens.Accent.BASE, 0.5f) else 0,
            hoverFill = 0x0DFFFFFF, gap = 10,
        ) {
            itemIcon(e.stack, 16)
            column(gap = 1) {
                text(e.name, Tokens.Type.LABEL, if (on) Tokens.Text.STRONG else Tokens.Text.FAINT).shrinks()
                text(e.sub, Tokens.Type.SMALL, if (on) Tokens.Text.DIM else Tokens.Text.FAINT).shrinks()
            }.grow().shrinks()
            if (capturingKey == null && cl.isNotEmpty()) bang(key, cl)
            if (capturingKey != null) {
                keyCaps(if (capturingKey.isEmpty()) listOf("…") else parts(capturingKey), if (capturingKey.isEmpty()) KeyCapsLook.WAITING else KeyCapsLook.LIVE)
            } else {
                keyCaps(parts(key), if (key.isBlank()) KeyCapsLook.UNBOUND else KeyCapsLook.BOUND, dim = !on) { startCapture(e.ref) }
                    .tooltip("Click to change")
            }
            if (switchable(e.ref) && key.isNotBlank()) {
                toggle(on, "${e.name} on") { setOn(e.ref, it) }.tooltip(if (on) "Turn off (keeps the key)" else "Turn on")
            } else {
                gap(w = 24)
            }
        }.fixedHeight(34).pad(8, 0, 8, 0).onClick { select(if (selected) null else e.ref) }.key("row:${refKey(e.ref)}").label("${e.name}, ${if (key.isBlank()) "unbound" else KeyCombo.label(key)}")
    }

    private fun KitBuilder.moreRow(text: String, key: String, action: () -> Unit) {
        box(8f, 0, hoverFill = 0x0DFFFFFF, gap = 8) {
            icon(icon("plus"), 13, Tokens.Accent.LABEL)
            text(text, Tokens.Type.DETAIL, Tokens.Accent.LABEL)
        }.fixedHeight(28).pad(8, 0, 8, 0).onClick(action).key(key)
    }

    private fun KitBuilder.bang(key: String, cl: List<String>) {
        bangMark().tooltip {
            title("${KeyCombo.label(key)} also runs")
            for (c in cl) line("• $c")
            line("Both still fire when you press it.", Tokens.Text.DIM)
        }
    }

    // ---------------------------------------------------------------- inspector

    private fun KitBuilder.inspector() {
        rev.value
        val ref = sel.value
        capturing.value
        held.value
        kept.value
        val e = ref?.let { entryOf(it) }
        scroll {
            column(gap = 0) {
                if (e == null) overview() else editor(e)
            }.pad(14).key("insp:${ref?.let { refKey(it) } ?: "none"}")
        }.grow()
    }

    private fun KitBuilder.cap(text: String) {
        caption(text.uppercase()).pad(0, 12, 0, 4)
    }

    private fun KitBuilder.overview() {
        val all = entries()
        val bound = all.count { keyOf(it.ref).isNotBlank() }
        val clashing = all.filter { conflicts(it.ref).isNotEmpty() }
        row(gap = 10) {
            box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.13f), alpha(Tokens.Accent.BASE, 0.18f)) { icon(icon("keys"), 16, Tokens.Accent.BASE) }.sized(30, 30).pad(7)
            column(gap = 1) {
                text("Your keys", Tokens.Type.TITLE, Tokens.Text.STRONG)
                text("$bound bound · ${clashing.size} need a look", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
        }
        text(
            "Pick a row to change its key or command. Keys fire in game with no screen open; Soul screens also over your inventory.",
            Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true,
        ).pad(0, 10, 0, 4)
        if (clashing.isNotEmpty()) {
            cap("Already used elsewhere")
            for (c in clashing) {
                val key = keyOf(c.ref)
                box(8f, 0, hoverFill = 0x0DFFFFFF, gap = 10) {
                    itemIcon(c.stack, 16)
                    column(gap = 1) {
                        text(c.name, Tokens.Type.LABEL, Tokens.Text.STRONG).shrinks()
                        text(conflicts(c.ref).joinToString(", "), Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                    }.grow().shrinks()
                    keyCaps(parts(key))
                }.fixedHeight(34).pad(8, 0, 8, 0).onClick { select(c.ref) }.key("clash:${refKey(c.ref)}")
            }
        }
        cap("Tip")
        text("Hold L Alt, L Ctrl or Shift while binding for a combo. Mouse 4 and 5 work too.", Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
    }

    private fun KitBuilder.editor(e: Entry) {
        val ref = e.ref
        val isCommand = ref is Ref.Custom
        row(gap = 10) {
            itemIcon(e.stack, 32)
            column(gap = 2) {
                text(e.name, Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                text(if (isCommand) "Runs a command" else if (e.group == FEATURES) "Soul feature" else e.sub, Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            iconButton(icon("close"), "Close", spin = true) { select(null) }.sized(26, 26)
        }
        e.desc?.let { text(it, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).pad(0, 10, 0, 2) }
        gap(h = 6)
        keyPart(e)
        if (isCommand) {
            option("Command", if (cmdError.value != null) null else "Enter saves · leading / optional, arguments kept")
            textField(cmdText, "warp hub").also {
                it.prefix = "/"
                it.error = cmdError.value
                it.autoFocus = ref == NEW
            }.onSubmit { commitCommand(submit = true) }.key("cmd:${refKey(ref)}")
        }
        if (switchable(ref) && keyOf(ref).isNotBlank()) {
            gap(h = 4)
            row(gap = 10) {
                column(gap = 1) {
                    text("On", Tokens.Type.LABEL, Tokens.Text.PRIMARY)
                    text("Off keeps the key but never fires", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                }.grow().shrinks()
                toggle(isOn(ref), "${e.name} on") { setOn(ref, it) }
            }.fixedHeight(36)
        }
        gap(h = 10)
        row(gap = 6) {
            when {
                ref == NEW -> {
                    button("Add command", variant = ButtonVariant.ACCENT) { commitCommand(submit = true) }
                    button("Discard", variant = ButtonVariant.GHOST) { removeCommand(-1) }
                }
                ref is Ref.Custom -> button("Remove", icon("trash")) { removeCommand(ref.index) }
                ref is Ref.Preset && keyOf(ref).isNotBlank() -> button("Unbind", variant = ButtonVariant.GHOST) { setKey(ref, "") }
            }
        }
    }

    private fun KitBuilder.option(title: String, hint: String?) {
        column(gap = 1) {
            text(title, Tokens.Type.LABEL, Tokens.Text.PRIMARY)
            if (hint != null) text(hint, Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
        }.pad(0, 8, 0, 6)
    }

    /** The key: big caps to click, the capture in place, and a box with free keys when it is already used. */
    private fun KitBuilder.keyPart(e: Entry) {
        val ref = e.ref
        if (capturing.peek() == ref) {
            val h = held.peek()
            val cl = if (h == null) emptyList() else CommandKeybinds.conflicts(h, selfOf(ref))
            box(12f, alpha(Tokens.Accent.BASE, 0.08f), alpha(Tokens.Accent.BASE, 0.35f), horizontal = false, gap = 8) {
                keyCaps(
                    if (h == null) listOf("…") else parts(h),
                    if (h == null) KeyCapsLook.WAITING else if (cl.isNotEmpty()) KeyCapsLook.WARN else KeyCapsLook.LIVE,
                    large = true,
                ).alignSelf(Align.CENTER)
                text(
                    if (h == null) "Press a key, a combo or a mouse button · Esc unbinds" else "Let go to set it · Esc unbinds",
                    Tokens.Type.SMALL, Tokens.Text.DIM,
                ).alignSelf(Align.CENTER)
            }.pad(12).key("capture")
            if (cl.isNotEmpty()) clashBox(ref, h!!, cl, offer = false)
            return
        }
        val key = keyOf(ref)
        row(gap = 10) {
            column(gap = 1) {
                text("Key", Tokens.Type.LABEL, Tokens.Text.PRIMARY)
                text(if (key.isBlank()) "Not bound yet" else "Click to change · hold L Alt etc. for a combo", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            keyCaps(parts(key), if (key.isBlank()) KeyCapsLook.UNBOUND else KeyCapsLook.BOUND, large = true, dim = !isOn(ref)) { startCapture(ref) }
                .label("Key of ${e.name}")
        }.fixedHeight(40)
        val cl = conflicts(ref)
        if (cl.isNotEmpty() && kept.peek() != "${refKey(ref)}|$key") clashBox(ref, key, cl, offer = true)
    }

    /** What else [key] runs; with [offer], free keys nearby and Keep (both fire, as before). */
    private fun KitBuilder.clashBox(ref: Ref, key: String, cl: List<String>, offer: Boolean) {
        gap(h = 6)
        box(10f, alpha(Tokens.Tint.AMBER, 0.08f), alpha(Tokens.Tint.AMBER, 0.3f), horizontal = false, gap = 4) {
            text("${KeyCombo.label(key)} is already used", Tokens.Type.LABEL, Tokens.Tint.AMBER).shrinks()
            for (c in cl) text("• $c", Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true)
            text("Both fire when you press it.", Tokens.Type.SMALL, Tokens.Text.DIM)
            if (offer) {
                gap(h = 2)
                flow(gap = 4) {
                    val self = selfOf(ref)
                    for (k in CommandKeybinds.freeKeysNear(key) { CommandKeybinds.conflicts(it, self).isNotEmpty() }) {
                        box(8f, alpha(Tokens.Tint.GREEN, 0.1f), hoverFill = alpha(Tokens.Tint.GREEN, 0.2f), gap = 0) {
                            text("Use ${shortLabel(k)}", Tokens.Type.SMALL, Tokens.Tint.GREEN)
                        }.fixedHeight(22).pad(8, 0, 8, 0).onClick { setKey(ref, k) }.key("free:$k")
                    }
                    box(8f, 0x0FFFFFFF, hoverFill = 0x1AFFFFFF, gap = 0) {
                        text("Keep ${shortLabel(key)}", Tokens.Type.SMALL, Tokens.Text.BODY)
                    }.fixedHeight(22).pad(8, 0, 8, 0).onClick { kept.value = "${refKey(ref)}|$key" }.key("keep")
                }
            }
        }.pad(10, 8, 10, 8).key("clash")
    }

    // ---------------------------------------------------------------- add

    /** The add list: every menu and Soul screen (bound ones jump to their row) and your own command. */
    private fun openAdd() {
        capturing.value = null
        val used: (String) -> Boolean = { CommandKeybinds.conflicts(it, null).isNotEmpty() }
        val suggested = CommandKeybinds.suggestedKeys(cfg.commandKeybinds.presets, used)
        var own: PaletteItem? = null
        val ranker = PaletteRanker { q, item -> if (item === own) 0 else PaletteRanking.DEFAULT.score(q, item) }
        tree.openPalette(
            "Search menus or type a command…", ranker, width = 640, listHeight = 440,
            footer = { text("Click adds it on a free key (green) · change the key right after", Tokens.Type.SMALL, Tokens.Text.DIM) },
        ) { q ->
            val presets = cfg.commandKeybinds.presets
            val items = ArrayList<PaletteItem>()
            for (p in CommandPresets.all) {
                val bound = presets[p.id]?.key?.takeIf { it.isNotBlank() }
                val suggestion = suggested[p.id]
                items.add(
                    PaletteItem(
                        p.name, if (p.screen != null) "Soul screens" else "Hypixel menus",
                        keywords = p.command,
                        detail = "/${p.command} · ${p.purpose}",
                        note = if (bound != null) shortLabel(bound) else suggestion?.let { "on ${shortLabel(it)}" } ?: "pick a key",
                        noteTint = if (bound == null && suggestion != null) Tokens.Tint.GREEN else 0,
                        stack = p.icon,
                    ) { if (bound != null) select(Ref.Preset(p.id)) else bindPreset(p.id, suggestion) },
                )
            }
            val typed = CommandKeybinds.normalize(q)
            own = PaletteItem(
                if (typed.isEmpty()) "A command…" else "/$typed", "Your own",
                detail = "Any command, e.g. /warp dungeon_hub or /p warp", stack = COMMAND_ICON,
            ) { newCommand(typed) }
            items.add(own!!)
            items
        }
    }

    // ---------------------------------------------------------------- share

    private fun openShare() {
        capturing.value = null
        commitCommand(submit = false)
        var mineError: String? = null
        val mine = try {
            CommandBindingShareCode.encode(cfg.commandBindings, cfg.commandKeybinds.presets)
        } catch (error: IllegalArgumentException) {
            mineError = error.message ?: "Could not make a share code."
            null
        }
        val theirs = state(KitClipboard.read().trim().takeIf { (it.startsWith("SK2:") || it.startsWith("SK1:")) && it != mine }.orEmpty())
        val copied = state(false)
        tree.open(
            KitOverlay(SHARE_KEY, Placement.CENTER, modal = true, top = 70) {
                surface(SurfaceStyle.POPUP, gap = 0) {
                    row(gap = 10) {
                        icon(icon("upload"), 15, Tokens.Accent.LABEL)
                        rich(listOf(Run("Share keybinds", Tokens.Text.STRONG, bold = true), Run(" · a code for Discord or a friend")), Tokens.Type.LABEL, Tokens.Text.DIM, wrap = false).grow().shrinks()
                        kbd("Esc")
                    }.fixedHeight(44).pad(14, 0, 14, 0)
                    row(gap = 0, align = Align.STRETCH) {
                        column(gap = 6) { shareMine(mine, mineError, copied) }.pad(16, 12, 16, 14).fixedWidth(360)
                        box(0f, 0x12FFFFFF) {}.fixedWidth(1)
                        column(gap = 6) { scope { shareTheirs(theirs) } }.pad(16, 12, 16, 14).grow()
                    }
                }.pad(0).fixedWidth(820)
            },
        )
    }

    private fun KitBuilder.shareMine(code: String?, error: String?, copied: com.soulreturns.soulkit.ui.KitState<Boolean>) {
        val commands = cfg.commandBindings.size
        val menus = cfg.commandKeybinds.presets.count { it.value.key.isNotBlank() }
        caption("YOURS")
        text("$commands command${if (commands == 1) "" else "s"} and $menus menu${if (menus == 1) "" else "s"} in one code. Search everywhere and Toggle sprint stay out.", Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
        if (code == null) {
            text(error ?: "Could not make a share code.", Tokens.Type.DETAIL, Tokens.State.DANGER, wrap = true)
            return
        }
        box(8f, 0x59000000, horizontal = false) {
            text(code, Tokens.Type.SMALL, Tokens.Accent.LIGHT, wrap = true, maxLines = 6).also { it.breakAnywhere = true }
        }.pad(10, 8, 10, 8)
        scope {
            val done = copied.value
            button(if (done) "Copied" else "Copy code", icon(if (done) "check" else "copy"), ButtonVariant.ACCENT) {
                KitClipboard.write(code)
                copied.value = true
            }.alignSelf(Align.START)
        }
    }

    private fun KitBuilder.shareTheirs(theirs: com.soulreturns.soulkit.ui.KitState<String>) {
        caption("A FRIEND'S")
        row(gap = 6) {
            textField(theirs, "Paste a code (SK2:…)").grow().key("theirs")
            button("Paste") { theirs.value = KitClipboard.read().trim() }
        }
        val raw = theirs.value.trim()
        if (raw.isEmpty()) {
            text("Copy a code from Discord or a friend and paste it here. Importing never runs a command.", Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true)
            row { spacer(); button("Cancel", variant = ButtonVariant.GHOST) { tree.close(SHARE_KEY) } }
            return
        }
        val share = try {
            CommandBindingShareCode.decode(raw)
        } catch (error: IllegalArgumentException) {
            text(error.message ?: "That is not a keybind share code.", Tokens.Type.DETAIL, Tokens.State.DANGER, wrap = true)
            row { spacer(); button("Cancel", variant = ButtonVariant.GHOST) { tree.close(SHARE_KEY) } }
            return
        }
        val diff = KeybindImport.diff(cfg.commandBindings, cfg.commandKeybinds.presets, share)
        val menus = share.presets?.size
        text(
            "${share.bindings.size} command${if (share.bindings.size == 1) "" else "s"}" +
                (if (menus == null) " (an older code without menus)" else " and $menus menu${if (menus == 1) "" else "s"}") + " · compared with yours:",
            Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true,
        )
        scroll {
            column(gap = 0) {
                if (diff.lines.isEmpty()) text("The same as yours.", Tokens.Type.DETAIL, Tokens.Text.DIM)
                for ((i, line) in diff.lines.withIndex()) diffRow(line, i)
            }
        }.limits(maxH = 230)
        text(
            "Importing never runs a command." + (if (diff.unchanged > 0) " The other ${diff.unchanged} are the same as yours." else "") +
                " Add to mine adds the + ones; Replace all also takes the ~ and - ones.",
            Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true,
        )
        row(gap = 6) {
            button("Add to mine") { applyImport(share, replace = false) }
            button(if (KeybindImport.isEmpty(share)) "Clear all" else "Replace all", icon("download"), ButtonVariant.ACCENT) { applyImport(share, replace = true) }
            spacer()
            button("Cancel", variant = ButtonVariant.GHOST) { tree.close(SHARE_KEY) }
        }.pad(0, 6, 0, 0)
    }

    private fun KitBuilder.diffRow(line: KeybindImport.Line, index: Int) {
        val preset = line.presetId?.let { CommandPresets.byId(it) }
        val (mark, color) = when (line.change) {
            Change.ADD -> "+" to Tokens.Tint.GREEN
            Change.CHANGE -> "~" to Tokens.Tint.AMBER
            Change.REMOVE -> "-" to Tokens.State.DANGER
        }
        row(gap = 8) {
            text(mark, Tokens.Type.LABEL, color).fixedWidth(12)
            itemIcon(preset?.icon ?: COMMAND_ICON, 16)
            text(preset?.name ?: "/${line.command}", Tokens.Type.DETAIL, if (line.change == Change.REMOVE) Tokens.Text.FAINT else Tokens.Text.BODY).grow().shrinks()
            if (line.change == Change.CHANGE) {
                keyCaps(parts(line.oldKey), dim = true)
                text("→", Tokens.Type.SMALL, Tokens.Text.FAINT)
            }
            keyCaps(if (line.key.isBlank()) emptyList() else parts(line.key), if (line.key.isBlank()) KeyCapsLook.UNBOUND else KeyCapsLook.BOUND)
        }.fixedHeight(26).pad(6, 0, 6, 0).key("diff$index")
    }

    private fun applyImport(share: CommandKeybindShare, replace: Boolean) {
        select(null)
        update { if (replace) KeybindImport.replaceAll(this, share) else KeybindImport.addToMine(this, share) }
        tree.close(SHARE_KEY)
        toasts.push(if (replace) "Keybinds replaced" else "Keybinds added", "Nothing ran; press a key in game to use one", icon("check"))
    }

    // ---------------------------------------------------------------- lifecycle

    private fun close() {
        commitCommand(submit = false)
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    /** Esc: stop capturing, then deselect, then leave. */
    override fun onClose() {
        if (capturing.peek() != null) {
            capturing.value = null
            return
        }
        if (sel.peek() != null) {
            select(null)
            return
        }
        close()
    }

    override fun removed() {
        commitCommand(submit = false)
        super.removed()
    }
}
