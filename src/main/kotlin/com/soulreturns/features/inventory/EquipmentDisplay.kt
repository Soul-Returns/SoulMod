package com.soulreturns.features.inventory

import com.soulreturns.api.LocationApi
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.hypixel.LegacyItemDecoder
import com.soulreturns.data.hypixel.path
import com.soulreturns.data.hypixel.string
import com.soulreturns.data.skyblock.ProfileChanged
import com.soulreturns.data.skyblock.SelfProfileLoaded
import com.soulreturns.data.skyblock.SelfProfileSnapshot
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.data.skyblock.SkyblockSelfProfile
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.stats.PlayerDataset
import com.soulreturns.soulkit.vanilla.VanillaGui
import com.soulreturns.soulkit.vanilla.VanillaInventory
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.SkyblockItemUtils
import kotlinx.coroutines.launch
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/**
 * The four SkyBlock equipment slots (necklace, cloak, belt, gloves) in a slot column outside the
 * player inventory, left of the armor column, with the item tooltip on hover.
 *
 * Prefilled from the self profile's `equipment_contents` (`rift.inventory.equipment_contents` for
 * the Rift), then replaced by what the equipment and loadouts menus show while open: both keep the
 * current equipment in their second column, rows 1-4. A menu read wins over every later API
 * prefill on the same profile, since Hypixel's API lags by minutes. Session memory only.
 */
object EquipmentDisplay {
    private const val SIZE = 4
    private const val MAIN = "main"

    /** Islands with their own equipment set (Location API modes); everything else is [MAIN]. */
    private val SEPARATE_WORLDS = setOf("rift", "safari")

    /** Container slots of the equipment column in both menus (column 1, rows 1-4). */
    private val MENU_SLOTS = intArrayOf(10, 19, 28, 37)
    private val LOADOUTS_TITLE = Regex("(?:\\(\\d+/\\d+\\) )?Loadouts")

    private const val SLOT = VanillaInventory.SLOT
    private const val GAP = 2
    private const val CORNER = VanillaInventory.BORDER
    private const val FLUSH_INSET = SLOT - CORNER
    private const val FRAME_EXTENSION = SLOT
    private const val FRAME_HEIGHT = VanillaInventory.COLUMN_HEIGHT
    private const val INVENTORY_WIDTH = VanillaInventory.WIDTH

    private class EquipmentSet(val items: List<ItemStack>, val fromMenu: Boolean)

    private val sets = HashMap<String, EquipmentSet>()
    private var profile: String? = null
    private var prefilledFrom: SelfProfileSnapshot? = null

    private var slotLeft = 0
    private var slotTop = 0

    fun active(): Boolean = cfg.general.equipmentDisplay && SkyblockState.onSkyblock

    fun register() {
        Events.subscribe<ProfileChanged> { event ->
            // Leaving SkyBlock (-> null) keeps the sets; only another profile replaces them.
            val now = event.current ?: return@subscribe
            if (now == profile) return@subscribe
            profile = now
            sets.clear()
            prefilledFrom = null
        }
        Events.subscribe<SelfProfileLoaded> { prefill(it.snapshot) }
        // The other network's sets (API or menu) are not this one's; Alpha has no API prefill at all.
        Events.subscribe<PlayerDataset.Resolved> { event ->
            if (!event.switched) return@subscribe
            sets.clear()
            prefilledFrom = null
        }

        ScreenEvents.AFTER_INIT.register(
            ScreenEvents.AfterInit { _, screen, _, _ ->
                if (screen is InventoryScreen) {
                    SkyblockSelfProfile.snapshot?.let(::prefill)
                    VanillaGui.afterBackground(screen) { _, g, mouseX, mouseY, _ -> draw(g, screen, mouseX, mouseY) }
                    // Vanilla drops the carried stack on a click outside the frame; the panel is not outside.
                    ScreenMouseEvents.allowMouseClick(screen).register(
                        ScreenMouseEvents.AllowMouseClick { _, click -> !inPanel(screen, click.x(), click.y()) },
                    )
                } else if (screen is AbstractContainerScreen<*> && isEquipmentMenu(screen.title.string)) {
                    ScreenEvents.afterTick(screen).register(ScreenEvents.AfterTick { read(screen) })
                }
            },
        )
    }

    private fun world(): String = LocationApi.mode?.takeIf { it in SEPARATE_WORLDS } ?: MAIN

    private fun isEquipmentMenu(rawTitle: String): Boolean {
        val title = MessageDetector.stripColorCodes(rawTitle).trim()
        if (LOADOUTS_TITLE.matches(title)) return true
        // "Your Equipment and Stats" / "Stats & Equipment"; not the "Equipment Sets" wardrobe.
        return title.contains("Equipment", ignoreCase = true) && title.contains("Stats", ignoreCase = true)
    }

    private fun prefill(snapshot: SelfProfileSnapshot) {
        if (!cfg.general.equipmentDisplay || prefilledFrom === snapshot) return
        prefilledFrom = snapshot
        val raw = snapshot.member.raw
        val blobs = mapOf(
            MAIN to raw.path("inventory", "equipment_contents")?.string("data"),
            "rift" to raw.path("rift", "inventory", "equipment_contents")?.string("data"),
        )
        // The data fixer is slow on first use; never on the client thread.
        SoulScope.io.launch {
            val decoded = blobs.mapNotNull { (world, blob) -> blob?.let { world to padded(LegacyItemDecoder.decode(it)) } }
            Minecraft.getInstance().execute {
                if (!snapshot.profileName.equals(SkyblockProfileState.current, ignoreCase = true)) return@execute
                for ((world, items) in decoded) {
                    if (sets[world]?.fromMenu != true) sets[world] = EquipmentSet(items, fromMenu = false)
                }
            }
        }
    }

