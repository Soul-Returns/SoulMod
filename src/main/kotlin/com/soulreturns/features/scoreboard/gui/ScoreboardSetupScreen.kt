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
import com.soulreturns.features.scoreboard.OptionValues
import com.soulreturns.features.scoreboard.ScoreboardActivities
import com.soulreturns.features.scoreboard.ScoreboardCatalog
import com.soulreturns.features.scoreboard.ScoreboardDefaults
import com.soulreturns.features.scoreboard.ScoreboardValues
import com.soulreturns.features.scoreboard.importer.ScoreboardImport
import com.soulreturns.features.scoreboard.lines.CustomTextLine
import com.soulreturns.features.scoreboard.lines.EmptyLine
import com.soulreturns.features.scoreboard.lines.FooterLine
import com.soulreturns.features.scoreboard.lines.NewLinesLine
import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PalettePreview
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.Scroll
import com.soulreturns.soulkit.ui.SurfaceBox
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.moved
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.popover
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sortable
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.tooltip
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.min

/**
 * The Scoreboard setup screen (spec `mocks/scoreboard-setup/`, design "Window"; behavior rule://scoreboard "Setup
 * screen"): the Settings glass window with a rail (back to Settings, the feature switch, the setups, "Different setups
 * per activity", Reset) and a page with the line list | the live preview drawn by [ScoreboardHud] | an inspector
 * generated from the selected [LineType]'s options and color parts, or the Look with nothing selected. Everything comes
 * from [ScoreboardCatalog] and `cfg.scoreboard`; every edit applies at once through [ConfigManager.update].
 */
