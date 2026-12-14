package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.text.VanillaText
import com.soulreturns.soulkit.text.VanillaTextStyle
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.ceil

/**
 * [text] drawn by Minecraft's own font renderer in [style] (a resource-pack font, a scale, the shadow), laid out like
 * [TextNode]: one line that ends in an ellipsis when its box is narrower, or with [wrap] Minecraft's word wrap (`\n`
 * breaks) at most [maxLines] lines. A line is 9 font pixels tall. Colors in the text win over [color].
 */
public class VanillaTextNode(
    /** The text (its styles and `§` codes are kept). */
    public val text: Component,
    /** Font, scale and shadow. */
    public val style: VanillaTextStyle,
    /** ARGB of text without a color of its own. */
    public val color: Int,
    /** Whether the text wraps. */
    public val wrap: Boolean,
    /** Most lines shown when wrapping. */
    public val maxLines: Int = Int.MAX_VALUE,
) : Node() {
    private var lines: List<FormattedCharSequence> = emptyList()

    init {
        shrink = !wrap
        label = text.string
    }

    private val lineH: Int get() = ceil(style.lineHeight - 0.01f).toInt()

    // The shadow reaches one font pixel past the advance.
    private val shadowW: Float get() = if (style.shadow) style.scale else 0f

    private fun wrapped(maxW: Int): List<FormattedCharSequence> {
        val all = VanillaText.split(text, style, maxW - shadowW)
        return if (all.size > maxLines) all.subList(0, maxLines) else all
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (!wrap) return size(ceil(VanillaText.width(text, style) + shadowW).toInt(), lineH)
        val ls = wrapped(maxW)
        var w = 0f
        for (l in ls) w = maxOf(w, VanillaText.width(l, style))
        return size(ceil(w + shadowW).toInt(), lineH * ls.size.coerceAtLeast(1))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        if (!wrap) return 0
        // The longest word: Minecraft's wrap breaks inside a word only when it is wider than the line.
        var m = 0f
        for (word in text.string.split(' ', '\n')) {
            if (word.isNotEmpty()) m = maxOf(m, VanillaText.width(Component.literal(word), style))
        }
        return ceil(m + shadowW).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        lines = if (wrap) wrapped(contentW) else listOf(VanillaText.ellipsize(text, style, contentW - shadowW))
    }

    override fun drawSelf(d: KitDraw) {
        val h = lineH
        for (i in lines.indices) d.vanillaText(lines[i], contentX.toFloat(), (contentY + i * h).toFloat(), style, color)
    }
}

/**
 * [text] (`§` codes allowed) in Minecraft's own font: [style] picks a resource-pack font, the scale (logical px per font
 * pixel) and the shadow; [color] colors text without a color code. One line with an ellipsis, or [wrap]. See
 * [VanillaTextNode].
 */
public fun KitBuilder.vanillaText(
    text: String,
    style: VanillaTextStyle = VanillaTextStyle.DEFAULT,
    color: Int = 0xFFFFFFFF.toInt(),
    wrap: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
): VanillaTextNode = add(VanillaTextNode(Component.literal(text), style, color, wrap, maxLines))

/** A [Component] in Minecraft's own font; see [vanillaText]. */
public fun KitBuilder.vanillaText(
    text: Component,
    style: VanillaTextStyle = VanillaTextStyle.DEFAULT,
    color: Int = 0xFFFFFFFF.toInt(),
    wrap: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
): VanillaTextNode = add(VanillaTextNode(text, style, color, wrap, maxLines))
