package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** A text link: [text] in the light accent, brightening and underlined while hovered; a click runs [onClick]. */
public class LinkText(
    /** The text. */
    public val text: String,
    /** The type style. */
    public val style: TypeStyle,
    onClick: () -> Unit,
) : Node() {
    init {
        label = text
        this.onClick = onClick
    }

    override val radius: Float get() = 4f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(text, style)).toInt(), lineHeightOf(style) + 1)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = if (enabled) state.hover.value(d.now) else 0f
        val c = Lerp.color(t.accentLight, t.textStrong, h)
        d.text(text, x.toFloat(), y.toFloat(), style, c)
        if (h > 0.01f) {
            val uy = y + lineHeightOf(style)
            d.panel(x, uy, x + w, uy + 1, 0f, d.color(c, h))
        }
    }

    override fun narration(): String = named(text, "link")
}

/** A text link (Discord, GitHub issues): [text] in the light accent, underlined on hover; a click runs [onClick]. */
public fun KitBuilder.link(text: String, style: TypeStyle = Tokens.Type.DETAIL, onClick: () -> Unit): LinkText =
    add(LinkText(text, style, onClick))