    private fun padded(items: List<ItemStack>): List<ItemStack> = List(SIZE) { items.getOrNull(it) ?: ItemStack.EMPTY }

    private fun read(screen: AbstractContainerScreen<*>) {
        if (!cfg.general.equipmentDisplay) return
        val slots = screen.menu.slots
        if (slots.size <= MENU_SLOTS.last() || slots[MENU_SLOTS.last()].container is Inventory) return
        val shown = MENU_SLOTS.map { slots[it].item }
        // Hypixel fills every position, a placeholder where nothing is equipped; air means the
        // contents have not arrived yet.
        if (shown.any { it.isEmpty }) return
        // Worn equipment carries its SkyBlock id; placeholders and filler do not.
        val items = shown.map { if (SkyblockItemUtils.getSkyblockId(it) != null) it.copy() else ItemStack.EMPTY }
        val world = world()
        val current = sets[world]
        if (current != null && current.fromMenu && current.items.indices.all { ItemStack.matches(current.items[it], items[it]) }) return
        sets[world] = EquipmentSet(items, fromMenu = true)
    }

    private fun inPanel(screen: InventoryScreen, x: Double, y: Double): Boolean =
        drawnRect(screen) != null && x >= slotLeft && x < slotLeft + SLOT && y >= slotTop && y < slotTop + SIZE * SLOT

    /**
     * The GUI-px rect (x0, y0, x1, y1) the display covers beside an inventory frame at ([leftPos], [topPos])
     * on a [screenWidth]-wide screen: the slots, plus the extended frame when joined. Null when it is not
     * drawn (off, not in SkyBlock, recipe book open, or no room left of the frame). The one source for
     * [draw] and for the inventory buttons that must not sit under it.
     */
    fun occupiedRect(screenWidth: Int, leftPos: Int, topPos: Int, imageWidth: Int = INVENTORY_WIDTH): IntArray? {
        if (!active()) return null
        // An open recipe book shifts the inventory right and covers this side.
        if (leftPos != (screenWidth - imageWidth) / 2) return null
        val joined = cfg.general.equipmentJoinFrame
        val x0 = leftPos - if (joined) FLUSH_INSET else GAP + SLOT
        if (leftPos - (if (joined) FRAME_EXTENSION else 0) < 0 || x0 < 0) return null
        return if (joined) {
            intArrayOf(leftPos - FRAME_EXTENSION, topPos, leftPos, topPos + FRAME_HEIGHT)
        } else {
            intArrayOf(x0, topPos + CORNER, x0 + SLOT, topPos + CORNER + SIZE * SLOT)
        }
    }

    /** Frame + slots with the cached equipment at an inventory frame at ([left], [top]), for the button editor's preview. */
    fun drawBackdrop(g: GuiGraphicsExtractor, left: Int, top: Int) {
        drawColumn(g, left, top, preview = true)
    }

    /** [occupiedRect] as drawn on [drawnScreen] in its last frame, the same array while it stays put (`InventoryReiPlugin`). */
    private var drawn: IntArray? = null
    private var drawnScreen: InventoryScreen? = null

    /** The rect the display covers on [screen] (null when not drawn there). */
    fun drawnRect(screen: InventoryScreen): IntArray? = if (screen === drawnScreen) drawn else null

    private fun draw(g: GuiGraphicsExtractor, screen: InventoryScreen, mouseX: Int, mouseY: Int) {
        drawnScreen = screen
        val rect = occupiedRect(screen.width, screen.leftPos, screen.topPos, screen.imageWidth)
        if (rect == null || !rect.contentEquals(drawn)) drawn = rect
        if (rect == null) return
        drawColumn(g, screen.leftPos, screen.topPos, preview = false, mouseX, mouseY)
    }

    private fun drawColumn(g: GuiGraphicsExtractor, left: Int, top: Int, preview: Boolean, mouseX: Int = 0, mouseY: Int = 0) {
        val joined = cfg.general.equipmentJoinFrame
        val x0 = left - if (joined) FLUSH_INSET else GAP + SLOT
        val y0 = top + CORNER
        VanillaInventory.armorColumn(g, x0, y0, joined)
        if (!preview) {
            slotLeft = x0
            slotTop = y0
        }

        val mc = Minecraft.getInstance()
        val items = sets[world()]?.items
        val carrying = !preview && mc.player?.containerMenu?.carried?.isEmpty == false
        for (i in 0 until SIZE) {
            val sx = x0 + 1
            val sy = y0 + 1 + i * SLOT
            val hovered = !preview && mouseX >= sx && mouseX < sx + 16 && mouseY >= sy && mouseY < sy + 16
            val stack = items?.get(i) ?: ItemStack.EMPTY
            VanillaInventory.item(g, mc.font, stack, sx, sy, hovered)
            if (hovered && !stack.isEmpty && !carrying) g.setTooltipForNextFrame(mc.font, stack, mouseX, mouseY)
        }
    }
}