class ScoreboardSetupScreen(private val parent: Screen?) : KitScreen(Component.literal("Scoreboard")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(ScoreboardSetupScreen(parent)) }
        }

        private const val WIDE = 1160
        private const val TALL = 648
        private const val MARGIN = 12
        private const val RAIL_W = 200
        private const val LIST_W = 270
        private const val INSPECTOR_W = 300
        private const val ROW_H = 25
        private const val GAP_ROW_H = 13
        private const val RAIL_FILL = 0x09FFFFFF
        private const val RAIL_EDGE = 0x0FFFFFFF
        private const val TAB_TINT = 0xFFAAB0BB.toInt()
        private const val AWAY = 0xFF7D818A.toInt()
        private const val HANDLE = 0xFF555963.toInt()
        private const val VIOLET_LIGHT = 0xFFC4B5FD.toInt()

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

    /** What "Apply preset" replaced, for Undo: the setup ([tab]) and its entries before. */
    private class Applied(val name: String, val lines: Int, val tab: String?, val previous: List<ScoreboardEntry>)

    // ---------------------------------------------------------------- state

    /** The setup being edited: null = Everywhere, else an activity id. */
    internal val tab = state<String?>(null)

    /** Stored index of the selected entry in the edited setup; -1 = none (the Look). */
    internal val sel = state(-1)

    /** Activities picked through "+ Activity" this session (in the rail before they have a setup). */
    private val sessionTabs = state<Set<String>>(emptySet())

    private val importBanner = state(false)
    private val applied = state<Applied?>(null)
    internal val moreValues = state(false)
    internal val advOpen = state(false)
    private val pickerGroup = state<String?>(null)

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

    private var listScroll: Scroll? = null
    private val rowNodes = HashMap<Int, Node>()

    /** A row added this frame: the list shows it once it is laid out ([revealNode] is its node from the next build). */
    private var revealRow = -1
    private var revealNode: Node? = null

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
        var changed = c !== seenCfg
        seenCfg = c
        if (!c.perActivity && tab.peek() != null) tab.value = null
        val entries = entries(c)
        val s = sel.peek()
        if (s >= 0 && (!editable(c) || s !in entries.indices || ScoreboardCatalog.type(entries[s].type) == null)) sel.value = -1
        val shown = ScoreboardPreview.build(c, entries, tab.peek(), System.currentTimeMillis()).shown
        if (shown != seenShown) {
            seenShown = shown
            changed = true
        }
        if (changed) rev.update { it + 1 }
        revealNode?.let { n ->
            if (n.h > 0) {
                revealNode = null
                listScroll?.reveal(n.y, n.y + n.h)
            }
        }
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = event.key()
        val f = tree.focused
        if (!tree.hasOverlay && f?.takesText != true && f?.capturesKeys != true) {
            if (key == InputConstants.KEY_DELETE && sel.peek() >= 0) {
                removeSelected()
                return true
            }
            if ((key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) && !inInspector(f)) {
                moveSelection(if (key == InputConstants.KEY_DOWN) 1 else -1)
                return true
            }
        }
        return super.keyPressed(event)
    }

    private fun inInspector(n: Node?): Boolean {
        var p = n
        while (p != null) {
            if (p.key == INSPECTOR_KEY) return true
            p = p.parent
        }
        return false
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

    internal fun sb(block: ScoreboardConfig.() -> ScoreboardConfig) = ConfigManager.update { copy(scoreboard = scoreboard.block()) }

    internal fun look(block: ScoreboardLook.() -> ScoreboardLook) = sb { copy(look = look.block()) }

    /** Whether [tab]'s lines can be edited here: Everywhere, or an activity with its own setup. */
    internal fun editable(c: ScoreboardConfig): Boolean = tab.peek().let { it == null || it in c.activities }

    /** The entries the list and the preview show. */
    internal fun entries(c: ScoreboardConfig): List<ScoreboardEntry> = tab.peek()?.let { c.activities[it]?.entries } ?: c.main.entries

    private fun setEntries(t: String?, entries: List<ScoreboardEntry>) {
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
        val t = tab.peek()
        setEntries(t, transform(entries(cfg.scoreboard)))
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
        if (sel.peek() == index) return
        sel.value = index
        moreValues.value = false
        editorField = null
    }

    private fun setTab(id: String?) {
        if (tab.peek() == id) return
        tab.value = id
        applied.value = null
        select(-1)
    }

    /** The activities the rail lists: those with a ready-made layout or a setup, and the ones picked this session. */
    internal fun railActivities(c: ScoreboardConfig): List<String> =
        ScoreboardActivities.all.map { it.id }.filter { id -> ScoreboardActivities.of(id)?.layout != null || id in c.activities || id in sessionTabs.peek() }

    /** Stored indexes of the known entries in list order: Header first, then the movable ones, then the Footer. */
    private fun rows(entries: List<ScoreboardEntry>): List<Int> {
        val known = entries.indices.filter { ScoreboardCatalog.type(entries[it].type) != null }
        val pin = { i: Int -> ScoreboardCatalog.type(entries[i].type)?.pinned ?: LineType.PIN_NONE }
        return known.filter { pin(it) == LineType.PIN_TOP } + known.filter { pin(it) == LineType.PIN_NONE } + known.filter { pin(it) == LineType.PIN_BOTTOM }
    }

    private fun movable(entries: List<ScoreboardEntry>): List<Int> =
        entries.indices.filter { ScoreboardCatalog.type(entries[it].type)?.pinned == LineType.PIN_NONE }

    // ---------------------------------------------------------------- edits

    private fun moveSelection(delta: Int) {
        val c = cfg.scoreboard
        if (!editable(c)) return
        val rows = rows(entries(c))
        if (rows.isEmpty()) return
        val r = rows.indexOf(sel.peek())
        val next = if (r < 0) (if (delta > 0) 0 else rows.size - 1) else (r + delta).coerceIn(0, rows.size - 1)
        select(rows[next])
        reveal(rows[next])
    }

    private fun reveal(index: Int) {
        val n = rowNodes[index] ?: return
        listScroll?.reveal(n.y, n.y + n.h)
    }

    internal fun removeSelected() {
        val idx = sel.peek()
        val type = entries(cfg.scoreboard).getOrNull(idx)?.let { ScoreboardCatalog.type(it.type) } ?: return
        if (type.pinned != LineType.PIN_NONE) return
        select(-1)
        updateEntries { list -> if (idx in list.indices) list.toMutableList().also { it.removeAt(idx) } else list }
    }

    /** Moves movable row [from] to [to] (indexes among the movable rows); pinned and unknown entries keep their slots. */
    private fun reorder(from: Int, to: Int) {
        val entries = entries(cfg.scoreboard)
        val slots = movable(entries)
        if (from !in slots.indices || to !in slots.indices) return
        val order = slots.indices.toList().moved(from, to)
        val out = entries.toMutableList()
        for (i in slots.indices) out[slots[i]] = entries[slots[order[i]]]
        val s = sel.peek()
        val k = slots.indexOf(s)
        setEntries(tab.peek(), out)
        if (k >= 0) sel.value = slots[order.indexOf(k)]
    }

    /** "+ Add line": below the selected row (else before "New lines from Hypixel", else before the Footer); selects it. */
    private fun add(type: LineType) {
        val entries = entries(cfg.scoreboard)
        if (!type.repeatable) {
            val existing = entries.indexOfFirst { it.type == type.id }
            if (existing >= 0) {
                select(existing)
                reveal(existing)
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
        select(at)
        revealRow = at
    }

    private fun applyPreset(p: ScoreboardDefaults.Preset) {
        val t = tab.peek()
        val before = entries(cfg.scoreboard)
        select(-1)
        setEntries(t, p.applyTo(before))
        applied.value = Applied(p.name, p.lineCount, t, before)
    }

    private fun undoPreset() {
        val a = applied.peek() ?: return
        applied.value = null
        select(-1)
        setEntries(a.tab, a.previous)
    }

    private fun togglePerActivity() {
        val c = cfg.scoreboard
        if (c.perActivity) {
            val kept = ScoreboardActivities.all.filter { it.id in c.activities }.map { it.name }
            if (kept.isNotEmpty()) {
                toasts.push("Your ${kept.joinToString(" and ")} setup${if (kept.size > 1) "s are" else " is"} saved for when you turn this back on", durationMs = 6000)
            }
            setTab(null)
        }
        sb { copy(perActivity = !perActivity) }
    }

    private fun confirmReset() {
        tree.confirm(
            "Reset the scoreboard?",
            "Every setup and the Look go back to how Soul ships them. Its position and on/off switch stay.",
            "Reset",
            danger = true,
        ) {
            setTab(null)
            sessionTabs.value = emptySet()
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
        val winW = min(WIDE, tree.width - 2 * MARGIN).coerceAtLeast(640)
        val winH = min(TALL, tree.height - 2 * MARGIN).coerceAtLeast(360)
        stack {
            center {
                surface(SurfaceStyle.WINDOW) {
                    row(align = Align.STRETCH) {
                        rail()
                        column {
                            scope { header() }
                            scope { banners() }
                            row(gap = 12, align = Align.STRETCH) {
                                scope { list() }.fixedWidth(LIST_W)
                                add(PreviewNode(previewHost)).grow()
                                scope { with(SetupInspector(this@ScoreboardSetupScreen)) { inspector() } }.fixedWidth(INSPECTOR_W).key(INSPECTOR_KEY)
                            }.grow().pad(0, 12, 0, 0)
                            scope { keys() }
                        }.pad(22, 18, 22, 12).grow()
                    }.grow()
                }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    private val previewHost =
        object : PreviewNode.Host {
            override val result: ScoreboardPreview.Result
                get() {
                    val c = cfg.scoreboard
                    return ScoreboardPreview.build(c, entries(c), tab.peek(), System.currentTimeMillis())
                }
            override val look: ScoreboardLook get() = cfg.scoreboard.look
            override val placeIcon: KitIcon get() = activityIcon(tab.peek())
            override val selected: Int get() = sel.peek()
            override val clickable: Boolean get() = cfg.scoreboard.let { editable(it) && !it.look.hypixelLinesOnly }
            override val hint: String
                get() = if (editable(cfg.scoreboard)) "Click a line to edit it" else "Customize for ${activityName(tab.peek())} to edit its lines"

            override fun pick(entry: Int) {
                select(if (sel.peek() == entry) -1 else entry)
                reveal(entry)
            }
        }

    private fun activityName(id: String?): String = if (id == null) "Everywhere" else ScoreboardActivities.of(id)?.name ?: id

    // ---------------------------------------------------------------- rail

    private fun KitBuilder.rail() {
        stack {
            add(RailBackground())
            scope {
                rev.value
                val c = cfg.scoreboard
                val current = tab.value
                val session = sessionTabs.value
                column(gap = 2) {
                    button("Settings", icon("left"), ButtonVariant.GHOST) { backToSettings() }.label("Back to Settings").alignSelf(Align.START)
                    gap(h = 10)
                    row(gap = 9) {
                        box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.18f)) { icon(icon("list"), 15, Tokens.Accent.LIGHT) }.sized(30, 30).pad(7)
                        column(gap = 1) {
                            text("Scoreboard", Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                            text("Replaces Hypixel's sidebar", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                        }.grow().shrinks()
                        toggle(c.enabled, "Scoreboard") { v -> sb { copy(enabled = v) } }
                    }.pad(4, 0, 4, 0)
                    gap(h = 6)
                    railGroup("Setups")
                    railItem("Everywhere", activityIcon(null), selected = current == null) { setTab(null) }
                    if (!c.perActivity) {
                        text("One setup for every island.", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).pad(8, 4, 8, 0)
                    } else {
                        val acts = railActivities(c)
                        for (id in acts) {
                            val own = id in c.activities
                            railItem(activityName(id), activityIcon(id), selected = current == id, trailing = {
                                if (own) dot(Tokens.Tint.GREEN, pulse = false).tooltip("Own setup") else text("uses Everywhere", Tokens.Type.SMALL, Tokens.Text.FAINT)
                            }) { setTab(id) }.key("act:$id")
                        }
                        val rest = ScoreboardActivities.all.filter { it.id !in acts }
                        if (rest.isNotEmpty()) {
                            val add = railItem("Activity", icon("plus")) {}.key("addAct")
                            add.onClick = {
                                tree.openMenu(add, "addAct") {
                                    for (a in rest) {
                                        item(a.name, activityIcon(a.id)) {
                                            sessionTabs.value = session + a.id
                                            setTab(a.id)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    spacer()
                    box(Tokens.Radius.CONTROL, 0x08FFFFFF, gap = 8) {
                        column(gap = 2) {
                            text("Different setups per activity", Tokens.Type.LABEL, Tokens.Text.PRIMARY, wrap = true)
                            text("Dungeons, Kuudra and more get their own lines", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
                        }.grow().shrinks()
                        toggle(c.perActivity, "Different setups per activity") { togglePerActivity() }
                    }.pad(8)
                    gap(h = 4)
                    button("Reset to default", variant = ButtonVariant.GHOST) { confirmReset() }.alignSelf(Align.START)
                }.grow()
            }.pad(10, 14, 10, 10).grow()
        }.fixedWidth(RAIL_W)
    }

    /** The rail's own slice of the window: a lighter fill and a hairline at its right edge. */
    private class RailBackground : Node() {
        override fun drawSelf(d: KitDraw) {
            var p = parent
            while (p != null && p !is SurfaceBox) p = p.parent
            val win = p ?: return
            SoulPanel.slice(d.g, win.x, win.y, win.x + win.w, win.y + win.h, Tokens.Radius.WINDOW, x, y, x + w, y + h, d.color(RAIL_FILL), d.scissor)
            d.panel(x + w - 1, y, x + w, y + h, 0f, RAIL_EDGE)
        }
    }

    // ---------------------------------------------------------------- page

    private fun KitBuilder.header() {
        rev.value
        val c = cfg.scoreboard
        val t = tab.value
        val ed = editable(c)
        val title = activityName(t)
        val sub =
            if (t == null) {
                if (c.perActivity) "Every island, and every activity without its own setup" else "One setup for every island"
            } else {
                val a = ScoreboardActivities.of(t)
                val place = a?.previewPlace ?: title
                if (a?.layout != null) "In $place and every other $title run" else "Whenever you are in $place"
            }
        row(gap = 10) {
            column(gap = 2) {
                text(title, Tokens.Type.PAGE_TITLE, Tokens.Text.STRONG).shrinks()
                text(sub, Tokens.Type.DETAIL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            button("Apply preset", icon("spark")) {}.popover(Placement.BELOW_END, PRESETS_KEY) { presetPanel() }.key(PRESETS_KEY).enabled(ed)
            button("Add line", icon("plus"), ButtonVariant.ACCENT) { openAddLine() }.enabled(ed)
            button("Done") { onClose() }
        }
    }

    private fun KitBuilder.presetPanel() {
        val c = cfg.scoreboard
        val t = tab.peek()
        val now = System.currentTimeMillis()
        column(gap = 10) {
            row(gap = 8) {
                icon(icon("spark"), 14, VIOLET_LIGHT)
                text("Apply a preset", Tokens.Type.TITLE, Tokens.Text.STRONG)
                text("Replaces the lines of ${activityName(t)} · Undo right after", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
            }
            grid(Track.repeat(2), gap = 10) {
                for (p in ScoreboardDefaults.presets) {
                    val sample = ScoreboardPreview.sample(c, p.ids.map { ScoreboardEntry(it) }, t, now).map { if (it.gap) "" else it.text }
                    box(
                        10f, 0x40000000, 0x12FFFFFF, hoverFill = alpha(Tokens.Accent.BASE, 0.12f), hoverRing = alpha(Tokens.Accent.BASE, 0.5f),
                        horizontal = false, gap = 6,
                    ) {
                        add(PresetMini(sample)).fixedHeight(86)
                        row(gap = 6) {
                            text(p.name, Tokens.Type.TOOL_TITLE, Tokens.Text.STRONG)
                            text("${p.lineCount} lines", Tokens.Type.SMALL, Tokens.Text.DIM)
                        }.pad(2, 0, 2, 0)
                    }.pad(8).label("Preset ${p.name}, ${p.lineCount} lines").onClick {
                        tree.close(PRESETS_KEY)
                        applyPreset(p)
                    }
                }
            }
        }.fixedWidth(496)
    }

    private fun KitBuilder.banners() {
        rev.value
        val c = cfg.scoreboard
        val t = tab.value
        val appear = Enter(dy = -6f, durationMs = Tokens.Motion.FADE)
        applied.value?.let { a ->
            gap(h = 10).key("gap-preset")
            box(10f, alpha(Tokens.Accent.BASE, 0.1f), alpha(Tokens.Accent.BASE, 0.35f), gap = 10) {
                icon(icon("spark"), 14, Tokens.Accent.LIGHT)
                rich(listOf(Run("Applied "), Run(a.name, Tokens.Text.STRONG, bold = true), Run(" · ${a.lines} lines. Change anything below.")), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = false).grow().shrinks()
                button("Undo") { undoPreset() }
                button("OK") { applied.value = null }
            }.fixedHeight(36).pad(12, 0, 6, 0).key("ban-preset").enter(appear)
        }
        if (importBanner.value) {
            gap(h = 10).key("gap-import")
            banner(
                "Custom Scoreboard setup found",
                "Copy its lines, order, events, labels and background? Later: Look › Advanced › Import.",
                icon("download"),
            ) {
                button("Import it", variant = ButtonVariant.ACCENT) { runImport() }
                button("Not now") {
                    importBanner.value = false
                    ScoreboardImport.markOffered()
                }
            }.key("ban-import").enter(appear)
        }
        if (c.perActivity) {
            gap(h = 10).key("gap-scope")
            val name = activityName(t)
            if (t == null) {
                box(10f, 0x08FFFFFF, 0x0FFFFFFF, gap = 10) {
                    icon(activityIcon(null), 14, Tokens.Accent.LABEL)
                    rich(listOf(Run("Editing "), Run("Everywhere", Tokens.Text.STRONG, bold = true), Run(" · every island, and every activity without its own setup")), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = false).grow().shrinks()
                }.fixedHeight(36).pad(12, 0, 6, 0).key("ban-scope").enter(appear)
            } else if (t in c.activities) {
                box(10f, alpha(Tokens.Accent.BASE, 0.1f), alpha(Tokens.Accent.BASE, 0.35f), gap = 10) {
                    icon(activityIcon(t), 14, Tokens.Accent.LABEL)
                    rich(listOf(Run("Editing "), Run(name, Tokens.Text.STRONG, bold = true), Run(" only · Everywhere stays as it is")), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = false).grow().shrinks()
                    button("Same as Everywhere") {
                        tree.confirm("Use Everywhere for $name?", "Its own lines are removed and $name shows your Everywhere setup again.", "Use Everywhere") {
                            select(-1)
                            applied.value = null
                            sb { copy(activities = activities - t) }
                        }
                    }
                }.fixedHeight(36).pad(12, 0, 6, 0).key("ban-scope").enter(appear)
            } else {
                val place = ScoreboardActivities.of(t)?.previewPlace ?: name
                box(10f, alpha(Tokens.Accent.BASE, 0.1f), alpha(Tokens.Accent.BASE, 0.35f), gap = 10) {
                    icon(activityIcon(t), 14, Tokens.Accent.LABEL)
                    rich(listOf(Run(name, Tokens.Text.STRONG, bold = true), Run(" uses your Everywhere setup. The preview shows it in $place.")), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = false).grow().shrinks()
                    button("Customize for $name", variant = ButtonVariant.ACCENT) {
                        sb { copy(activities = activities + (t to ScoreboardActivities.startingSetup(this, t))) }
                    }
                }.fixedHeight(36).pad(12, 0, 6, 0).key("ban-scope").enter(appear)
            }
        }
    }

    // ---------------------------------------------------------------- list

    private fun KitBuilder.list() {
        rev.value
        val c = cfg.scoreboard
        tab.value
        val selected = sel.value
        val entries = entries(c)
        val ed = editable(c)
        val r = ScoreboardPreview.build(c, entries, tab.peek(), System.currentTimeMillis())
        val rows = rows(entries)
        val movable = movable(entries)
        rowNodes.clear()
        val scroll = scroll {
            column(gap = 1) {
                for (i in rows) if (ScoreboardCatalog.type(entries[i].type)?.pinned == LineType.PIN_TOP) lineRow(entries, i, selected, r, ed)
                sortable({ from, to -> reorder(from, to) }) {
                    column(gap = 1) { for (i in movable) lineRow(entries, i, selected, r, ed) }
                }
                for (i in rows) if (ScoreboardCatalog.type(entries[i].type)?.pinned == LineType.PIN_BOTTOM) lineRow(entries, i, selected, r, ed)
            }.pad(0, 0, 6, 6)
        }.grow().key("list:${tab.peek()}")
        listScroll = scroll
    }

    private fun KitBuilder.lineRow(entries: List<ScoreboardEntry>, idx: Int, selected: Int, r: ScoreboardPreview.Result, ed: Boolean) {
        val e = entries[idx]
        val type = ScoreboardCatalog.type(e.type) ?: return
        val pinned = type.pinned != LineType.PIN_NONE
        val sep = type === EmptyLine
        val isSel = ed && idx == selected
        val lines = r.shown[idx]
        val here = pinned || sep || idx in r.here
        val dim = e.hidden || !ed
        val nameColor = if (isSel) Tokens.Text.STRONG else if (dim) Tokens.Text.FAINT else if (!here) AWAY else Tokens.Text.BODY
        val row = box(
            Tokens.Radius.ROW,
            if (isSel) alpha(Tokens.Accent.BASE, 0.18f) else 0,
            if (isSel) alpha(Tokens.Accent.BASE, 0.5f) else 0,
            hoverFill = if (ed) Tokens.Surface.ROW_HOVER else 0,
            gap = 7,
        ) {
            add(GripNode(if (isSel) Tokens.Text.SECONDARY else HANDLE, if (pinned) icon("pin") else null))
            if (sep) {
                add(Divider())
            } else {
                if (type === CustomTextLine) {
                    val text = litPlaceholders(OptionValues(e.options, type.options).string(CustomTextLine.TEXT))
                    add(LegacyTextNode(text, Tokens.Type.LABEL, nameColor, shadow = false))
                } else {
                    text(type.name, Tokens.Type.LABEL, nameColor)
                }
                type.tag?.let { tagChip(it) }
                val value = if (e.hidden) "hidden" else if (lines == null) (if (pinned) "" else "not here") else if (type === CustomTextLine || pinned) "" else ScoreboardPreview.rowValue(lines)
                add(EndText(value, Tokens.Type.SMALL, if (lines == null || e.hidden) Tokens.Text.FAINT else 0xFF666A73.toInt())).grow()
                if (!pinned) {
                    iconButton(icon(if (e.hidden) "eyeoff" else "eye"), if (e.hidden) "Show" else "Hide") {
                        updateEntry(idx) { it.copy(hidden = !it.hidden) }
                    }.sized(20, 20).enabled(ed)
                }
            }
        }.fixedHeight(if (sep) GAP_ROW_H else ROW_H).pad(6, 0, 3, 0).key("e$idx").label(if (sep) "Empty line" else type.name)
        if (ed) row.onClick = { select(if (sel.peek() == idx) -1 else idx) }
        rowNodes[idx] = row
        if (idx == revealRow) {
            revealRow = -1
            revealNode = row
        }
    }

    private fun KitBuilder.keys() {
        rev.value
        val c = cfg.scoreboard
        tab.value
        val n = entries(c).count { ScoreboardCatalog.type(it.type)?.let { t -> t.pinned == LineType.PIN_NONE && t !== EmptyLine } == true }
        row(gap = 5) {
            kbd("Up")
            kbd("Down")
            text("select", Tokens.Type.SMALL, Tokens.Text.FAINT)
            gap(w = 4)
            kbd("Del")
            text("remove", Tokens.Type.SMALL, Tokens.Text.FAINT)
            gap(w = 4)
            kbd("Esc")
            text("close · drag a line to reorder · $n lines", Tokens.Type.SMALL, Tokens.Text.FAINT).shrinks()
        }.pad(0, 8, 0, 0)
    }

    // ---------------------------------------------------------------- add line

    private fun openAddLine() {
        if (!editable(cfg.scoreboard)) return
        pickerGroup.value = null
        val groups = ScoreboardCatalog.groups
        val all = ScoreboardCatalog.lines.filter { it.inPicker }.sortedBy { groups.indexOf(it.group).let { i -> if (i < 0) groups.size else i } }
        val under = entries(cfg.scoreboard).getOrNull(sel.peek())?.let { ScoreboardCatalog.type(it.type)?.name } ?: "the last line"
        tree.openPalette(
            placeholder = "Search ${all.size} lines…",
            width = 640,
            listHeight = 420,
            header = {
                flow(gap = 4) {
                    val g = pickerGroup.value
                    choiceChip("All", g == null) { pickerGroup.value = null }
                    for (name in groups) choiceChip(name, g == name) { pickerGroup.value = if (pickerGroup.peek() == name) null else name }
                }
            },
            footer = {
                rich(listOf(Run("Adds under "), Run(under, Tokens.Text.STRONG, bold = true)), Tokens.Type.SMALL, Tokens.Text.DIM, wrap = false).shrinks()
                kbd("Enter")
                text("add", Tokens.Type.SMALL, Tokens.Text.DIM)
                kbd("Esc")
                text("close", Tokens.Type.SMALL, Tokens.Text.DIM)
            },
        ) { _ ->
            val g = pickerGroup.value
            val present = entries(cfg.scoreboard).map { it.type }.toSet()
            all.filter { g == null || it.group == g }.map { t ->
                PaletteItem(
                    t.name, t.group,
                    keywords = t.description,
                    tag = t.tag?.uppercase(),
                    tagTint = if (t.tag == "tab list") TAB_TINT else 0,
                    detail = t.description,
                    note = if (!t.repeatable && t.id in present) "✓ in your setup" else null,
                    noteTint = Tokens.State.OK,
                    preview = example(t),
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

    private fun KitBuilder.tagChip(tag: String) {
        if (tag == "tab list") chip(tag, TAB_TINT) else chip(tag, Tokens.Accent.BASE, textColor = Tokens.Accent.LIGHT)
    }
}

/** The overlay key of the preset popover and the key of its button (the popover follows it). */
private const val PRESETS_KEY = "presets"

/** The inspector column's key: arrow keys inside it stay with its controls. */
private const val INSPECTOR_KEY = "inspector"
