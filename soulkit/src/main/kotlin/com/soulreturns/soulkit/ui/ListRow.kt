package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** How a [ListRow] looks. */
public enum class RowVariant {
    /** A list row (the mock's `.fr`): 28 px, 40 px with a sub line; the selection marker sits inside its left edge. */
    LIST,

    /** A navigation rail entry: 26 px (38 px with a sub line), with its selection marker in the rail's left padding. */
    NAV,
}

/**
 * A list row: an optional [icon] or leading slot (an avatar, a dot), a [title] with an optional [sub] line (both cut with
 * an ellipsis when the row is narrow), and a trailing slot (a chip, a toggle, a chevron, a keycap). A clickable row
 * lights on hover and deepens while pressed; [selected] gives it an accent wash and a marker suited to the [variant].
 * With an action it is clickable and focusable (Enter/Space); inside a [VirtualList] Page Up/Down,
 * Home and End move focus by rows.
 */
public open class ListRow(
    /** The title. */
    public val title: String,
    /** The line under the title, or null. */
    public val sub: String?,
    /** An icon drawn before the title in the row's text color (null: none, or whatever the leading slot holds). */
    public val icon: KitIcon?,
    /** Whether the row is the selected one. */
    public val selected: Boolean,
    /** The look. */
    public val variant: RowVariant,
) : Flex(true, 10) {
    internal val text = RowText(this)

    /** Whether the title and sub line wrap to more lines instead of ending in an ellipsis (a settings row's description). */
    public var wrap: Boolean = false
        internal set

    private val nav: Boolean get() = variant == RowVariant.NAV

    init {
        padding = Insets.of(PAD_X, 0)
        minHeight = if (nav) (if (sub != null) NAV_TALL_H else NAV_H) else if (sub != null) TALL_H else LIST_H
        label = title
    }

    internal val titleStyle: TypeStyle get() = if (nav) Tokens.Type.LABEL else Tokens.Type.BODY

    override val radius: Float get() = if (nav) Tokens.Radius.CONTROL else Tokens.Radius.ROW

    override val hoverable: Boolean get() = true

    // A wrapping row measures its text in the width its other children leave, so the row is as tall as the wrapped text.
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (!wrap) return super.measureContent(maxW, maxH, ctx)
        var used = gap * (kids.size - 1).coerceAtLeast(0)
        var cross = 0
        for (c in kids) {
            if (c === text) continue
            measureChild(c, maxW, maxH, ctx)
            used += measuredW(c)
            cross = maxOf(cross, measuredH(c))
        }
        measureChild(text, (maxW - used).coerceAtLeast(0), maxH, ctx)
        return size(used + measuredW(text), maxOf(cross, measuredH(text)))
    }

    internal fun hoverAmount(now: Long): Float = if (pressable) state.hover.value(now) else 0f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = hoverAmount(d.now)
        val p = if (pressable) state.press.value(d.now) else 0f
        val x1 = x + w
        val y1 = y + this.h
        if (selected) {
            d.panel(x, y, x1, y1, radius, d.color(t.accent, 0.16f + 0.06f * h + 0.06f * p))
            val mx = if (nav) x - MARKER_OUT else x
            if (y1 - y > 12) {
                d.glow(mx, y + 6, mx + 3, y1 - 6, 2f, 10f, d.color(t.accent, 0.8f))
                d.panel(mx, y + 6, mx + 3, y1 - 6, 2f, t.accent)
            }
        } else if (h > 0.01f || p > 0.01f) {
            d.panel(x, y, x1, y1, radius, d.color(t.surfaceRowHover, minOf(1f, h * 1.2f + p * 1.3f)))
        }
        val color = textColor(d, h)
        val ic = icon
        if (ic != null) d.icon(ic, contentX.toFloat(), y + (this.h - ICON) / 2f, ICON.toFloat(), iconColor(d, color, h))
        val tx = text.x.toFloat()
        if (wrap) {
            val tl = text.titleLines
            val sl = text.subLines
            val th = lineHeightOf(titleStyle)
            val sh = lineHeightOf(SUB)
            var ty = y + (this.h - (tl.size * th + sl.size * sh)) / 2f
            for (i in tl.indices) {
                d.text(tl[i], tx, ty, titleStyle, color)
                ty += th
            }
            for (i in sl.indices) {
                d.text(sl[i], tx, ty, SUB, t.textDim)
                ty += sh
            }
            return
        }
        val sub = text.subShown
        if (sub == null) {
            d.text(text.titleShown, tx, y + (this.h - lineHeightOf(titleStyle)) / 2f, titleStyle, color)
        } else {
            val block = lineHeightOf(titleStyle) + lineHeightOf(SUB)
            val ty = y + (this.h - block) / 2f
            d.text(text.titleShown, tx, ty, titleStyle, color)
            d.text(sub, tx, ty + lineHeightOf(titleStyle), SUB, t.textDim)
        }
    }

    private fun textColor(d: KitDraw, hover: Float): Int {
        val t = d.theme
        if (selected) return if (nav) t.textStrong else t.accentLight
        return Lerp.color(if (nav) NAV_TEXT else t.textBody, t.textStrong, hover)
    }

    private fun iconColor(d: KitDraw, text: Int, hover: Float): Int {
        if (nav) return text
        val t = d.theme
        if (selected) return t.accentLight
        return Lerp.color(t.textDim, t.textSecondary, hover)
    }

    override fun key(key: Int, modifiers: Int): Boolean = VirtualList.handleKey(this, key)

    override fun narration(): String {
        val s = StringBuilder(title)
        if (sub != null) s.append(", ").append(sub)
        if (selected) s.append(", selected")
        return s.toString()
    }

    internal companion object {
        val SUB: TypeStyle = Tokens.Type.SMALL
        const val PAD_X = 8
        const val ICON = 15
        const val LIST_H = 28
        const val TALL_H = 40
        const val NAV_H = 26
        const val NAV_TALL_H = 38
        const val MARKER_OUT = 10
        const val NAV_TEXT = 0xFFA9ADB6.toInt()
    }
}

