package com.soulreturns.features.inventorybuttons

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.api.LocationApi
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.InventoryButton
import com.soulreturns.config.InventoryButtonsConfig
import com.soulreturns.config.InventoryButtonsConfig.Companion.DEFAULT_ID
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.skyblock.AreaChanged
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.features.dungeons.DungeonCommandGuard
import com.soulreturns.features.inventory.EquipmentDisplay
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.onButtonPress
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.vanilla.VanillaGui
import com.soulreturns.stats.PlayerDataset
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/**
 * Draws the configured buttons on container screens and runs a button's command on left click.
 * Right click opens the editor with that button selected.
 *
 * - **Profiles**: the set shown is the profile the active-profile mapping names for where the player
 *   is ([InventoryButtonProfiles.resolve]: dungeon-run slot, area slot, Everywhere, Default). Chosen
 *   when a container opens and again when the area or the dungeon-run state changes while it is open.
 * - **Spots**: each button sits on its grid spot ([InventoryButtonSpots]) for this screen's size and
 *   frame; a spot that does not exist here hides the button.
 * - **Hidden buttons** (player inventory only): a notice at the top offers Move…, which opens the
 *   [HiddenButtonsTray]; a button dragged out of it and dropped on a free spot moves there for good.
 *   Drawn at `afterExtract`, over everything; the tray closes with the inventory.
 * - **Drawn at `afterBackground`**: after the container texture, before the slots' items, the
 *   carried stack and the tooltip, so a held item and a hover tooltip both render over a button.
 * - **Every container but creative.** The creative inventory has its own layout and tabs where
 *   buttons would land; Hypixel never opens it. [InventoryButton.inventoryOnly] narrows a button
 *   to the player inventory.
 * - **A click on a button is consumed** (`allowMouseClick` returns false), or it would also reach
 *   the slot or the "click outside drops the held item" path behind it.
 * - Commands take the same route as command keybinds — `sendCommand`, so Fabric client commands
 *   such as `/soul` work too.
 * - **Menu icon pick** ([startPick]): the next *physical* middle click on an item in any container
 *   copies its look onto the waiting button and reopens the editor. It reads the raw mouse button
 *   in `allowMouseClick`, before any slot-click handling, so features that rewrite a left click
 *   into a middle click at the slot level (other mods' "middle click in SkyBlock GUIs", or ours
 *   later) never trigger it. The pick click is consumed, so the menu never sees it.
 */
object InventoryButtons {
    private const val SIZE = InventoryButtonSpots.SIZE
    private var rendered: Overlay? = null

    /** Index of the button waiting for a middle-clicked icon, and its profile ([DEFAULT_ID] = Default). Render thread only. */
    private var pickTarget = -1
    private var pickProfile = DEFAULT_ID

    /** The profile whose buttons show. */
    private var activeId = DEFAULT_ID

    /** True while a middle click is reserved for the icon pick; other middle-click features stand down. */
    val picking: Boolean get() = pickTarget >= 0

    fun startPick(profileId: String, index: Int) {
        pickProfile = profileId
        pickTarget = index
    }

    fun cancelPick() {
        pickTarget = -1
    }

    /** The profile that applies where the player is right now ([DEFAULT_ID] for Default). */
    fun liveProfileId(): String =
        InventoryButtonProfiles.resolve(cfg.inventoryButtons, SkyblockLocation.area, LocationApi.inDungeon)

    fun buttonsOf(config: InventoryButtonsConfig, profileId: String): List<InventoryButton>? =
        if (profileId == DEFAULT_ID) config.buttons else config.profiles.firstOrNull { it.id == profileId }?.buttons

    private fun activeButtons(): List<InventoryButton> {
        val config = cfg.inventoryButtons
        return buttonsOf(config, activeId) ?: config.buttons
    }

    fun register() {
        Events.subscribe<AreaChanged> { event ->
            activeId = liveProfileId()
            remember(event.current)
        }
        // An area entered before the connection's network was known is remembered once it is production.
        Events.subscribe<PlayerDataset.Resolved> { if (it.dataset == PlayerDataset.PRODUCTION) remember(SkyblockLocation.area) }
        Events.subscribe<LocationApi.DungeonStateEvent> { activeId = liveProfileId() }
        ScreenEvents.AFTER_INIT.register(
            ScreenEvents.AfterInit { _, screen, _, _ ->
                if (screen !is AbstractContainerScreen<*> || screen is CreativeModeInventoryScreen) return@AfterInit
                activeId = liveProfileId()
                val overlay = Overlay(screen)
                VanillaGui.afterBackground(screen) { _, g, mouseX, mouseY, _ -> overlay.draw(g, mouseX, mouseY) }
                ScreenMouseEvents.allowMouseClick(screen).register(
                    ScreenMouseEvents.AllowMouseClick { _, click -> !overlay.click(click) },
                )
                ScreenEvents.remove(screen).register(ScreenEvents.Remove {
                    if (rendered === overlay) rendered = null
                    overlay.tray?.reset()
                })
                if (screen is InventoryScreen) overlay.registerTray(screen)
            },
        )
    }

