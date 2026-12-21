package com.soulreturns.features.inventorybuttons

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.api.LocationApi
import com.soulreturns.config.ButtonProfile
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.InventoryButton
import com.soulreturns.config.InventoryButtonsConfig
import com.soulreturns.config.InventoryButtonsConfig.Companion.DEFAULT_ID
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.features.inventory.EquipmentDisplay
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_HEIGHT
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_WIDTH
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.contextMenu
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.drawerHost
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.validate
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.util.soulChat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import java.util.UUID

/** Edits all sets as one working copy, saved on any exit. */
class InventoryButtonsScreen(
    private val parent: Screen? = null,
    initialProfile: String = InventoryButtons.liveProfileId(),
    initialSelection: Int = -1,
) : KitScreen(Component.literal("Inventory buttons")) {
    companion object {
        fun open(parent: Screen? = null, profileId: String = InventoryButtons.liveProfileId(), selected: Int = -1) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(InventoryButtonsScreen(parent, profileId, selected)) }
        }

        private const val WIDE = 1160
        private const val TALL = 648
        private const val MARGIN = 12
        private const val RAIL_W = 196
        private const val INSPECTOR_W = 280
        private const val PLACEMENT_KEY = "placement"

        internal fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)
    }

    private enum class Drawer { PLACES, ICON }
    private data class Location(val area: String?, val dungeon: Boolean)

    private val edits = InventoryButtonEdits(cfg.inventoryButtons)
    private val drawer = state<Drawer?>(null)
    private val here = state(location())
    private val notice = state("")
    private val inspector = ButtonsInspector(this)
    private var preview: ButtonsPreview? = null

    override val minLayoutWidth: Int get() = 960

    internal val rev = state(0)
    internal val setId = state(DEFAULT_ID)
    internal val sel = state("")
    internal val moving = state(false)
    internal val dragging = state(false)
    internal val tray = HiddenButtonsTray()
    internal var trashNode: Node? = null

    internal val showOuter: Boolean get() = view().showOuterButtons
    internal val draft: ButtonProfile get() = profile(setId.peek()) ?: defaultProfile()
    internal val buttons: List<InventoryButton> get() = profile(setId.peek())?.buttons ?: defaultButtons
    internal val defaultButtons: List<InventoryButton> get() = view().buttons

    init {
        InventoryButtons.cancelPick()
        setId.value = profile(initialProfile)?.id ?: DEFAULT_ID
        select(initialSelection)
        tree.onEscape = {
            when {
                preview?.cancelDrag() == true -> Unit
                moving.peek() -> cancelMove()
                sel.peek().isNotEmpty() -> selectSpot(null)
                else -> onClose()
            }
        }
    }

    internal fun changed() = rev.update { it + 1 }

    internal fun view(): InventoryButtonsConfig = edits.value

    private fun record(next: InventoryButtonsConfig, message: String = "", field: InventoryButtonEdits.Field? = null): Boolean {
        if (!edits.record(next, InventoryButtonEdits.Position(setId.peek(), sel.peek()), field)) return false
        notice.value = message
        changed()
        return true
    }

    private fun recordButtons(next: List<InventoryButton>, message: String = "", field: InventoryButtonEdits.Field? = null): Boolean {
        val v = view()
        val id = setId.peek()
        return record(
            if (id == DEFAULT_ID) v.copy(buttons = next) else v.copy(profiles = v.profiles.map { if (it.id == id) it.copy(buttons = next) else it }),
            message, field,
        )
    }

    private fun undo() {
        val before = edits.undo() ?: return
        resetTransient()
        setId.value = before.setId
        sel.value = before.selection
        preview?.resetCursor()
        notice.value = "Undone"
        changed()
    }

    private fun profile(id: String): ButtonProfile? = view().profiles.firstOrNull { it.id == id }

    private fun defaultProfile(): ButtonProfile = ButtonProfile(DEFAULT_ID, "Default", defaultButtons)

    private fun setName(id: String): String = profile(id)?.name ?: "Default"

    internal fun liveId(): String = here.value.let { InventoryButtonProfiles.resolve(view(), it.area, it.dungeon) }

    internal fun guiScale(): Int = Minecraft.getInstance().window.guiScale

    internal val invX: Int get() = (width - FRAME_WIDTH) / 2
    internal val invY: Int get() = (height - FRAME_HEIGHT) / 2

    internal fun spots(): InventoryButtonSpots.Layout =
        InventoryButtonSpots.layout(width, height, showOuter = showOuter, blocked = EquipmentDisplay.occupiedRect(width, invX, invY))

    internal fun free(spot: String): Boolean = buttons.none { it.spot == spot }

    internal fun hasFreeSpot(): Boolean = firstFreeSpot() != null

    private fun firstFreeSpot(): String? {
        val buttons = buttons
        return spots().spots.firstOrNull { spot -> buttons.none { it.spot == spot.id } }?.id
    }

    internal fun selectedIndex(): Int {
        val key = sel.peek()
        if (!key.startsWith('b')) return -1
        return Integer.parseInt(key, 1, key.length, 10).takeIf { it in buttons.indices } ?: -1
    }

    internal fun selectedSpot(): String? = sel.peek().takeIf { it.startsWith('s') }?.substring(1)

    internal fun held(id: String): List<String> {
        val v = view()
        return listOfNotNull("Everywhere".takeIf { InventoryButtonProfiles.everywhere(v) == id }) +
            InventoryButtonProfiles.slotsOf(v, id).map(InventoryButtonProfiles::slotLabel)
    }

    internal fun defaultIsFallback(): Boolean = InventoryButtonProfiles.everywhere(view()) == DEFAULT_ID

    private fun whereLine(id: String): String =
        if (id == DEFAULT_ID && defaultIsFallback()) "everywhere else" else held(id).joinToString(", ").ifEmpty { "Not used anywhere yet" }

    private fun location(): Location = Location(SkyblockLocation.area, LocationApi.inDungeon)

    private fun Location.slot(): String? = if (dungeon) InventoryButtonsConfig.RUN_KEY else area?.takeIf { it.isNotBlank() }

    internal fun hereSlot(): String? = here.value.slot()

    override fun tick() {
        super.tick()
        if (here.peek().area != SkyblockLocation.area || here.peek().dungeon != LocationApi.inDungeon) here.value = location()
        if (minecraft?.isWindowActive == false && (moving.peek() || preview?.gestureActive == true)) {
            preview?.cancelDrag()
            cancelMove()
        }
    }

    internal fun select(index: Int) = select(if (index in buttons.indices) "b$index" else "")

    internal fun selectSpot(id: String?) = select(if (id == null) "" else "s$id")

    private fun select(key: String) {
        if (sel.peek() == key) return
        edits.endField()
        cancelMove()
        drawer.value = null
        notice.value = ""
        sel.value = key
    }

    private fun resetTransient() {
        preview?.cancelDrag()
        cancelMove()
        drawer.value = null
        edits.endField()
        tray.reset()
    }

    private fun switchSet(id: String) {
        resetTransient()
        setId.value = id
        sel.value = ""
        notice.value = ""
        preview?.resetCursor()
    }

    internal fun updateSelected(block: InventoryButton.() -> InventoryButton) {
        updateSelected(null, block)
    }

    private fun updateSelected(field: InventoryButtonEdits.Field?, block: InventoryButton.() -> InventoryButton): Boolean {
        val i = selectedIndex()
        if (i < 0) return false
        val prev = buttons[i]
        val next = prev.block()
        if (next == prev) return false
        return recordButtons(buttons.toMutableList().also { it[i] = next }, field = field)
    }

    internal fun editField(field: InventoryButtonEdits.Field, text: String) {
        if (field == InventoryButtonEdits.Field.COMMAND) updateSelected(field) { copy(command = text.trimStart().trimStart('/').trimStart()) }
        else updateSelected(field) { copy(label = text) }
    }

    internal fun endField(field: InventoryButtonEdits.Field) = edits.endField(field)

    private fun noFreeSpot() {
        tree.alert("No free spot", "Every spot at GUI scale ${guiScale()} is taken.")
    }

    private fun addButton() {
        val spot = firstFreeSpot() ?: return noFreeSpot()
        insert(InventoryButton(spot = spot))
    }

    internal fun addAt(spot: String, command: String, name: String = "", item: String? = null) {
        if (spots().at(spot) == null || !free(spot)) return
        val button = InventoryButton(command = command, label = name, spot = spot)
        insert(item?.let(InventoryButtonIcons::canonicalId)?.let { button.copy(item = it) } ?: button)
    }

    private fun insert(button: InventoryButton) {
        recordButtons(buttons + button)
        select(buttons.lastIndex)
    }

    internal fun applyShortcut(shortcut: ButtonShortcuts.Shortcut) = updateSelected {
        val plainIcon = skin.isEmpty() && model.isEmpty() && !glint && item == "minecraft:paper"
        copy(
            command = shortcut.command,
            label = label.ifBlank { shortcut.name },
            item = if (plainIcon) InventoryButtonIcons.canonicalId(shortcut.item) ?: item else item,
        )
    }

    internal fun duplicate() {
        val src = buttons.getOrNull(selectedIndex()) ?: return
        val spot = InventoryButtonSpots.nextTo(spots(), src.spot, ::free) ?: return noFreeSpot()
        insert(src.copy(spot = spot))
    }

    internal fun delete(index: Int = selectedIndex()) {
        if (index !in buttons.indices) return
        val next = buttons.toMutableList().also { it.removeAt(index) }
        if (!recordButtons(next)) return
        selectSpot(null)
        notice.value = "Button deleted"
    }

    internal fun moveTo(index: Int, target: String) {
        val b = buttons.getOrNull(index) ?: return
        if (b.spot == target) return
        val other = buttons.indexOfFirst { it.spot == target }
        val next = buttons.toMutableList()
        if (other >= 0) next[other] = next[other].copy(spot = b.spot)
        next[index] = b.copy(spot = target)
        recordButtons(next, if (other >= 0) "Buttons swapped" else "Button moved")
    }

    internal fun startMove() {
        if (selectedIndex() < 0) return
        edits.endField()
        tray.reset()
        notice.value = ""
        preview?.resetCursor()
        moving.value = true
        tree.requestFocus(PLACEMENT_KEY, true)
    }

    internal fun place(target: String) {
        if (!moving.peek()) return
        val index = selectedIndex()
        val b = buttons.getOrNull(index) ?: return cancelMove()
        val layout = spots()
        if (layout.at(target) == null) return
        if (layout.at(b.spot) == null && !free(target)) {
            notice.value = "That spot is taken. Choose a free spot."
            return
        }
        moveTo(index, target)
        moving.value = false
    }

    private fun cancelMove() {
        if (!moving.peek()) return
        moving.value = false
        notice.value = ""
    }

    internal fun openIconPicker() {
        preview?.cancelDrag()
        cancelMove()
        edits.endField()
        drawer.value = Drawer.ICON
    }

    internal fun setIcon(item: String) {
        val id = InventoryButtonIcons.canonicalId(item) ?: return
        updateSelected { copy(item = id, skin = "", model = "", glint = false) }
        closeDrawer()
    }

    internal fun pickFromMenu() {
        val target = selectedIndex()
        if (target < 0) return
        val set = setId.peek()
        minecraft?.gui?.setScreen(null)
        InventoryButtons.startPick(set, target)
        soulChat("Middle-click an item in any menu to use its look as the button icon. /soul buttons cancels.")
    }

    internal fun setOuter(on: Boolean) {
        cancelMove()
        if (!record(view().copy(showOuterButtons = on))) return
        if (selectedSpot()?.let { spots().at(it) == null } == true) selectSpot(null)
    }

    internal fun command(b: InventoryButton): String = b.command.trim().trimStart('/').trimStart()

    internal fun buttonName(b: InventoryButton): String = b.label.ifBlank { command(b).let { if (it.isEmpty()) "New button" else "/$it" } }

    private fun newId(): String {
        while (true) {
            val id = UUID.randomUUID().toString().substring(0, 8)
            if (profile(id) == null) return id
        }
    }

    private fun nameTaken(name: String, except: String? = null): Boolean =
        name.equals("Default", ignoreCase = true) || view().profiles.any { it.id != except && it.name.equals(name, ignoreCase = true) }

    private fun prompt(title: String, action: String, initial: String, except: String? = null, done: (String) -> Unit) {
        val name = state(initial)
        fun valid(value: String): Boolean = value.isNotEmpty() && !nameTaken(value, except) && (except == null || value != initial)
        tree.dialog(
            title, icon = icon("list"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction(action, DialogRole.PRIMARY, enabled = { valid(name.value.trim()) }) {
                    done(name.peek().trim())
                    true
                },
            ),
        ) {
            formField("Name") {
                textField(name).validate { if (nameTaken(it.trim(), except)) "This name is in use." else null }
            }
        }
    }

    private fun newSet() = prompt("New set", "Create", "") { name -> addSet(name, emptyList()) }

    private fun addSet(name: String, buttons: List<InventoryButton>) {
        val d = ButtonProfile(newId(), name, buttons)
        val v = view()
        record(v.copy(profiles = v.profiles + d))
        openPlaces(d.id)
    }

    private fun renameSet(d: ButtonProfile) = prompt("Rename ${d.name}", "Rename", d.name, d.id) { name ->
        val v = view()
        record(v.copy(profiles = v.profiles.map { if (it.id == d.id) it.copy(name = name) else it }))
    }

    private fun duplicateSet(d: ButtonProfile) {
        var n = 2
        while (nameTaken("${d.name} $n")) n++
        addSet("${d.name} $n", d.buttons)
    }

    private fun deleteSet(d: ButtonProfile) {
        val count = d.buttons.size
        val details = buildString {
            if (count > 0) append("Its $count button${if (count == 1) " will" else "s will"} also be deleted. ")
            if (InventoryButtonProfiles.everywhere(view()) == d.id) append("Default takes over Everywhere. ")
            append("Its specific places will follow Everywhere.")
        }
        tree.confirm("Delete ${d.name}?", details, "Delete set", danger = true) {
            record(InventoryButtonProfiles.withoutProfile(view(), d.id))
            if (setId.peek() == d.id) switchSet(DEFAULT_ID)
            notice.value = "Set deleted"
        }
    }

    internal fun copyFromDefault() {
        if (setId.peek() != DEFAULT_ID && buttons.isEmpty()) recordButtons(defaultButtons)
    }

    private fun useEverywhere(id: String) {
        record(InventoryButtonProfiles.useEverywhere(view(), id))
    }

    private fun toggleSlot(slot: String?, id: String) {
        val v = view()
        record(
            if (slot == null) InventoryButtonProfiles.useEverywhere(v, if (InventoryButtonProfiles.everywhere(v) == id) DEFAULT_ID else id)
            else if (InventoryButtonProfiles.owner(v, slot) == id) InventoryButtonProfiles.release(v, slot)
            else InventoryButtonProfiles.useIn(v, slot, id),
        )
    }

    private fun confirmRevert() {
        tree.confirm("Revert edits?", "Undo every change since opening, in all sets?", "Revert", danger = true) {
            val id = setId.peek()
            if (record(edits.opening)) {
                switchSet(profile(id)?.id ?: DEFAULT_ID)
                notice.value = "Reverted"
            }
        }
    }

    override fun KitBuilder.build() {
        val winW = minOf(WIDE, (tree.width - 2 * MARGIN).coerceAtLeast(0))
        val winH = minOf(TALL, (tree.height - 2 * MARGIN).coerceAtLeast(0))
        center {
            surface(SurfaceStyle.WINDOW) {
                scope {
                    val page = drawer.value
                    drawerHost(page != null, ::closeDrawer, width = 310, inset = 6, drawer = {
                        if (page == Drawer.ICON) with(inspector) { iconPicker() }
                        else if (page == Drawer.PLACES) places()
                    }) {
                        row(align = Align.STRETCH) {
                            windowRail(RAIL_W) { scope { rail() }.grow() }
                            column(gap = 12) {
                                scope { header() }
                                row(gap = 14, align = Align.STRETCH) {
                                    column(gap = 6) {
                                        add(ButtonsPreview(this@InventoryButtonsScreen).also { preview = it }).grow().key(PLACEMENT_KEY)
                                        scope { previewFooter() }
                                    }.grow()
                                    scope { with(inspector) { inspector() } }.fixedWidth(INSPECTOR_W).key("inspector")
                                }.grow()
                            }.pad(14).grow()
                        }.grow()
                    }.grow()
                }.grow()
            }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.rail() {
        rev.value
        val current = setId.value
        val live = liveId()
        scroll {
            column(gap = 16) {
                row(gap = 8) {
                    icon(icon("grid"), 16, Tokens.Accent.LIGHT)
                    text("Inventory buttons", Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                }
                column(gap = 4) {
                    button("Settings", icon("left"), ButtonVariant.GHOST) { backToSettings() }.alignSelf(Align.START)
                    caption("Sets").pad(0, 4, 0, 1)
                    setRow(defaultProfile(), current, live)
                    for (set in view().profiles) setRow(set, current, live)
                    railItem("New set", icon("plus")) { newSet() }.key("new-set")
                }
                profile(current)?.let { setActions(it) }
            }.pad(9, 16, 5, 12)
        }.grow()
    }

    private fun KitBuilder.setRow(d: ButtonProfile, current: String, live: String) {
        val where = whereLine(d.id)
        val row = railItem(d.name, icon = null, selected = d.id == current, sub = where,
            leading = { badge(d.buttons.size, Tokens.Accent.LIGHT, solid = false) },
            trailing = { if (d.id == live) chip("Live", Tokens.Tint.GREEN) },
        ) { switchSet(d.id) }.key("set:${d.id}").tooltip(where)
        if (d.id != DEFAULT_ID) row.contextMenu {
            item("Use everywhere", icon("map"), checked = InventoryButtonProfiles.everywhere(view()) == d.id) { useEverywhere(d.id) }
            item("Choose places…", icon("pin")) { openPlaces(d.id) }
            item("Rename…", icon("page")) { renameSet(d) }
            item("Duplicate", icon("copy")) { duplicateSet(d) }
            separator()
            item("Delete set…", icon("trash"), danger = true) { deleteSet(d) }
        }
    }

    private fun KitBuilder.setActions(d: ButtonProfile) {
        column(gap = 4) {
            caption(d.name).shrinks()
            listRow("Use everywhere", icon = icon("map"), selected = InventoryButtonProfiles.everywhere(view()) == d.id) { useEverywhere(d.id) }
            listRow("Choose places…", icon = icon("pin")) { openPlaces(d.id) }
            listRow("Rename…", icon = icon("page")) { renameSet(d) }
            listRow("Duplicate", icon = icon("copy")) { duplicateSet(d) }
            button("Delete set…", icon("trash"), ButtonVariant.GHOST) { deleteSet(d) }.alignSelf(Align.START)
        }
    }

    private fun backToSettings() {
        val back = parent
        minecraft?.setScreenAndShow(if (back is SoulConfigScreen) back else SoulConfigScreen.forFeature(back, "invbuttons"))
    }

    private fun KitBuilder.header() {
        rev.value
        val id = setId.value
        val live = id == liveId()
        val location = here.value
        val sub = if (live) location.slot()?.let(InventoryButtonProfiles::slotLabel) ?: whereLine(id) else whereLine(id)
        row(gap = 9) {
            column(gap = 1) {
                row(gap = 6) {
                    text(setName(id), Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                    if (live) chip("Live here", Tokens.Tint.GREEN)
                }
                text(sub, Tokens.Type.SMALL, Tokens.Text.SECONDARY).shrinks()
            }.grow().shrinks()
            segmented(listOf("Inventory", "Whole screen"), if (showOuter) 1 else 0, "Screen-edge buttons") { setOuter(it == 1) }
                .tooltip("Whole screen: buttons may also sit along the screen edges")
            button("Undo", icon("restart")) { undo() }.enabled(edits.canUndo).tooltip("Undo the last edit (Ctrl Z)")
            button("Revert", variant = ButtonVariant.GHOST) { confirmRevert() }.enabled(view() != edits.opening)
                .tooltip("Undo every change since opening, in all sets")
            button("Add button", icon("plus"), ButtonVariant.ACCENT) { addButton() }.enabled(hasFreeSpot())
            button("Done") { onClose() }
        }.fixedHeight(34)
    }

    private fun KitBuilder.previewFooter() {
        if (dragging.value) {
            trashNode = box(Tokens.Radius.CONTROL, alpha(Tokens.State.DANGER, 0.24f), alpha(Tokens.State.DANGER, 0.45f), gap = 7) {
                spacer()
                icon(icon("trash"), 13, Tokens.State.DANGER)
                text("Drop here to delete", Tokens.Type.SMALL, Tokens.Text.STRONG)
                spacer()
            }.fixedHeight(30).pad(0, 6, 0, 0).key("trash")
            return
        }
        rev.value
        sel.value
        val selected = buttons.getOrNull(selectedIndex())
        val status = notice.value
        trashNode = row(gap = 6) {
            if (moving.value && selected != null) {
                column(gap = 1) {
                    text("Move ${buttonName(selected)}", Tokens.Type.LABEL, Tokens.Text.STRONG).shrinks()
                    val help = if (spots().at(selected.spot) != null) "Click a spot to move or swap" else "Choose a free spot"
                    text(status.ifEmpty { "$help · Arrows + Enter" }, Tokens.Type.SMALL, Tokens.Text.SECONDARY).shrinks()
                }.grow().shrinks()
                button("Cancel") { cancelMove() }
            } else {
                val help = if (selected == null) "Click a free spot to add a button" else "Drag to move · M to choose a spot · Del to remove"
                text(status.ifEmpty { help }, Tokens.Type.DETAIL, Tokens.Text.SECONDARY).grow().shrinks()
                if (status.isEmpty()) {
                    kbd("Arrows")
                    text("Browse spots", Tokens.Type.SMALL, Tokens.Text.DIM)
                }
            }
        }.fixedHeight(30)
    }

    internal fun openPlaces(id: String = setId.peek()) {
        if (id == DEFAULT_ID) return
        if (setId.peek() != id) switchSet(id)
        preview?.cancelDrag()
        cancelMove()
        edits.endField()
        drawer.value = Drawer.PLACES
    }

    internal fun closeDrawer() {
        drawer.value = null
    }

    internal fun KitBuilder.drawerTitle(title: String) {
        row(gap = 6) {
            text(title, Tokens.Type.TITLE, Tokens.Text.STRONG).grow().shrinks()
            button("Preview", icon("left")) { closeDrawer() }
        }
    }

    private fun KitBuilder.places() {
        scope {
            rev.value
            val d = draft
            val v = view()
            val here = hereSlot()
            column(gap = 10) {
                drawerTitle("Where ${d.name} shows")
                scroll {
                    column(gap = 6) {
                        val where = here?.let { "You're in ${InventoryButtonProfiles.slotLabel(it)}. " }.orEmpty()
                        text("${where}One set per place. Selecting another set's place moves it to ${d.name}.", wrap = true).breakAnywhere = true
                        fun KitBuilder.placeChip(title: String, slot: String?) {
                            val owner = if (slot == null) InventoryButtonProfiles.everywhere(v) else InventoryButtonProfiles.owner(v, slot)
                            val mine = owner == d.id
                            val isHere = slot != null && slot == here
                            val note = owner?.takeUnless { mine }?.let(::setName)
                            choiceChip(title, mine, if (mine) icon("check") else if (isHere) icon("pin") else null, note) { toggleSlot(slot, d.id) }
                                .also { it.marked = isHere }
                                .let { if (isHere) it.tooltip("You're here") else it }
                                .key("chip:${slot ?: "*"}")
                        }
                        caption("Every place").pad(0, 5, 0, 0)
                        flow(gap = 4) { placeChip("Everywhere", null) }
                        val extra = v.activeByArea.keys + v.seenAreas + cfg.inventoryButtons.seenAreas
                        for ((group, areas) in InventoryButtonProfiles.pickerGroups(extra)) {
                            caption(group).pad(0, 5, 0, 0)
                            flow(gap = 4) {
                                if (group == "Dungeons") placeChip(InventoryButtonProfiles.DUNGEON_RUN, InventoryButtonsConfig.RUN_KEY)
                                for (area in areas) placeChip(area, area)
                            }
                        }
                    }.pad(2, 0, 6, 5)
                }.grow()
            }.grow().pad(12)
        }.grow()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val focus = tree.focused
        if (!tree.hasOverlay && drawer.peek() == null && preview?.gestureActive != true && focus?.takesText != true && focus?.capturesKeys != true) {
            val mods = KitInput.mods(event.modifiers())
            val commandMod = mods and (Keys.CTRL or Keys.SUPER) != 0
            when (event.key()) {
                InputConstants.KEY_Z -> if (commandMod && mods and (Keys.SHIFT or Keys.ALT) == 0) {
                    undo()
                    return true
                }
                InputConstants.KEY_M -> if (mods == 0 && !moving.peek() && selectedIndex() >= 0) {
                    startMove()
                    return true
                }
                InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> if (mods == 0 && !moving.peek() && selectedIndex() >= 0) {
                    delete()
                    return true
                }
            }
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    override fun removed() {
        val next = view()
        if (next != edits.opening) ConfigManager.update {
            copy(inventoryButtons = inventoryButtons.copy(
                buttons = next.buttons,
                profiles = next.profiles,
                activeEverywhere = next.activeEverywhere,
                activeByArea = next.activeByArea,
                showOuterButtons = next.showOuterButtons,
            ))
        }
        super.removed()
    }
}
