package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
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
    /** Whether the header's arrow slides in on hover (pushing the chip left). */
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

    override fun lift(now: Long): Float = if (onClick == null) 0f else 2f * state.hover.value(now)

    override fun drawScale(now: Long): Float = 1f - 0.015f * state.press.value(now)

    override fun dynamic(now: Long): Boolean = state.hovered && forced == null

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val st = state as TileState
        val h = if (onClick == null) 0f else st.hover.value(d.now)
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
        d.shadow(x, y, x1, y1, radius, Tokens.Shadow.TILE_HOVER, h)
        d.surface(
            x, y, x1, y1, radius,
            Lerp.color(t.surfaceTile, t.surfaceTileHover, h),
            Lerp.color(t.borderTile, t.borderTileHover, h),
            tint = tint, light = h, lightX = st.lightX, lightY = st.lightY,
        )
        if (selected) d.panel(x, y, x1, y1, radius, d.color(t.accent, 0.1f), d.color(t.accent, 0.75f))
    }
}

/** A [Tile]'s retained light position (where the pointer last was, so the light fades out in place). */
internal class TileState : NodeState() {
    /** Light x relative to the tile. */
    public var lightX: Float = 0f

    /** Light y relative to the tile. */
    public var lightY: Float = 0f
}

/**
 * A tile's header row (`.th`): the icon box, the title over a sub line, a chip at the right (its children) and the arrow
 * that slides in on hover, pushing the chip left. Everything follows the tile's hover without a rebuild.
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
    private var fitWidth = -1
    private var chipW = 0

    /** The tint of a status dot before the sub line (0: none). */
    public var subDot: Int = 0

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        chipW = 0
        for (c in kids) {
            measureChild(c, maxW, maxH, ctx)
            chipW = maxOf(chipW, measuredW(c))
        }
        val textH = lineHeightOf(titleStyle) + if (sub != null) lineHeightOf(subStyle) else 0
        return size(maxW, maxOf(box, textH))
    }

    /** The icon box and the chips stay whole; title and sub ellipsize. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = box + if (kids.isEmpty()) 0 else GAP + chipW

    override fun layoutContent(ctx: LayoutContext) {
        fitWidth = -1
        var cx = contentX + contentW
        for (c in kids) {
            placeChild(c, cx - measuredW(c), contentY + (contentH - measuredH(c)) / 2, measuredW(c), measuredH(c), ctx)
        }
        if (kids.isNotEmpty()) cx -= chipW + GAP
    }

    /** Ellipsizes title and sub to [avail] px, once per width (the arrow's slide changes it while hovering). */
    private fun fit(avail: Int, ctx: LayoutContext) {
        if (avail == fitWidth) return
        fitWidth = avail
        shownTitle = Wrap.ellipsize(title, avail, titleStyle, ctx)
        shownSub = if (sub == null) "" else Wrap.ellipsize(sub, avail, subStyle, ctx)
    }

    override fun dynamic(now: Long): Boolean =
        (tile.state.hovered && tile.forced == null) || tile.state.hover.running(now) || (subDot != 0 && !com.soulreturns.soulkit.motion.Motion.reduced)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = if (tile.onClick == null) 0f else tile.state.hover.value(d.now)
        val bx = contentX
        val by = contentY + (contentH - box) / 2
        // The icon box grows 8 % and turns 5 degrees on hover.
        val pose = d.g.pose()
        val cx = bx + box / 2f
        val cy = by + box / 2f
        pose.pushMatrix()
        pose.translate(cx, cy)
        if (!compact) pose.rotate(Math.toRadians(-5.0 * h).toFloat())
        val s = 1f + 0.08f * if (compact) 0f else h
        pose.scale(s, s)
        pose.translate(-cx, -cy)
        if (compact) {
            d.panel(bx, by, bx + box, by + box, Tokens.Radius.ICON_BOX, t.surfaceIconNeutral)
            d.icon(icon, bx + (box - 17) / 2f, by + (box - 17) / 2f, 17f, Lerp.color(TOOL_ICON, t.accentLight, h))
        } else {
            d.panel(bx, by, bx + box, by + box, Tokens.Radius.ICON_BOX, d.color(tile.tint, 0.13f + 0.09f * h), d.color(tile.tint, 0.18f))
            d.icon(icon, bx + (box - 18) / 2f, by + (box - 18) / 2f, 18f, tile.tint)
        }
        pose.popMatrix()

        val arrowSpace = if (tile.arrow) ((ARROW + GAP) * h).toInt() else 0
        val chip = if (kids.isEmpty()) 0 else chipW + GAP
        val tx = bx + box + GAP
        fit((contentX + contentW - arrowSpace - chip - tx).coerceAtLeast(0), d.tree.metrics)
        val titleH = lineHeightOf(titleStyle)
        val subH = if (sub != null) lineHeightOf(subStyle) else 0
        val ty = contentY + (contentH - titleH - subH) / 2f
        d.text(shownTitle, tx.toFloat(), ty, titleStyle, t.textStrong)
        if (sub != null) {
            var sx = tx.toFloat()
            if (subDot != 0) {
                drawDot(d, sx + 3f, ty + titleH + lineHeightOf(subStyle) / 2f, subDot, true)
                sx += 11f
            }
            d.text(shownSub, sx, ty + titleH, subStyle, t.textDim)
        }

        if (h > 0.01f && tile.arrow) {
            val right = contentX + contentW
            val aw = (ARROW * h).toInt().coerceAtLeast(1)
            val ay = contentY + (contentH - ARROW) / 2
            d.panel(right - aw, ay, right, ay + ARROW, SoulPanel.PILL, d.color(tile.tint, 0.28f * h))
            d.icon(arrow, right - aw + (aw - 13) / 2f, ay + (ARROW - 13) / 2f, 13f, d.color(t.textStrong, h))
        }
    }

    override fun drawChildren(d: KitDraw) {
        if (kids.isEmpty()) return
        val h = if (tile.onClick == null || !tile.arrow) 0f else tile.state.hover.value(d.now)
        val shift = (ARROW + GAP) * h
        if (shift == 0f) {
            super.drawChildren(d)
            return
        }
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(-shift, 0f)
        super.drawChildren(d)
        pose.popMatrix()
    }

    private companion object {
        const val GAP = 10
        const val ARROW = 22
        const val TOOL_ICON = 0xFFAAB0BB.toInt()
    }
}