    /**
     * Add [area] to the picker's list the first time the client is there; not in a run, which is its own condition.
     * `config.json` is shared by both datasets, so an Alpha (or not yet confirmed) area is not stored.
     */
    private fun remember(area: String?) {
        if (area.isNullOrBlank() || LocationApi.inDungeon || area in cfg.inventoryButtons.seenAreas) return
        if (!PlayerDataset.confirmedProduction()) return
        ConfigManager.update { copy(inventoryButtons = inventoryButtons.copy(seenAreas = inventoryButtons.seenAreas + area)) }
    }

    /** REI exclusions in GUI pixels, from the same spots as the mounted controls. */
    fun drawnBoxes(screen: AbstractContainerScreen<*>): List<IntArray> =
        rendered?.takeIf { it.screen === screen }?.boxes ?: emptyList()

    private class Overlay(val screen: AbstractContainerScreen<*>) {
        val tray = if (screen is InventoryScreen) HiddenButtonsTray() else null
        var boxes: List<IntArray> = emptyList()
            private set
        private var buttons: List<InventoryButton> = emptyList()
        private lateinit var spots: InventoryButtonSpots.Layout
        private var showPick = false
        private var freeSpots: List<InventoryButtonSpots.Spot>? = null
        private val tree by lazy(LazyThreadSafetyMode.NONE) {
            KitTree {
                val occupied = ArrayList<IntArray>()
                stack {
                    if (showPick) stack(Align.CENTER, Align.START) {
                        box(Tokens.Radius.ROW, Tokens.Surface.POPUP, Tokens.State.WARN) {
                            text("Middle-click an item to use it as the button icon", Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
                        }.padHV(7, 3)
                    }.pad(4, 2, 4, 0)
                    add(InventoryButtonPainter.Lattice()) {
                        for (i in buttons.indices) {
                            val button = buttons[i]
                            if (button.inventoryOnly && tray == null) continue
                            val spot = spots.at(button.spot) ?: continue
                            occupied.add(intArrayOf(spot.x, spot.y, SIZE, SIZE))
                            add(InventoryButtonPainter(spot, button)).key(i).onButtonPress(allowAny = true) {
                                activate(screen, i, button, it)
                            }
                        }
                    }
                }
                boxes = occupied
            }
        }

        // A server or area switch can change the set between the last frame and a click.
        private fun update(): Boolean {
            val current = activeButtons()
            if (current.isEmpty() && !picking && buttons.isEmpty() && !showPick) return false
            val geometry = layout(screen)
            if (!::spots.isInitialized || spots !== geometry || buttons !== current || showPick != picking) {
                buttons = current
                spots = geometry
                showPick = picking
                tray?.update(buttons, geometry)
                freeSpots = null
                tree.invalidate()
            }
            tree.update(screen.width, screen.height)
            return true
        }

        fun draw(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
            if (!update()) return
            rendered = this
            val now = Motion.now()
            tree.pointerMoved(mouseX.toFloat(), mouseY.toFloat())
            if (tray != null && tray.hasHidden) {
                val f = SoulUi.factor()
                tray.place(0, (screen.width / f).toInt(), if (showPick) (22 / f).roundToInt() else 0,
                    (screen.height / f).toInt(), mouseX / f, mouseY / f)
                if (tray.busy || tray.containsPointer(mouseX / f, mouseY / f)) tree.pointerLeft()
            }
            tree.updateHover(now)
            tree.draw(g, now)
            val hovered = tree.hoverNode as? InventoryButtonPainter ?: return
            val mc = Minecraft.getInstance()
            if (mc.player?.containerMenu?.carried?.isEmpty != false) {
                g.setComponentTooltipForNextFrame(mc.font, hovered.lines, mouseX, mouseY)
            }
        }

        fun registerTray(inventory: InventoryScreen) {
            val tray = tray ?: return
            VanillaGui.afterExtract(inventory) { _, g, mouseX, mouseY, _ ->
                if (!tray.hasHidden) return@afterExtract
                val dragged = buttons.getOrNull(tray.dragged)
                if (dragged != null) {
                    val targets = freeSpots ?: spots.spots.filter { spot -> buttons.none { it.spot == spot.id } }.also { freeSpots = it }
                    for (spot in targets) InventoryButtonPainter.freeSpot(g, spot)
                }
                val f = SoulUi.factor()
                g.pose().pushMatrix()
                g.pose().scale(f, f)
                tray.draw(g, mouseX / f, mouseY / f)
                g.pose().popMatrix()
                if (dragged != null) InventoryButtonPainter.drag(g, dragged, mouseX - SIZE / 2, mouseY - SIZE / 2)
            }
            ScreenMouseEvents.allowMouseDrag(inventory).register(ScreenMouseEvents.AllowMouseDrag { _, _, _, _ -> !tray.busy })
            ScreenMouseEvents.allowMouseRelease(inventory).register(
                ScreenMouseEvents.AllowMouseRelease { _, click ->
                    if (!tray.busy) return@AllowMouseRelease true
                    if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return@AllowMouseRelease false
                    val index = tray.release()
                    val target = layout(screen).spotAt(click.x(), click.y())?.id
                    if (index in buttons.indices && activeButtons() === buttons && target != null && buttons.none { it.spot == target }) {
                        updateButton(activeId, index) { copy(spot = target) }
                    }
                    false
                },
            )
        }

        fun click(click: MouseButtonEvent): Boolean {
            val button = KitInput.button(click.button())
            if (tray != null && tray.hasHidden) {
                val f = SoulUi.factor()
                if (tray.busy || tray.click((click.x() / f).toFloat(), (click.y() / f).toFloat(), button)) return true
            }
            if (picking && click.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
                val stack = screen.hoveredSlot?.item
                if (stack != null && !stack.isEmpty) {
                    pick(screen, stack)
                    return true
                }
            }
            return update() && tree.pointerDown(click.x().toFloat(), click.y().toFloat(), button)
        }
    }

