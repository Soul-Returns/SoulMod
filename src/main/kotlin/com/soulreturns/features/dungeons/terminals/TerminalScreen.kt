package com.soulreturns.features.dungeons.terminals

import com.soulreturns.config.cfg
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil

/** Owns the screen only. The server menu stays open, and [TerminalSession] validates every individual press. */
class TerminalScreen(private val vanilla: ContainerScreen, private val session: TerminalSession) : KitScreen(vanilla.title) {
    private companion object {
        const val PAD = 18
        const val HEADER = 24
        const val HEADER_GAP = 10
        val TITLE = TypeStyle(17f, 600, 0f, false, 21f)
        val COUNTER = TypeStyle(15f, 600, 0f, false, 19f)
    }

    private val type = session.spec.type
    private var settings = cfg.dungeons.terminals
    private var board = TerminalBoard(type, settings.guiSize, settings.rubixLabels)
    private val headerWidth by lazy {
        ceil(KitText.width(session.spec.title, TITLE).coerceAtMost(400f) + 16 + KitText.width("88/88 left", COUNTER)).toInt()
    }
    private val panelWidth get() = 2 * PAD + if (settings.showTitle) maxOf(headerWidth, board.width) else board.width
    private val panelHeight get() = 2 * PAD + board.height + if (settings.showTitle) HEADER + HEADER_GAP else 0
    private var handedBack = false
    private var shown: TerminalTracker.Solution? = null
    private val stacks = if (type === TerminalType.Select || type === TerminalType.StartsWith || type === TerminalType.Order)
        arrayOfNulls<ItemStack>(type.size) else null

    override val backdrop = false
    override val minLayoutWidth get() = panelWidth + 16
    override val minLayoutHeight get() = panelHeight + 16
    override fun isInGameUi() = true
    override fun tick() = poll()

    private fun poll() {
        session.poll()
        if (handedBack || session.state != TerminalSession.FAILED) return
        handedBack = true
        tree.invalidate()
        val mc = minecraft ?: return
        mc.execute { if (mc.gui.screen() === this && mc.player?.containerMenu === session.menu) mc.gui.setScreen(vanilla) }
    }

    override fun onClose() {
        val player = minecraft?.player
        if (player != null && player.containerMenu === session.menu) player.closeContainer()
        if (minecraft?.gui?.screen() === this) super.onClose()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (minecraft?.options?.keyInventory?.matches(event) == true) onClose() else super.keyPressed(event)
        return true
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        super.mouseClicked(click, doubleClick)
        return true
    }

    override fun mouseReleased(click: MouseButtonEvent) = true
    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double) = true
    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double) = true

    override fun beforeFrame() {
        poll()
        if (handedBack) return
        val next = cfg.dungeons.terminals
        if (next != settings) {
            settings = next
            board = TerminalBoard(type, next.guiSize, next.rubixLabels)
            tree.invalidate()
        }
        if (session.flashSlot >= 0) board.feedback(session.flashSlot, session.flash(session.flashSlot))
        // A fresh solve on every frame is essential for Melody; rebuild only when something visible changed.
        val old = shown
        val solution = session.solution
        if (old?.cells != solution?.cells || old?.melody != solution?.melody || old?.melodyLocked != solution?.melodyLocked ||
            old?.remaining != solution?.remaining || old?.total != solution?.total
        ) {
            shown = solution
            tree.invalidate()
        }
        if (stacks != null) for (slot in type.board) {
            val stack = session.view[slot]
            if (stacks[slot] !== stack) {
                stacks[slot] = stack
                tree.invalidate()
            }
        }
    }

    override fun KitBuilder.build() {
        if (handedBack) return
        center {
            surface(gap = HEADER_GAP) {
                if (settings.showTitle) row(gap = 16) {
                    text(session.spec.title, TITLE, tree.theme.textStrong).grow()
                    val solution = shown
                    val count = if (solution == null) "…" else "${solution.remaining}/${solution.total} left"
                    text(count, COUNTER, if (solution?.remaining == 0) TerminalColors.CHECK else tree.theme.textSecondary)
                }.fixedHeight(HEADER)
                board.mount(this, shown, session.view) { slot, button ->
                    if (!handedBack && minecraft?.gui?.screen() === this@TerminalScreen) session.click(slot, button)
                }.alignSelf(Align.CENTER)
            }.pad(PAD).sized(panelWidth, panelHeight)
        }
    }
}
