package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDialog
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRanker
import com.soulreturns.soulkit.ui.PaletteRanking
import com.soulreturns.soulkit.ui.PaletteState
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.contextMenu
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.kitTooltip
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.palette
import com.soulreturns.soulkit.ui.popover
import com.soulreturns.soulkit.ui.popoverPanel
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.tooltipPanel

// The samples of overlays.md (the Feedback page shows some of them too). Anything that opens an overlay needs the
// KitTree: a KitScreen's `tree`.

// region overlayModal
fun KitBuilder.helpButton(tree: KitTree) {
    button("Keyboard help", icon("keys")) {
        tree.open(KitOverlay("help", Placement.CENTER, modal = true, blur = true) {
            surface(SurfaceStyle.POPUP, gap = 10) {
                text("Keyboard", Tokens.Type.TITLE)
                keyHint("Ctrl", "K", action = "search")
                keyHint("Esc", action = "close the top layer")
                row {
                    spacer()
                    button("Close", variant = ButtonVariant.ACCENT) { tree.close("help") }
                }
            }.pad(18).fixedWidth(320)
        })
    }
}
// endregion

// region overlayAnchored
fun KitBuilder.detailsButton(tree: KitTree) {
    button("Details") {}.also { b ->
        b.onClick = {
            // Anchored to the button: placed under it (above when there is more room there), following it on scroll.
            tree.open(KitOverlay("details", Placement.BELOW, anchor = b, gap = 6) {
                popoverPanel { text("Anchored under the button", Tokens.Type.BODY) }
            })
        }
    }
}
// endregion

// region tooltip
fun KitBuilder.tooltips() {
    row(gap = 10) {
        button("Plain") {}.tooltip("Plain text wraps inside the window. Press Esc to hide this tip.")
        iconButton(icon("search"), "Search") {}.tooltip {
            title("Search everything")
            line("Settings, tools and players.")
            keys("Ctrl", "K")
        }
        iconButton(icon("trash"), "Delete") {}.tooltip {
            title("Delete")
            line("Cannot be undone.", Tokens.State.DANGER)
            keys("Del")
        }
    }
}
// endregion

// region tooltipPanel
fun KitBuilder.tooltipSpecimen() {
    tooltipPanel(kitTooltip {
        title("Ready to claim")
        line("+1.2M coins", Tokens.State.OK)
        line("2 items need space", Tokens.State.WARN)
    })
}
// endregion

// region popover
private val showFriends = state(true)
private val showContests = state(false)

fun KitBuilder.filtersButton() {
    // .popover replaces the node's click action: a click opens the panel.
    button("Filters", icon("sliders")) {}.popover {
        text("Show on the dashboard", Tokens.Type.LABEL)
        checkbox(showFriends, "Friends")
        checkbox(showContests, "Contests")
    }
    button("What's this?", icon("info"), ButtonVariant.GHOST) {}.popover(Placement.ABOVE) {
        text("Popovers hold anything: text, controls, a small form.", Tokens.Type.BODY, wrap = true).fixedWidth(220)
    }
}
// endregion

// region contextMenu
fun KitBuilder.reportTile(tree: KitTree, delete: () -> Unit) {
    row(gap = 12) {
        // Right click, or Shift+F10 while focused.
        tile(Tokens.Tint.BLUE, icon("chart"), "Nucleus profit", "Right-click me", onClick = {}).contextMenu {
            item("Copy", icon("copy"), "Ctrl C") { }
            submenu("Move to", icon("move")) {
                item("Favorites", icon("pin")) { }
                item("Archive", icon("chest")) { }
            }
            separator()
            item("Locked", icon("lock"), enabled = false) { }
            item("Delete", icon("trash"), "Del", danger = true) { delete() }
        }.sized(260, 76)
        // The same kind of menu from a button, under it.
        iconButton(icon("tools"), "More") {}.also { b ->
            b.onClick = {
                tree.openMenu(b) {
                    item("Pinned", checked = true) { }
                    item("Delete", icon("trash"), danger = true) { delete() }
                }
            }
        }
    }
}
// endregion

// region dialogs
fun KitBuilder.dialogButtons(tree: KitTree, startContest: () -> Unit, resetAll: () -> Unit) {
    row(gap = 10) {
        button("Alert") { tree.alert("Saved", "Your layout is stored on this computer.") }
        button("Confirm", variant = ButtonVariant.ACCENT) {
            tree.confirm("Start a new contest?", "Everyone in your party gets an invite.", "Start") { startContest() }
        }
        tintButton("Reset") {
            tree.confirm("Reset every setting?", "This cannot be undone.", "Reset", danger = true, onCancel = { }) { resetAll() }
        }
    }
}
// endregion

// region dialogBody
private val newName = state("")

fun KitBuilder.renameButton(tree: KitTree, rename: (String) -> Unit) {
    button("Rename…") {
        newName.value = ""
        tree.dialog(
            "Rename profile",
            icon = icon("page"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                // `enabled` is read while the dialog builds: reading .value there re-checks it on every keystroke.
                DialogAction("Rename", DialogRole.PRIMARY, enabled = { newName.value.isNotBlank() }) {
                    rename(newName.peek().trim())
                    true // close; false keeps the dialog open
                },
            ),
        ) {
            textField(newName, "New name")
        }
    }
}
// endregion

// region dialogClose
fun waitDialog(tree: KitTree): KitDialog =
    tree.dialog("Connecting…", "This closes by itself.", actions = listOf(DialogAction("Hide", DialogRole.CANCEL)))

fun connected(dialog: KitDialog) {
    if (dialog.isOpen) dialog.close()
}
// endregion

// region palette
private val trackerOn = state(false)

fun featureItems(openSettings: () -> Unit): List<PaletteItem> = listOf(
    // A switch: keepOpen (below) runs it without closing, then the palette asks for its items again.
    PaletteItem("Run tracker", "Switches", if (trackerOn.peek()) "On · Enter turns it off" else "Off · Enter turns it on", icon("pick")) {
        trackerOn.update { !it }
    },
    PaletteItem("Settings", "Jump to", "General", icon("sliders"), shortcut = "Ctrl ,", keywords = "options config") { openSettings() },
    PaletteItem("Keybinds", "Jump to", "7 commands", icon("keys")) { },
)

fun KitBuilder.searchButton(tree: KitTree, openSettings: () -> Unit) {
    button("Search", icon("search"), ButtonVariant.ACCENT) {
        tree.openPalette(placeholder = "Search features", keepOpen = { it.group == "Switches" }) { _ ->
            featureItems(openSettings)
        }
    }
}
// endregion

// region paletteRanker
// Keep the caller's order and only filter: score 0 for a match, -1 to leave an item out.
val containsRanker: PaletteRanker = PaletteRanker { query, item ->
    if (item.title.contains(query.trim(), ignoreCase = true)) 0 else -1
}

// Or build on the default scores, e.g. ranking a favorite above its equals.
fun favoriteFirst(favorites: Set<String>): PaletteRanker = PaletteRanker { query, item ->
    val s = PaletteRanking.DEFAULT.score(query, item)
    if (s >= 0 && item.title in favorites) s + 1 else s
}
// endregion

// region paletteInline
private val inlineSearch = PaletteState()

fun KitBuilder.inlinePalette(openSettings: () -> Unit) {
    scope {
        palette(inlineSearch, "Search features") { featureItems(openSettings) }.fixedWidth(520)
    }
}
// endregion
