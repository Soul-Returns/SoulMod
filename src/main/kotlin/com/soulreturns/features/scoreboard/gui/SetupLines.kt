package com.soulreturns.features.scoreboard.gui

import com.soulreturns.config.ScoreboardEntry
import com.soulreturns.config.cfg
import com.soulreturns.features.scoreboard.LegacyText
import com.soulreturns.features.scoreboard.LineType
import com.soulreturns.features.scoreboard.OptionValues
import com.soulreturns.features.scoreboard.ScoreboardCatalog
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen.Companion.alpha
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen.Companion.litPlaceholders
import com.soulreturns.features.scoreboard.lines.CustomTextLine
import com.soulreturns.features.scoreboard.lines.EmptyLine
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sortableList
import java.util.IdentityHashMap

internal class SetupLines(private val screen: ScoreboardSetupScreen) {
    private var keyedActivity: String? = null
    private var keyedEntries = emptyList<ScoreboardEntry>()
    private var rowKeys = IntArray(0)
    private var nextKey = 1

    fun KitBuilder.list() {
        screen.rev.value
        val activity = screen.tab.value
        val selected = screen.sel.value
        val config = cfg.scoreboard
        val entries = screen.entries(config)
        syncKeys(activity, entries)
        val slots = LineSlots(entries)
        val preview = ScoreboardPreview.build(config, entries, activity, System.currentTimeMillis())
        val keys = rowKeys
        scroll {
            column(gap = 2) {
                for (idx in slots.top) {
                    rowLabel(entries, idx, selected, preview, pinned = true).key("line:$idx")
                }
                if (slots.movable.isNotEmpty()) {
                    sortableList(
                        slots.movable,
                        "Reorder lines",
                        height = ROW_HEIGHT,
                        key = { keys[it] },
                        itemLabel = { typeOf(entries[it]).name },
                        onMove = { from, to -> move(activity, keys[slots.movable[from]], to - from) },
                    ) { idx ->
                        rowLabel(entries, idx, selected, preview, pinned = false).grow().key("line:$idx")
                        val entry = entries[idx]
                        val type = typeOf(entry)
                        if (type !== EmptyLine) {
                            val action = if (entry.hidden) "Show" else "Hide"
                            iconButton(icon(if (entry.hidden) "eyeoff" else "eye"), "$action ${type.name}") {
                                screen.updateEntry(idx) { it.copy(hidden = !it.hidden) }
                            }.sized(26, 26).key("visibility")
                        }
                    }
                }
                for (idx in slots.bottom) {
                    rowLabel(entries, idx, selected, preview, pinned = true).key("line:$idx")
                }
            }.pad(3, 3, 9, 3)
        }.grow().key("line-scroll:$activity")
    }

