package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/**
 * An icon in a soft glowing box (the dashboard's card icon, `.cl .ib`): a [tint] wash with a hairline of it, a glow
 * around and the icon in the middle. With [float] it bobs up and down by 3 px every 4 s (the mock's `float`), unless
 * motion is reduced.
 */
public class GlowIcon(
    /** The icon. */
    public val icon: KitIcon,
    /** The tint, or null for the theme's accent. */
    public val tint: Int?,
    /** The box's side in px. */
    public val size: Int,
    /** Whether it floats. */
    public val float: Boolean,
) : Node() {
    override val radius: Float get() = size * 0.29f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun lift(now: Long): Float = if (float && !Motion.reduced) FLOAT_PX * Motion.pingPong(FLOAT_MS, now) else 0f

    override fun dynamic(now: Long): Boolean = float && !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val c = tint ?: d.theme.accent
        val x1 = x + w
        val y1 = y + h
        d.glow(x, y, x1, y1, radius, GLOW_BLUR, d.color(c, GLOW_ALPHA))
        d.panel(x, y, x1, y1, radius, d.color(c, 0.13f), d.color(c, 0.25f))
        val s = size * 0.5f
        d.icon(icon, x + (w - s) / 2f, y + (h - s) / 2f, s, c)
    }

    private companion object {
        const val GLOW_BLUR = 26f
        const val GLOW_ALPHA = 0.28f
        const val FLOAT_PX = 3f
        const val FLOAT_MS = 2000L
    }
}

/** A paragraph whose lines are centered (an empty state's text), at most [maxTextWidth] px wide. */
public class CenteredText(
    /** The text. */
    public val text: String,
    /** The type style. */
    public val style: TypeStyle,
    /** The color, or null for the style's level color. */
    public val color: Int?,
    /** The widest a line gets. */
    public val maxTextWidth: Int,
) : Node() {
    private var lines: List<String> = emptyList()
    private var widths = FloatArray(0)
    private val lineH = lineHeightOf(style)

    init {
        label = text
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val ls = Wrap.lines(text, minOf(maxW, maxTextWidth), style, ctx)
        var w = 0
        for (l in ls) w = maxOf(w, ceil(ctx.textWidth(l, style)).toInt())
        return size(w, lineH * ls.size.coerceAtLeast(1))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var m = 0f
        for (word in text.split(' ')) m = maxOf(m, ctx.textWidth(word, style))
        return ceil(m).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        lines = Wrap.lines(text, contentW, style, ctx)
        widths = FloatArray(lines.size) { ctx.textWidth(lines[it], style) }
    }

    override fun drawSelf(d: KitDraw) {
        val c = color ?: d.theme.textColorOf(style)
        for (i in lines.indices) d.text(lines[i], contentX + (contentW - widths[i]) / 2f, (contentY + i * lineH).toFloat(), style, c)
    }
}

/**
 * An empty state (the dashboard's first start: "No contest running."): [icon] floating in a soft glowing box in
 * [tint], a [title], an optional [text] under it and an optional accent button ([actionLabel], [actionIcon], [onAction]).
 * Centered in the space it gets.
 */
public fun KitBuilder.emptyState(
    icon: KitIcon,
    title: String,
    text: String? = null,
    tint: Int? = null,
    actionLabel: String? = null,
    actionIcon: KitIcon? = null,
    onAction: (() -> Unit)? = null,
): Flex = column(gap = 4, align = Align.CENTER, justify = Justify.CENTER) {
    add(GlowIcon(icon, tint, ICON_BOX, float = true))
    gap(h = 6)
    text(title, Tokens.Type.TOOL_TITLE)
    if (text != null) add(CenteredText(text, Tokens.Type.DETAIL, null, TEXT_MAX))
    if (actionLabel != null && onAction != null) {
        gap(h = 6)
        button(actionLabel, actionIcon, ButtonVariant.ACCENT, onAction)
    }
}.label(title)

private const val ICON_BOX = 44
private const val TEXT_MAX = 210
