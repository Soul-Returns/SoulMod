package com.soulreturns.features.scoreboard.gui

import com.soulreturns.config.ScoreboardConfig
import com.soulreturns.config.ScoreboardEntry
import com.soulreturns.config.ScoreboardLook
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.CHROMA_NOTE
import com.soulreturns.features.scoreboard.ColorPart
import com.soulreturns.features.scoreboard.LegacyText
import com.soulreturns.features.scoreboard.LineChips
import com.soulreturns.features.scoreboard.LineChoice
import com.soulreturns.features.scoreboard.LineColors
import com.soulreturns.features.scoreboard.LineNumber
import com.soulreturns.features.scoreboard.LineOption
import com.soulreturns.features.scoreboard.LineOptions
import com.soulreturns.features.scoreboard.LineSwitch
import com.soulreturns.features.scoreboard.LineText
import com.soulreturns.features.scoreboard.LineType
import com.soulreturns.features.scoreboard.OptionValues
import com.soulreturns.features.scoreboard.ScoreboardActivities
import com.soulreturns.features.scoreboard.ScoreboardCatalog
import com.soulreturns.features.scoreboard.ScoreboardValues
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen.Companion.MC_COLORS
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen.Companion.alpha
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen.Companion.litPlaceholders
import com.soulreturns.features.scoreboard.lines.EmptyLine
import com.soulreturns.features.scoreboard.lines.NewLinesLine
import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Box
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.colorPanel
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.link
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.moved
import com.soulreturns.soulkit.ui.numberField
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.popover
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.sortable
import com.soulreturns.soulkit.ui.tabs
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale
import kotlin.math.roundToInt

/** Edit the selected line from its [LineType] schema, or change the shared Look. */
internal class SetupInspector(private val s: ScoreboardSetupScreen) {
    private companion object {
        val ALIGNS = listOf("left", "center", "right")
        val ALIGN_LABELS = listOf("Left", "Center", "Right")
        val NUMBER_LABELS = listOf("1,193,004,241", "1.19B")
        val CHROMA_TARGETS = listOf("header" to "Header", "labels" to "Labels", "values" to "Values", "footer" to "Footer", "border" to "Border")
        val NUMBER_STYLES = listOf("tcn" to "Purse: 1,234", "ctn" to "Purse: 1,234 (all colored)", "cnt" to "1,234 Purse", "cnrt" to "1,234 Purse (white label)")
        val EDITOR = TypeStyle(13f, 400, 0f, false, 17f)
        val VALUE_CHIP = TypeStyle(10.5f, 600, 0f, false, 13f)
        const val LEGACY = "0123456789abcdef"
        const val HANDLE = 0xFF555963.toInt()
        const val SEG_TRAILING = 150
        const val SEG_WIDE = 240
    }

    fun KitBuilder.inspector() {
        s.rev.value
        val c = cfg.scoreboard
        if (!s.editable(c)) return

        val setup = s.tab.value
        val selected = s.sel.value
        val e = s.entries(c).getOrNull(selected)
        val type = e?.let { ScoreboardCatalog.type(it.type) }
        val look = s.lookOpen.value || type == null
        s.editorField = null

        tabs(listOf(StripItem("Edit", enabled = type != null), StripItem("Look")), if (look) 1 else 0, "Scoreboard views") {
            s.lookOpen.value = it == 1
        }.key("views")
        gap(h = 6)
        scroll {
            column {
                if (!look && e != null && type != null) lineInspector(c, selected, e, type) else lookInspector(c)
            }.pad(4, 4, 10, 4)
        }.grow().key("${if (look) "look" else "edit"}:$setup:$selected:${type?.id}")
    }

    // ---------------------------------------------------------------- rows

    /** An option row: [label] and its [hint] at the left, the [control] (and a reset while [modified]) at the right. */
    private fun KitBuilder.opt(label: String, hint: String?, modified: Boolean = false, reset: (() -> Unit)? = null, control: KitBuilder.() -> Unit) {
        listRow(label, hint?.takeIf { it.isNotEmpty() }, wrap = true, trailing = {
            row(gap = 6) {
                if (modified && reset != null) iconButton(icon("restart"), "Reset to default", onClick = reset).sized(22, 22)
                control()
            }
        }).label(label)
    }

