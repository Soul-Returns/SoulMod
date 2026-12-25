package com.soulreturns.soulkit.vanilla

import com.soulreturns.soulkit.render.GuiPipelines
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack

/** Player inventory chrome at native GUI scale, using the active resource pack, for previews and sidecars. */
public object VanillaInventory {
    /** Player inventory texture region, in GUI pixels. */
    public const val WIDTH: Int = 176
    /** Player inventory height, in GUI pixels. */
    public const val HEIGHT: Int = 166
    /** Slot pitch, including its one-pixel bevel. */
    public const val SLOT: Int = 18
    /** Distance from the frame edge to the first armor slot. */
    public const val BORDER: Int = 7
    /** Height of a four-slot extension with its top and bottom borders. */
    public const val COLUMN_HEIGHT: Int = 4 * SLOT + 2 * BORDER

    private val back = Identifier.withDefaultNamespace("container/slot_highlight_back")
    private val front = Identifier.withDefaultNamespace("container/slot_highlight_front")

    /** Inventory background at the current origin; [crafting] includes the localized crafting label. */
    public fun frame(g: GuiGraphicsExtractor, font: Font, crafting: Boolean, labelColor: Int) {
        g.blit(GuiPipelines.GUI_TEXTURED, InventoryScreen.INVENTORY_LOCATION, 0, 0, 0f, 0f, WIDTH, HEIGHT, 256, 256)
        if (crafting) g.text(font, Component.translatable("container.crafting"), 97, 6, labelColor, false)
    }

    /** Four slot backgrounds starting at ([x], [y]); [joined] extends the inventory's left edge around them. */
    public fun armorColumn(g: GuiGraphicsExtractor, x: Int, y: Int, joined: Boolean) {
        val p = GuiPipelines.GUI_TEXTURED
        val texture = InventoryScreen.INVENTORY_LOCATION
        val edge = if (joined) BORDER else 0
        val uv = (BORDER - edge).toFloat()
        g.blit(p, texture, x - edge, y - edge, uv, uv, SLOT + edge, 4 * SLOT + edge, 256, 256)
        if (joined) {
            val bottom = y + 4 * SLOT
            g.blit(p, texture, x - BORDER, bottom, 0f, (HEIGHT - BORDER).toFloat(), SLOT, BORDER, 256, 256)
            // Cover the last four pixels of the vertical seam with the flat area below the armor strip.
            g.blit(p, texture, x - BORDER + SLOT, bottom, 3f, 79f, 3, 4, 256, 256)
        }
    }

    /** A stack and its live decorations at the 16 px item's origin, between vanilla's two hover layers. */
    public fun item(g: GuiGraphicsExtractor, font: Font, stack: ItemStack, x: Int, y: Int, hovered: Boolean = false) {
        if (hovered) g.blitSprite(GuiPipelines.GUI_TEXTURED, back, x - 4, y - 4, 24, 24)
        if (!stack.isEmpty) {
            g.item(stack, x, y)
            g.itemDecorations(font, stack, x, y)
        }
        if (hovered) g.blitSprite(GuiPipelines.GUI_TEXTURED, front, x - 4, y - 4, 24, 24)
    }
}
