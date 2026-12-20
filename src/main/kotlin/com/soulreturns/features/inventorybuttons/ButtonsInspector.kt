package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButton
import com.soulreturns.features.inventorybuttons.InventoryButtonsScreen.Companion.alpha
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.itemSlot
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.world.item.ItemStack

/**
 * The editor's inspector (spec `mocks/inventory-buttons-kit/`, design "Window"): the selected button (command, icon
 * with the picker, name, "Also in chests and menus"), a selected free spot's quick picks, or, with nothing selected,
 * where the set shows and its button list (hidden buttons included).
 */
internal class ButtonsInspector(private val s: InventoryButtonsScreen) {
    private companion object {
        /** Search matches shown: two rows of the grid. */
        const val MATCHES = 16
    }

    fun KitBuilder.inspector() {
        s.rev.value
        s.setId.value
        val sel = s.sel.value
        val index = s.selectedIndex()
        val spot = s.selectedSpot()?.takeIf { s.free(it) }
        scroll {
            column(gap = 0) {
                if (index >= 0) buttonEditor(index, s.buttons[index]) else if (spot != null) spotEditor(spot) else setOverview()
            }.pad(0, 0, 10, 8)
        }.grow().key("insp:${s.setId.peek()}:$sel")
    }

    // ---------------------------------------------------------------- parts

    private fun KitBuilder.cap(text: String) {
        caption(text.uppercase()).pad(0, 12, 0, 4)
    }

    private fun KitBuilder.hint(text: String) {
        text(text, Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true).pad(2, 4, 2, 0)
    }

    private fun KitBuilder.note(text: String) {
        text(text, Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true).pad(0, 6, 0, 8)
    }

    private fun stackOf(item: String): ItemStack = InventoryButtonIcons.item(item)?.defaultInstance ?: ItemStack.EMPTY

    /** A small notice with a button (a hidden or switched-off button). */
    private fun KitBuilder.warnNote(text: String, action: String, run: () -> Unit) {
        box(Tokens.Radius.CONTROL, alpha(Tokens.Tint.AMBER, 0.08f), alpha(Tokens.Tint.AMBER, 0.3f), gap = 8) {
            icon(icon("warn"), 13, Tokens.Tint.AMBER)
            text(text, Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true).grow().shrinks()
            button(action) { run() }
        }.pad(10, 6, 6, 6)
        gap(h = 8)
    }

    // ---------------------------------------------------------------- the selected button