    /** An option whose control takes the column's width, under its label. */
    private fun KitBuilder.wide(label: String, hint: String?, modified: Boolean = false, reset: (() -> Unit)? = null, control: KitBuilder.() -> Unit) {
        column(gap = 2) {
            listRow(label, hint?.takeIf { it.isNotEmpty() }, wrap = true, trailing = if (modified && reset != null) ({
                iconButton(icon("restart"), "Reset to default", onClick = reset).sized(22, 22)
            }) else null).label(label)
            column(gap = 4) { control() }.pad(8, 0, 8, 6)
        }
    }

    /** Short choices as segmented buttons (beside the label, else under it), long ones as a dropdown. */
    private fun KitBuilder.choice(label: String, hint: String?, labels: List<String>, current: Int, modified: Boolean, reset: (() -> Unit)?, pick: (Int) -> Unit) {
        val w = labels.sumOf { KitText.width(it, Tokens.Type.LABEL).toDouble() + 20 } + 2 * (labels.size - 1)
        if (w <= SEG_TRAILING) {
            opt(label, hint, modified, reset) { segmented(labels, current, label, pick) }
        } else if (w <= SEG_WIDE) {
            wide(label, hint, modified, reset) { segmented(labels, current, label, pick).alignSelf(Align.START) }
        } else {
            opt(label, hint, modified, reset) {
                dropdown(labels.getOrElse(current) { labels.first() }, labels, label) { v -> labels.indexOf(v).takeIf { it >= 0 }?.let(pick) }
            }
        }
    }

    private fun KitBuilder.switch(label: String, hint: String?, on: Boolean, default: Boolean, set: (Boolean) -> Unit) =
        opt(label, hint, on != default, { set(default) }) { toggle(on, label) { set(it) } }

    private fun KitBuilder.number(label: String, hint: String?, value: Int, default: Int, min: Int, max: Int, unit: String?, set: (Int) -> Unit) =
        opt(label, hint, value != default, { set(default) }) {
            numberField(value.toDouble(), min.toDouble(), max.toDouble(), 1.0) { v -> set(v.roundToInt().coerceIn(min, max)) }.fixedWidth(84).label(label)
            if (unit != null) text(unit, Tokens.Type.SMALL, Tokens.Text.DIM)
        }

    private fun KitBuilder.note(text: String) {
        text(text, Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).pad(8, 6, 8, 6)
    }

    private fun KitBuilder.section(title: String) {
        caption(title, Tokens.Accent.LABEL).pad(0, 7, 0, 3)
    }

