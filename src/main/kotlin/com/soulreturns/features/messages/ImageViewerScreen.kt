package com.soulreturns.features.messages

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.ui.screen.SoulScreenBase
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.min
import kotlin.math.roundToInt

/** A Soul message's image, as large as the screen allows ([DmChat]'s `[Image]`, a bubble's picture). A click or Esc closes it. */
class ImageViewerScreen private constructor(private val parent: Screen?, private val id: String) : SoulScreenBase(Component.literal("Image")) {
    override fun isPauseScreen() = false

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        regions.clear()
        val s = SoulUi.factor()
        val uiW = (width / s).toInt()
        val uiH = (height / s).toInt()
        g.pose().pushMatrix()
        g.pose().scale(s, s)
        g.fill(0, 0, uiW, uiH, BACKDROP)
        val entry = DmImages.attachment(id, DmImages.FULL_SIDE)
        val picture = entry.picture
        if (picture == null) {
            drawTextCentered(g, entry.failed ?: "Loading…", uiW / 2, uiH / 2 - 5, if (entry.failed != null) ERROR else MUTED, 11f)
        } else {
            val maxW = uiW * 0.9f
            val maxH = (uiH - 40) * 0.9f
            // Fit the screen, but never past two physical pixels per image pixel.
            val scale = min(min(maxW / picture.width, maxH / picture.height), 2f / SoulUi.scale)
            val w = (picture.width * scale).roundToInt()
            val h = (picture.height * scale).roundToInt()
            val x0 = (uiW - w) / 2
            val y0 = (uiH - 24 - h) / 2
            DmImages.draw(g, entry, x0, y0, x0 + w, y0 + h)
        }
        drawTextCentered(g, "Click or Esc to close", uiW / 2, uiH - 18, MUTED, 10f)
        region(0, 0, uiW, uiH) { onClose() }
        g.pose().popMatrix()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose()
            return true
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().setScreenAndShow(parent) else super.onClose()
    }

    override fun removed() {
        if (parent == null) DmImages.releaseAll()
        super.removed()
    }

    companion object {
        private val BACKDROP = 0xE0000000.toInt()
        private val MUTED = 0xFF888888.toInt()
        private val ERROR = 0xFFFF6B6B.toInt()

        /** Opens the viewer over [parent] (back to it on close), or over the game. */
        fun open(parent: Screen?, id: String) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(ImageViewerScreen(parent, id)) }
        }
    }
}
