package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** An underlined text link in the light accent, brightening on hover or keyboard focus; activation runs [onClick]. */
public class LinkText(
    /** The text. */
    public val text: String,
    /** The type style. */
    public val style: TypeStyle,
    onClick: () -> Unit,
) : Node() {
    private val lineH = lineHeightOf(style)
    private var shown = text
    private var inkW = 0

    init {
        label = text
        this.onClick = onClick
        shrink = true
    }

    override val radius: Float get() = 4f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(text, style)).toInt(), maxOf(22, lineH + 1))

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = if (shrink) 0 else natural

    override fun layoutContent(ctx: LayoutContext) {
        shown = fittedLine(text, contentW, style, ctx)
        inkW = if (shown.isEmpty()) 0 else ceil(ctx.textWidth(shown, style)).toInt().coerceAtMost(contentW)
    }

    override fun drawSelf(d: KitDraw) {
        if (inkW == 0) return
        val t = d.theme
        val highlight = if (enabled) maxOf(state.hover.value(d.now), state.focus.value(d.now)) else 0f
        val c = Lerp.color(t.accentLight, t.textStrong, highlight)
        val ty = contentY + (contentH - lineH - 1) / 2
        d.text(shown, contentX.toFloat(), ty.toFloat(), style, c)
        val underline = Lerp.color(c and 0xFFFFFF, c, 0.45f + 0.55f * highlight)
        d.panel(contentX, ty + lineH, contentX + inkW, ty + lineH + 1, 0f, underline)
    }

    override fun narration(): String = named(text, "link")
}

/** An underlined text link (Discord, GitHub issues); a click or Enter/Space runs [onClick]. */
public fun KitBuilder.link(text: String, style: TypeStyle = Tokens.Type.DETAIL, onClick: () -> Unit): LinkText =
    add(LinkText(text, style, onClick))