    private fun KitBuilder.buttonEditor(index: Int, b: InventoryButton) {
        val layout = s.spots()
        val cmd = s.command(b)
        val hidden = layout.isHidden(b.spot)
        val off = layout.isSwitchedOff(b.spot)
        row(gap = 10) {
            itemSlot(InventoryButtonIcons.stack(b), 40)
            column(gap = 2) {
                text(b.label.ifBlank { if (cmd.isEmpty()) "New button" else "/$cmd" }, Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                val where = if (off) "Off: on a screen-edge spot" else if (hidden) "Hidden at GUI scale ${s.guiScale()}" else InventoryButtonSpots.describe(b.spot)
                text(where, Tokens.Type.SMALL, if (hidden || off) Tokens.State.WARN else Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            iconButton(icon("copy"), "Duplicate") { s.duplicate() }.sized(26, 26)
            iconButton(icon("trash"), "Delete") { s.delete(index) }.sized(26, 26)
        }.pad(0, 0, 0, 8)
        if (hidden) warnNote("Its spot does not fit at this GUI scale or sits under the equipment display.", "Place…") { s.tray.show() }
        if (off) warnNote("Screen-edge buttons are off.", "Turn on") { s.setOuter(true) }

        cap("Command")
        textField(cmd, "storage") { v -> s.updateSelected { copy(command = v) } }.also { it.prefix = "/" }.key("cmd$index")
        hint("Sent when you click the button")
        if (cmd.isEmpty()) {
            gap(h = 4)
            flow(gap = 4) {
                for (sc in ButtonShortcuts.all) {
                    box(Tokens.Radius.CONTROL, 0x0AFFFFFF, hoverFill = alpha(Tokens.Accent.BASE, 0.2f), gap = 5) {
                        itemSlot(stackOf(sc.item), 16)
                        text(sc.name, Tokens.Type.SMALL, Tokens.Text.BODY)
                    }.fixedHeight(24).pad(3, 0, 7, 0).tooltip("/${sc.command}").label(sc.name).onClick { s.applyShortcut(sc) }
                }
            }
        }

        cap("Icon")
        if (s.iconPick.value) {
            iconPicker(b)
        } else {
            row(gap = 6) {
                box(Tokens.Radius.CONTROL, 0x40000000, 0x14FFFFFF, hoverRing = alpha(Tokens.Accent.BASE, 0.6f), gap = 7) {
                    itemSlot(InventoryButtonIcons.stack(b), 18)
                    text(b.item.removePrefix("minecraft:").replace('_', ' '), Tokens.Type.LABEL, Tokens.Text.STRONG).shrinks()
                }.fixedHeight(30).pad(5, 0, 9, 0).grow().label("Icon").onClick { s.iconPick.value = true }
                button("Change") { s.iconPick.value = true }
            }
            hint("Or click any item in your inventory, or Change › From a menu")
        }

        cap("Name")
        textField(b.label, "No name: the hover shows the command") { v -> s.updateSelected { copy(label = v) } }.key("name$index")
        hint("Shown when you hover the button")
        gap(h = 8)
        listRow("Also in chests and menus", "Off: only in your own inventory", wrap = true, trailing = {
            toggle(!b.inventoryOnly, "Also in chests and menus") { v -> s.updateSelected { copy(inventoryOnly = !v) } }
        }).label("Also in chests and menus")
    }

    private fun KitBuilder.iconPicker(b: InventoryButton) {
        val q = s.iconQuery
        box(Tokens.Radius.TILE, 0x40000000, 0x0FFFFFFF, horizontal = false, gap = 0) {
            textField(q, "Search items", icon("search")).also { it.autoFocus = true }.key("iconq")
            scope {
                val query = q.value
                val found = InventoryButtonIcons.suggestions(query, MATCHES + 1)
                val hits = found.take(MATCHES)
                if (query.isNotBlank()) {
                    val n = if (found.size > MATCHES) "$MATCHES+ items" else "${hits.size} item${if (hits.size == 1) "" else "s"}"
                    text(if (hits.isEmpty()) "No item matches" else "$n match", Tokens.Type.SMALL, Tokens.Text.SECONDARY).pad(2, 6, 0, 0)
                    iconGrid(hits, b)
                }
            }
            caption("POPULAR", Tokens.Text.SECONDARY).pad(0, 10, 0, 0)
            iconGrid(ButtonShortcuts.popular.map { "minecraft:$it" }, b)
            gap(h = 10)
            source(icon("cursor"), "From your inventory", "Click any item there, SkyBlock heads and textures included", null)
            gap(h = 6)
            source(icon("grid"), "From a menu", "Open any menu, middle-click an item: its look comes here") {
                button("Pick…") { s.pickFromMenu() }
            }
            row {
                spacer()
                button("Close", variant = ButtonVariant.GHOST) { s.iconPick.value = false }
            }.pad(0, 6, 0, 0)
        }.pad(8)
    }

    private fun KitBuilder.iconGrid(ids: List<String>, b: InventoryButton) {
        grid(Track.repeat(8, Track.px(30)), gap = 3) {
            for (id in ids) {
                val stack = stackOf(id)
                if (stack.isEmpty) continue
                itemSlot(stack, 30, markTint = if (id == b.item && b.skin.isEmpty() && b.model.isEmpty()) Tokens.Accent.BASE else 0) { s.setIcon(id) }
                    .key("ic:$id")
            }
        }.pad(0, 6, 0, 0)
    }

    private fun KitBuilder.source(ic: com.soulreturns.soulkit.icon.KitIcon, title: String, sub: String, action: (KitBuilder.() -> Unit)?) {
        box(Tokens.Radius.CONTROL, 0x09FFFFFF, 0x0FFFFFFF, gap = 9) {
            icon(ic, 14, Tokens.Accent.LABEL)
            column(gap = 1) {
                text(title, Tokens.Type.LABEL, Tokens.Text.PRIMARY)
                text(sub, Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
            }.grow().shrinks()
            if (action != null) action()
        }.pad(9, 7, 9, 7).label(title)
    }

    // ---------------------------------------------------------------- a free spot

    private fun KitBuilder.spotEditor(spot: String) {
        row(gap = 10) {
            box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.1f), alpha(Tokens.Accent.BASE, 0.7f)) {}.sized(40, 40)
            column(gap = 2) {
                text("Free spot", Tokens.Type.TITLE, Tokens.Text.STRONG)
                text(InventoryButtonSpots.describe(spot), Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            iconButton(icon("close"), "Close", spin = true) { s.selectSpot(null) }.sized(26, 26)
        }
        note("What should this button open? Icon and name come with it; change them after.")
        cap("Your own command")
        val own = state("")
        val add = { v: String -> v.trim().removePrefix("/").trim().takeIf { it.isNotEmpty() }?.let { s.addAt(spot, it) } }
        row(gap = 6) {
            textField(own, "e.g. warp park, visit Soul_Returns").also { it.prefix = "/" }.onSubmit { add(it) }.key("own:$spot").grow()
            button("Add", variant = ButtonVariant.ACCENT) { add(own.value) }
        }
        cap("Menus")
        quickGrid(spot, ButtonShortcuts.menus)
        cap("Warps")
        quickGrid(spot, ButtonShortcuts.warps)
    }

    private fun KitBuilder.quickGrid(spot: String, list: List<ButtonShortcuts.Shortcut>) {
        grid(Track.repeat(2), gap = 3) {
            for (sc in list) {
                box(Tokens.Radius.CONTROL, 0x0AFFFFFF, hoverFill = alpha(Tokens.Accent.BASE, 0.2f), gap = 7) {
                    itemSlot(stackOf(sc.item), 18)
                    text(sc.name, Tokens.Type.SMALL, Tokens.Text.BODY).shrinks()
                }.fixedHeight(28).pad(5, 0, 7, 0).tooltip("/${sc.command}").label(sc.name).onClick { s.addAt(spot, sc.command, sc.name, sc.item) }
                    .key("q:${sc.command}")
            }
        }
    }

    // ---------------------------------------------------------------- nothing selected

    private fun KitBuilder.setOverview() {
        val d = s.draft
        val layout = s.spots()
        row(gap = 8) {
            text("Where ${d.name} shows", Tokens.Type.TITLE, Tokens.Text.STRONG).grow().shrinks()
            if (!d.isDefault) button("Choose places…") { s.openPlaces() }
        }.fixedHeight(28)
        if (d.isDefault) {
            note("Shows wherever no other set does.")
        } else {
            val places = s.held(d.id)
            if (places.isEmpty()) {
                note("Not used anywhere yet: Default shows instead.")
            } else {
                val here = s.hereSlot()?.let { InventoryButtonProfiles.slotLabel(it) }
                flow(gap = 4) {
                    for (p in places) choiceChip(p, true, if (p == here) icon("pin") else null) { s.openPlaces() }.also { it.marked = p == here }
                }.pad(0, 4, 0, 4)
            }
        }
        row(gap = 5) {
            caption("BUTTONS")
            text("${d.buttons.size}", Tokens.Type.SMALL, Tokens.Text.DIM)
        }.pad(0, 12, 0, 4)
        if (d.buttons.isEmpty()) {
            box(Tokens.Radius.TILE, 0x08FFFFFF, 0x0FFFFFFF, horizontal = false, gap = 6) {
                text("${d.name} has no buttons yet", Tokens.Type.LABEL, Tokens.Text.PRIMARY).alignSelf(Align.CENTER)
                text("Click a free spot in the preview${if (d.isDefault) "." else ", or start from Default."}", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).alignSelf(Align.CENTER)
                val n = s.drafts[0].buttons.size
                if (!d.isDefault && n > 0) button("Copy Default's $n button${if (n == 1) "" else "s"}", variant = ButtonVariant.ACCENT) { s.copyFromDefault() }.alignSelf(Align.CENTER)
            }.pad(14)
            return
        }
        val hiddenN = d.buttons.count { layout.isHidden(it.spot) }
        if (hiddenN > 0) warnNote("$hiddenN button${if (hiddenN == 1) "" else "s"} hidden at GUI scale ${s.guiScale()}", "Place…") { s.tray.show() }
        column(gap = 1) {
            for ((i, b) in d.buttons.withIndex()) {
                val hidden = layout.isHidden(b.spot)
                val off = layout.isSwitchedOff(b.spot)
                val cmd = s.command(b)
                listRow(
                    b.label.ifBlank { "No name" },
                    leading = { itemSlot(InventoryButtonIcons.stack(b), 20) },
                    trailing = {
                        text((if (hidden) "hidden · " else if (off) "off · " else "") + if (cmd.isEmpty()) "no command" else "/$cmd", Tokens.Type.SMALL, if (hidden || off) Tokens.State.WARN else Tokens.Text.SECONDARY).shrinks()
                    },
                ) { s.select(i) }.key("row$i").label((b.label.ifBlank { "/$cmd" }) + if (hidden) ", hidden" else "")
            }
        }
    }
}
