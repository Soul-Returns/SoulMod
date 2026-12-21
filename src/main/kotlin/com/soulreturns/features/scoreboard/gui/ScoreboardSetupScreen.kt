package com.soulreturns.features.scoreboard.gui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.ScoreboardConfig
import com.soulreturns.config.ScoreboardEntry
import com.soulreturns.config.ScoreboardLook
import com.soulreturns.config.ScoreboardSetup
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.features.scoreboard.LegacyText
import com.soulreturns.features.scoreboard.LineType
import com.soulreturns.features.scoreboard.ScoreboardActivities
import com.soulreturns.features.scoreboard.ScoreboardCatalog
import com.soulreturns.features.scoreboard.ScoreboardDefaults
import com.soulreturns.features.scoreboard.ScoreboardValues
import com.soulreturns.features.scoreboard.importer.ScoreboardImport
import com.soulreturns.features.scoreboard.lines.EmptyLine
import com.soulreturns.features.scoreboard.lines.FooterLine
import com.soulreturns.features.scoreboard.lines.NewLinesLine
import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.min

/** Edits one scoreboard setup at a time, with a shared Look and a live preview of the actual HUD. */
class ScoreboardSetupScreen(private val parent: Screen?) : KitScreen(Component.literal("Scoreboard")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(ScoreboardSetupScreen(parent)) }
        }

        private const val WIDE = 1160
        private const val TALL = 648
        private const val MARGIN = 12
        private const val TAB_TINT = 0xFFAAB0BB.toInt()

        /** The 16 Minecraft colors (the picker's quick swatches), black first. */
        internal val MC_COLORS =
            listOf(
                0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
                0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
            )

        private val ACTIVITY_ICONS =
            mapOf(
                ScoreboardActivities.DUNGEONS to "skull", ScoreboardActivities.KUUDRA to "burst", "slayer" to "sword",
                "jacob" to "trophy", "spooky" to "moon", "mineshaft" to "pick", "crystal_hollows" to "gem", "rift" to "clock",
                "garden" to "leaf", "galatea" to "sun",
            )

        internal fun activityIcon(id: String?): KitIcon = icon(if (id == null) "map" else ACTIVITY_ICONS[id] ?: "list")

        internal fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

        private val PLACEHOLDER = Regex("\\{(\\w+)}")

        /** [raw] with its known `{value}` placeholders lit, the text's own colors resuming after each. */
        internal fun litPlaceholders(raw: String): String {
            if ('{' !in raw) return raw
            val out = StringBuilder(raw.length + 16)
            var last = 0
            for (m in PLACEHOLDER.findAll(raw)) {
                if (ScoreboardValues.get(m.groupValues[1]) == null) continue
                out.append(raw, last, m.range.first)
                out.append("§b{").append(m.groupValues[1]).append('}')
                out.append(LegacyText.activeCodes(raw.substring(0, m.range.first)).ifEmpty { "§r" })
                last = m.range.last + 1
            }
            out.append(raw, last, raw.length)
            return out.toString()
        }
    }

    override val minLayoutWidth: Int get() = 960

    private enum class Drawer { SETUPS, PRESETS }

    private class Undo(val label: String, val previous: List<ScoreboardEntry>, val selected: Int, val look: Boolean)

    internal val tab = state<String?>(null)
    internal val sel = state(-1)
    internal val lookOpen = state(true)
    internal val moreValues = state(false)
    internal val advOpen = state(false)
    private val drawer = state<Drawer?>(null)
    private val preset = state(ScoreboardDefaults.presets.first())
    private val importBanner = state(false)
    private val undo = state<Undo?>(null)
    private val pickerGroup = state<String?>(null)
    private val lines = SetupLines(this)
    private val inspector = SetupInspector(this)

    /** Bumped when the config changed or the preview's values did. */
    internal val rev = state(0)

    private val toasts = KitToasts()
    private var started = false
    private var seenCfg: ScoreboardConfig? = null
    private var seenShown: Map<Int, List<String>>? = null

    /** The rich text field the inspector shows now (its tools insert at its caret). */
    internal var editorField: TextField? = null

    // The text color popup ("Color…"): where its code went in and how long it is, so another pick replaces it.
    internal val textPick = state(ChromaColor(0xFFFFAA00.toInt()))
    internal var textPickAt = -1
    internal var textPickLen = 0

    init {
        tree.replayIfFresh = true
    }

    override fun init() {
        super.init()
        if (started) return
        started = true
        importBanner.value = !cfg.scoreboard.importOffered && ScoreboardImport.available()
    }

    override fun tick() {
        val c = cfg.scoreboard
        if (c !== seenCfg) {
            if (!c.perActivity && tab.peek() != null) setTab(null)
            if (seenCfg?.let { entries(it) } != entries(c)) undo.value = null
            val selected = entries(c).getOrNull(sel.peek())
            if (sel.peek() >= 0 && (!editable(c) || selected == null || ScoreboardCatalog.type(selected.type) == null)) select(-1)
            changed()
        }
        val shown = preview().shown
        if (shown != seenShown) {
            seenShown = shown
            rev.update { it + 1 }
        }
    }

    internal fun preview(): ScoreboardPreview.Result {
        val c = cfg.scoreboard
        return ScoreboardPreview.build(c, entries(c), tab.peek(), System.currentTimeMillis())
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val focused = tree.focused
        val row = (focused?.key as? String)?.takeIf { it.startsWith("line:") }?.substringAfter(':')?.toIntOrNull()
        if (!tree.hasOverlay && drawer.peek() == null && (focused == null || row != null) && editable(cfg.scoreboard)) {
            val current = row ?: sel.peek()
            val key = event.key()
            if (key == InputConstants.KEY_DELETE && current >= 0) {
                removeLine(current)
                return true
            }
            if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
                val rows = orderedLineIndices(entries(cfg.scoreboard))
                if (rows.isNotEmpty()) {
                    val i = rows.indexOf(current)
                    val down = key == InputConstants.KEY_DOWN
                    val next = if (i < 0) (if (down) 0 else rows.lastIndex) else (i + if (down) 1 else -1).coerceIn(0, rows.lastIndex)
                    focusLine(rows[next])
                }
                return true
            }
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    private fun backToSettings() {
        val back = parent
        minecraft?.setScreenAndShow(if (back is SoulConfigScreen) back else SoulConfigScreen.forFeature(back, "scoreboard"))
    }

    internal fun openInterface() {
        minecraft?.setScreenAndShow(SoulConfigScreen.forSettings(this, "interface", "chroma"))
    }

    // ---------------------------------------------------------------- config access

    private fun changed() {
        seenCfg = cfg.scoreboard
        rev.update { it + 1 }
    }

    internal fun sb(block: ScoreboardConfig.() -> ScoreboardConfig) {
        undo.value = null
        ConfigManager.update { copy(scoreboard = scoreboard.block()) }
        changed()
    }

    internal fun look(block: ScoreboardLook.() -> ScoreboardLook) = sb { copy(look = look.block()) }

    /** Whether [tab]'s lines can be edited here: Everywhere, or an activity with its own setup. */
    internal fun editable(c: ScoreboardConfig): Boolean = tab.peek().let { it == null || it in c.activities }

    /** The entries the list and the preview show. */
    internal fun entries(c: ScoreboardConfig): List<ScoreboardEntry> = tab.peek()?.let { c.activities[it]?.entries } ?: c.main.entries

    private fun setEntries(entries: List<ScoreboardEntry>) {
        val t = tab.peek()
        sb {
            if (t == null) {
                copy(main = ScoreboardSetup(entries))
            } else {
                if (t !in activities) return@sb this
                copy(activities = activities + (t to ScoreboardSetup(entries)))
            }
        }
    }

    private fun updateEntries(transform: (List<ScoreboardEntry>) -> List<ScoreboardEntry>) {
        setEntries(transform(entries(cfg.scoreboard)))
    }

    internal fun updateEntry(index: Int, transform: (ScoreboardEntry) -> ScoreboardEntry) =
        updateEntries { list -> if (index in list.indices) list.toMutableList().also { it[index] = transform(it[index]) } else list }

    internal fun setOption(index: Int, key: String, value: JsonElement) =
        updateEntry(index) { e -> e.copy(options = JsonObject(e.options + (key to value))) }

    internal fun resetOption(index: Int, key: String) =
        updateEntry(index) { e -> e.copy(options = JsonObject(e.options - key)) }

    internal fun setColor(index: Int, key: String, color: ChromaColor?) =
        updateEntry(index) { e -> e.copy(colors = if (color == null) e.colors - key else e.colors + (key to color)) }

    internal fun select(index: Int) {
        lookOpen.value = index < 0
        if (sel.peek() == index) return
        sel.value = index
        moreValues.value = false
        editorField = null
    }

    private fun focusLine(index: Int) {
        select(index)
        tree.requestFocus("line:$index")
    }

    private fun setTab(id: String?) {
        drawer.value = null
        tab.value = id
        undo.value = null
        select(-1)
    }

    internal fun reorderLines(entries: List<ScoreboardEntry>, selected: Int) {
        setEntries(entries)
        sel.value = selected
    }

    private fun replaceLines(label: String, next: List<ScoreboardEntry>) {
        val backup = Undo(label, entries(cfg.scoreboard), sel.peek(), lookOpen.peek())
        setEntries(next)
        select(-1)
        undo.value = backup
    }

    internal fun removeSelected() = removeLine(sel.peek())

    private fun removeLine(index: Int) {
        val current = entries(cfg.scoreboard)
        val type = current.getOrNull(index)?.let { ScoreboardCatalog.type(it.type) } ?: return
        if (type.pinned != LineType.PIN_NONE) return
        replaceLines("Removed ${type.name}", current.toMutableList().also { it.removeAt(index) })
    }

    /** "+ Add line": below the selected row (else before "New lines from Hypixel", else before the Footer); selects it. */
    private fun add(type: LineType) {
        val entries = entries(cfg.scoreboard)
        if (!type.repeatable) {
            val existing = entries.indexOfFirst { it.type == type.id }
            if (existing >= 0) {
                focusLine(existing)
                return
            }
        }
        val s = sel.peek()
        val selType = entries.getOrNull(s)?.let { ScoreboardCatalog.type(it.type) }
        val at =
            if (selType != null && selType.pinned == LineType.PIN_BOTTOM) {
                s
            } else if (selType != null) {
                s + 1
            } else {
                val extra = entries.indexOfFirst { it.type == NewLinesLine.id }
                val footer = entries.indexOfFirst { it.type == FooterLine.id }
                if (extra >= 0) extra else if (footer >= 0) footer else entries.size
            }
        updateEntries { list -> list.toMutableList().also { it.add(at.coerceIn(0, list.size), type.newEntry()) } }
        focusLine(at)
    }

    private fun confirmReset() {
        tree.confirm(
            "Reset the scoreboard?",
            "Every setup and the Look go back to how Soul ships them. Its position and on/off switch stay.",
            "Reset",
            danger = true,
        ) {
            setTab(null)
            val d = ScoreboardConfig()
            sb { copy(main = d.main, perActivity = d.perActivity, activities = d.activities, look = d.look, keepVanilla = d.keepVanilla) }
        }
    }

    private fun runImport() {
        importBanner.value = false
        val result = ScoreboardImport.apply()
        setTab(null)
        if (result == null) {
            tree.alert("Nothing imported", "Custom Scoreboard's setup could not be read.")
            return
        }
        val skipped = if (result.skipped.isEmpty()) "" else " Not brought over: ${result.skipped.joinToString(", ")}."
        tree.alert("Imported", "Custom Scoreboard's setup is now your Everywhere setup: ${result.imported.joinToString("; ")}.$skipped", icon = icon("ok_circle"))
    }

    /** Look › Advanced › Import…: the banner again, or why there is nothing. */
    internal fun requestImport() {
        if (ScoreboardImport.available()) {
            importBanner.value = true
        } else {
            tree.alert("Nothing to import", "No Custom Scoreboard setup was found in config/customscoreboard/.")
        }
    }

    // ---------------------------------------------------------------- frame

    override fun KitBuilder.build() {
        val winW = min(WIDE, tree.width - 2 * MARGIN)
        val winH = min(TALL, tree.height - 2 * MARGIN).coerceAtLeast(0)
        stack {
            center {
                surface(SurfaceStyle.WINDOW) {
                    scope {
                        val page = drawer.value
                        drawerHost(page != null, ::closeDrawer, width = 304, inset = 6, drawer = {
                            column(gap = 9) {
                                row {
                                    text(if (page == Drawer.SETUPS) "Setups" else "Apply a preset", Tokens.Type.TITLE, Tokens.Text.STRONG)
                                    spacer()
                                    iconButton(icon("close"), "Close", onClick = ::closeDrawer).sized(28, 28)
                                }
                                scope {
                                    if (page == Drawer.SETUPS) setups() else presets()
                                }.grow()
                            }.grow().pad(12)
                        }) {
                            column(gap = 10) {
                                scope { header() }
                                scope {
                                    separator()
                                    if (importBanner.value) {
                                        gap(h = 10)
                                        importOffer()
                                    }
                                }
                                scope {
                                    val id = tab.value
                                    val own = rev.select { id == null || id in cfg.scoreboard.activities }
                                    row(gap = 12, align = Align.STRETCH) {
                                        if (own) {
                                            column(gap = 6) {
                                                scope { actions() }
                                                scope { with(lines) { list() } }.grow().key("score-lines")
                                            }.fixedWidth(min(372, winW * 37 / 100))
                                        } else {
                                            inherited(requireNotNull(id))
                                        }
                                        add(PreviewNode(this@ScoreboardSetupScreen)).grow()
                                        if (own) {
                                            scope { with(inspector) { inspector() } }.fixedWidth(min(300, winW * 30 / 100)).key("inspector")
                                        }
                                    }.grow()
                                    if (own) scope { footer() }.pad(0, 8, 0, 0)
                                }.grow()
                            }.grow().pad(14)
                        }.grow()
                    }.grow()
                }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    private fun activityName(id: String?): String = if (id == null) "Everywhere" else ScoreboardActivities.of(id)?.name ?: id

    private fun KitBuilder.header() {
        val t = tab.value
        val c = rev.select { cfg.scoreboard }
        val sub = when {
            !c.perActivity -> "One setup for every island"
            t == null -> "Also used by activities without a setup"
            t in c.activities -> "Own setup · Everywhere stays as it is"
            else -> "Uses Everywhere"
        }
        row(gap = 10) {
            text("Scoreboard", Tokens.Type.TITLE, Tokens.Text.STRONG)
            toggle(c.enabled, "Scoreboard") { v -> sb { copy(enabled = v) } }
            button("Setups", icon("map")) { drawer.value = Drawer.SETUPS }.key("setups")
            column {
                text(activityName(t), Tokens.Type.TITLE, Tokens.Text.STRONG)
                text(sub, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            }.grow()
            button("Done") { onClose() }
        }
    }

    private fun KitBuilder.importOffer() {
        banner("Custom Scoreboard setup found", "Copy its lines, order, events, labels and background? Later: Look › Advanced › Import.", icon("download")) {
            button("Import it", variant = ButtonVariant.ACCENT) { runImport() }
            button("Not now") {
                importBanner.value = false
                ScoreboardImport.markOffered()
            }
        }.enter(Enter.RISE)
    }

    private fun KitBuilder.actions() {
        val n = rev.select {
            entries(cfg.scoreboard).count { e -> ScoreboardCatalog.type(e.type)?.let { it.pinned == LineType.PIN_NONE && it !== EmptyLine } == true }
        }
        row(gap = 6) {
            text(if (n == 1) "1 line" else "$n lines", Tokens.Type.TITLE, Tokens.Text.STRONG)
            spacer()
            button("Apply preset", icon("spark")) { drawer.value = Drawer.PRESETS }.key("presets")
            button("Add line", icon("plus"), ButtonVariant.ACCENT) { openAddLine() }.key("add-line")
        }
    }

    private fun KitBuilder.footer() {
        val last = undo.value
        if (last == null) {
            row(gap = 5) {
                kbd("Up")
                kbd("Down")
                text("Select · drag or use the grip keys to reorder", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                spacer()
                kbd("Del")
                text("Remove", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            }
        } else {
            row(gap = 8) {
                text(last.label, Tokens.Type.LABEL, Tokens.Accent.LIGHT)
                spacer()
                button("Undo") {
                    setEntries(last.previous)
                    if (last.selected >= 0) focusLine(last.selected) else select(-1)
                    lookOpen.value = last.look
                }
                button("OK") { undo.value = null }
            }
        }
    }

    private fun closeDrawer() {
        drawer.value = null
    }

    private fun KitBuilder.setups() {
        val c = rev.select { cfg.scoreboard }
        val t = tab.value
        scroll {
            column(gap = 4) {
                button("Settings", icon("left"), ButtonVariant.GHOST) {
                    closeDrawer()
                    backToSettings()
                }.alignSelf(Align.START)
                val label = "Different setups per activity"
                listRow(label, if (c.perActivity) "Set different lines for each activity." else "Your activity setups are saved.", wrap = true, trailing = {
                    toggle(c.perActivity, label) { v ->
                        if (!v) {
                            tab.value = null
                            select(-1)
                            if (c.activities.isNotEmpty()) toasts.push("Your activity setups are saved for when you turn this back on")
                        }
                        sb { copy(perActivity = v) }
                    }
                })
                separator()
                railItem("Everywhere", activityIcon(null), selected = t == null, sub = "Default setup") { setTab(null) }
                if (c.perActivity) for (a in ScoreboardActivities.all) {
                    val own = a.id in c.activities
                    railItem(a.name, activityIcon(a.id), selected = t == a.id, sub = if (own) "Own setup" else "Uses Everywhere") {
                        setTab(a.id)
                    }.key("setup:${a.id}")
                    if (a.id == t && own) {
                        button("Same as Everywhere") {
                            tree.confirm("Use Everywhere for ${a.name}?", "Its own lines are removed and ${a.name} shows your Everywhere setup again.", "Use Everywhere", danger = true) {
                                sb { copy(activities = activities - a.id) }
                                setTab(a.id)
                            }
                        }
                    }
                }
                separator()
                button("Reset to default", variant = ButtonVariant.GHOST) { confirmReset() }.alignSelf(Align.START)
            }.pad(4, 4, 10, 4)
        }.grow()
    }

    private fun KitBuilder.inherited(id: String) {
        val name = activityName(id)
        val starter = ScoreboardActivities.of(id)?.layout != null
        column(gap = 9, justify = Justify.CENTER) {
            text("$name uses Everywhere", Tokens.Type.TITLE, Tokens.Text.STRONG)
            text(if (starter) "Customize starts with Soul’s $name layout." else "Customize starts with a copy of Everywhere.", Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true)
            flow(gap = 6) {
                button("Customize for $name", variant = ButtonVariant.ACCENT) {
                    sb { copy(activities = activities + (id to ScoreboardActivities.startingSetup(this, id))) }
                    select(-1)
                    tree.requestFocus("add-line")
                }
                button("Edit Everywhere") { setTab(null) }
            }
        }.grow().pad(14)
    }

    private fun KitBuilder.presets() {
        val p = preset.value
        val t = tab.value
        val c = rev.select { cfg.scoreboard }
        val next = p.applyTo(entries(c))
        val sample = ScoreboardPreview.sample(c, next, t, System.currentTimeMillis())
        val result = ScoreboardPreview.Result(sample, emptySet(), ScoreboardPreview.place(t).label, emptyMap())
        column(gap = 8) {
            text("Replace the lines of ${activityName(t)}. Header and Footer stay.", Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true)
            row(gap = 8) {
                dropdown(p, ScoreboardDefaults.presets.map { DropdownOption(it, it.name) }, "Preset") { preset.value = it }.grow()
                text("${p.lineCount} lines", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            }
            add(PreviewNode(this@ScoreboardSetupScreen, result)).grow()
            row(gap = 6, justify = Justify.END) {
                button("Cancel") { closeDrawer() }
                tintButton("Apply preset", Tokens.State.DANGER) {
                    replaceLines("Applied ${p.name}", next)
                    closeDrawer()
                }
            }
        }.grow()
    }

    private fun openAddLine() {
        if (!editable(cfg.scoreboard)) return
        pickerGroup.value = null
        val groups = ScoreboardCatalog.groups
        val all = ScoreboardCatalog.lines.filter { it.inPicker }.sortedBy { groups.indexOf(it.group).let { i -> if (i < 0) groups.size else i } }
        val entries = entries(cfg.scoreboard)
        val selected = entries.getOrNull(sel.peek())?.let { ScoreboardCatalog.type(it.type) }
        val position = when {
            selected != null && selected.pinned != LineType.PIN_BOTTOM -> "under ${selected.name}"
            selected == null && entries.any { it.type == NewLinesLine.id } -> "before New lines from Hypixel"
            entries.any { it.type == FooterLine.id } -> "before the footer"
            else -> "at the end"
        }
        val present = entries.mapTo(HashSet()) { it.type }
        tree.openPalette(
            placeholder = "Search lines · add $position…",
            width = 640,
            listHeight = 420,
            header = {
                flow(gap = 4) {
                    val g = pickerGroup.value
                    choiceChip("All", g == null) { pickerGroup.value = null }
                    for (name in groups) choiceChip(name, g == name) { pickerGroup.value = if (pickerGroup.peek() == name) null else name }
                }
            },
        ) { _ ->
            val g = pickerGroup.value
            all.filter { g == null || it.group == g }.map { t ->
                val exists = !t.repeatable && t.id in present
                PaletteItem(
                    t.name, t.group,
                    icon = icon(if (exists) "check" else "plus"),
                    keywords = t.description,
                    tag = t.tag?.uppercase(),
                    tagTint = if (t.tag == "tab list") TAB_TINT else 0,
                    detail = t.description,
                    note = if (exists) "In your setup" else null,
                    noteTint = Tokens.State.OK,
                    preview = example(t),
                    verb = if (exists) "Select" else "Add",
                ) { add(t) }
            }
        }
    }

    /** A line's picker example, drawn as the HUD would (first line), or "gap" for the empty line. */
    private fun example(t: LineType): PalettePreview {
        val ex = t.example.firstOrNull().orEmpty()
        val size = Tokens.Type.LABEL.size
        if (LegacyText.strip(ex).isBlank()) {
            return PalettePreview(48) { d, x, y, w, h ->
                d.panel(x, y, x + w, y + h, 6f, 0x80000000.toInt())
                d.text("gap", x + 8f, y + (h - 13f) / 2f, Tokens.Type.SMALL, Tokens.Text.FAINT)
            }
        }
        val w = (LegacyDraw.width(ex, size) + 14).coerceAtMost(220)
        return PalettePreview(w, animated = LegacyText.CHROMA in ex) { d, x, y, pw, h ->
            d.panel(x, y, x + pw, y + h, 6f, 0x80000000.toInt())
            LegacyDraw.draw(d.g, ex, x + 7, y + h / 2, size, Tokens.Text.STRONG, d.scissor, 255, pw - 14)
        }
    }
}