    private fun KitBuilder.stripBand(
        title: String, labels: List<String>, current: Int, modified: Boolean, reset: () -> Unit,
        hint: String? = null, pick: (Int) -> Unit,
    ) {
        row(gap = 6) {
            caption(title, Tokens.Accent.LABEL)
            if (hint != null) text(hint, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
            spacer()
            if (modified) iconButton(icon("restart"), "Reset $title to default", onClick = reset).sized(22, 22)
        }.pad(0, 7, 0, 3)
        segmented(labels, current, title, pick)
    }

    // ---------------------------------------------------------------- the selected line

    private fun KitBuilder.lineInspector(c: ScoreboardConfig, idx: Int, e: ScoreboardEntry, type: LineType) {
        val pinned = type.pinned != LineType.PIN_NONE
        row(gap = 6) {
            text(type.name, Tokens.Type.TITLE, Tokens.Text.STRONG, wrap = true).grow().shrinks()
                .tooltip(if (type.tag == null) type.description else "${type.description} · ${type.tag}")
            if (pinned) chip("Pinned", Tokens.Text.SECONDARY)
        }.pad(0, 0, 0, 3)
        when {
            type === EmptyLine -> note("Two gaps in a row fold into one; gaps at the top or bottom are dropped.")
            type === NewLinesLine -> note(type.description)
            type.where != null -> note("Where: ${type.where}")
        }
        val values = OptionValues(e.options, type.options)
        val visible = type.options.filter { it.visible(values) }
        if (pinned) visible.firstOrNull()?.let { option(idx, e, it, values) }
        val hasColors = colorRows(c, idx, e, type, values)
        val start = if (pinned) 1 else 0
        if (!pinned && hasColors && visible.isNotEmpty()) section("Options")
        for (i in start until visible.size) option(idx, e, visible[i], values)
        if (!pinned) {
            if (type !== EmptyLine && !hasColors && visible.isEmpty()) note("No options; it shows what Hypixel shows.")
            gap(h = 7)
            separator()
            row(gap = 8) {
                button(if (e.hidden) "Show" else "Hide", icon(if (e.hidden) "eye" else "eyeoff")) { s.updateEntry(idx) { it.copy(hidden = !it.hidden) } }
                button("Remove line", icon("trash")) { s.removeSelected() }
            }.pad(0, 7, 0, 4)
        }
    }

    /** The type's visible color swatches; returns whether any showed. */
    private fun KitBuilder.colorRows(c: ScoreboardConfig, idx: Int, e: ScoreboardEntry, type: LineType, values: OptionValues): Boolean {
        val colors = type.colors
        val heading = colors is LineColors.HeadingLabels
        val parts = colors.parts.filter { (heading && it.key == "v") || it.visible(values) }
        if (parts.isEmpty()) return false
        section("Colors")
        for (p in parts) {
            if (heading && p.key == "v") {
                val one = values.bool(LineColors.ONE_VALUE_KEY)
                opt("One color for all values", "Off: each value keeps Hypixel's color", LineColors.ONE_VALUE_KEY in e.options, { s.resetOption(idx, LineColors.ONE_VALUE_KEY) }) {
                    toggle(one, "One color for all values") { v -> s.setOption(idx, LineColors.ONE_VALUE_KEY, JsonPrimitive(v)) }
                }
                if (!one) continue
            }
            colorRow(c, idx, e, p)
        }
        return true
    }

    private fun KitBuilder.colorRow(c: ScoreboardConfig, idx: Int, e: ScoreboardEntry, p: ColorPart) {
        if (p.chromaTarget != null && p.chromaTarget in c.look.chromaOn) {
            opt(p.label, p.hint) {
                chromaSwatch()
                text("Chroma · set in Look", Tokens.Type.SMALL, Tokens.Text.DIM)
            }
            return
        }
        val value = e.colors[p.key]
        val shown = value ?: ChromaColor(p.default?.let { 0xFF000000.toInt() or it } ?: 0x00FFFFFF)
        opt(p.label, p.hint, value != null, { s.setColor(idx, p.key, null) }) {
            colorButton(shown, alpha = false, chroma = true, note = CHROMA_NOTE, presets = MC_COLORS, placeholder = if (value == null) p.noneLabel else null) { v ->
                s.setColor(idx, p.key, v)
            }.limits(minW = 120).label(p.label)
        }
    }

    private fun KitBuilder.chromaSwatch() {
        custom(18, 18, Redraw.EVERY_FRAME) { d, n ->
            d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 5f, ChromaColor(0xFFFFFFFF.toInt(), chroma = true).effective(), 0x29FFFFFF)
        }
    }

    private fun KitBuilder.option(idx: Int, e: ScoreboardEntry, opt: LineOption, values: OptionValues) {
        val modified = opt.key in e.options && e.options[opt.key] != opt.defaultJson
        val reset = { s.resetOption(idx, opt.key) }
        if (opt is LineSwitch) {
            opt(opt.label, opt.hint, modified, reset) { toggle(values.bool(opt.key), opt.label) { v -> s.setOption(idx, opt.key, JsonPrimitive(v)) } }
        } else if (opt is LineChoice) {
            val labels = opt.choices.map { it.label }
            val value = values.string(opt.key)
            val current = opt.choices.indexOfFirst { it.value == value }.coerceAtLeast(0)
            val pick = { i: Int -> s.setOption(idx, opt.key, JsonPrimitive(opt.choices[i].value)) }
            if (opt.key == LineOptions.ALIGN) {
                val inherits = value.isEmpty()
                val alignment = if (inherits) -1 else current
                stripBand(opt.label, labels, alignment, modified, reset, hint = if (inherits) "Uses Look" else null, pick = pick)
            } else if (opt.segmented) {
                choice(opt.label, opt.hint, labels, current, modified, reset, pick)
            } else {
                opt(opt.label, opt.hint, modified, reset) {
                    dropdown(labels[current], labels, opt.label) { v -> labels.indexOf(v).takeIf { it >= 0 }?.let(pick) }.limits(minW = 120)
                }
            }
        } else if (opt is LineText) {
            if (opt.rich) {
                section(opt.label)
                editor(idx, opt, values)
            } else {
                opt(opt.label, opt.hint, modified, reset) {
                    textField(values.string(opt.key)) { v -> s.setOption(idx, opt.key, JsonPrimitive(v)) }.fixedWidth(opt.width.coerceAtMost(140)).label(opt.label)
                }
            }
        } else if (opt is LineNumber) {
            number(opt.label, opt.hint, values.int(opt.key), opt.default, opt.min, opt.max, opt.unit) { v -> s.setOption(idx, opt.key, JsonPrimitive(v)) }
        } else if (opt is LineChips) {
            if (opt.ordered) orderedList(idx, opt, values) else chipTray(idx, opt, values)
        }
    }

