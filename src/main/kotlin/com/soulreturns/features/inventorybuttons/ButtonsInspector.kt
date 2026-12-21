package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButton
import com.soulreturns.config.InventoryButtonsConfig.Companion.DEFAULT_ID
import com.soulreturns.features.inventorybuttons.InventoryButtonEdits.Field
import com.soulreturns.features.inventorybuttons.InventoryButtonIcons.ItemLook
import com.soulreturns.features.inventorybuttons.InventoryButtonsScreen.Companion.alpha
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.itemSlot
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

internal class ButtonsInspector(private val s: InventoryButtonsScreen) {
    fun KitBuilder.inspector() {
        s.rev.value
        val set = s.setId.value
        val selection = s.sel.value
        val index = s.selectedIndex()
        val spot = s.selectedSpot()?.takeIf(s::free)
        scroll {
            column(gap = 10) {
                when {
                    index >= 0 -> buttonEditor(index, s.buttons[index])
                    spot != null -> spotEditor(spot)
                    else -> setOverview()
                }
            }.pad(0, 0, 6, 6)
        }.grow().key("inspector:$set:$selection")
    }

    private fun stackOf(item: String): ItemStack = InventoryButtonIcons.item(item)?.defaultInstance ?: ItemStack.EMPTY

    private fun KitBuilder.buttonsBack() {
        button("Buttons", variant = ButtonVariant.GHOST) { s.selectSpot(null) }
    }

    private fun KitBuilder.warning(text: String, action: String? = null, run: () -> Unit = {}) {
        box(Tokens.Radius.CONTROL, alpha(Tokens.Tint.AMBER, 0.08f), alpha(Tokens.Tint.AMBER, 0.3f), gap = 7) {
            icon(icon("warn"), 13, Tokens.Tint.AMBER)
            text(text, Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true).grow().shrinks()
            if (action != null) button(action, onClick = run)
        }.pad(6)
    }

