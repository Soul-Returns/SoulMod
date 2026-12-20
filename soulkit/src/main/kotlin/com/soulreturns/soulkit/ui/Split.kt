package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens

/** Navigation beside a content pane, or above it when a responsive [split] is narrow. */
public class Split internal constructor(
    private val railWidth: Int,
    private val compactBelow: Int,
    filter: (KitBuilder.() -> Unit)?,
    entries: KitBuilder.() -> Unit,
    strip: OptionStrip?,
    content: KitBuilder.() -> Unit,
) : Container() {
    internal val rail: Box
    private val bar: Box?
    private val body: Flex
    private var measuredFor = -1

    /** Whether navigation is above the content after layout. */
    public var compact: Boolean = false
        private set

    init {
        val b = KitBuilder(kids)
        rail = b.box(Tokens.Radius.ROW, RAIL_FILL, horizontal = false, gap = 8) {
            if (filter != null) column { filter() }.pad(RAIL_INSET, 0, 8, 0)
            scroll {
                column(gap = 4) { entries() }.pad(RAIL_INSET, 0, 8, 0)
            }.key("rail").grow()
        }.pad(0, 10, 0, 10)
        bar = if (strip == null) null else b.box(Tokens.Radius.ROW, RAIL_FILL, horizontal = false) { add(strip) }.pad(4)
        body = b.column { content() }
    }

    private fun compactAt(width: Int): Boolean = bar != null && width < maxOf(compactBelow, railWidth + GAP)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        measuredFor = maxW
        if (bar != null && compactAt(maxW)) {
            measureChild(bar, maxW, maxH, ctx)
            val top = measuredH(bar) + GAP
            measureChild(body, maxW, (maxH - top).coerceAtLeast(0), ctx)
            return size(maxOf(measuredW(bar), measuredW(body)), top + measuredH(body))
        }
        measureChild(rail, railWidth, maxH, ctx)
        measureChild(body, (maxW - railWidth - GAP).coerceAtLeast(0), maxH, ctx)
        return size(railWidth + GAP + measuredW(body), maxOf(measuredH(rail), measuredH(body)))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int =
        if (bar == null) railWidth + GAP + body.minContent else body.minContent

    override fun layoutContent(ctx: LayoutContext) {
        if (measuredFor != contentW) measureContent(contentW, contentH, ctx)
        compact = compactAt(contentW)
        rail.inert = compact
        bar?.inert = !compact
        val top = if (bar != null && compact) {
            placeChild(bar, contentX, contentY, contentW, measuredH(bar), ctx)
            bar.h + GAP
        } else {
            placeChild(rail, contentX, contentY, railWidth, contentH, ctx)
            0
        }
        val left = if (compact) 0 else railWidth + GAP
        val bw = (contentW - left).coerceAtLeast(0)
        val bh = (contentH - top).coerceAtLeast(0)
        placeChild(body, contentX + left, contentY + top, bw, bh, ctx)
    }

    override fun drawChildren(d: KitDraw) {
        d.drawNode(if (bar != null && compact) bar else rail)
        d.drawNode(body)
    }

    private companion object {
        const val GAP = 12
    }
}

/** A custom fixed-width rail with a pinned [filter] and scrolling [railGroup]s and [railItem]s beside [content]. */
public fun KitBuilder.split(
    railWidth: Int = 184,
    filter: (KitBuilder.() -> Unit)? = null,
    rail: KitBuilder.() -> Unit,
    content: KitBuilder.() -> Unit,
): Split = add(Split(railWidth, 0, filter, rail, null, content))

/**
 * A [railWidth] px navigation rail that becomes a horizontally scrollable row above [content] when the split is
 * narrower than [compactBelow]. Give every destination in [items] a text label, even with an icon.
 * [title] labels the group and the compact row.
 */
public fun KitBuilder.split(
    items: List<StripItem>,
    selected: Int,
    onChange: (Int) -> Unit,
    title: String? = null,
    railWidth: Int = 136,
    compactBelow: Int = 510,
    content: KitBuilder.() -> Unit,
): Split {
    val strip = OptionStrip(items, selected, StripStyle.NAV, onChange).also { it.label = title ?: "Navigation" }
    val rail: KitBuilder.() -> Unit = {
        if (title != null) caption(title, Tokens.Text.SECONDARY).pad(8, 4, 8, 4)
        for ((i, item) in items.withIndex()) {
            require(item.text.isNotBlank()) { "Navigation destinations need a text label" }
            val trailing: (KitBuilder.() -> Unit)? = if (item.count == null && item.tag == null && item.dot == 0) null else {
                {
                    if (item.count != null) badge(item.count)
                    if (item.tag != null) chip(item.tag)
                    if (item.dot != 0) dot(item.dot, pulse = false)
                }
            }
            railItem(item.text, item.icon, selected == i, trailing) {
                if (i != selected) onChange(i)
            }.enabled(item.enabled)
        }
    }
    return add(Split(railWidth, compactBelow, null, rail, strip, content))
}

/** Room left of rail entries for the selection marker ([RowVariant.NAV] draws it 10 px outside the entry). */
private const val RAIL_INSET = 10

