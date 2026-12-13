package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.MenuItem
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.ToastAction
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.contextMenu
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.dialogPanel
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.kitTooltip
import com.soulreturns.soulkit.ui.menuItems
import com.soulreturns.soulkit.ui.menuPanel
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.MenuBuilder
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.AUTO
import com.soulreturns.soulkit.ui.popover
import com.soulreturns.soulkit.ui.popoverPanel
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.toastCard
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.tooltipPanel

// The live sections' values: they outlive the gallery screen, so a reopened page shows what was picked last.
private val area = state("dungeons")
private val scale = state("1.5")
private val sound = state("Note block")
private val longPick = state("Option 12")
private val lastAction = state("Right-click the tile, or use the ⋯ button.")
private val exportFormat = state("JSON")
private val exportSecrets = state(false)
private val dialogResult = state("No dialog answered yet.")
private val bannerShown = state(true)
private val stageToasts = KitToasts(maxVisible = 3)
private var toastCount = 0

private val AREAS = listOf(
    DropdownOption("dungeons", "Dungeons", icon("skull")),
    DropdownOption("mining", "Mining", icon("pick")),
    DropdownOption("foraging", "Foraging", icon("leaf")),
    DropdownOption("fishing", "Fishing", icon("fish")),
    DropdownOption("combat", "Combat (soon)", icon("sword"), enabled = false),
)
private val SCALES = listOf("1", "1.5", "2", "2.5", "3")
private val SOUNDS = listOf("Note block", "Experience orb", "Anvil", "Bell", "Chime", "Pling", "Bass")
private val LONG = (1..40).map { "Option $it" }

private fun sampleMenu(): List<MenuItem> = menuItems {
    item("Copy", icon("copy"), "Ctrl C") {}
    item("Pin to top", icon("pin")) {}
    submenu("Move to", icon("move")) {
        item("Favorites", icon("pin")) {}
        item("Archive", icon("chest")) {}
    }
    separator()
    item("Delete", icon("trash"), "Del", danger = true) {}
}

private fun MenuBuilder.tileMenu(g: Gallery) {
    item("Copy name", icon("copy"), "Ctrl C") { lastAction.value = "Copied the name." }
    item("Pin to top", icon("pin")) { lastAction.value = "Pinned." }
    submenu("Move to", icon("move")) {
        item("Favorites", icon("pin")) { lastAction.value = "Moved to Favorites." }
        item("Archive", icon("chest")) { lastAction.value = "Moved to Archive." }
        submenu("Another collection", icon("layout")) {
            item("Mining") { lastAction.value = "Moved to Mining." }
            item("Fishing") { lastAction.value = "Moved to Fishing." }
        }
    }
    item("Export…", icon("upload"), enabled = false) {}
    separator()
    item("Delete", icon("trash"), "Del", danger = true) {
        g.tree.confirm("Delete this tile?", "It goes for good, with its history.", "Delete", danger = true, onCancel = { lastAction.value = "Kept the tile." }) {
            lastAction.value = "Deleted (not really)."
        }
    }
}

private fun pushStage(kind: Int) {
    toastCount++
    if (kind == 0) {
        stageToasts.push("Friend online", "Kibo_ joined Dungeon Hub.", icon("users"), Tokens.Tint.GREEN)
    } else if (kind == 1) {
        stageToasts.push("Profile saved", "Your loadout #$toastCount is stored.", icon("check"), durationMs = 3500)
    } else if (kind == 2) {
        stageToasts.push("Lost the connection", "Retrying in 12 s. Friends and messages wait until then.", icon("offline"), Tokens.State.WARN, 8000, ToastAction("Retry") {})
    } else {
        stageToasts.push("Pinned for good", "This one stays until you close it.", icon("pushpin"), Tokens.Tint.VIOLET, durationMs = 0)
    }
}