    private fun KitBuilder.buttonEditor(index: Int, b: InventoryButton) {
        val layout = s.spots()
        val command = s.command(b)
        val hidden = layout.isHidden(b.spot)
        val off = layout.isSwitchedOff(b.spot)
        val stack = InventoryButtonIcons.stack(b)
        val hasRoom = s.hasFreeSpot()
        row(gap = 9) {
            itemSlot(stack, 36)
            column(gap = 2) {
                text(s.buttonName(b), Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                val where = when {
                    off -> "Screen-edge buttons are off."
                    hidden -> "Hidden at GUI scale ${s.guiScale()}"
                    else -> InventoryButtonSpots.describe(b.spot)
                }
                text(where, Tokens.Type.DETAIL, if (hidden || off) Tokens.State.WARN else Tokens.Text.DIM, wrap = true).shrinks()
            }.grow().shrinks()
            buttonsBack()
        }
        if (off) {
            button("Turn on") { s.setOuter(true) }.alignSelf(Align.START)
        } else if (hidden) {
            warning("Its spot doesn't fit or sits under the equipment display.")
        }
        flow(gap = 6) {
            button(if (hidden || off) "Place…" else "Move", icon("move")) { s.startMove() }
                .enabled(hasRoom || (!hidden && !off)).tooltip("Choose a spot (M)")
            button("Duplicate", icon("copy")) { s.duplicate() }.enabled(hasRoom)
            button("Delete", icon("trash"), ButtonVariant.GHOST) { s.delete(index) }
        }
        formField("Command") {
            add(EditField(s, Field.COMMAND, command)).also { it.prefix = "/"; it.placeholder = "storage" }.key("command")
        }
        if (command.isEmpty()) quickGrid(ButtonShortcuts.all) { s.applyShortcut(it) }
        formField("Name", "Shown when you hover the button") {
            add(EditField(s, Field.NAME, b.label)).also { it.placeholder = "Show the command on hover" }.key("name")
        }
        column(gap = 4) {
            text("Icon", Tokens.Type.TOOL_TITLE, Tokens.Text.STRONG)
            row(gap = 7) {
                itemSlot(stack, 26)
                text(stack.hoverName.string, Tokens.Type.BODY).grow().shrinks()
                button("Change") { s.openIconPicker() }
            }
            text("Or click an item in the preview to copy its look.", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
        }
        listRow("Also in chests and menus", if (b.inventoryOnly) "Off: only in your own inventory" else "On", wrap = true, trailing = {
            toggle(!b.inventoryOnly, "Also in chests and menus") { on -> s.updateSelected { copy(inventoryOnly = !on) } }
        })
    }

    fun KitBuilder.iconPicker() {
        val current = s.buttons.getOrNull(s.selectedIndex()) ?: return
        val selected = ItemLook(current.item, current.skin, current.model, current.glint)
        val query = state("")
        column(gap = 10) {
            with(s) { drawerTitle("Change icon") }
            scroll {
                column(gap = 10) {
                    button("From a menu", icon("grid")) { s.pickFromMenu() }.alignSelf(Align.START)
                        .tooltip("Open any menu and middle-click an item to copy its look")
                    formField("Search items") { textField(query, icon = icon("search")).key("icon-search") }
                    scope {
                        val search = query.value.trim().replace(' ', '_')
                        val ids = if (search.isEmpty()) ButtonShortcuts.popular.map { "minecraft:$it" }
                            else InventoryButtonIcons.suggestions(search, 16)
                        caption(if (search.isEmpty()) "Popular" else if (ids.isEmpty()) "No item matches" else "Matches").pad(0, 0, 0, 5)
                        if (ids.isNotEmpty()) grid(Track.repeat(7, Track.px(30)), gap = 5) {
                            for (id in ids) {
                                val stack = stackOf(id)
                                if (!stack.isEmpty) itemSlot(stack, 30, markTint = mark(selected == ItemLook(id))) { s.setIcon(id) }.key(id)
                            }
                        }
                    }
                    caption("From your inventory")
                    inventoryIcons(selected)
                }.pad(2, 0, 6, 5)
            }.grow()
        }.grow().pad(12)
    }

    private fun KitBuilder.inventoryIcons(selected: ItemLook) {
        val items = LinkedHashMap<ItemLook, ItemStack>()
        val slots = Minecraft.getInstance().player?.inventoryMenu?.slots
        if (slots != null) for (slot in slots) {
            val stack = slot.item
            if (slot.isActive && !stack.isEmpty) items.putIfAbsent(InventoryButtonIcons.look(stack), stack)
        }
        if (items.isEmpty()) {
            text("No items in your inventory.", Tokens.Type.SMALL, Tokens.Text.DIM)
            return
        }
        grid(Track.repeat(7, Track.px(30)), gap = 5) {
            for ((look, stack) in items) itemSlot(stack, 30, markTint = mark(selected == look)) {
                s.updateSelected { copy(item = look.item, skin = look.skin, model = look.model, glint = look.glint) }
                s.closeDrawer()
            }
        }
    }

    private fun mark(selected: Boolean): Int = if (selected) Tokens.Accent.BASE else 0

    private fun KitBuilder.spotEditor(spot: String) {
        row(gap = 6) {
            column(gap = 2) {
                text("Free spot", Tokens.Type.TITLE, Tokens.Text.STRONG)
                text(InventoryButtonSpots.describe(spot), Tokens.Type.DETAIL, Tokens.Text.DIM).shrinks()
            }.grow().shrinks()
            buttonsBack()
        }
        val own = state("")
        fun command(text: String): String = text.trim().trimStart('/').trim()
        fun add(text: String) {
            val value = command(text)
            if (value.isNotEmpty()) s.addAt(spot, value)
        }
        column(gap = 4) {
            text("Your own command", Tokens.Type.TOOL_TITLE, Tokens.Text.STRONG)
            row(gap = 6) {
                textField(own, "e.g. warp park").also { it.prefix = "/" }.label("Your own command")
                    .onSubmit(::add).key("own-command").grow()
                scope {
                    button("Add", variant = ButtonVariant.ACCENT) { add(own.peek()) }.enabled(command(own.value).isNotEmpty())
                }
            }
        }
        caption("Menus")
        quickGrid(ButtonShortcuts.menus) { s.addAt(spot, it.command, it.name, it.item) }
        caption("Warps")
        quickGrid(ButtonShortcuts.warps) { s.addAt(spot, it.command, it.name, it.item) }
    }

    private fun KitBuilder.quickGrid(shortcuts: List<ButtonShortcuts.Shortcut>, pick: (ButtonShortcuts.Shortcut) -> Unit) {
        grid(Track.repeat(2), gap = 3) {
            for (shortcut in shortcuts) {
                listRow(shortcut.name, leading = { itemIcon(stackOf(shortcut.item), 14) }) { pick(shortcut) }
                    .tooltip("/${shortcut.command}").key(shortcut.command)
            }
        }
    }

    private fun KitBuilder.setOverview() {
        val set = s.draft
        val buttons = set.buttons
        val isDefault = set.id == DEFAULT_ID
        val description = if (isDefault && s.defaultIsFallback()) "Shows wherever no other set does."
            else s.held(set.id).joinToString(", ").ifEmpty { "Not used anywhere yet" }
        text("Where ${set.name} shows", Tokens.Type.TITLE, Tokens.Text.STRONG, wrap = true).breakAnywhere = true
        text(description, Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true)
        if (!isDefault) button("Choose places…") { s.openPlaces() }.alignSelf(Align.START)
        caption("Buttons · ${buttons.size}")
        if (buttons.isEmpty()) {
            text("${set.name} has no buttons yet", Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true).breakAnywhere = true
            val count = s.defaultButtons.size
            if (!isDefault && count > 0) {
                button("Copy Default's $count button${if (count == 1) "" else "s"}") { s.copyFromDefault() }.alignSelf(Align.START)
            }
            return
        }
        val layout = s.spots()
        val hidden = buttons.count { layout.isHidden(it.spot) }
        if (hidden > 0) warning("$hidden button${if (hidden == 1) "" else "s"} hidden at GUI scale ${s.guiScale()}", "Place…") { s.tray.show() }
        column(gap = 1) {
            for ((index, b) in buttons.withIndex()) {
                val command = s.command(b)
                val name = s.buttonName(b)
                val where = when {
                    layout.isHidden(b.spot) -> "hidden"
                    layout.isSwitchedOff(b.spot) -> "off"
                    else -> null
                }
                val detail = where ?: if (command.isEmpty()) "no command" else "/$command"
                listRow(name, leading = { itemIcon(InventoryButtonIcons.stack(b), 16) }, trailing = {
                    text(detail, Tokens.Type.SMALL, if (where == null) Tokens.Text.SECONDARY else Tokens.State.WARN).shrinks()
                }) { s.select(index) }.label("$name, $detail").tooltip("$name · $detail").key("button:$index")
            }
        }
    }

    private class EditField(private val s: InventoryButtonsScreen, private val field: Field, value: String) :
        TextField(value, { s.editField(field, it) }) {
        override fun blurred() = s.endField(field)
    }
}