    /** A [LineChips] set: chips that toggle (the "Money on one line" stats); stored in [LineChips.choices] order. */
    private fun KitBuilder.chipTray(idx: Int, opt: LineChips, values: OptionValues) {
        section(opt.label)
        val on = values.list(opt.key).toSet()
        flow(gap = 4, rowGap = 4) {
            for (ch in opt.choices) {
                choiceChip(ch.label, ch.value in on) { v ->
                    val next = if (v) on + ch.value else on - ch.value
                    s.setOption(idx, opt.key, JsonArray(opt.choices.filter { it.value in next }.map { JsonPrimitive(it.value) }))
                }
            }
        }.pad(8, 2, 8, 4)
        opt.hint?.let { note(it) }
    }

    /** An ordered [LineChips] list (the events line): every choice with a switch, on ones first in priority order; drag to reorder. */
    private fun KitBuilder.orderedList(idx: Int, opt: LineChips, values: OptionValues) {
        section("${opt.label} · drag to reorder")
        val enabled = values.list(opt.key).filter { v -> opt.choices.any { it.value == v } }.distinct()
        val order = enabled + opt.choices.map { it.value }.filter { it !in enabled }
        val store = { list: List<String> -> s.setOption(idx, opt.key, JsonArray(list.map { JsonPrimitive(it) })) }
        sortable({ from, to -> store(order.moved(from, to).filter { it in enabled }) }) {
            column(gap = 2) {
                for (v in order) {
                    val label = opt.choices.first { it.value == v }.label
                    val isOn = v in enabled
                    val flip = { store(if (isOn) enabled - v else enabled + v) }
                    box(Tokens.Radius.ROW, 0x08FFFFFF, hoverFill = 0x12FFFFFF, gap = 8) {
                        add(GripNode(HANDLE))
                        text(label, Tokens.Type.LABEL, if (isOn) Tokens.Text.BODY else Tokens.Text.DIM).grow().shrinks()
                        toggle(isOn, label) { flip() }
                    }.fixedHeight(26).pad(4, 0, 8, 0).key("o:$v").label(label).onClick { flip() }
                }
            }
        }
        opt.hint?.let { note(it) }
    }

    // ---------------------------------------------------------------- rich text editor

    /** The text editor: the line as it looks, the raw field, Color… / Chroma / B / I / ↺ at the caret, and values. */
    private fun KitBuilder.editor(idx: Int, opt: LineText, values: OptionValues) {
        val raw = values.string(opt.key)
        box(10f, 0x4D000000, alpha(Tokens.Accent.BASE, 0.45f), horizontal = false, gap = 6) {
            add(LegacyTextNode(litPlaceholders(raw).ifEmpty { " " }, EDITOR, Tokens.Text.STRONG)).pad(4, 2, 4, 2).alignSelf(Align.STRETCH)
            val field = textField(raw) { v -> s.setOption(idx, opt.key, JsonPrimitive(v)) }.label(opt.label).alignSelf(Align.STRETCH)
            s.editorField = field
            row(gap = 4) {
                val color = tool("Pick a color for what follows") {
                    custom(10, 10, Redraw.ON_CHANGE) { d, n -> d.panel(n.x, n.y, n.x + n.w, n.y + n.h, -1f, 0xFFFFAA00.toInt()) }
                    text("Color…", Tokens.Type.SMALL, Tokens.Text.BODY)
                }.key("tool-color")
                color.onClick {
                    s.textPickAt = -1
                    s.textPickLen = 0
                    s.tree.popover(color, "textcolor", Placement.BELOW) {
                        scroll { column(gap = 8) { textColorPanel() }.pad(4, 4, 10, 4) }.grow()
                    }
                }
                tool("Chroma for what follows") { add(LegacyTextNode("§zChroma", Tokens.Type.SMALL, shadow = false)) }.onClick { s.editorField?.insert(LegacyText.CHROMA) }
                tool("Bold") { text("B", Tokens.Type.TOOL_TITLE, Tokens.Text.STRONG) }.onClick { s.editorField?.insert("§l") }
                tool("Italic") { text("I", Tokens.Type.SMALL, Tokens.Text.BODY) }.onClick { s.editorField?.insert("§o") }
                tool("Back to plain text") { text("↺", Tokens.Type.SMALL, Tokens.Text.BODY) }.onClick { s.editorField?.insert("§r") }
                text("at the cursor", Tokens.Type.SMALL, Tokens.Text.SECONDARY).shrinks()
            }
            if (opt.values) valueChips()
        }.pad(8).alignSelf(Align.STRETCH)
        gap(h = 6)
    }

