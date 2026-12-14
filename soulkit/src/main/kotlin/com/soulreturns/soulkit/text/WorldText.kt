package com.soulreturns.soulkit.text

import com.soulreturns.soulkit.render.WorldProjection
import net.minecraft.client.gui.GuiGraphicsExtractor
import org.joml.Vector2f

/**
 * SoulKit text anchored to a point in the world: drawn on the HUD (inside a
 * [com.soulreturns.soulkit.hud.HudElement]) where [WorldProjection] puts the point, at a fixed on-screen size.
 * Render thread only.
 */
public object WorldText {
    private val at = Vector2f()

    /**
     * Draws [text] centered on world point ([x], [y], [z]) at nominal [size] in [color] (chroma-encoded colors work);
     * false when the point is behind the camera (nothing drawn). Digits are tabular by default, so a changing number
     * keeps the label still.
     */
    public fun draw(
        g: GuiGraphicsExtractor,
        text: String,
        x: Double,
        y: Double,
        z: Double,
        size: Float,
        color: Int,
        font: MsdfFont = MsdfFonts.semibold,
        shadow: Boolean = true,
        tabular: Boolean = true,
    ): Boolean {
        if (!WorldProjection.toHud(x, y, z, at)) return false
        val w = font.widthF(text, size, tabular)
        SoulText.drawRun(g, text, SoulText.snapX(g, at.x - w / 2f), (at.y - size / 2f).toInt(), size, color, font, shadow, tabular = tabular)
        return true
    }
}
