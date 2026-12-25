package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButton
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.SIZE
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.Spot
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Container
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component

/** Live controls use the container's GUI pixels, not Soul's menu scale. */
internal class InventoryButtonPainter(val spot: Spot, button: InventoryButton) : Node() {
    private val stack = InventoryButtonIcons.stack(button)
    val lines by lazy(LazyThreadSafetyMode.NONE) { tooltip(button) }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hover = state.hover.value(d.now)
        val fill = SoulPanel.over(Lerp.color(t.surfaceControl, t.surfaceControlHover, hover), t.surfaceWindow)
        val edge = Lerp.color(SoulPanel.over(t.borderControl, t.surfacePopup), t.accentLight, hover)
        d.panel(x, y, x + w, y + h, Tokens.Radius.KBD, fill, edge)
    }

    override fun drawChildren(d: KitDraw) {
        d.g.fakeItem(stack, x + 1, y + 1)
    }

    class Lattice : Container() {
        override fun layoutContent(ctx: LayoutContext) {
            for (child in children) {
                val spot = (child as InventoryButtonPainter).spot
                placeChild(child, x + spot.x, y + spot.y, SIZE, SIZE, ctx)
            }
        }
    }

    companion object {
        private val dropFill = Tokens.State.OK and 0xFFFFFF or 0x40000000

        fun freeSpot(g: GuiGraphicsExtractor, spot: Spot) {
            SoulPanel.draw(g, spot.x, spot.y, spot.x + SIZE, spot.y + SIZE, Tokens.Radius.KBD, dropFill, Tokens.State.OK)
        }

        fun drag(g: GuiGraphicsExtractor, button: InventoryButton, x: Int, y: Int, clip: ScreenRectangle? = null) {
            SoulPanel.draw(g, x, y, x + SIZE, y + SIZE, Tokens.Radius.KBD,
                SoulPanel.over(dropFill, Tokens.Surface.POPUP), Tokens.State.OK, scissor = clip)
            g.fakeItem(InventoryButtonIcons.stack(button), x + 1, y + 1)
        }

        fun tooltip(button: InventoryButton): List<Component> {
            val command = button.command.trim().removePrefix("/").trimStart()
            val commandLine =
                if (command.isEmpty()) Component.literal("No command").withStyle(ChatFormatting.DARK_GRAY)
                else Component.literal("/$command").withStyle(ChatFormatting.GRAY)
            return if (button.label.isBlank()) listOf(commandLine) else listOf(Component.literal(button.label), commandLine)
        }
    }
}
