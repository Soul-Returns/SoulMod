package com.soulreturns.soulkit.vanilla

import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.draw
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.network.chat.Component

/** A SoulKit button in vanilla GUI coordinates. The host screen owns input, focus, tooltips and narration. */
public class KitButtonWidget(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    label: Component,
    variant: ButtonVariant = ButtonVariant.DEFAULT,
    onClick: () -> Unit,
) : Button(x, y, width, height, label, { onClick() }, DEFAULT_NARRATION) {
    private val tree = KitTree { button(message.string, variant = variant, onClick = onClick) }
    private var lastMessage = label

    override fun extractContents(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        if (height <= 0 || width <= 0) return
        if (lastMessage !== message) {
            lastMessage = message
            tree.invalidate()
        }
        val scale = height / 28f
        tree.update((width / scale).toInt(), 28)
        tree.root?.enabled = active
        if (isHovered && active) tree.pointerMoved(1f, 1f) else tree.pointerLeft()
        val focus = if (isFocused && active) tree.root else null
        if (tree.focused !== focus) tree.setFocus(focus, isFocused)
        tree.updateHover()
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(scale, scale)
        tree.draw(g)
        pose.popMatrix()
    }
}
