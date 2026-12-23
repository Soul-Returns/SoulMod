package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.skyblock.ProfileChanged
import com.soulreturns.data.skyblock.SelfProfileLoaded
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.data.skyblock.SkyblockSelfProfile
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.MojangUuid
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.AnvilScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket
import net.minecraft.util.Util
import net.minecraft.world.inventory.AnvilMenu
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntityTypes

object PartyFinder {
    private var registered = false
    private var open: FinderWindow? = null
    private var gate: ChestMenu? = null
    private var gateLevel: ClientLevel? = null
    private var selected: DungeonClass? = null

    fun register() {
        if (registered) return
        registered = true
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (gateLevel != null && (gateLevel !== mc.level || !enabled())) clearGate()
            if (gate != null && gate !== mc.player?.containerMenu) gate = null
            open?.tick(mc)
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> reset() }
        Events.subscribe<ProfileChanged> { reset() }
        Events.subscribe<SelfProfileLoaded> { open?.screen?.tree?.invalidate() }
        ScreenEvents.AFTER_INIT.register(ScreenEvents.AfterInit { _, screen, _, _ ->
            val window = open ?: return@AfterInit
            // Vanilla installs the next container just before handleOpenScreen returns.
            if (screen !== window.screen && screen !is ContainerScreen && screen !is AnvilScreen) open = null
        })
    }

    private fun clearGate() {
        gate = null
        gateLevel = null
        selected = null
    }

    private fun reset() {
        clearGate()
        open?.release()
    }

    internal fun enabled() = registered && cfg.dungeons.partyFinder.enabled && SkyblockState.onSkyblock

    internal fun selectedClass(): DungeonClass {
        val mc = Minecraft.getInstance()
        val live = selected.takeIf { gateLevel === mc.level }
        if (live != null) return live
        val profile = SkyblockSelfProfile.snapshot ?: return DungeonClass.UNKNOWN
        val id = SkyblockProfileState.profileId
        if (profile.profileName != SkyblockProfileState.current ||
            (id != null && MojangUuid.parse(profile.profileId) != MojangUuid.parse(id)) ||
            MojangUuid.parse(profile.uuidUndashed) != mc.user.profileId) return DungeonClass.UNKNOWN
        return profileClass(profile.member.selectedDungeonClass)
    }

    internal fun forget(window: FinderWindow) {
        if (open === window) open = null
    }

    @JvmStatic
    fun onOpen(packet: ClientboundOpenScreenPacket) {
        val previous = open
        open = null
        gate = null
        if (!enabled()) return
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val vanilla = mc.gui.screen() as? AbstractContainerScreen<*> ?: return
        if (vanilla.menu !== player.containerMenu || vanilla.menu.containerId != packet.containerId) return
        val title = clean(packet.title.string)
        if (title == "Catacombs Gate" && vanilla is ContainerScreen && vanilla.menu.rowCount == 6) {
            gate = vanilla.menu
            gateLevel = mc.level
            selected = null
            return
        }
        val note = vanilla is AnvilScreen && title == "Enter your note!"
        val prior = previous?.takeIf { it.sameContext(mc) }
        val arrival = prior?.navigation?.menu(Util.getMillis(), note)
        if (note) {
            if (arrival?.prompt == null) return
        } else if (vanilla !is ContainerScreen || !FinderReader.accepts(title, vanilla.menu.rowCount * 9, arrival?.next)) return
        val browser = prior?.browser ?: FinderBrowser(player.gameProfile.name) { name ->
            if (name.equals(player.gameProfile.name, ignoreCase = true)) player.gameProfile
            else player.connection.getPlayerInfo(name)?.profile
        }
        val window = FinderWindow(player, vanilla, title, arrival, browser)
        open = window
        window.preview()
    }

    @JvmStatic
    fun onContents(packet: ClientboundContainerSetContentPacket) {
        val gateMenu = gate
        if (gateMenu != null && packet.containerId() == gateMenu.containerId && packet.items().size == 90 &&
            Minecraft.getInstance().player?.containerMenu === gateMenu) {
            selected = gateClass(packet.items()[45].finderItem())
        }
        val window = open ?: return
        if (window.menu.containerId != packet.containerId() || !window.current()) return
        if (packet.items().size != window.menu.slots.size) window.release() else window.contents()
    }

    @JvmStatic
    fun onSlot(packet: ClientboundContainerSetSlotPacket) {
        val gateMenu = gate
        if (gateMenu != null && packet.containerId == gateMenu.containerId && packet.slot == 45 &&
            Minecraft.getInstance().player?.containerMenu === gateMenu) selected = gateClass(packet.item.finderItem())
        val window = open ?: return
        if (window.menu.containerId == packet.containerId && window.current()) window.slot(packet.slot)
    }

    @JvmStatic
    fun onClose(packet: ClientboundContainerClosePacket) {
        val window = open ?: return
        if (window.menu.containerId != packet.containerId || !window.navigation.serverClose(Util.getMillis())) open = null
    }

    @JvmStatic
    fun onBlockEntity(packet: ClientboundBlockEntityDataPacket) {
        val window = open ?: return
        if (window.navigation.awaitingSign && packet.type == BlockEntityTypes.SIGN && window.current()) {
            window.navigation.signData(packet.pos.asLong())
        }
    }

    @JvmStatic
    fun onSign(packet: ClientboundOpenSignEditorPacket): Boolean {
        val window = open ?: return false
        if (!window.navigation.awaitingSign || !window.current()) return false
        val sign = FinderSign.read(packet, window.player)
        val prompt = window.navigation.sign(Util.getMillis(), sign?.position, sign?.lines.orEmpty()) ?: return false
        if (sign == null || !sign.live(window.player)) return false
        val screen = window.screen ?: return false
        screen.edit(prompt, sign)
        return true
    }
}

