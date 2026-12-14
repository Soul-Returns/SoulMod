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
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.ToastAction
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.util.soulChat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import java.util.UUID
import kotlin.math.min

/**
 * The inventory buttons editor (`/soul buttons`, Settings › Inventory buttons, or right-click a button in game). Spec
 * `mocks/inventory-buttons-kit/`, design "Window"; behavior rule://inventory "Inventory buttons".
 *
 * The Settings window family: a rail with the button sets (count, where each is used, a green dot for the set live
 * here, "+ New set") and the "Screen-edge buttons" switch; a page with the set's header (name, Live here, where it
 * shows, the set menu, Inventory / Whole screen, Revert, Add button, Done), the live inventory with every free spot
 * ([ButtonsPreview]) and the inspector ([ButtonsInspector]): the selected button, a selected free spot's quick picks,
 * or where the set shows plus its button list.
 *
 * Edits go to a working copy of every set and of which set is used where; it is saved when the screen goes away
 * (Done, Escape, or anything that replaces it). Revert puts it back to how it was on opening. Stored names stay
 * "profile" ([ButtonProfile]); every text on screen says "set".
 */
class InventoryButtonsScreen(
    private val parent: Screen? = null,
    initialProfile: String = InventoryButtons.liveProfileId(),
    initialSelection: Int = -1,
) : KitScreen(Component.literal("Inventory buttons")) {
    companion object {
        /** Open on [profileId] ([DEFAULT_ID] = Default), [selected] button pre-selected. */
        fun open(parent: Screen? = null, profileId: String = InventoryButtons.liveProfileId(), selected: Int = -1) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(InventoryButtonsScreen(parent, profileId, selected)) }
        }

        private const val WIDE = 1160
        private const val TALL = 648
        private const val MARGIN = 12
        private const val RAIL_W = 210
        private const val INSPECTOR_W = 300
        private const val UNDO_MS = 5000
        internal const val PLACES_KEY = "places"
        internal const val INSPECTOR_KEY = "inspector"

        internal fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)
    }

    /** One set in the working copy; [DEFAULT_ID] is Default. */
    internal class Draft(val id: String, var name: String, val buttons: MutableList<InventoryButton>) {
        val isDefault: Boolean get() = id == DEFAULT_ID

        fun profile(): ButtonProfile = ButtonProfile(id, name, buttons.toList())
    }

    private val original = cfg.inventoryButtons
    internal val drafts = ArrayList<Draft>()
    private var everywhere = DEFAULT_ID
    private val byArea = LinkedHashMap<String, String>()
    internal var showOuter = original.showOuterButtons
        private set

    // ---------------------------------------------------------------- state

    /** Bumped on every edit of the working copy: scopes that show it rebuild. */
    internal val rev = state(0)

    /** The set being edited. */
    internal val setId = state(DEFAULT_ID)

    /** The selection: "" none, "b<index>" a button of the set, "s<spot id>" a free spot. */
    internal val sel = state("")

    /** The icon picker is open on the selected button. */
    internal val iconPick = state(false)

    /** The icon picker's search. */
    internal val iconQuery = state("")

    /** Whole screen (true) or the inventory with both rings (false). */
    internal val wholeScreen = state(false)

    /** A button is being dragged: the key row is the trash then. */
    internal val dragging = state(false)

    /** The trash drop zone while [dragging] (the preview drops onto it). */
    internal var trashNode: Node? = null

    internal val tray = HiddenButtonsTray()
    private val toasts = KitToasts()
    private var setMenuButton: Node? = null

    init {
        tree.replayIfFresh = true
        InventoryButtons.cancelPick()
        load()
        val start = drafts.firstOrNull { it.id == initialProfile } ?: drafts[0]
        setId.value = start.id
        if (initialSelection in start.buttons.indices) select(initialSelection)
    }

    private fun load() {
        drafts.clear()
        drafts.add(Draft(DEFAULT_ID, "Default", original.buttons.toMutableList()))
        for (p in original.profiles) drafts.add(Draft(p.id, p.name, p.buttons.toMutableList()))
        everywhere = original.activeEverywhere
        byArea.clear()
        byArea.putAll(original.activeByArea)
        showOuter = original.showOuterButtons
    }

    internal fun changed() = rev.update { it + 1 }

    // ---------------------------------------------------------------- model

    /** The working copy as a config, for the pure helpers. */
    internal fun view(): InventoryButtonsConfig = original.copy(
        buttons = drafts[0].buttons.toList(),
        profiles = drafts.drop(1).map { it.profile() },
        activeEverywhere = everywhere,
        activeByArea = byArea.toMap(),
        showOuterButtons = showOuter,
    )

    private fun apply(next: InventoryButtonsConfig) {
        everywhere = next.activeEverywhere
        byArea.clear()
        byArea.putAll(next.activeByArea)
        changed()
    }

    internal val draft: Draft get() = drafts.firstOrNull { it.id == setId.peek() } ?: drafts[0]

    internal val buttons: MutableList<InventoryButton> get() = draft.buttons

    internal fun liveId(): String = InventoryButtonProfiles.resolve(view(), SkyblockLocation.area, LocationApi.inDungeon)

    internal fun guiScale(): Int = Minecraft.getInstance().window.guiScale

    internal val invX: Int get() = (width - FRAME_WIDTH) / 2
    internal val invY: Int get() = (height - FRAME_HEIGHT) / 2

    /** Every spot of the screen this editor previews: the real window at the current GUI scale. */
    internal fun spots(): InventoryButtonSpots.Layout =
        InventoryButtonSpots.layout(width, height, showOuter = showOuter, blocked = EquipmentDisplay.occupiedRect(width, invX, invY))

    internal fun free(spot: String): Boolean = buttons.none { it.spot == spot }

    internal fun selectedIndex(): Int = sel.peek().takeIf { it.startsWith("b") }?.substring(1)?.toIntOrNull()?.takeIf { it in buttons.indices } ?: -1

    internal fun selectedSpot(): String? = sel.peek().takeIf { it.startsWith("s") }?.substring(1)

    /** What [id] holds, as shown: "Everywhere" first, then the dungeon run, then areas. */
    internal fun held(id: String): List<String> {
        val v = view()
        return listOfNotNull("Everywhere".takeIf { InventoryButtonProfiles.everywhere(v) == id }) +
            InventoryButtonProfiles.slotsOf(v, id).map { InventoryButtonProfiles.slotLabel(it) }
    }

    internal fun whereLine(d: Draft): String = if (d.isDefault) "everywhere else" else held(d.id).joinToString(", ").ifEmpty { "not used" }

    /** The slot "here" stands for: the dungeon run while in one, else the current area. */
    internal fun hereSlot(): String? = if (LocationApi.inDungeon) InventoryButtonsConfig.RUN_KEY else SkyblockLocation.area?.takeIf { it.isNotBlank() }

    internal fun setName(id: String): String = drafts.firstOrNull { it.id == id }?.name ?: "Default"

    // ---------------------------------------------------------------- selection

    internal fun select(index: Int) {
        iconPick.value = false
        iconQuery.value = ""
        sel.value = if (index in buttons.indices) "b$index" else ""
        // A button on a spot the current view leaves out switches the view to the whole screen.
        val b = buttons.getOrNull(index) ?: return
        if (!wholeScreen.peek() && InventoryButtonSpots.isOuter(b.spot) && spots().at(b.spot) != null) wholeScreen.value = true
    }

    internal fun selectSpot(id: String?) {
        iconPick.value = false
        sel.value = if (id == null) "" else "s$id"
    }

    private fun switchSet(id: String) {
        if (setId.peek() == id) return
        setId.value = id
        tray.reset()
        selectSpot(null)
        tree.close(PLACES_KEY)
    }

    // ---------------------------------------------------------------- button edits

    internal fun updateSelected(block: InventoryButton.() -> InventoryButton) {
        val i = selectedIndex()
        if (i < 0) return
        buttons[i] = buttons[i].block()
        changed()
    }

    private fun noFreeSpot() {
        tree.alert("No free spot", "Every spot at GUI scale ${guiScale()} is taken.")
    }

    /** "+ Add button": a blank button on the first free spot in placement order, selected. */
    internal fun addButton() {
        val spot = spots().spots.firstOrNull { free(it.id) }?.id ?: return noFreeSpot()
        insert(InventoryButton(spot = spot))
    }

    /** A free spot's quick pick or own command: a button on [spot] with its name and icon. */
    internal fun addAt(spot: String, command: String, name: String = "", item: String? = null) {
        if (!free(spot)) return
        insert(InventoryButton(command = command, label = name, item = item?.let { InventoryButtonIcons.canonicalId(it) } ?: InventoryButton().item, spot = spot))
    }

    private fun insert(b: InventoryButton) {
        buttons.add(b)
        changed()
        select(buttons.lastIndex)
    }

    /** A blank button's quick pick: the command, and the name and icon where the button has none of its own. */
    internal fun applyShortcut(s: ButtonShortcuts.Shortcut) {
        val i = selectedIndex()
        if (i < 0) return
        val b = buttons[i]
        val plainIcon = b.skin.isEmpty() && b.model.isEmpty() && b.item == InventoryButton().item
        buttons[i] = b.copy(
            command = s.command,
            label = if (b.label.isBlank()) s.name else b.label,
            item = if (plainIcon) InventoryButtonIcons.canonicalId(s.item) ?: b.item else b.item,
        )
        changed()
    }

    /** The copy goes next to the original along its row or side ([InventoryButtonSpots.nextTo]) and gets selected. */
    internal fun duplicate() {
        val src = buttons.getOrNull(selectedIndex()) ?: return
        val spot = InventoryButtonSpots.nextTo(spots(), src.spot, ::free) ?: return noFreeSpot()
        insert(src.copy(spot = spot))
    }

    /** Deletes button [index] without asking; the toast's Undo puts it back at its list position and spot, selected. */
    internal fun delete(index: Int = selectedIndex()) {
        val b = buttons.getOrNull(index) ?: return
        val set = draft.id
        buttons.removeAt(index)
        selectSpot(null)
        changed()
        toasts.push("Button deleted", b.label.ifBlank { command(b).let { if (it.isEmpty()) "No command" else "/$it" } }, icon("trash"), durationMs = UNDO_MS, action = ToastAction("Undo") { undoDelete(set, index, b) })
    }

    private fun undoDelete(set: String, index: Int, b: InventoryButton) {
        val d = drafts.firstOrNull { it.id == set } ?: return
        switchSet(set)
        var button = b
        val layout = spots()
        if (d.buttons.any { it.spot == b.spot } && layout.at(b.spot) != null) {
            button = b.copy(spot = InventoryButtonSpots.nextTo(layout, b.spot) { s -> d.buttons.none { it.spot == s } } ?: b.spot)
        }
        val at = min(index, d.buttons.size)
        d.buttons.add(at, button)
        changed()
        select(at)
    }

    /** Moves button [index] onto [target]; a button already there takes its old spot. */
    internal fun moveTo(index: Int, target: String) {
        val b = buttons.getOrNull(index) ?: return
        if (b.spot == target) return
        val other = buttons.indexOfFirst { it.spot == target }
        if (other >= 0) buttons[other] = buttons[other].copy(spot = b.spot)
        buttons[index] = b.copy(spot = target)
        changed()
    }

    internal fun setIcon(item: String) {
        val id = InventoryButtonIcons.canonicalId(item) ?: return
        updateSelected { copy(item = id, skin = "", model = "", glint = false) }
    }

    /** Leave the editor (which saves the working copy) and arm the middle-click pick in game. */
    internal fun pickFromMenu() {
        val target = selectedIndex()
        if (target < 0) return
        val set = draft.id
        minecraft?.gui?.setScreen(null)
        InventoryButtons.startPick(set, target)
        soulChat("Middle-click an item in any menu to use its look as the button icon. /soul buttons cancels.")
    }

    internal fun setOuter(on: Boolean) {
        showOuter = on
        changed()
    }

    internal fun command(b: InventoryButton): String = b.command.trim().removePrefix("/").trimStart()

    // ---------------------------------------------------------------- sets

    private fun newId(): String {
        while (true) {
            val id = UUID.randomUUID().toString().substring(0, 8)
            if (id != DEFAULT_ID && drafts.none { it.id == id }) return id
        }
    }

    private fun uniqueName(base: String): String {
        var n = drafts.size
        while (drafts.any { it.name.equals("$base $n", ignoreCase = true) }) n++
        return "$base $n"
    }

    /** A name prompt: [done] gets the trimmed name; a blank one keeps the dialog open. */
    private fun prompt(title: String, text: String?, action: String, initial: String, done: (String) -> Unit) {
        val name = state(initial)
        tree.dialog(
            title, text, icon("list"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction(action, DialogRole.PRIMARY) {
                    val n = name.peek().trim()
                    if (n.isNotEmpty()) done(n)
                    n.isNotEmpty()
                },
            ),
        ) { textField(name, "Name") }
    }

    private fun newSet() {
        prompt("New button set", "Starts empty; choose where it shows next.", "Create", uniqueName("Set")) { n ->
            drafts.add(Draft(newId(), n, mutableListOf()))
            changed()
            switchSet(drafts.last().id)
            openPlaces()
        }
    }

    private fun renameSet() {
        val d = draft.takeIf { !it.isDefault } ?: return
        prompt("Rename ${d.name}", null, "Rename", d.name) { n ->
            d.name = n
            changed()
        }
    }

    private fun duplicateSet() {
        val src = draft.takeIf { !it.isDefault } ?: return
        // A copy holds no places: the original keeps them.
        drafts.add(Draft(newId(), uniqueName(src.name), src.buttons.toMutableList()))
        changed()
        switchSet(drafts.last().id)
        openPlaces()
    }

    private fun deleteSet() {
        val d = draft.takeIf { !it.isDefault } ?: return
        val count = d.buttons.size
        val places = held(d.id)
        val sentences = ArrayList<String>()
        if (count > 0) sentences.add("Its $count button${if (count == 1) " is" else "s are"} deleted too.")
        if ("Everywhere" in places) sentences.add("Default takes over everywhere.")
        else if (places.isNotEmpty()) sentences.add("Default takes over where it showed (${places.joinToString(", ")}).")
        if (sentences.isEmpty()) sentences.add("It has no buttons and isn't used anywhere.")
        tree.confirm("Delete ${d.name}?", sentences.joinToString(" "), "Delete", danger = true) {
            apply(InventoryButtonProfiles.withoutProfile(view(), d.id))
            drafts.remove(d)
            switchSet(DEFAULT_ID)
            changed()
        }
    }

    /** Fill the empty selected set with a copy of Default's buttons. */
    internal fun copyFromDefault() {
        val d = draft
        if (d.isDefault || d.buttons.isNotEmpty()) return
        d.buttons.addAll(drafts[0].buttons)
        selectSpot(null)
        changed()
    }

    private fun useEverywhere() = apply(InventoryButtonProfiles.useEverywhere(view(), draft.id))

    /** A places chip: ticked = this set holds the place, so unticking hands it back (Everywhere falls to Default). */
    private fun toggleSlot(slot: String?, id: String) {
        val c = view()
        apply(
            if (slot == null) InventoryButtonProfiles.useEverywhere(c, if (InventoryButtonProfiles.everywhere(c) == id) DEFAULT_ID else id)
            else if (InventoryButtonProfiles.owner(c, slot) == id) InventoryButtonProfiles.release(c, slot)
            else InventoryButtonProfiles.useIn(c, slot, id),
        )
    }

    private fun revert() {
        val id = setId.peek()
        load()
        setId.value = drafts.firstOrNull { it.id == id }?.id ?: DEFAULT_ID
        tray.reset()
        selectSpot(null)
        changed()
        toasts.push("Reverted", "Every set is back to how it was when the editor opened", icon("restart"))
    }

    // ---------------------------------------------------------------- frame

    override fun KitBuilder.build() {
        val winW = min(WIDE, tree.width - 2 * MARGIN).coerceAtLeast(640)
        val winH = min(TALL, tree.height - 2 * MARGIN).coerceAtLeast(360)
        stack {
            center {
                surface(SurfaceStyle.WINDOW) {
                    row(align = Align.STRETCH) {
                        windowRail(RAIL_W) { scope { rail() }.pad(10, 14, 10, 10).grow() }
                        column {
                            scope { header() }
                            row(gap = 14, align = Align.STRETCH) {
                                add(ButtonsPreview(this@InventoryButtonsScreen)).grow()
                                scope { with(ButtonsInspector(this@InventoryButtonsScreen)) { inspector() } }.fixedWidth(INSPECTOR_W).key(INSPECTOR_KEY)
                            }.grow().pad(0, 12, 0, 0)
                            scope { keys() }
                        }.pad(22, 18, 22, 12).grow()
                    }.grow()
                }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    // ---------------------------------------------------------------- rail

    private fun KitBuilder.rail() {
        rev.value
        val current = setId.value
        val live = liveId()
        column(gap = 2) {
            button("Settings", icon("left"), ButtonVariant.GHOST) { backToSettings() }.label("Back to Settings").alignSelf(Align.START)
            gap(h = 10)
            row(gap = 9) {
                box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.18f)) { icon(icon("grid"), 15, Tokens.Accent.LIGHT) }.sized(30, 30).pad(7)
                column(gap = 1) {
                    text("Inventory buttons", Tokens.Type.TITLE, Tokens.Text.STRONG).shrinks()
                    text("Commands around your inventory", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                }.grow().shrinks()
            }.pad(4, 0, 4, 0)
            gap(h = 6)
            railGroup("Sets")
            for (d in drafts) {
                val on = d.id == current
                railItem(
                    d.name, null, selected = on, sub = whereLine(d),
                    leading = {
                        box(6f, if (on) alpha(Tokens.Accent.BASE, 0.35f) else 0x12FFFFFF) {
                            spacer()
                            text("${d.buttons.size}", Tokens.Type.SMALL, if (on) Tokens.Text.STRONG else Tokens.Text.SECONDARY)
                            spacer()
                        }.sized(22, 20).pad(0)
                    },
                    trailing = { if (d.id == live) dot(Tokens.Tint.GREEN, pulse = false).tooltip("Showing where you are") },
                ) { switchSet(d.id) }.key("set:${d.id}").label("${d.name}, ${d.buttons.size} buttons, shows ${whereLine(d)}")
            }
            railItem("New set", icon("plus")) { newSet() }.key("newset")
            spacer()
            val off = buttons.count { spots().isSwitchedOff(it.spot) }
            box(Tokens.Radius.CONTROL, 0x08FFFFFF, gap = 8) {
                column(gap = 2) {
                    text("Screen-edge buttons", Tokens.Type.LABEL, Tokens.Text.PRIMARY, wrap = true)
                    if (off > 0) text("$off button${if (off == 1) "" else "s"} switched off", Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
                    else text("Spots along the screen edges", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
                }.grow().shrinks()
                toggle(showOuter, "Screen-edge buttons") { setOuter(it) }
            }.pad(8)
        }.grow()
    }

    private fun backToSettings() {
        val back = parent
        minecraft?.setScreenAndShow(if (back is SoulConfigScreen) back else SoulConfigScreen.forFeature(back, "invbuttons"))
    }

    // ---------------------------------------------------------------- page

    private fun KitBuilder.header() {
        rev.value
        val d = drafts.firstOrNull { it.id == setId.value } ?: drafts[0]
        val sub = if (d.isDefault) "Shows wherever no other set does" else held(d.id).let { if (it.isEmpty()) "Not used anywhere yet: Default shows instead" else "Shows in ${it.joinToString(", ")}" }
        row(gap = 10) {
            column(gap = 2) {
                row(gap = 8) {
                    text(d.name, Tokens.Type.PAGE_TITLE, Tokens.Text.STRONG).shrinks()
                    if (d.id == liveId()) chip("Live here", Tokens.Tint.GREEN)
                }
                text(sub, Tokens.Type.DETAIL, Tokens.Text.DIM).shrinks()
            }.shrinks()
            if (!d.isDefault) {
                setMenuButton = iconButton(icon("more"), "Rename, duplicate, delete") { openSetMenu() }.sized(26, 26).key("setmenu")
            }
            spacer()
            segmented(listOf("Inventory", "Whole screen"), if (wholeScreen.value) 1 else 0, "View") { wholeScreen.value = it == 1 }
            button("Revert", icon("restart"), ButtonVariant.GHOST) { revert() }.enabled(view() != original)
                .tooltip("Undo every change since opening, in all sets")
            button("Add button", icon("plus"), ButtonVariant.ACCENT) { addButton() }
            button("Done") { onClose() }
        }
    }

    private fun openSetMenu() {
        val anchor = setMenuButton ?: return
        tree.openMenu(anchor, "setmenu") {
            item("Use everywhere", icon("map")) { useEverywhere() }
            item("Choose places…", icon("pin")) { openPlaces() }
            item("Rename…") { renameSet() }
            item("Duplicate", icon("copy")) { duplicateSet() }
            separator()
            item("Delete…", icon("trash"), danger = true) { deleteSet() }
        }
    }

    private fun KitBuilder.keys() {
        if (dragging.value) {
            trashNode = box(Tokens.Radius.CONTROL, alpha(Tokens.State.DANGER, 0.12f), alpha(Tokens.State.DANGER, 0.45f), gap = 8) {
                spacer()
                icon(icon("trash"), 13, Tokens.State.DANGER)
                text("Drop here to delete", Tokens.Type.SMALL, Tokens.State.DANGER)
                spacer()
            }.fixedHeight(24).pad(0, 6, 0, 0).key("trash")
            return
        }
        trashNode = null
        row(gap = 5) {
            kbd("Drag")
            text("move", Tokens.Type.SMALL, Tokens.Text.FAINT)
            gap(w = 4)
            kbd("Click")
            text("a free spot to add", Tokens.Type.SMALL, Tokens.Text.FAINT)
            gap(w = 4)
            kbd("Del")
            text("remove · right-click a button in game to edit it here", Tokens.Type.SMALL, Tokens.Text.FAINT).shrinks()
        }.fixedHeight(24).pad(0, 6, 0, 0)
    }

    // ---------------------------------------------------------------- places palette

    /** "Choose places…": the places palette for the edited set (one set per place). */
    internal fun openPlaces() {
        if (draft.isDefault) return
        tree.open(
            KitOverlay(PLACES_KEY, Placement.CENTER, modal = true, top = 70) {
                rev.value
                val d = draft
                val v = view()
                val here = hereSlot()
                surface(SurfaceStyle.POPUP, gap = 0) {
                    row(gap = 10) {
                        icon(icon("pin"), 15, Tokens.Accent.LABEL)
                        rich(listOf(Run("Where "), Run(d.name, Tokens.Text.STRONG, bold = true), Run(" shows")), Tokens.Type.LABEL, Tokens.Text.DIM, wrap = false).grow().shrinks()
                        kbd("Esc")
                    }.fixedHeight(44).pad(14, 0, 14, 0)
                    scroll {
                        column(gap = 2) {
                            fun KitBuilder.chip(label: String, slot: String?) {
                                val owner = if (slot == null) InventoryButtonProfiles.everywhere(v) else InventoryButtonProfiles.owner(v, slot)
                                val mine = owner == d.id
                                val isHere = slot != null && slot == here
                                val note = if (owner != null && !mine && slot != null) setName(owner) else null
                                choiceChip(label, mine, if (mine) icon("check") else if (isHere) icon("pin") else null, note) { toggleSlot(slot, d.id) }
                                    .also { it.marked = isHere }
                                    .let { if (isHere) it.tooltip("You're here") else it }
                                    .key("chip:${slot ?: "*"}")
                            }
                            caption("Every place").pad(0, 8, 0, 4)
                            flow(gap = 4) { chip("Everywhere", null) }
                            val extra = byArea.keys + original.seenAreas + cfg.inventoryButtons.seenAreas
                            for ((group, areas) in InventoryButtonProfiles.pickerGroups(extra)) {
                                caption(group).pad(0, 10, 0, 4)
                                flow(gap = 4) {
                                    if (group == "Dungeons") chip(InventoryButtonProfiles.DUNGEON_RUN, InventoryButtonsConfig.RUN_KEY)
                                    for (a in areas) chip(a, a)
                                }
                            }
                            text("A place another set uses shows that set's name; click it to move the place here.", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).pad(0, 10, 0, 2)
                        }.pad(16, 4, 16, 10)
                    }.limits(maxH = 430)
                    row(gap = 5) {
                        val where = if (LocationApi.inDungeon) "a dungeon run" else SkyblockLocation.area
                        if (where != null) rich(listOf(Run("You're in "), Run(where, Tokens.Text.STRONG, bold = true), Run(" · one set per place, so nothing overlaps")), Tokens.Type.SMALL, Tokens.Text.DIM, wrap = false).shrinks()
                        else text("One set per place, so nothing overlaps", Tokens.Type.SMALL, Tokens.Text.DIM)
                    }.fixedHeight(34).pad(16, 0, 16, 0)
                }.pad(0).fixedWidth(560)
            },
        )
    }

    // ---------------------------------------------------------------- input and lifecycle

    override fun keyPressed(event: KeyEvent): Boolean {
        val f = tree.focused
        if (!tree.hasOverlay && f?.takesText != true && f?.capturesKeys != true) {
            val key = event.key()
            if ((key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) && selectedIndex() >= 0) {
                delete()
                return true
            }
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    /** Persist on every way out: Done, Escape, or a server opening a menu over this screen. */
    override fun removed() {
        val current = cfg.inventoryButtons
        val next = current.copy(
            buttons = drafts[0].buttons.toList(),
            profiles = drafts.drop(1).map { it.profile() },
            activeEverywhere = everywhere,
            activeByArea = byArea.toMap(),
            showOuterButtons = showOuter,
        )
        if (next != current) ConfigManager.update { copy(inventoryButtons = next) }
        super.removed()
    }
}
