package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteState
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.drawerHost
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flash
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.link
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.moved
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.palette
import com.soulreturns.soulkit.ui.segmentedItems
import com.soulreturns.soulkit.ui.sortable
import com.soulreturns.soulkit.ui.state

/** The drawer demo's selected card (null: closed). */
private val drawerCard = state<String?>("Nucleus run tracker")

/** The sortable demo's order. */
private val pinOrder = state(listOf("Metal Detector", "Nucleus", "Commissions", "Corpses"))

/** The flash demo's token: a new value flashes the third row. */
private val flashToken = state(0)

/** The flow demo's checked boxes. */
private val flowChecked = state(setOf("Coins", "Kills"))

/** The tabs demo's tab. */
private val partTab = state(0)

/** The key capture demo's binding. */
private val partKey = state<KitKeyCombo?>(KitKeyCombo.mouse(3, Keys.SHIFT))

private val CARDS = listOf("Nucleus run tracker" to "gem", "Metal Detector solver" to "target", "Commissions HUD" to "checklist", "Corpse locator" to "skull")

private fun KitBuilder.card(name: String, iconName: String, selected: Boolean) =
    tile(Tokens.Tint.BLUE, icon(iconName), name, "Crystal Hollows", arrow = false, selected = selected, chip = { toggle(true, name) { } }) {
        drawerCard.value = name
    }

/** Gallery page: the parts a settings screen is made of. */
internal val SETTINGS_PARTS_PAGES: List<Page> = listOf(
    Page("settings", "Settings parts", "pushpin_on", "Structure") { _ ->
        statesRow(
            "tile(…, arrow = false, selected = …) — the header keeps still for a switch in its chip slot",
            "rest" to { card("Nucleus run tracker", "gem", false).fixedWidth(230) },
            "hover" to { card("Nucleus run tracker", "gem", false).fixedWidth(230).force(hover = true) },
            "selected" to { card("Nucleus run tracker", "gem", true).fixedWidth(230) },
            perRow = 3,
        )
        section("Drawer: click a card; Esc closes the drawer before the screen. Narrow windows float it over the grid") {
            specimen("drawerHost(open, onClose, width = 300, dockMin = 360, drawer = { … }) { grid of cards }") {
                val open = drawerCard.value
                drawerHost(open != null, onClose = { drawerCard.value = null }, width = 260, dockMin = 300, drawer = {
                    column(gap = 8) {
                        row(gap = 8) {
                            text(open ?: "", Tokens.Type.TITLE).grow()
                            button("", icon("close"), ButtonVariant.ICON) { drawerCard.value = null }
                        }
                        text("Counts runs, crystals and loot per run. Rows below wrap their descriptions.", Tokens.Type.DETAIL, wrap = true)
                        listRow("Show loot", "The items each run gave, with their market value.", wrap = true, trailing = { toggle(true, "Show loot") { } })
                        listRow("Compact", "One line per run.", wrap = true, trailing = { toggle(false, "Compact") { } })
                    }.pad(14, 14, 14, 14)
                }) {
                    grid(Track.repeat(2), gap = 10) {
                        for ((name, ic) in CARDS) card(name, ic, name == open)
                    }
                }.fixedHeight(260).fixedWidth(760)
            }
        }
        section("Sortable: drag a card onto another slot") {
            specimen("sortable({ from, to -> order = order.moved(from, to) }) { grid(…) { items } }") {
                sortable({ from, to -> pinOrder.value = pinOrder.value.moved(from, to) }) {
                    grid(Track.repeat(2), gap = 10) {
                        for (name in pinOrder.value) {
                            tile(Tokens.Tint.VIOLET, icon("pushpin"), name, "Pinned") { }
                        }
                    }
                }.fixedWidth(480)
            }
        }
        section("Flash: a search result or link lands on a row") {
            specimen("flash(token) { row } — a new token scrolls it to the middle and fades a ring around it") {
                button("Flash row 3") { flashToken.value = flashToken.value + 1 }
                scroll {
                    column(gap = 4) {
                        for (i in 0 until 8) {
                            flash(if (i == 2 && flashToken.value > 0) flashToken.value else null, radius = 8f) {
                                listRow("Row ${i + 1}", icon = icon("list"))
                            }
                        }
                    }
                }.fixedHeight(110).fixedWidth(320)
            }
        }
        section("Flow row, tabs with marks, link, key capture with a mouse button") {
            grid(Track.repeat(2), gap = 14) {
                specimen("flow(gap = 6) { checkbox(…) … } — wraps like text") {
                    flow(gap = 12, rowGap = 6) {
                        for (n in listOf("Coins", "Kills", "Time", "Drops per hour", "Magic find", "Rare drops")) {
                            checkbox(n in flowChecked.value, n) { on -> flowChecked.value = if (on) flowChecked.value + n else flowChecked.value - n }
                        }
                    }.fixedWidth(300)
                }
                specimen("StripItem(\"Mines\", dot = GREEN, tag = \"NEW\") — a here-dot and a NEW mark") {
                    segmentedItems(
                        listOf(StripItem("Hollows", dot = Tokens.Tint.GREEN), StripItem("Mines", tag = "NEW"), StripItem("Glacite")),
                        partTab.value, "Mining",
                    ) { partTab.value = it }
                }
                specimen("link(\"GitHub issues\") { … }") {
                    row(gap = 14) {
                        link("Discord") { }
                        link("GitHub issues") { }
                    }
                }
                specimen("keyCapture(…) — Shift + a side button binds both; Alt alone binds Alt") {
                    keyCapture(partKey.value, "Gallery binding") { partKey.value = it }
                }
            }
        }
        section("Palette tags and the matched part") {
            specimen("PaletteItem(\"Nucleus lore\", tag = \"SECRET\", tagTint = PINK)") {
                palette(PALETTE) {
                    listOf(
                        PaletteItem("Nucleus run tracker", "Features", "Mining › Hollows", icon("gem")) { },
                        PaletteItem("Nucleus crystals", "Features", "Mining › Hollows", icon("gem"), tag = "BETA", tagTint = Tokens.Tint.AMBER) { },
                        PaletteItem("Nucleus lore", "Features", "Mining › Hollows", icon("book"), tag = "SECRET", tagTint = Tokens.Tint.PINK) { },
                    )
                }.fixedWidth(460)
            }
        }
    },
)

/** The palette demo's state: "nuc" typed, so the matched part shows. */
private val PALETTE = PaletteState("nuc")