    private fun KitBuilder.tool(tip: String, content: KitBuilder.() -> Unit): Box =
        box(6f, 0x0FFFFFFF, hoverFill = 0x1FFFFFFF, gap = 5) { content() }.fixedHeight(22).pad(7, 0, 7, 0).tooltip(tip).label(tip)

    /** The "Color…" popover: a picked color goes in at the caret; picking again replaces that code. */
    private fun KitBuilder.textColorPanel() {
        colorPanel(s.textPick.value, alpha = false, chroma = true, presets = MC_COLORS) { v ->
            s.textPick.value = v
            val f = s.editorField ?: return@colorPanel
            val code = codeFor(v)
            if (s.textPickAt >= 0) {
                f.replace(s.textPickAt, s.textPickAt + s.textPickLen, code)
            } else {
                s.textPickAt = f.insert(code)
            }
            s.textPickLen = code.length
        }
        text("Applies until the next color", Tokens.Type.SMALL, Tokens.Text.DIM)
    }

    /** `§6` for a Minecraft color, `§#rrggbb` for any other, `§z` for chroma. */
    private fun codeFor(c: ChromaColor): String {
        if (c.chroma) return LegacyText.CHROMA
        val rgb = c.argb and 0xFFFFFF
        val i = MC_COLORS.indexOf(rgb)
        return if (i >= 0) "§" + LEGACY[i] else LegacyText.rgbCode(rgb)
    }

    /** "Insert value": the quick six, "More values…" with every value by group. */
    private fun KitBuilder.valueChips() {
        flow(gap = 4, rowGap = 4) {
            text("Insert value", Tokens.Type.SMALL, Tokens.Text.DIM)
            for (key in ScoreboardValues.quick) valueChip(key)
            link(if (s.moreValues.value) "Fewer" else "More values…", Tokens.Type.SMALL) { s.moreValues.update { !it } }
        }
        if (s.moreValues.value) {
            box(8f, 0x0AFFFFFF, horizontal = false, gap = 6) {
                for (group in ScoreboardValues.groups) {
                    val list = ScoreboardValues.all().filter { it.group == group }
                    if (list.isEmpty()) continue
                    row(gap = 6, align = Align.START) {
                        text(group, Tokens.Type.SMALL, Tokens.Text.SECONDARY).fixedWidth(52)
                        flow(gap = 4, rowGap = 4) { for (v in list) valueChip(v.key) }.grow().shrinks()
                    }
                }
            }.pad(8).alignSelf(Align.STRETCH)
        }
    }

    private fun KitBuilder.valueChip(key: String) {
        val v = ScoreboardValues.get(key) ?: return
        box(Tokens.Radius.PILL, alpha(Tokens.Accent.BASE, 0.25f), hoverFill = alpha(Tokens.Accent.BASE, 0.4f)) {
            text(key, VALUE_CHIP, 0xFFCFE0FF.toInt())
        }.fixedHeight(18).pad(7, 0, 7, 0).tooltip("${v.name}: ${LegacyText.strip(v.example)}").label("Insert ${v.name}").onClick {
            s.editorField?.insert("{$key}")
        }
    }

    // ---------------------------------------------------------------- the Look