    private fun KitBuilder.rowLabel(
        entries: List<ScoreboardEntry>, idx: Int, selected: Int, preview: ScoreboardPreview.Result, pinned: Boolean,
    ) = with(entries[idx]) {
        val type = typeOf(this)
        val theme = screen.tree.theme
        val active = selected == idx
        val options = if (pinned || type === CustomTextLine) OptionValues(this.options, type.options) else null
        val raw = if (type === CustomTextLine && options != null) options.string(CustomTextLine.TEXT) else null
        val plain = raw?.let(LegacyText::strip)?.trim()
        val lines = preview.shown[idx]
        val off = hidden || (pinned && options != null && type.isOff(options))
        val value = when {
            off -> "hidden"
            type === EmptyLine -> ""
            lines == null -> if (pinned) "" else "not here"
            pinned || raw != null -> LegacyText.strip(lines.first()).trim().takeUnless { it == plain }.orEmpty()
            else -> ScoreboardPreview.rowValue(lines)
        }
        val nameColor = when {
            active -> theme.accentLight
            off -> theme.textFaint
            else -> theme.textBody
        }
        box(
            Tokens.Radius.ROW,
            if (active) alpha(theme.accent, 0.16f) else 0,
            hoverFill = if (active) alpha(theme.accent, 0.22f) else theme.surfaceRowHover,
            gap = 5,
        ) {
            if (active) {
                custom(3, 16, Redraw.ON_CHANGE) { d, n ->
                    d.glow(n.x, n.y, n.x + n.w, n.y + n.h, 2f, 10f, d.color(d.theme.accent, 0.8f))
                    d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 2f, d.theme.accent)
                }
            } else {
                gap(w = 3)
            }
            if (pinned) icon(icon("pin"), 14, nameColor)
            if (raw != null && !plain.isNullOrEmpty()) {
                add(LegacyTextNode(litPlaceholders(raw), Tokens.Type.LABEL, nameColor, shadow = false)).grow()
            } else {
                text(type.name, Tokens.Type.LABEL, nameColor).grow()
            }
            if (value.isNotEmpty()) {
                text(value, Tokens.Type.SMALL, if (off || lines == null) theme.textFaint else theme.textSecondary)
                    .limits(maxW = if (pinned) 150 else 90)
            }
        }.pad(0, 0, 8, 0).fixedHeight(if (pinned) ROW_HEIGHT else 28).label(buildString {
            append(type.name)
            if (!plain.isNullOrEmpty()) append(", ").append(plain)
            if (value.isNotEmpty()) append(", ").append(value)
            if (active) append(", selected")
        }).onClick { screen.select(idx) }
    }

    private fun move(activity: String?, key: Int, delta: Int) {
        if (screen.tab.peek() != activity) return
        val entries = screen.entries(cfg.scoreboard)
        syncKeys(activity, entries)
        val slots = LineSlots(entries).movable
        // More than one input can arrive before the list rebuilds; move the keyed row, not its old index.
        val from = slots.indexOfFirst { rowKeys[it] == key }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, slots.lastIndex)
        val change = moveScoreboardLine(entries, slots, from, to, screen.sel.peek()) ?: return
        rowKeys = IntArray(rowKeys.size) { rowKeys[change.sourceIndices[it]] }
        screen.reorderLines(change.entries, change.selected)
        keyedEntries = screen.entries(cfg.scoreboard)
    }

    private fun syncKeys(activity: String?, entries: List<ScoreboardEntry>) {
        if (keyedActivity != activity) {
            keyedActivity = activity
            keyedEntries = emptyList()
            rowKeys = IntArray(0)
        }
        if (keyedEntries === entries) return
        val previous = IdentityHashMap<ScoreboardEntry, ArrayDeque<Int>>()
        for (i in keyedEntries.indices) previous.getOrPut(keyedEntries[i]) { ArrayDeque() }.addLast(i)
        val used = BooleanArray(keyedEntries.size)
        val next = IntArray(entries.size)
        for (i in entries.indices) {
            val old = previous[entries[i]]?.removeFirstOrNull() ?: continue
            next[i] = rowKeys[old]
            used[old] = true
        }
        // Inspector and visibility edits replace the entry object in place. Reserve every surviving key first.
        for (i in next.indices) if (next[i] == 0) {
            next[i] = if (i in used.indices && !used[i] && keyedEntries[i].type == entries[i].type) rowKeys[i] else nextKey++
        }
        rowKeys = next
        keyedEntries = entries
    }

    private companion object {
        const val ROW_HEIGHT = 30
    }
}

private fun typeOf(entry: ScoreboardEntry): LineType = requireNotNull(ScoreboardCatalog.type(entry.type))

private class LineSlots(entries: List<ScoreboardEntry>) {
    val top = ArrayList<Int>()
    val movable = ArrayList<Int>()
    val bottom = ArrayList<Int>()

    init {
        for (idx in entries.indices) when (ScoreboardCatalog.type(entries[idx].type)?.pinned) {
            LineType.PIN_TOP -> top.add(idx)
            LineType.PIN_NONE -> movable.add(idx)
            LineType.PIN_BOTTOM -> bottom.add(idx)
        }
    }
}

/** Stored indexes in the order selectable rows appear: Header, movable lines, Footer. */
internal fun orderedLineIndices(entries: List<ScoreboardEntry>): List<Int> = with(LineSlots(entries)) {
    buildList(top.size + movable.size + bottom.size) {
        addAll(top)
        addAll(movable)
        addAll(bottom)
    }
}

internal class LineMove(val entries: List<ScoreboardEntry>, val selected: Int, val sourceIndices: IntArray)

internal fun moveScoreboardLine(entries: List<ScoreboardEntry>, from: Int, to: Int, selected: Int): LineMove? =
    moveScoreboardLine(entries, LineSlots(entries).movable, from, to, selected)

private fun moveScoreboardLine(
    entries: List<ScoreboardEntry>, slots: List<Int>, from: Int, to: Int, selected: Int,
): LineMove? {
    if (from !in slots.indices || to !in slots.indices || from == to) return null
    val sourceIndices = IntArray(entries.size) { it }
    val shiftedBy = if (from < to) 1 else -1
    var remapped = selected
    for (i in minOf(from, to)..maxOf(from, to)) {
        val source = slots[if (i == to) from else i + shiftedBy]
        val destination = slots[i]
        sourceIndices[destination] = source
        if (source == selected) remapped = destination
    }
    return LineMove(List(entries.size) { entries[sourceIndices[it]] }, remapped, sourceIndices)
}