/** Gallery pages: dropdown, context menu, popover, dialog, rich tooltip, toast, banner. */
internal val OVERLAY_PAGES: List<Page> = listOf(
    Page("dropdown", "Dropdown", "expand", "Inputs") { _ ->
        val code = "dropdown(value, options, \"Area\") { value = it }"
        statesRow(
            "dropdown(…).force(hover = true) · .force(focus = true) · .showOpen = true · .enabled(false)",
            "rest" to { dropdown("dungeons", AREAS, "Area") {} },
            "hover" to { dropdown("mining", AREAS, "Area") {}.force(hover = true) },
            "focused" to { dropdown("fishing", AREAS, "Area") {}.force(focus = true) },
            "open (list inline)" to {
                column(gap = 4, align = Align.START) {
                    dropdown("mining", AREAS, "Area") {}.also { it.showOpen = true }
                    menuPanel(AREAS.mapIndexed { i, o -> MenuItem(o.label, o.icon, enabled = o.enabled, checked = i == 1) }, active = 2) {}.force()
                }
            },
            "disabled" to { dropdown("dungeons", AREAS, "Area") {}.enabled(false) },
            "placeholder" to { dropdown("none", AREAS, "Area") {}.also { it.placeholder = "Pick an area…" } },
            "upward (list inline)" to {
                column(gap = 4, align = Align.START) {
                    menuPanel(AREAS.mapIndexed { i, o -> MenuItem(o.label, o.icon, enabled = o.enabled, checked = i == 1) }, active = 1) {}.force()
                    dropdown("mining", AREAS, "Area") {}.also { it.showOpen = true }
                }
            },
            perRow = 3,
        )
        section("Live: click, or Tab to it and press Down; type letters to jump; Esc closes") {
            grid(listOf(Track.fr(), Track.fr()), gap = 14) {
                specimen("$code — icons, a disabled option") {
                    row(gap = 10) {
                        dropdown(area.value, AREAS, "Area") { area.value = it }
                        text("= ${area.value}", Tokens.Type.DETAIL)
                    }
                }
                specimen("dropdown(\"1.5\", listOf(\"1\", \"1.5\", …), \"UI scale\") { … }") {
                    row(gap = 10) {
                        dropdown(scale.value, SCALES, "UI scale") { scale.value = it }
                        text("= ${scale.value}", Tokens.Type.DETAIL)
                    }
                }
                specimen("type-ahead: B, then B again, cycles Bell, Bass") {
                    dropdown(sound.value, SOUNDS, "Sound") { sound.value = it }
                }
                specimen("40 options: the list scrolls, the value opens in view (.maxListHeight = 180)") {
                    dropdown(longPick.value, LONG, "Long list") { longPick.value = it }.also { it.maxListHeight = 180 }
                }
            }
        }
        section("Placement") {
            text(
                "The list stays 4 px from the control on either side, including while it opens. When neither side fits the full list, it uses the roomier side and scrolls inside the space left there. Scroll this page so a dropdown sits near the bottom and open it.",
                Tokens.Type.BODY, wrap = true,
            )
        }
    },
    Page("menu", "Context menu", "collapse", "Feedback") { g ->
        statesRow(
            "menuItems { item(\"Copy\", icon(\"copy\"), \"Ctrl C\") { }; separator(); item(\"Delete\", danger = true) { } }",
            "rest" to { menuPanel(menuItems { item("Copy", icon("copy"), "Ctrl C") {} }) {}.force() },
            "hover (active)" to { menuPanel(menuItems { item("Copy", icon("copy"), "Ctrl C") {} }, active = 0) {}.force() },
            "disabled" to { menuPanel(menuItems { item("Move…", icon("move"), enabled = false) {} }) {}.force() },
            "danger, active" to { menuPanel(menuItems { item("Delete", icon("trash"), "Del", danger = true) {} }, active = 0) {}.force() },
            "submenu row, active" to {
                menuPanel(menuItems { submenu("Move to", icon("move")) { item("Favorites") {}; item("Archive") {} } }, active = 0) {}.force()
            },
            "submenu open (inline)" to {
                row(gap = 0, align = Align.START) {
                    menuPanel(menuItems { submenu("Move to", icon("move")) { item("Favorites") {} } }, active = 0) {}.force()
                    menuPanel(menuItems { item("Favorites", icon("pin")) {}; item("Archive", icon("chest")) {} }, active = 0) {}.force()
                }
            },
            perRow = 2,
        )
        section("A whole menu: icons, shortcut hints, a disabled item, a separator, a danger item") {
            specimen("menuPanel(items, active = 1)") { menuPanel(sampleMenu(), active = 1) {}.force() }
        }
        section("Live: right-click the tile (or focus it and press Shift+F10); the ⋯ button opens the same menu under itself") {
            row(gap = 12, align = Align.START) {
                tile(Tokens.Tint.BLUE, icon("chart"), "Nucleus profit", "Right-click me", onClick = {}).contextMenu { tileMenu(g) }.sized(260, 76)
                iconButton(icon("tools"), "More") {}.also { b -> b.onClick = { g.tree.openMenu(b) { tileMenu(g) } } }
            }
            text(lastAction.value, Tokens.Type.DETAIL)
            text("Up/Down move, letters jump, Enter picks. Hover a submenu for a moment, or Right/Enter to open it; Left/Esc closes that submenu and keeps its parent. Submenus flip sides at the screen edge. Esc or a click outside closes the menu; Tab dismisses.", Tokens.Type.SMALL, wrap = true)
        }
    },
    Page("popover", "Popover", "upload", "Feedback") { _ ->
        statesRow(
            "button(\"Filters\") { }.popover { … } — the anchor's states; the panel is popoverPanel { … }",
            "rest" to { button("Filters", icon("sliders")) {} },
            "hover" to { button("Filters", icon("sliders")) {}.force(hover = true) },
            "focused" to { button("Filters", icon("sliders")) {}.force(focus = true) },
            "open (panel inline)" to {
                popoverPanel {
                    text("Show", Tokens.Type.LABEL)
                    row(gap = 8) { toggle(true, "Friends") {}; text("Friends", Tokens.Type.BODY) }
                    row(gap = 8) { toggle(false, "Contests") {}; text("Contests", Tokens.Type.BODY) }
                }
            },
            perRow = 4,
        )
        section("Live: any content, anchored; a click outside or Esc closes; focus moves in and back") {
            row(gap = 14) {
                specimen(".popover { … } (below, above when no room)") {
                    button("Filters", icon("sliders")) {}.popover {
                        text("Show on the dashboard", Tokens.Type.LABEL)
                        for ((i, name) in listOf("Friends", "Contests", "Messages").withIndex()) {
                            row(gap = 8) {
                                toggle(i != 1, name) {}
                                text(name, Tokens.Type.BODY)
                            }
                        }
                    }
                }
                specimen(".popover(Placement.ABOVE) { … }") {
                    button("What's this?", icon("info"), ButtonVariant.GHOST) {}.popover(Placement.ABOVE) {
                        text("Popovers hold anything", Tokens.Type.TITLE)
                        text("Text, controls, a small form. They sit next to what opened them and follow it while the page scrolls.", Tokens.Type.BODY, wrap = true).fixedWidth(220)
                    }
                }
                specimen(".popover(Placement.ABOVE_END) { … }") {
                    iconButton(icon("gear"), "Settings") {}.popover(Placement.ABOVE_END) {
                        text("Opens up, right edges aligned", Tokens.Type.TITLE)
                        text("For a button at the end of a row near the bottom: the menu grows up and to the left.", Tokens.Type.BODY, wrap = true).fixedWidth(220)
                    }
                }
                specimen(".popover(Placement.BELOW_END) { … }") {
                    button("Presets", icon("spark")) {}.popover(Placement.BELOW_END) {
                        text("Opens down, right edges aligned", Tokens.Type.TITLE)
                        text("For a button at the end of a header: the panel grows down and to the left, under the button.", Tokens.Type.BODY, wrap = true).fixedWidth(220)
                    }
                }
            }
        }
    },
    Page("dialog", "Dialog", "warn", "Feedback") { g ->
        // The panels in place answer like the live ones: the line under the live buttons names the button.
        val inPlace: (DialogAction) -> Unit = { dialogResult.value = "In place: ${it.label}." }
        section("Shown in place (dialogPanel); the live ones are centered over a dimmed screen") {
            grid(listOf(Track.fr(), Track.fr()), gap = 14) {
                specimen("tree.alert(title, text)") {
                    dialogPanel("Update installed", "Soul 0.3.6 is ready. It loads the next time you start the game.", icon("info"), width = 260, actions = listOf(DialogAction("OK", DialogRole.PRIMARY)), onAction = inPlace)
                }
                specimen("tree.confirm(…, danger = true)") {
                    dialogPanel(
                        "Delete this profile?", "Its settings and history go for good.", icon("warn"), Tokens.State.DANGER, 260,
                        listOf(DialogAction("Cancel", DialogRole.CANCEL), DialogAction("Delete", DialogRole.DANGER)), onAction = inPlace,
                    )
                }
                specimen("tree.dialog(title, actions = …) { body }") {
                    dialogPanel(
                        "Export settings", null, icon("upload"), width = 260,
                        actions = listOf(DialogAction("Cancel", DialogRole.CANCEL), DialogAction("Export", DialogRole.PRIMARY)), onAction = inPlace,
                    ) {
                        row(gap = 8) {
                            text("Format", Tokens.Type.BODY).grow()
                            dropdown(exportFormat.value, listOf("JSON", "TOML", "Plain text"), "Format") { exportFormat.value = it }
                        }
                    }
                }
                specimen("no icon, no text: just the question") {
                    dialogPanel(
                        "Leave the party?", null, null, width = 260,
                        actions = listOf(DialogAction("Stay", DialogRole.CANCEL), DialogAction("Leave", DialogRole.PRIMARY)), onAction = inPlace,
                    )
                }
            }
        }
        section("Live: Tab cycles inside, Enter runs the primary action, Esc cancels; focus returns to the button") {
            row(gap = 10) {
                button("Alert") { g.tree.alert("Saved", "Your layout is stored on this computer.") { dialogResult.value = "Alert: OK." } }
                button("Confirm", variant = ButtonVariant.ACCENT) {
                    g.tree.confirm("Start a new contest?", "Everyone in your party gets an invite.", "Start", onCancel = { dialogResult.value = "Confirm: cancelled." }) {
                        dialogResult.value = "Confirm: started."
                    }
                }
                tintButton("Danger") {
                    g.tree.confirm("Reset every setting?", "This cannot be undone.", "Reset", danger = true, onCancel = { dialogResult.value = "Danger: kept." }) {
                        dialogResult.value = "Danger: reset (not really)."
                    }
                }
                button("Dialog with a body") {
                    g.tree.dialog(
                        "Export settings", "Pick a format; the body's state is read when you confirm.", icon("upload"),
                        actions = listOf(
                            DialogAction("Cancel", DialogRole.CANCEL) { dialogResult.value = "Export: cancelled."; true },
                            DialogAction("Export", DialogRole.PRIMARY) {
                                dialogResult.value = "Export: ${exportFormat.peek()}" + if (exportSecrets.peek()) " with secrets." else "."
                                true
                            },
                        ),
                    ) {
                        row(gap = 10) {
                            text("Format", Tokens.Type.BODY).fixedWidth(90)
                            dropdown(exportFormat.value, listOf("JSON", "TOML", "Plain text"), "Format") { exportFormat.value = it }
                        }
                        row(gap = 10) {
                            text("Include secrets", Tokens.Type.BODY).fixedWidth(90)
                            toggle(exportSecrets.value, "Include secrets") { exportSecrets.value = it }
                        }
                    }
                }
            }
            text(dialogResult.value, Tokens.Type.DETAIL)
        }
    },
    Page("tooltip-rich", "Rich tooltip", "info", "Feedback") { _ ->
        section("Shown in place (tooltipPanel); hover the buttons below for the live ones") {
            grid(listOf(Track.fr(), Track.fr()), gap = 14) {
                specimen(".tooltip(\"Close\")") { tooltipPanel(kitTooltip { line("Close") }) }
                specimen("title + line") { tooltipPanel(kitTooltip { title("Nucleus profit"); line("Loot value per run over the last 50 runs.") }) }
                specimen("colored lines") {
                    tooltipPanel(kitTooltip { title("Ready to claim"); line("+1.2M coins", Tokens.State.OK); line("2 items need space", Tokens.State.WARN) })
                }
                specimen("keys(\"Ctrl\", \"K\")") { tooltipPanel(kitTooltip { title("Search everything"); line("Settings, tools and players."); keys("Ctrl", "K") }) }
            }
        }
        section("Live: after a short hover delay; moving to the next one shows it at once") {
            row(gap = 10) {
                iconButton(icon("search"), "Search") {}.tooltip { title("Search everything"); line("Settings, tools and players."); keys("Ctrl", "K") }
                iconButton(icon("copy"), "Copy") {}.tooltip { title("Copy"); keys("Ctrl", "C") }
                iconButton(icon("trash"), "Delete") {}.tooltip { title("Delete"); line("Cannot be undone.", Tokens.State.DANGER); keys("Del") }
                iconButton(icon("coins"), "Value") {}.tooltip { title("Bank"); line("Purse 12.4M", Tokens.Tint.AMBER); line("Bank 88.1M", Tokens.Tint.GREEN); line("Updated 2 min ago") }
                button("Plain") {}.tooltip("A plain tooltip stays one line")
            }
        }
    },
    Page("toast", "Toast", "bell", "Feedback") { _ ->
        statesRow(
            "toastCard(title, text, icon, tint, remaining = 0.6f, hovered = …) — what KitToasts.push shows",
            "showing (60 % left)" to { toastCard("Friend online", "Kibo_ joined Dungeon Hub.", icon("users"), Tokens.Tint.GREEN) },
            "hovered: paused, close" to { toastCard("Friend online", "Kibo_ joined Dungeon Hub.", icon("users"), Tokens.Tint.GREEN, remaining = 0.35f, hovered = true) },
            "with an action" to { toastCard("Lost the connection", "Retrying in 12 s.", icon("offline"), Tokens.State.WARN, action = "Retry", remaining = 0.8f) },
            "sticky, no icon" to { toastCard("Pinned for good", "Stays until closed.", durationMs = 0) },
            perRow = 2,
        )
        section("Live: a toast stack in this stage (hover pauses every toast; at most 3, the rest wait)") {
            row(gap = 8) {
                button("Friend online", icon("users")) { pushStage(0) }
                button("Saved", icon("check")) { pushStage(1) }
                button("Warning + action", icon("warn")) { pushStage(2) }
                button("Sticky", icon("pushpin")) { pushStage(3) }
                button("On the HUD", icon("monitor"), ButtonVariant.ACCENT) {
                    KitHud.toasts.push("SoulKit HUD", "Toasts on the HUD show over the world, outside any screen.", icon("bell"), durationMs = 6000)
                }
            }
            stack {
                custom(AUTO, AUTO, Redraw.ON_CHANGE) { d, n ->
                    d.panel(n.x, n.y, n.x + n.w, n.y + n.h, Tokens.Radius.TILE, d.theme.surfaceField, d.theme.borderWindow)
                    d.text("toastStack(toasts, ToastCorner.TOP_RIGHT) in a stack over the content", n.x + 12f, n.y + n.h - 22f, Tokens.Type.SMALL, d.theme.textFaint)
                }
                toastStack(stageToasts, ToastCorner.TOP_RIGHT)
            }.sized(520, 270)
            text("\"On the HUD\" pushes to KitHud.toasts: close the gallery to see it over the world.", Tokens.Type.SMALL, wrap = true)
        }
    },
    Page("banner", "Banner", "download", "Feedback") { _ ->
        section("The update strip (the dashboard's scene \"Update ready\"): gradient, tinted ring, a light sweeping across") {
            specimen("banner(\"Soul 0.3.6 is ready\", \"…\", icon(\"download\")) { button(\"What's new\") { }; button(\"Update now\", variant = ACCENT) { } }", Align.STRETCH) {
                banner("Soul 0.3.6 is ready", "Ghost Vision, Dark Mist and 4 fixes · you are on 0.3.5", icon("download")) {
                    button("What's new") {}
                    button("Update now", variant = ButtonVariant.ACCENT) {}
                }
            }
            specimen("banner(…, tint = GREEN, tint2 = CYAN, onDismiss = { … })", Align.STRETCH) {
                banner("Backup finished", "Settings and stats copied to the cloud folder", icon("cloud"), Tokens.Tint.GREEN, Tokens.Tint.CYAN, onDismiss = {})
            }
        }
        section("Live: dismiss it") {
            if (bannerShown.value) {
                banner("Soul could not reach its server", "Features and tools work as usual · retrying in 12 s", icon("offline"), Tokens.State.WARN, Tokens.Tint.PINK, onDismiss = { bannerShown.value = false }) {
                    button("Retry now") {}
                }
            } else {
                button("Show the banner again") { bannerShown.value = true }
            }
        }
    },
)