/** A caption heading a group of rail entries; [first] drops the space above it. */
public fun KitBuilder.railGroup(title: String, first: Boolean = false): TextNode =
    text(title, Tokens.Type.CAPTION, color = RAIL_CAPTION).pad(8, if (first) 0 else 10, 0, 3)

private const val RAIL_CAPTION = 0xFF666A73.toInt()

/**
 * A window's own rail (the Settings and setup screens' left column): [content] in a column [width] px wide over the
 * rail's slice of the enclosing [SurfaceBox] window, a lighter [fill] cut to the window's rounded corners and a
 * hairline [edge] at its right. Place it first in the window's row. [content] is the rail's own scope; pad it there.
 */
public fun KitBuilder.windowRail(width: Int, fill: Int = RAIL_FILL, edge: Int = RAIL_EDGE, content: KitBuilder.() -> Unit): Stack =
    stack {
        add(WindowRailBackground(fill, edge))
        content()
    }.fixedWidth(width)

private const val RAIL_FILL = 0x09FFFFFF
private const val RAIL_EDGE = 0x0FFFFFFF

/** A [windowRail]'s background: its slice of the enclosing window, and the hairline at its right edge. */
internal class WindowRailBackground(private val fill: Int, private val edge: Int) : Node() {
    override fun drawSelf(d: KitDraw) {
        var p = parent
        while (p != null && p !is SurfaceBox) p = p.parent
        val win = p ?: return
        SoulPanel.slice(d.g, win.x, win.y, win.x + win.w, win.y + win.h, Tokens.Radius.WINDOW, x, y, x + w, y + h, d.color(fill), d.scissor)
        d.panel(x + w - 1, y, x + w, y + h, 0f, edge)
    }
}

/** Keep Close next to the title when the actions need a line of their own. */
private class WindowHeader(title: String?, icon: KitIcon?, actions: KitBuilder.() -> Unit, onClose: (() -> Unit)?) : Container() {
    private val heading: Flex
    private val controls: FlowRow
    private val close: Button?

    init {
        val b = KitBuilder(kids)
        heading = b.row(gap = GAP) {
            if (icon != null) icon(icon, 18, Tokens.Text.SECONDARY)
            if (title != null) text(title, Tokens.Type.TITLE)
        }
        controls = b.flow(gap = GAP, rowGap = 6, block = actions)
        close = if (onClose == null) null else b.iconButton(KitIcons["close"], "Close", spin = true, onClick = onClose)
    }

    private val closeSpace: Int get() = if (close == null) 0 else close.mw + GAP
    private val titleSpace: Int get() = if (heading.mw == 0) 0 else heading.mw + GAP

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        for (i in kids.indices) measureChild(kids[i], maxW, maxH, ctx)
        val total = titleSpace + controls.mw + closeSpace
        val rowH = maxOf(34, heading.mh, close?.mh ?: 0)
        if (total <= maxW) return size(total, maxOf(rowH, controls.mh))
        return size(maxOf(heading.mw + closeSpace, controls.mw), rowH + 6 + controls.mh)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = heading.minContent + closeSpace

    override fun layoutContent(ctx: LayoutContext) {
        val stacked = titleSpace + controls.mw + closeSpace > contentW
        val rowH = if (stacked) maxOf(34, heading.mh, close?.mh ?: 0) else contentH
        val available = (contentW - closeSpace).coerceAtLeast(0)
        placeChild(heading, contentX, contentY, minOf(heading.mw, available), rowH, ctx)
        val ax = if (stacked) contentX else contentX + available - controls.mw
        val ay = contentY + if (stacked) rowH + 6 else (rowH - controls.mh) / 2
        placeChild(controls, ax, ay, controls.mw, controls.mh, ctx)
        if (close != null) placeChild(close, contentX + contentW - close.mw, contentY + (rowH - close.mh) / 2, close.mw, close.mh, ctx)
    }

    private companion object {
        const val GAP = 10
    }
}

/**
 * A window: the glass surface with a header (an optional [icon], [title], [actions] at the right and a close button
 * when [onClose] is given), [content] in between that scrolls when [scrolls] (the default), and an optional [footer]
 * row at the bottom. [actions] wrap below the title if needed. Size it with [sized] (or let a parent stretch it).
 */
public fun KitBuilder.window(
    title: String? = null,
    icon: KitIcon? = null,
    actions: (KitBuilder.() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    footer: (KitBuilder.() -> Unit)? = null,
    scrolls: Boolean = true,
    content: KitBuilder.() -> Unit,
): SurfaceBox = surface(SurfaceStyle.WINDOW, gap = 12) {
    if (actions != null) {
        add(WindowHeader(title, icon, actions, onClose))
    } else if (title != null || icon != null || onClose != null) {
        row(gap = 10) {
            if (icon != null) icon(icon, 18, Tokens.Text.SECONDARY)
            if (title != null) text(title, Tokens.Type.TITLE)
            spacer()
            if (onClose != null) iconButton(KitIcons["close"], "Close", spin = true, onClick = onClose)
        }.fixedHeight(34)
    }
    if (scrolls) {
        scroll { column(gap = 12) { content() }.pad(0, 0, 14, 0) }.key("body").grow()
    } else {
        column(gap = 12) { content() }.grow()
    }
    if (footer != null) {
        row(gap = 12) { footer() }.fixedHeight(28)
    }
}.pad(22, 18, 22, 14)
