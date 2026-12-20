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
        val room = minOf(maxW, maxTextWidth)
        lines = Wrap.lines(text, room, style, ctx)
        if (widths.size < lines.size) widths = FloatArray(lines.size)
        var widest = 0f
        for (i in lines.indices) {
            widths[i] = ctx.textWidth(lines[i], style)
            widest = maxOf(widest, widths[i])
        }
        return size(minOf(room, ceil(widest).toInt()), lineH * lines.size)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun drawSelf(d: KitDraw) {
        val c = color ?: d.theme.textColorOf(style)
        for (i in lines.indices) d.text(lines[i], contentX + (contentW - widths[i]) / 2f, (contentY + i * lineH).toFloat(), style, c)
    }
}

/** Centered icon and wrapping copy, with an accent button when [actionLabel] and [onAction] are set. */
public fun KitBuilder.emptyState(
    icon: KitIcon,
    title: String,
    text: String? = null,
    tint: Int? = null,
    actionLabel: String? = null,
    actionIcon: KitIcon? = null,
    onAction: (() -> Unit)? = null,
): Flex = add(EmptyContent()) {
    add(StatusMark(icon, tint ?: 0, 44))
    column(gap = 3, align = Align.CENTER) {
        add(CenteredText(title, Tokens.Type.TOOL_TITLE, null, TEXT_MAX))
        if (text != null) add(CenteredText(text, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, TEXT_MAX))
    }
    if (actionLabel != null && onAction != null) {
        button(actionLabel, actionIcon, ButtonVariant.ACCENT, onAction).wrap = true
    }
}.pad(14, 0, 14, 0).label(if (text == null) title else "$title. $text")

private class EmptyContent : Flex(false, 8, Align.CENTER, Justify.CENTER) {
    // A fixed-height tile can give up the vertical margins before crowding the action.
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val content = super.measureContent(maxW, maxH, ctx)
        return size(Size.w(content), Size.h(content) + 40)
    }
}

private const val TEXT_MAX = 250
