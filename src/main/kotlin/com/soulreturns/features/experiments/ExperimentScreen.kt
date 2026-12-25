package com.soulreturns.features.experiments

import com.soulreturns.config.cfg
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent

/** The real menu stays open. Only packet stacks belong here; other mods rewrite vanilla's slots. */
class ExperimentScreen(private val vanilla: ContainerScreen, private val menu: ExpFlow.Menu) : KitScreen(vanilla.title) {
    private val view = ExperimentView(menu, Experiments.stacks, Experiments.seen, ::onClose) { slot, click, judge ->
        menu.state == ExpFlow.State.ACTIVE && Experiments.press(menu, slot, click, judge)
    }
    private var revision = Experiments.contentsRevision
    private var handedBack = false
    private var held = 0

    override val minLayoutWidth get() = view.minWidth
    override val minLayoutHeight get() = view.minHeight
    override fun isInGameUi() = true

    override fun tick() {
        if (menu.state == ExpFlow.State.FAILED) handBack()
    }

    override fun beforeFrame() {
        Experiments.tick()
        if (menu.state == ExpFlow.State.FAILED) return handBack()
        val warn = menu.model is SuperpairsModel && cfg.experiments.rareWarning
        val changed = view.sync(System.currentTimeMillis(), warn, warn && !RngMeterStore.known())
        if (changed || revision != Experiments.contentsRevision) {
            revision = Experiments.contentsRevision
            tree.invalidate()
        }
    }

    override fun KitBuilder.build() {
        if (!handedBack) experiment(view)
    }

    private fun handBack() {
        if (handedBack) return
        handedBack = true
        tree.invalidate()
        val mc = minecraft
        mc.execute { if (mc.gui.screen() === this) mc.gui.setScreen(vanilla) }
    }

    override fun onClose() {
        val player = minecraft.player
        if (player != null && player.containerMenu.containerId == menu.cid) player.closeContainer()
        if (minecraft.gui.screen() === this) super.onClose()
    }

    // Key repeat must never generate additional slot clicks. Esc closes even over a tooltip.
    private fun activationBit(key: Int) = when (key) {
        Keys.ENTER -> 1
        Keys.KP_ENTER -> 2
        Keys.SPACE -> 4
        else -> 0
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = KitInput.key(event.key())
        if (key == Keys.ESCAPE || minecraft.options.keyInventory.matches(event)) {
            onClose()
            return true
        }
        val bit = activationBit(key)
        if (bit != 0) {
            if (held and bit != 0) return true
            held = held or bit
            if (!tree.focusVisible) return true
        }
        super.keyPressed(event)
        return true
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        held = held and activationBit(KitInput.key(event.key())).inv()
        super.keyReleased(event)
        return true
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        super.mouseClicked(click, doubleClick)
        return true
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        super.mouseReleased(click)
        return true
    }

    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        super.mouseDragged(click, dragX, dragY)
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean {
        super.mouseScrolled(mouseX, mouseY, horizontal, vertical)
        return true
    }
}
