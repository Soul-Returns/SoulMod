package com.soulreturns.features.inventory

import com.soulreturns.config.cfg
import com.soulreturns.features.darkui.DarkUi
import com.soulreturns.soulkit.color.Chroma
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.clipBox
import com.soulreturns.soulkit.vanilla.VanillaGui
import com.soulreturns.soulkit.vanilla.VanillaInventory
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.inventory.Slot
import kotlin.math.roundToInt

internal class InventoryInfoPreview : Node() {
    override fun dynamic(now: Long): Boolean = true

    override fun drawSelf(d: KitDraw) {
        val clip = d.clipBox(x, y, w, h) ?: return
        val g = d.g
        val pose = g.pose()
        val zoom = minOf(w.toFloat() / InventoryPreview.WIDTH, h.toFloat() / InventoryPreview.HEIGHT) * pose.m00()
        val left = (pose.m20() + (x + w / 2f) * pose.m00() - InventoryPreview.WIDTH * zoom / 2f).roundToInt()
        val top = (pose.m21() + (y + h / 2f) * pose.m11() - InventoryPreview.HEIGHT * zoom / 2f).roundToInt()
        val mx = if (d.hasPointer) (pose.m20() + d.pointerX * pose.m00()).roundToInt() else left + (50 * zoom).roundToInt()
        val my = if (d.hasPointer) (pose.m21() + d.pointerY * pose.m11()).roundToInt() else top + (43 * zoom).roundToInt()

        // The entity pass needs absolute GUI coordinates, including the window's entrance transform.
        g.scissorStack.push(clip)
        pose.pushMatrix()
        pose.identity()
        pose.pushMatrix()
        pose.translate(left.toFloat(), top.toFloat())
        pose.scale(zoom, zoom)
        InventoryPreview.drawFrame(g, forceInfo = true)
        pose.popMatrix()
        InventoryPreview.drawPlayer(g, left, top, mx, my, zoom)
        pose.popMatrix()
        g.scissorStack.pop()
    }
}

/**
 * The player inventory as an editor preview draws it: texture, the active hides, the info display
 * and the player's items. Shared by every screen that shows "your inventory with this setting",
 * so a preview can never disagree with the real one.
 */
object InventoryPreview {
    const val WIDTH = VanillaInventory.WIDTH
    const val HEIGHT = VanillaInventory.HEIGHT

    private val LABEL = 0xFF404040.toInt()
    private val SLOT_HIGHLIGHT = 0x80FFFFFF.toInt()

    /**
     * Draw the frame with its top-left at the current pose's origin. [highlight] picks slots to
     * light up under their item (the buttons editor marks the one an icon would be copied from);
     * [forceInfo] shows the info display as if it were enabled, for its own settings screen.
     */
    fun drawFrame(g: GuiGraphicsExtractor, forceInfo: Boolean = false, highlight: (Slot) -> Boolean = { false }) {
        val mc = Minecraft.getInstance()
        VanillaInventory.frame(g, mc.font, !forceInfo && !cfg.general.craftingGridHidden, DarkUi.label(LABEL))
        InventoryCleanup.draw(g, 0, 0, preview = true, forceInfo = forceInfo)
        val player = mc.player ?: return
        for (slot in player.inventoryMenu.slots) {
            val stack = slot.item
            if (stack.isEmpty || !slot.isActive) continue
            if (forceInfo && (slot.index < 5 || slot.index == 45)) continue
            if (highlight(slot)) Chroma.fill(g, slot.x, slot.y, slot.x + 16, slot.y + 16, SLOT_HIGHLIGHT)
            VanillaInventory.item(g, mc.font, stack, slot.x, slot.y)
        }
    }

    /**
     * The player model for a frame at ([frameX], [frameY]) in unscaled screen pixels, drawn at
     * [zoom]× size. It renders through its own picture-in-picture pass, which does not follow a
     * scaled pose, so a zoomed preview passes the zoom here instead of scaling the pose.
     */
    fun drawPlayer(g: GuiGraphicsExtractor, frameX: Int, frameY: Int, mouseX: Int, mouseY: Int, zoom: Float = 1f) {
        val player = Minecraft.getInstance().player ?: return
        fun at(v: Int): Int = Math.round(v * zoom)
        VanillaGui.entityFollowsMouse(
            g,
            frameX + at(26), frameY + at(8), frameX + at(75), frameY + at(78),
            Math.round(30 * zoom), 0.0625f, mouseX.toFloat(), mouseY.toFloat(), player,
        )
    }
}
