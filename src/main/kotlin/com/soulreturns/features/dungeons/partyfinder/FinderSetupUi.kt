package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.window

internal fun KitBuilder.finderSetup(
    setup: FinderSetup,
    selected: String?,
    busy: Boolean,
    press: (Int) -> Unit,
    close: () -> Unit,
) {
    val kind = setup.kind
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
            button(back, icon("left"), variant) { press(setup.back) }.enabled(!busy)
            if (builder && setup.confirm != null) {
                spacer()
                button("List party", icon("check"), ButtonVariant.ACCENT) { press(setup.confirm) }.enabled(!busy)
            }
        }) {
            if (settings || range) {
                surface(SurfaceStyle.TILE, gap = 2) {
                    fun field(option: FinderOption, label: String, symbol: String? = null) {
                        val value = option.value.ifEmpty { "None" }
                        val row = listRow(label, icon = symbol?.let { icon(it) }, trailing = {
                            row(gap = 8) {
                                text(value, color = tree.theme.accentLight)
                                icon(icon("right"), 13)
                            }.limits(maxW = 207)
                        }) { press(option.slot) }.key(option.slot).enabled(!busy)
                        if (settings) row.fixedHeight(41)
                        if (value.length > 20) row.tooltip(value)
                    }
                    // The reader supplies the fields in display order, never in container slot order.
                    val options = setup.options
                    if (range) {
                        field(options[0], "Minimum")
                        field(options[1], "Maximum")
                    } else {
                        field(options[0], "Dungeon", "skull")
                        field(options[1], "Floor", "map")
                        field(options[2], if (builder) "Party note" else "Search text", "chat")
                        field(options[3], if (builder) "Minimum class level" else "Class level", "shield")
                        field(options[4], if (builder) "Minimum dungeon level" else "Dungeon level", "sword")
                        if (!builder) field(options[5], "Sort groups", "list")
                    }
                }.pad(6)
                if (range) text("Each change applies immediately to your search.", Tokens.Type.DETAIL, wrap = true)
                if (builder) text("Listing your party lets other players join through Party Finder.", Tokens.Type.DETAIL, wrap = true)
            } else {
                column(gap = 3) {
                    for (option in setup.options) {
                        val chosen = option.label == selected
                        listRow(option.label, selected = chosen, trailing = {
                            if (chosen) icon(icon("check"), color = tree.theme.accentLight)
                        }) { press(option.slot) }.key(option.slot).enabled(!busy)
                    }
                }
            }
        }.key(kind).fixedWidth(minOf(width, (tree.width - 24).coerceAtLeast(0))).enter(Enter.WINDOW)
    }.pad(12)
}
