package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.state
import com.soulreturns.util.MessageDetector
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket
import net.minecraft.util.StringUtil
import net.minecraft.util.Util
import net.minecraft.world.inventory.AnvilMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

internal class FinderScreen(private val window: FinderWindow, private var model: FinderMenu?) :
    KitScreen(Component.literal("Party Finder")) {
    override val minLayoutWidth = 994
    override val minLayoutHeight = 566
    private val navigation = window.navigation
    private var editor: FinderEditor? = null
    private var sign: FinderSign? = null
    private var noteDraft = ""
    private val ready = state(false)
    val editing get() = editor != null

    override fun isInGameUi() = true

    override fun KitBuilder.build() {
        val shown = model
        val pending = if (shown == null) window.arrival else navigation.step
        val busy = shown == null || navigation.busy || editing
        val setup = shown as? FinderSetup
        val preview = pending?.next != null && pending.next != setup?.kind
        if (preview || (setup != null && pending?.toBrowser != true)) {
            finderSetup(if (preview) null else setup, if (preview) pending else window.arrival, busy,
                { source, slot -> press(source, slot, 0) }, ::exit)
        } else {
            val page = shown as? FinderPage ?: checkNotNull(window.browser.lastPage)
            window.browser.build(this, page, PartyFinder.selectedClass(), busy,
                { slot, button -> press(page, slot, button) }, ::exit,
                { slot -> if (shown === page) window.menu.getSlot(slot).item.get(DataComponents.PROFILE) else null })
        }
        editor?.build(this) { ready.value }
    }

    fun replace(next: FinderMenu) {
        model = next
        tree.invalidate()
    }

    private fun press(shown: FinderMenu, slot: Int, button: Int) {
        if (shown !== model || editing || !window.canPress(slot)) return
        val game = Minecraft.getInstance().gameMode ?: return
        val step = shown.step(slot, button, window.arrival?.origin) ?: return
        if (!navigation.begin(step, Util.getMillis())) return
        if (shown is FinderPage && (slot == 18 || slot == 26 || slot == 45 || slot == 50)) window.browser.clearSelection()
        tree.invalidate()
        game.handleContainerInput(window.menu.containerId, slot, button, ContainerInput.PICKUP, window.player)
    }

    fun edit(prompt: FinderPrompt, target: FinderSign?) {
        sign = target
        noteDraft = prompt.value
        ready.value = target != null
        if (target == null) noteChanged()
        editor = FinderEditor(prompt, ::fits, ::rename, { submit(prompt, it) }, ::cancel)
        tree.invalidate()
    }

    private fun fits(value: String): Boolean = (sign?.fits(value) ?: (value.length <= AnvilMenu.MAX_NAME_LENGTH)) &&
        value.all { StringUtil.isAllowedChatCharacter(it.code) }

    private fun rename(value: String) {
        val anvil = window.menu as? AnvilMenu ?: return
        if (!editing || !window.current() || !fits(value) || !anvil.isNoteInput() || value == noteDraft) return
        noteDraft = value
        if (anvil.setItemName(value)) {
            // setItemName predicts the paper locally. Only a slot update from Hypixel can enable Save.
            ready.value = false
            window.player.connection.send(ServerboundRenameItemPacket(value))
        } else noteChanged()
    }

    fun noteChanged(resultUpdated: Boolean = true) {
        if (navigation.busy) return
        val anvil = window.menu as AnvilMenu
        if (!anvil.isNoteInput()) return window.release()
        if (!resultUpdated) return
        val paper = anvil.getSlot(AnvilMenu.RESULT_SLOT).item
        val result = paper.finderNoteText()
        if (result == null && !paper.isEmpty) return window.release()
        ready.value = result == noteDraft
    }

    private fun submit(prompt: FinderPrompt, value: String) {
        if (editor?.prompt !== prompt || !ready.peek() || !window.current() || navigation.busy ||
            !fits(value) || prompt.error(value) != null) return
        val source = model as? FinderSetup ?: return
        val target = sign
        if (target != null) {
            if (!target.live(window.player)) return cancel()
            if (!navigation.begin(FinderStep(source.kind, window.arrival?.origin), Util.getMillis())) return
            dismiss()
            window.player.connection.send(target.update(value))
        } else {
            val anvil = window.menu as? AnvilMenu ?: return
            val game = Minecraft.getInstance().gameMode ?: return
            if (!anvil.carried.isEmpty || !anvil.isNoteInput() || value != noteDraft ||
                anvil.getSlot(AnvilMenu.RESULT_SLOT).item.finderNoteText() != value) return
            if (!navigation.begin(FinderStep(FinderKind.BUILDER), Util.getMillis())) return
            dismiss()
            game.handleContainerInput(anvil.containerId, AnvilMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, window.player)
        }
    }

    private fun dismiss() {
        val previous = editor ?: return
        editor = null
        sign = null
        previous.close()
        tree.invalidate()
    }

    private fun cancel() {
        if (!editing) return
        dismiss()
        if (window.menu is AnvilMenu) exit()
    }

    override fun tick() {
        if (sign?.live(window.player) == false) cancel()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (!tree.hasOverlay && tree.focused?.takesText != true && minecraft.options.keyInventory.matches(event)) {
            onClose()
            return true
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        if (editing) return cancel()
        if (model is FinderPage && !navigation.busy && window.browser.escape()) return
        exit()
    }

    private fun exit() {
        if (!window.current()) return
        PartyFinder.forget(window)
        window.player.closeContainer()
    }

    override fun removed() {
        dismiss()
        super.removed()
    }
}

private val noteMarker = CompoundTag().apply { putBoolean("AnvilUIBlockDrop", true) }

private fun ItemStack.isNotePaper() = `is`(Items.PAPER) && count == 1 &&
    get(DataComponents.CUSTOM_DATA)?.matchedBy(noteMarker) == true

internal fun AnvilMenu.isNoteInput(): Boolean {
    val paper = getSlot(AnvilMenu.INPUT_SLOT).item
    return paper.isNotePaper() && paper.hoverName.string.isBlank() && !getSlot(AnvilMenu.ADDITIONAL_SLOT).hasItem()
}

internal fun ItemStack.finderNoteText(): String? {
    if (!isNotePaper()) return null
    val custom = get(DataComponents.CUSTOM_NAME) ?: return ""
    return MessageDetector.stripColorCodes(custom.string)
}