private fun clean(text: String) = MessageDetector.stripColorCodes(text).trim()

internal fun ItemStack.finderItem(): FinderItem? {
    if (isEmpty) return null
    return FinderItem(BuiltInRegistries.ITEM.getKey(item).path, clean(hoverName.string),
        get(DataComponents.LORE)?.lines()?.map { clean(it.string) }.orEmpty())
}

/** A container id can wrap while browsing. Retain the actual menu and player for every input. */
internal class FinderWindow(
    val player: LocalPlayer,
    private val vanilla: AbstractContainerScreen<*>,
    private val title: String,
    val arrival: FinderStep?,
    val browser: FinderBrowser,
) {
    val menu = vanilla.menu
    val navigation = FinderNavigation()
    var screen: FinderScreen? = null
        private set
    private val level = player.level()
    private val openedAt = Util.getMillis()
    private val profile = SkyblockProfileState.current
    private var slots: List<FinderItem?> = emptyList()
    private var dirty = false
    private val burst = if (arrival?.next != null && menu is ChestMenu) FinderSetupBurst(menu.rowCount * 9) else null

    fun preview() {
        if (menu is ChestMenu && menu.carried.isEmpty && (burst != null || browser.lastPage != null)) {
            show(FinderScreen(this, null))
        }
    }

    fun sameContext(mc: Minecraft) = mc.level === level && mc.player === player && player.connection === mc.connection &&
        profile == SkyblockProfileState.current && PartyFinder.enabled()

    fun current(): Boolean {
        val mc = Minecraft.getInstance()
        return player.containerMenu === menu && mc.gui.screen() === (screen ?: vanilla) && sameContext(mc)
    }

    fun tick(mc: Minecraft) {
        val now = Util.getMillis()
        if ((screen == null || (menu is ChestMenu && slots.isEmpty())) && now - openedAt >= FINDER_TIMEOUT) return release()
        val expired = navigation.expire(now)
        if (navigation.serverClosed) {
            if (expired || !sameContext(mc) || mc.gui.screen() != null) PartyFinder.forget(this)
            return
        }
        if (!current()) return release()
        if (expired) {
            if (vanilla is AnvilScreen || !menu.carried.isEmpty) return release()
            screen?.tree?.invalidate()
        }
        if (dirty) contents()
    }

    fun slot(slot: Int) {
        if (vanilla is AnvilScreen) {
            if (slot in 0..2) screen?.noteChanged(resultUpdated = slot == 2)
        } else if (slots.isEmpty()) {
            if (burst?.received(slot) == true) contents(early = true)
        } else if (slot in slots.indices) dirty = true
    }

    fun contents(early: Boolean = false) {
        dirty = false
        val shown = screen
        if (vanilla is AnvilScreen) {
            if (shown != null) return shown.noteChanged()
            val prompt = arrival?.prompt ?: return release()
            val setup = arrival.origin ?: return release()
            if (!vanilla.menu.isNoteInput() || !menu.carried.isEmpty ||
                menu.getSlot(AnvilMenu.RESULT_SLOT).item.finderNoteText() == null) return release()
            val next = FinderScreen(this, setup)
            next.edit(prompt, null)
            show(next)
            return
        }
        val count = (menu as ChestMenu).rowCount * 9
        val items = List(count) { menu.getSlot(it).item.finderItem() }
        if (shown != null && items == slots) return
        val model = FinderReader.read(title, items)
        if (model == null || (model is FinderSetup && model.kind != arrival?.next)) {
            if (!early) release()
            return
        }
        if (!menu.carried.isEmpty || shown?.editing == true) return release()
        slots = items
        if (shown == null) show(FinderScreen(this, model)) else shown.replace(model)
    }

    private fun show(next: FinderScreen) {
        screen = next
        Minecraft.getInstance().gui.setScreen(next)
    }

    fun canPress(slot: Int) = current() && !dirty && !navigation.busy && menu.carried.isEmpty &&
        slot in slots.indices && slots[slot] != null && menu.getSlot(slot).item.finderItem() == slots[slot]

    fun release() {
        PartyFinder.forget(this)
        val mc = Minecraft.getInstance()
        if (screen != null && mc.gui.screen() === screen) {
            mc.gui.setScreen(if (mc.player === player && player.containerMenu === menu && mc.level === level) vanilla else null)
        }
    }
}
