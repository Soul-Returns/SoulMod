package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.render.EdgeFade
import com.soulreturns.soulkit.text.MsdfFont
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.roundToInt

/**
 * Text in a [TypeStyle], in the menu font the player chose: measuring for layout and drawing one line in its line box.
 * Letter spacing ([TypeStyle.tracking], in em) is placed per glyph; plain text keeps kerning.
 */
public object KitText {
    /** Layout measurement with the menu fonts. */
    public val metrics: LayoutContext = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = width(text, style)
    }

    /** The menu font of [style]'s weight. */
    public fun font(style: TypeStyle): MsdfFont = if (style.weight >= 600) MsdfFonts.menuSemibold else MsdfFonts.menuRegular

    /** Letter spacing of [style] in px. */
    public fun trackingPx(style: TypeStyle): Float = style.tracking * style.px

    /** The advance width of [text] in [style] (px). */
    public fun width(text: String, style: TypeStyle): Float {
        val f = font(style)
        val w = f.widthF(text, style.size)
        val t = trackingPx(style)
        return if (t == 0f) w else w + t * (text.length - 1).coerceAtLeast(0)
    }

    /**
     * Draws [text] with its line box's top-left at ([x], [y]); the cap height sits centered in [TypeStyle.lineHeight].
     * With [fade] the glyphs fade out toward its edges.
     */
    public fun draw(g: GuiGraphicsExtractor, text: String, x: Float, y: Float, style: TypeStyle, color: Int, scissor: ScreenRectangle? = null, fade: EdgeFade? = null) {
        if (text.isEmpty() || (color ushr 24) == 0) return
        val f = font(style)
        val top = y + style.lineHeight / 2f - f.centerOffsetPx(style.size)
        val t = trackingPx(style)
        if (t == 0f) {
            SoulText.drawRun(g, text, SoulText.snapX(g, x), top.roundToInt(), style.size, color, f, shadow = false, scissor = scissor, fade = fade)
        } else {
            SoulText.drawWithCopies(g, text, x, top, style.size, color, f, t, NO_COPIES, scissor, fade)
        }
    }

    private val NO_COPIES: List<SoulText.Copy> = emptyList()
}
