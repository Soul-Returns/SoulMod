package com.soulreturns.soulkit.ui

import net.minecraft.world.item.ItemStack

/**
 * A bare item: [stack] drawn at [size] px (16 is Minecraft's own size) with no slot behind it, for a list row's or a
 * heading's leading icon. Unlike [ItemSlot] it takes no input and shows no tooltip. The item is extracted afresh every
 * frame (see [ItemSlot] for why items never replay).
 */
public class ItemIcon(
    /** The item. */
    public val stack: ItemStack,
    /** Its side in px. */
    public val size: Int,
) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun drawSelf(d: KitDraw) {
        drawItem(d, stack, x.toFloat(), y.toFloat(), size)
    }

    override fun narration(): String? = label ?: if (stack.isEmpty) null else stack.hoverName.string
}

/** Draws [stack] with its top-left at [x], [y] scaled to [size] px, inside the draw's scissor. Nothing for an empty stack. */
internal fun drawItem(d: KitDraw, stack: ItemStack, x: Float, y: Float, size: Int) {
    if (stack.isEmpty || d.alpha < 0.35f) return
    val g = d.g
    val scissor = d.scissor
    if (scissor != null) g.scissorStack.push(scissor)
    val pose = g.pose()
    pose.pushMatrix()
    pose.translate(x, y)
    pose.scale(size / 16f, size / 16f)
    g.item(stack, 0, 0)
    pose.popMatrix()
    if (scissor != null) g.scissorStack.pop()
}

/** A bare item ([ItemIcon]) of [size] px. */
public fun KitBuilder.itemIcon(stack: ItemStack, size: Int = 16): ItemIcon = add(ItemIcon(stack, size))