    private fun KitBuilder.lookInspector(c: ScoreboardConfig) {
        val l = c.look
        val d = ScoreboardConfigDefaults.look
        text("Look · all setups", Tokens.Type.TITLE, Tokens.Text.STRONG).pad(0, 0, 0, 3)
        switch("Background", null, l.background, d.background) { v -> s.look { copy(background = v) } }
        if (l.background) {
            row(gap = 6) {
                slider(
                    l.backgroundOpacity.toDouble(), 0.0, 100.0, 5.0, "Background opacity", ticks = true,
                    format = { "${it.roundToInt()}%" },
                ) { v -> s.look { copy(backgroundOpacity = v.roundToInt()) } }.grow()
                if (l.backgroundOpacity != d.backgroundOpacity) {
                    iconButton(icon("restart"), "Reset background opacity to default") {
                        s.look { copy(backgroundOpacity = d.backgroundOpacity) }
                    }.sized(22, 22)
                }
            }.pad(8, 0, 8, 2)
        }
        stripBand("Text", ALIGN_LABELS, ALIGNS.indexOf(l.align).coerceAtLeast(0), l.align != d.align, { s.look { copy(align = d.align) } }) { i ->
            s.look { copy(align = ALIGNS[i]) }
        }
        switch("Text shadow", null, l.textShadow, d.textShadow) { v -> s.look { copy(textShadow = v) } }
        stripBand(
            "Numbers", NUMBER_LABELS, if (l.numbers == "short") 1 else 0,
            l.numbers != d.numbers, { s.look { copy(numbers = d.numbers) } },
        ) { i -> s.look { copy(numbers = if (i == 1) "short" else "long") } }
        gap(h = 7)
        wide("Chroma on", "Rainbow on a whole part at once", l.chromaOn.isNotEmpty(), { s.look { copy(chromaOn = d.chromaOn) } }) {
            flow(gap = 4, rowGap = 4) {
                for ((key, label) in CHROMA_TARGETS) {
                    choiceChip(label, key in l.chromaOn) { on -> s.look { copy(chromaOn = if (on) chromaOn + key else chromaOn - key) } }
                }
            }
        }
        opt("Chroma speed and motion", "One rainbow for all of Soul") {
            button("Interface ›") { s.openInterface() }
        }
        val rows = advancedRows(c)
        collapsible("Advanced", open = s.advOpen.value, onToggle = { o -> s.advOpen.value = o }, trailing = { chip("${rows.size}", Tokens.Tint.BLUE) }) {
            column { for (r in rows) r() }
        }
    }