/** The title and sub line's box in a [ListRow] (the row draws them, so their color follows its hover in one recording). */
internal class RowText(private val row: ListRow) : Node() {
    var titleShown: String = row.title
    var subShown: String? = row.sub
    var titleLines: List<String> = emptyList()
    var subLines: List<String> = emptyList()
    private var wrapWidth = -1
    private var wrapPass = -1
    private var wrapSize = 0L

    init {
        grow = 1f
        shrink = true
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (row.wrap) return wrapTo(maxW, ctx)
        val sub = row.sub
        var w = ctx.textWidth(row.title, row.titleStyle)
        if (sub != null) w = maxOf(w, ctx.textWidth(sub, ListRow.SUB))
        val h = lineHeightOf(row.titleStyle) + if (sub != null) lineHeightOf(ListRow.SUB) else 0
        return size(ceil(w).toInt(), h)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        if (row.wrap) {
            wrapTo(contentW, ctx)
            return
        }
        titleShown = fittedLine(row.title, contentW, row.titleStyle, ctx)
        subShown = row.sub?.let { fittedLine(it, contentW, ListRow.SUB, ctx) }
    }

    private fun wrapTo(width: Int, ctx: LayoutContext): Long {
        val pass = tree?.measurePass
        if (pass != null && pass == wrapPass && width == wrapWidth) return wrapSize
        wrapPass = pass ?: -1
        wrapWidth = width
        titleLines = wrapLines(row.title, width, row.titleStyle, ctx)
        subLines = row.sub?.let { wrapLines(it, width, ListRow.SUB, ctx) } ?: emptyList()
        var widest = 0f
        for (line in titleLines) widest = maxOf(widest, ctx.textWidth(line, row.titleStyle))
        for (line in subLines) widest = maxOf(widest, ctx.textWidth(line, ListRow.SUB))
        wrapSize = size(ceil(widest).toInt(), titleLines.size * lineHeightOf(row.titleStyle) + subLines.size * lineHeightOf(ListRow.SUB))
        return wrapSize
    }

    private fun wrapLines(text: String, width: Int, style: TypeStyle, ctx: LayoutContext): List<String> {
        if (width <= 0 || text.isEmpty() || ctx.textWidth("…", style) > width + 0.5f) return emptyList()
        return Wrap.lines(text, width, style, ctx)
    }
}

/** Ellipsizes a slot label without drawing an ellipsis past its allotted width. */
internal fun fittedLine(text: String, width: Int, style: TypeStyle, ctx: LayoutContext): String {
    if (width <= 0 || text.isEmpty()) return ""
    val shown = Wrap.ellipsize(text, width, style, ctx)
    return if (shown == "…" && ctx.textWidth(shown, style) > width + 0.5f) "" else shown
}

/** Space a [ListRow] keeps for the icon it draws itself. */
internal class RowIconSpace : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(ListRow.ICON, ListRow.ICON)
}

/**
 * A list row (see [ListRow]): [title], an optional [sub] line, an [icon] or a [leading] slot, a [trailing] slot, and
 * [selected]. Clickable and focusable when given [onClick]. With [wrap] the title and sub line wrap instead of ending
 * in an ellipsis, and the row grows to fit them.
 */
public fun KitBuilder.listRow(
    title: String,
    sub: String? = null,
    icon: KitIcon? = null,
    selected: Boolean = false,
    variant: RowVariant = RowVariant.LIST,
    leading: (KitBuilder.() -> Unit)? = null,
    trailing: (KitBuilder.() -> Unit)? = null,
    wrap: Boolean = false,
    onClick: (() -> Unit)? = null,
): ListRow {
    val r = ListRow(title, sub, icon, selected, variant)
    if (wrap) {
        r.wrap = true
        r.padding = Insets.of(ListRow.PAD_X, WRAP_PAD_Y)
    }
    if (icon != null) r.kids.add(RowIconSpace())
    if (leading != null) KitBuilder(r.kids).leading()
    r.kids.add(r.text)
    if (trailing != null) KitBuilder(r.kids).trailing()
    r.onClick = onClick
    return add(r)
}

/** Px above and below a wrapping row's text. */
private const val WRAP_PAD_Y = 6

/**
 * A navigation rail entry: a [ListRow] in [RowVariant.NAV] with an [icon] (or a [leading] slot, a count box say) and an
 * optional [sub] line under the title (a two-line entry, 38 px), [selected] for the current page.
 */
public fun KitBuilder.railItem(
    title: String,
    icon: KitIcon?,
    selected: Boolean = false,
    trailing: (KitBuilder.() -> Unit)? = null,
    sub: String? = null,
    leading: (KitBuilder.() -> Unit)? = null,
    onClick: () -> Unit,
): ListRow = listRow(title, sub, icon = icon, selected = selected, variant = RowVariant.NAV, leading = leading, trailing = trailing, onClick = onClick)
