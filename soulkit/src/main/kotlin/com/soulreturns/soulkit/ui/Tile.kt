package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle

/**
 * A tile (the mock's `.tile`): a card in [tint] that lifts 2 px on hover, brightens, casts a shadow and lights up under
 * the pointer (a soft light in its tint over the fill and a lit stretch of its border), and dips to 98.5 % while
 * pressed. Its first child is the header ([TileHead]); the rest is the body. [compact] is the tools grid's form: one row,
 * 58 px high, a neutral icon box.
 */
public class Tile(
    /** The tint (opaque ARGB). */
    public val tint: Int,
    /** The one-row form. */
    public val compact: Boolean,
) : Flex(false, 0, Align.STRETCH, if (compact) Justify.CENTER else Justify.START) {
    /** Whether the header reveals a chevron on hover or keyboard focus, without moving the chip or title. */
    public var arrow: Boolean = true
        internal set

    /** Whether this tile is the selected one: an accent wash and ring. */
    public var selected: Boolean = false
        internal set

    init {
        padding = if (compact) Insets.of(12, 0) else Insets.all(14)
        if (compact) height = 58
    }

    override val radius: Float get() = Tokens.Radius.TILE

    override fun newState(): NodeState = TileState()

    override fun accepts(state: NodeState): Boolean = state is TileState

    override fun lift(now: Long): Float =
        if (onClick == null || Motion.reduced) 0f else 2f * state.hover.value(now) * (1f - state.press.value(now))

    override fun drawScale(now: Long): Float = if (Motion.reduced) 1f else 1f - 0.015f * state.press.value(now)

    internal fun hover(now: Long): Float = if (onClick == null) 0f else state.hover.value(now)

    override fun dynamic(now: Long): Boolean = state.hovered && forced == null

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val st = state as TileState
        val h = hover(d.now)
        val f = forced
        if (f != null) {
            st.lightX = w * f.pointerX
            st.lightY = this.h * f.pointerY
        } else if (st.hovered && d.hasPointer) {
            st.lightX = d.pointerX - x
            st.lightY = d.pointerY - y
        }
        val x1 = x + w
        val y1 = y + this.h
        val base = Lerp.color(t.surfaceTile, t.surfaceTileHover, h)
        val fill = if (selected) SoulPanel.over(Lerp.color(t.accent and 0xFFFFFF, t.accent, 0.1f), base) else base
        d.shadow(x, y, x1, y1, radius, Tokens.Shadow.TILE_HOVER, h)
        d.surface(
            x, y, x1, y1, radius, fill,
            if (selected) 0 else Lerp.color(t.borderTile, t.borderTileHover, h),
            tint = tint, light = h, lightX = st.lightX, lightY = st.lightY,
        )
        if (selected) d.panel(x, y, x1, y1, radius, 0, t.accent)
    }

    override fun narration(): String? = if (selected) named(label, "selected") else super.narration()
}

/** A [Tile]'s retained light position (where the pointer last was, so the light fades out in place). */
internal class TileState : NodeState() {
    /** Light x relative to the tile. */
    public var lightX: Float = 0f

    /** Light y relative to the tile. */
    public var lightY: Float = 0f
}

/**
 * A tile's header row: icon box, title and sub line, chip slot, and a chevron that fades into its own space.
 */
