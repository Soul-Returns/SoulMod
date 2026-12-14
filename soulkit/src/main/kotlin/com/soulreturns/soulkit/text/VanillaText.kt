package com.soulreturns.soulkit.text

import com.soulreturns.soulkit.color.Chroma
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import kotlin.math.roundToInt

/**
 * How [VanillaText] draws: Minecraft's font [font] (null: the default font; else any font of a resource pack, such as
 * `minecraft:uniform`, `minecraft:alt` or a pack's own glyph font), [scale] logical px per font pixel (1 = Minecraft's
 * own size: a line is 9 px, capitals 7 px), with Minecraft's drop [shadow].
 */
public class VanillaTextStyle(
    /** The font, e.g. `minecraft:uniform`; null for Minecraft's default font. */
    public val font: Identifier? = null,
    /** Logical px per font pixel; whole numbers keep the font's pixels even. */
    public val scale: Float = 1f,
    /** Minecraft's drop shadow: a copy at a quarter of the brightness, one font pixel right and down. */
    public val shadow: Boolean = false,
) {
    init {
        require(scale > 0f) { "scale must be positive" }
    }

    internal val style: Style = if (font == null) Style.EMPTY else Style.EMPTY.withFont(FontDescription.Resource(font))

    /** The height of one line in logical px (Minecraft's 9 px line times [scale]). */
    public val lineHeight: Float get() = Minecraft.getInstance().font.lineHeight * scale

    /** This style with [shadow] on or off. */
    public fun withShadow(shadow: Boolean): VanillaTextStyle = VanillaTextStyle(font, scale, shadow)

    /** This style at another [scale]. */
    public fun withScale(scale: Float): VanillaTextStyle = VanillaTextStyle(font, scale, shadow)

    /** Styles. */
    public companion object {
        /** Minecraft's default font at its own size, no shadow. */
        public val DEFAULT: VanillaTextStyle = VanillaTextStyle()
    }
}

/**
 * Text drawn by Minecraft's own font renderer, next to SoulKit's MSDF text ([SoulText]): the default font or any font
 * [Identifier] from a resource pack (bitmap glyph fonts included), `§` codes and [Component] styles, Minecraft's shadow.
 * Sizes are logical px ([VanillaTextStyle.scale] per font pixel); the origin snaps to a physical pixel. For crisp
 * glyphs the pose must map a font pixel to whole screen pixels: draw under a pixel-snapped pose
 * ([com.soulreturns.soulkit.scale.PixelScale]). Render thread only.
 */
public object VanillaText {
    /** [text] in [style]'s font: its own styles (colors, bold, a font of its own) win over the font. */
    public fun styled(text: Component, style: VanillaTextStyle): Component =
        if (style.font == null) text else Component.empty().withStyle(style.style).append(text)

    /** [text] (`§` codes allowed) in [style]'s font. */
    public fun styled(text: String, style: VanillaTextStyle): Component = Component.literal(text).withStyle(style.style)

    /** The advance width of [text] in logical px (without the shadow). */
    public fun width(text: Component, style: VanillaTextStyle): Float = font().width(styled(text, style)) * style.scale

    /** The advance width of a laid-out line in logical px (without the shadow). */
    public fun width(line: FormattedCharSequence, style: VanillaTextStyle): Float = font().width(line) * style.scale

    /**
     * [text] broken into lines at most [maxWidth] logical px wide (Minecraft's own word wrap; `\n` breaks), already in
     * [style]'s font.
     */
    public fun split(text: Component, style: VanillaTextStyle, maxWidth: Float): List<FormattedCharSequence> =
        font().split(styled(text, style), (maxWidth / style.scale).toInt().coerceAtLeast(1))

    /**
     * [text] on one line of at most [maxWidth] logical px: as it is when it fits, else cut and ended with an ellipsis.
     */
    public fun ellipsize(text: Component, style: VanillaTextStyle, maxWidth: Float): FormattedCharSequence {
        val f = font()
        val styled = styled(text, style)
        val avail = (maxWidth / style.scale).toInt()
        if (f.width(styled) <= avail) return styled.visualOrderText
        val dots = FormattedText.of(ELLIPSIS, style.style)
        val cut = f.substrByWidth(styled, (avail - f.width(dots)).coerceAtLeast(0))
        return net.minecraft.locale.Language.getInstance().getVisualOrder(FormattedText.composite(cut, dots))
    }

    /**
     * Draws [line] with its top-left at ([x], [y]) logical px of the current pose (the top of a 9 px line; capitals
     * start one font pixel down), in [color] (ARGB; `§` colors in the text win), inside [scissor] when given. A chroma
     * color draws flat (the rainbow's color at the line's start): Minecraft's text pipeline has no chroma variant.
     */
    public fun draw(
        g: GuiGraphicsExtractor,
        line: FormattedCharSequence,
        x: Float,
        y: Float,
        style: VanillaTextStyle,
        color: Int,
        scissor: ScreenRectangle? = null,
    ) {
        if ((color ushr 24) == 0) return
        val pose = g.pose()
        if (scissor != null) g.scissorStack.push(scissor)
        pose.pushMatrix()
        pose.translate(SoulText.snapX(g, x), snapY(g, y))
        pose.scale(style.scale, style.scale)
        g.text(font(), line, 0, 0, Chroma.flatten(color, pose, 0f, 4f), style.shadow)
        pose.popMatrix()
        if (scissor != null) g.scissorStack.pop()
    }

    /** Draws [text] on one line; see [draw]. */
    public fun draw(g: GuiGraphicsExtractor, text: Component, x: Float, y: Float, style: VanillaTextStyle, color: Int, scissor: ScreenRectangle? = null) {
        draw(g, styled(text, style).visualOrderText, x, y, style, color, scissor)
    }

    private fun snapY(g: GuiGraphicsExtractor, y: Float): Float {
        val m = g.pose()
        val s = m.m11()
        if (s == 0f) return y
        val gs = Minecraft.getInstance().window.guiScale.toFloat()
        return ((((y * s + m.m21()) * gs).roundToInt()) / gs - m.m21()) / s
    }

    private fun font(): Font = Minecraft.getInstance().font

    private const val ELLIPSIS = "..."
}
