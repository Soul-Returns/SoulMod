package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.window

internal fun KitBuilder.finderSetup(
    setup: FinderSetup?,
    arrival: FinderStep?,
    busy: Boolean,
    press: (FinderSetup, Int) -> Unit,
    close: () -> Unit,
) {
    val kind = setup?.kind ?: checkNotNull(arrival?.next)
    val preview = arrival?.preview.orEmpty()
    val active = setup != null && !busy
    fun click(slot: Int?) {
        if (setup != null && !busy && slot != null) press(setup, slot)
    }
    val builder = kind == FinderKind.BUILDER
    val settings = builder || kind == FinderKind.SEARCH
    val range = kind == FinderKind.CLASS_RANGE || kind == FinderKind.DUNGEON_RANGE
    val title = when {
        builder -> "Start a new queue"
        settings -> "Search settings"
        kind == FinderKind.CLASS_RANGE -> "Class level range"
        range -> "Dungeon level range"
        kind == FinderKind.TYPE -> "Dungeon"
        kind == FinderKind.FLOOR -> "Floor"
        else -> "Sort groups"
    }
    val symbol = when {
        builder -> "users"
        settings -> "sliders"
        kind == FinderKind.CLASS_RANGE -> "shield"
        range -> "sword"
        kind == FinderKind.TYPE -> "skull"
        kind == FinderKind.FLOOR -> "map"
        else -> "list"
    }
    val width = if (settings) 424 else if (range) 376 else 380
    val back = if (settings) "Party Finder" else if (range) "Search settings" else "Back"
    val tree = checkNotNull(KitTree.building)
    center {
        window(title, icon(symbol), onClose = close, footer = {
            val variant = if (kind == FinderKind.SEARCH) ButtonVariant.ACCENT else ButtonVariant.GHOST
            button(back, icon("left"), variant) { click(setup?.back) }.enabled(active)
            if (builder) {
                spacer()
                button("List party", icon("check"), ButtonVariant.ACCENT) { click(setup?.confirm) }
                    .enabled(active && setup?.confirm != null)
            }
        }) {
            if (settings || range) {
                surface(SurfaceStyle.TILE, gap = 2) {
                    fun field(index: Int, label: String, symbol: String? = null) {
                        val option = setup?.options?.get(index)
                        val value = (option?.value ?: preview.getOrNull(index))?.ifEmpty { "None" }
                        val row = listRow(label, icon = symbol?.let { icon(it) }, trailing = {
                            row(gap = 8) {
                                if (value == null) skeleton(w = 72) else text(value, color = tree.theme.accentLight)
                                icon(icon("right"), 13)
                            }.limits(maxW = 207)
                        }) { click(option?.slot) }.key(index).enabled(active)
                        if (settings) row.fixedHeight(41)
                        if (value != null && value.length > 20) row.tooltip(value)
                    }
                    if (range) {
                        field(0, "Minimum")
                        field(1, "Maximum")
                    } else {
                        field(0, "Dungeon", "skull")
                        field(1, "Floor", "map")
                        field(2, if (builder) "Party note" else "Search text", "chat")
                        field(3, if (builder) "Minimum class level" else "Class level", "shield")
                        field(4, if (builder) "Minimum dungeon level" else "Dungeon level", "sword")
                        if (!builder) field(5, "Sort groups", "list")
                    }
                }.pad(6)
                if (range) text("Each change applies immediately to your search.", Tokens.Type.DETAIL, wrap = true)
                if (builder) text("Listing your party lets other players join through Party Finder.", Tokens.Type.DETAIL, wrap = true)
            } else {
                column(gap = 3) {
                    repeat(setup?.options?.size ?: preview.size) { index ->
                        val option = setup?.options?.get(index)
                        val label = option?.label ?: preview[index]
                        val chosen = label == arrival?.selected
                        listRow(label, selected = chosen, trailing = {
                            if (chosen) icon(icon("check"), color = tree.theme.accentLight)
                        }) { click(option?.slot) }.key(index).enabled(active)
                    }
                }
            }
        }.key(kind).fixedWidth(minOf(width, (tree.width - 24).coerceAtLeast(0)))
    }.pad(12)
}