public class TileHead(
    private val tile: Tile,
    /** The icon in the box. */
    public val icon: KitIcon,
    /** The title. */
    public val title: String,
    /** The sub line, or null. */
    public val sub: String?,
) : Container() {
    private val compact = tile.compact
    private val box = if (compact) 32 else 34
    private val titleStyle: TypeStyle = if (compact) Tokens.Type.TOOL_TITLE else Tokens.Type.TITLE
    private val subStyle: TypeStyle = Tokens.Type.DETAIL
    private val arrow = KitIcons["right"]
    private var shownTitle = title
    private var shownSub = sub ?: ""
    private var chipW = 0
    private var arrowSpace = 0
    private var dotVisible = false
    private var drawnHover = Float.NaN
    private var drawnReveal = Float.NaN
    private var drawnReduced = false

    /** The tint of a status dot before the sub line (0: none). */
    public var subDot: Int = 0
        set(value) {
            if (field == value) return
            val resize = (field == 0) != (value == 0)
            field = value
            drawVersion++
            if (resize) tree?.requestLayout()
        }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        chipW = 0
        val textH = lineHeightOf(titleStyle) + if (sub != null) lineHeightOf(subStyle) else 0
        var h = maxOf(box, textH)
        for (c in kids) {
            measureChild(c, maxW, maxH, ctx)
            chipW = maxOf(chipW, measuredW(c))
            h = maxOf(h, measuredH(c))
        }
        return size(maxW, h)
    }

    /** The icon box and the chips stay whole; title and sub ellipsize. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = box + if (kids.isEmpty()) 0 else GAP + chipW

    override fun layoutContent(ctx: LayoutContext) {
        val chip = if (kids.isEmpty()) 0 else chipW + GAP
        val avail = contentW - box - GAP - chip
        arrowSpace = if (tile.arrow && tile.onClick != null && avail >= ARROW + GAP + MIN_ARROW_TEXT) ARROW + GAP else 0
        val right = contentX + contentW - arrowSpace
        for (c in kids) {
            val cw = measuredW(c)
            placeChild(c, right - cw, contentY + (contentH - measuredH(c)) / 2, cw, measuredH(c), ctx)
        }
        shownTitle = fittedLine(title, avail - arrowSpace, titleStyle, ctx)
        dotVisible = sub != null && subDot != 0 && avail - arrowSpace >= DOT_SPACE
        val dotSpace = if (dotVisible) DOT_SPACE else 0
        shownSub = sub?.let { fittedLine(it, avail - arrowSpace - dotSpace, subStyle, ctx) } ?: ""
    }

    private fun reveal(now: Long, hover: Float): Float =
        if (arrowSpace == 0) 0f else maxOf(hover, tile.state.focus.value(now))

    override fun dynamic(now: Long): Boolean {
        val hover = tile.hover(now)
        val reduced = Motion.reduced
        return hover != drawnHover || reveal(now, hover) != drawnReveal ||
            (hover > 0f && !compact && reduced != drawnReduced) || (dotVisible && (!reduced || reduced != drawnReduced))
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = tile.hover(d.now)
        val reveal = reveal(d.now, h)
        val reduced = Motion.reduced
        drawnHover = h
        drawnReveal = reveal
        drawnReduced = reduced
        val bx = contentX
        val by = contentY + (contentH - box) / 2
        val transform = !compact && !reduced && h > 0f
        val pose = d.g.pose()
        if (transform) {
            val cx = bx + box / 2f
            val cy = by + box / 2f
            pose.pushMatrix()
            pose.translate(cx, cy)
            pose.rotate(Math.toRadians(-5.0 * h).toFloat())
            val s = 1f + 0.08f * h
            pose.scale(s, s)
            pose.translate(-cx, -cy)
        }
        if (compact) {
            d.panel(bx, by, bx + box, by + box, Tokens.Radius.ICON_BOX, t.surfaceIconNeutral)
            d.icon(icon, bx + (box - 17) / 2f, by + (box - 17) / 2f, 17f, Lerp.color(TOOL_ICON, t.accentLight, h))
        } else {
            d.panel(bx, by, bx + box, by + box, Tokens.Radius.ICON_BOX, d.color(tile.tint, 0.13f + 0.09f * h), d.color(tile.tint, 0.18f))
            d.icon(icon, bx + (box - 18) / 2f, by + (box - 18) / 2f, 18f, tile.tint)
        }
        if (transform) pose.popMatrix()

        val tx = bx + box + GAP
        val titleH = lineHeightOf(titleStyle)
        val subH = if (sub != null) lineHeightOf(subStyle) else 0
        val ty = contentY + (contentH - titleH - subH) / 2f
        d.text(shownTitle, tx.toFloat(), ty, titleStyle, t.textStrong)
        if (dotVisible || shownSub.isNotEmpty()) {
            var sx = tx.toFloat()
            if (dotVisible) {
                drawDot(d, sx + 3f, ty + titleH + subH / 2f, subDot, true)
                sx += DOT_SPACE
            }
            d.text(shownSub, sx, ty + titleH, subStyle, t.textDim)
        }

        if (reveal > 0.01f) {
            val right = contentX + contentW
            val ax = right - ARROW
            val ay = contentY + (contentH - ARROW) / 2
            d.panel(ax, ay, right, ay + ARROW, SoulPanel.PILL, Lerp.color(tile.tint and 0xFFFFFF, tile.tint, 0.28f * reveal))
            d.icon(arrow, ax + (ARROW - 13) / 2f, ay + (ARROW - 13) / 2f, 13f, Lerp.color(t.textStrong and 0xFFFFFF, t.textStrong, reveal))
        }
    }

    private companion object {
        const val GAP = 10
        const val ARROW = 22
        const val MIN_ARROW_TEXT = 36
        const val DOT_SPACE = 11
        const val TOOL_ICON = 0xFFAAB0BB.toInt()
    }
}