    private fun activate(screen: AbstractContainerScreen<*>, index: Int, button: InventoryButton, mouse: Int) {
        val mc = Minecraft.getInstance()
        if (mouse == Keys.MOUSE_LEFT) {
            val command = button.command.trim().removePrefix("/").trimStart()
            val connection = mc.connection
            if (command.isNotEmpty() && connection != null && !DungeonCommandGuard.blocks(command)) {
                AbstractWidget.playButtonClickSound(mc.soundManager)
                connection.sendCommand(command)
            }
        } else if (mouse == Keys.MOUSE_RIGHT) {
            openEditor(screen, activeId, index)
        }
    }

    /** Copy [stack]'s look onto the waiting button, save, and go back to the editor. */
    private fun pick(screen: AbstractContainerScreen<*>, stack: ItemStack) {
        val target = pickTarget
        val profileId = pickProfile
        pickTarget = -1
        if (updateButton(profileId, target) { InventoryButtonIcons.capture(this, stack) }) openEditor(screen, profileId, target)
    }

    /** Rewrite button [index] of [profileId] in the saved config; false when it no longer exists. */
    private inline fun updateButton(profileId: String, index: Int, change: InventoryButton.() -> InventoryButton): Boolean {
        val config = cfg.inventoryButtons
        val buttons = buttonsOf(config, profileId) ?: return false
        if (index !in buttons.indices) return false
        val updated = buttons.toMutableList().also { it[index] = it[index].change() }
        val next = if (profileId == DEFAULT_ID) {
            config.copy(buttons = updated)
        } else {
            config.copy(profiles = config.profiles.map { if (it.id == profileId) it.copy(buttons = updated) else it })
        }
        ConfigManager.update { copy(inventoryButtons = next) }
        return true
    }

    /**
     * Close the container properly first: switching screens straight from a chest leaves the server
     * believing it is still open. Only the player inventory can be reopened client-side, so that is
     * the one the editor returns to.
     */
    private fun openEditor(screen: AbstractContainerScreen<*>, profileId: String, index: Int) {
        val player = Minecraft.getInstance().player
        val back = if (screen is InventoryScreen && player != null) InventoryScreen(player) else null
        player?.closeContainer()
        InventoryButtonsScreen.open(back, profileId, index)
    }

    private fun layout(screen: AbstractContainerScreen<*>): InventoryButtonSpots.Layout =
        InventoryButtonSpots.layout(
            screen.width, screen.height, screen.leftPos, screen.topPos, screen.imageWidth, screen.imageHeight,
            cfg.inventoryButtons.showOuterButtons,
            if (screen is InventoryScreen) EquipmentDisplay.occupiedRect(screen.width, screen.leftPos, screen.topPos, screen.imageWidth) else null,
        )
}