    /** The Advanced fold of the Look: the rows the HUD reads today. */
    private fun advancedRows(c: ScoreboardConfig): List<KitBuilder.() -> Unit> {
        val l = c.look
        val d = ScoreboardConfigDefaults.look
        val out = ArrayList<KitBuilder.() -> Unit>()
        out += {
            val labels = NUMBER_STYLES.map { it.second }
            val current = NUMBER_STYLES.indexOfFirst { it.first == l.numberStyle }.coerceAtLeast(0)
            wide("Number style", null, l.numberStyle != d.numberStyle, { s.look { copy(numberStyle = d.numberStyle) } }) {
                dropdown(labels[current], labels, "Number style") { v -> labels.indexOf(v).takeIf { it >= 0 }?.let { i -> s.look { copy(numberStyle = NUMBER_STYLES[i].first) } } }
            }
        }
        out += {
            opt("Background color", null, l.backgroundColor != d.backgroundColor, { s.look { copy(backgroundColor = d.backgroundColor) } }) {
                colorButton(l.backgroundColor, alpha = false, chroma = true, note = CHROMA_NOTE, presets = MC_COLORS) { v -> s.look { copy(backgroundColor = v) } }.label("Background color")
            }
        }
        out += { number("Corner radius", null, l.cornerRadius, d.cornerRadius, 0, 20, null) { v -> s.look { copy(cornerRadius = v) } } }
        out += { number("Padding", null, l.padding, d.padding, 0, 20, null) { v -> s.look { copy(padding = v) } } }
        out += { switch("Border", null, l.border, d.border) { v -> s.look { copy(border = v) } } }
        if (l.border) {
            val gradient = l.borderStyle != ScoreboardLook.BORDER_SOLID
            val chroma = "border" in l.chromaOn
            out += {
                choice(
                    "Border style", null, listOf("Gradient", "One color"), if (gradient) 0 else 1, l.borderStyle != d.borderStyle,
                    { s.look { copy(borderStyle = d.borderStyle) } },
                ) { i -> s.look { copy(borderStyle = if (i == 0) ScoreboardLook.BORDER_GRADIENT else ScoreboardLook.BORDER_SOLID) } }
            }
            out += { borderColor(if (gradient && !chroma) "Border color 1" else "Border color", chroma, l.borderColor, d.borderColor) { v -> copy(borderColor = v) } }
            if (gradient && !chroma) {
                out += { borderColor("Border color 2", false, l.borderColor2, d.borderColor2) { v -> copy(borderColor2 = v) } }
                out += {
                    opt("Border speed", "How fast the colors go round", l.borderSpeed != d.borderSpeed, { s.look { copy(borderSpeed = d.borderSpeed) } }) {
                        slider(
                            l.borderSpeed.toDouble(), ScoreboardLook.MIN_BORDER_SPEED.toDouble(), ScoreboardLook.MAX_BORDER_SPEED.toDouble(), 0.5, "Border speed",
                            format = { String.format(Locale.ROOT, "%.1f", it) },
                        ) { v -> s.look { copy(borderSpeed = v.toFloat()) } }.fixedWidth(96)
                    }
                }
            }
        }
        out += { number("Line spacing", null, l.lineSpacing, d.lineSpacing, 0, 10, "px") { v -> s.look { copy(lineSpacing = v) } } }
        out += { switch("Hide lines with no value", null, l.hideEmpty, d.hideEmpty) { v -> s.look { copy(hideEmpty = v) } } }
        out += { switch("Hypixel's lines only (restyled)", null, l.hypixelLinesOnly, d.hypixelLinesOnly) { v -> s.look { copy(hypixelLinesOnly = v) } } }
        out += { switch("Keep lines while switching islands", "Up to 10 seconds", l.keepWhileSwitching, d.keepWhileSwitching) { v -> s.look { copy(keepWhileSwitching = v) } } }
        out += { switch("Hide with the tab list open", null, l.hideWithTab, d.hideWithTab) { v -> s.look { copy(hideWithTab = v) } } }
        out += { switch("Hide with chat open", null, l.hideWithChat, d.hideWithChat) { v -> s.look { copy(hideWithChat = v) } } }
        out += { switch("Hide with F3 open", null, l.hideWithF3, d.hideWithF3) { v -> s.look { copy(hideWithF3 = v) } } }
        out += { switch("Outside SkyBlock", null, l.outsideSkyblock, d.outsideSkyblock) { v -> s.look { copy(outsideSkyblock = v) } } }
        out += { switch("Keep Hypixel's sidebar too", "Off: the Soul scoreboard replaces it", c.keepVanilla, ScoreboardConfigDefaults.keepVanilla) { v -> s.sb { copy(keepVanilla = v) } } }
        if (c.perActivity) {
            for (a in ScoreboardActivities.all) {
                val id = a.id
                val hint = if (id in c.activities) "Off: where Everywhere sits (Move GUI)" else "Also with the Everywhere lines"
                out += {
                    switch("Own position in ${a.name}", hint, id in c.ownPositionIn, false) { v ->
                        s.sb { copy(ownPositionIn = if (v) ownPositionIn + id else ownPositionIn - id) }
                    }
                }
            }
        }
        out += {
            opt("Import from Custom Scoreboard", "Lines, order, events, labels, background") { button("Import…") { s.requestImport() } }
        }
        return out
    }

    private fun KitBuilder.borderColor(label: String, chroma: Boolean, value: ChromaColor, default: ChromaColor, set: ScoreboardLook.(ChromaColor) -> ScoreboardLook) {
        if (chroma) {
            opt(label, null) {
                chromaSwatch()
                text("Chroma · set in Look", Tokens.Type.SMALL, Tokens.Text.DIM)
            }
            return
        }
        opt(label, null, value != default, { s.look { set(default) } }) {
            colorButton(value, alpha = false, chroma = true, note = CHROMA_NOTE, presets = MC_COLORS) { v -> s.look { set(v) } }.label(label)
        }
    }
}

/** The shipped scoreboard config: what a reset goes back to. */
private val ScoreboardConfigDefaults = ScoreboardConfig()
