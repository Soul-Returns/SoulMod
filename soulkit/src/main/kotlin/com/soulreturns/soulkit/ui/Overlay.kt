package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import net.minecraft.client.gui.GuiGraphicsExtractor

/** Where an overlay's content sits. */
public enum class Placement {
    /** Centered on the screen (modals, palettes; [KitOverlay.top] moves it up). */
    CENTER,

    /** Under the anchor, left edges aligned, kept on screen (dropdowns). */
    BELOW,

    /** Above the anchor, centered on it. */
    ABOVE,
}

/**
 * A layer over the tree: a dropdown, a modal, a palette. The host draws overlays after the tree, in their own stratum,
 * so they are always on top. Esc closes the topmost; a click outside a non-[modal] overlay closes it.
 */
public class KitOverlay(
    /** Identity: opening another overlay with the same key replaces it. */
    public val key: String,
    /** Where the content sits. */
    public val placement: Placement = Placement.CENTER,
    /** The anchor box (logical px) for [Placement.BELOW] and [Placement.ABOVE]. */
    public val anchorX: Int = 0,
    /** Anchor top. */
    public val anchorY: Int = 0,
    /** Anchor width. */
    public val anchorW: Int = 0,
    /** Anchor height. */
    public val anchorH: Int = 0,
    /** A modal overlay takes all input and Tab focus until it closes. */
    public val modal: Boolean = false,
    /** Dims everything under it. */
    public val scrim: Boolean = modal,
    /** Blurs the world and the screen under it (a palette); the host spends its one blur of the frame here. */
    public val blur: Boolean = false,
    /** Px from the top for [Placement.CENTER] content, or -1 to center vertically. */
    public val top: Int = -1,
    /** Called when the overlay closes. */
    public val onClose: (() -> Unit)? = null,
    /** The content. */
    public val content: KitBuilder.() -> Unit,
) {
    internal val root = OverlayRoot(this)
}

/** The full-screen root of an overlay: places its content and draws the scrim. */
internal class OverlayRoot(private val o: KitOverlay) : Container() {
    var overlay: KitOverlay = o
    val opened = Tween(0f).also { it.to(1f, Tokens.Motion.FADE) }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        for (c in kids) measureChild(c, maxW, maxH, ctx)
        return size(maxW, maxH)
    }

    override fun layoutContent(ctx: LayoutContext) {
        for (c in kids) {
            val cw = minOf(measuredW(c), contentW)
            val ch = minOf(measuredH(c), contentH)
            var cx: Int
            var cy: Int
            if (o.placement == Placement.CENTER) {
                cx = (contentW - cw) / 2
                cy = if (o.top >= 0) o.top else (contentH - ch) / 2
            } else if (o.placement == Placement.BELOW) {
                cx = o.anchorX
                cy = o.anchorY + o.anchorH + 4
                if (cy + ch > contentH) cy = o.anchorY - ch - 4
            } else {
                cx = o.anchorX + (o.anchorW - cw) / 2
                cy = o.anchorY - ch - 6
            }
            cx = cx.coerceIn(0, (contentW - cw).coerceAtLeast(0))
            cy = cy.coerceIn(0, (contentH - ch).coerceAtLeast(0))
            placeChild(c, cx, cy, cw, ch, ctx)
        }
    }

    fun contentContains(px: Float, py: Float): Boolean {
        for (c in kids) if (c.contains(px, py)) return true
        return false
    }

    override fun dynamic(now: Long): Boolean = opened.running(now)

    override fun drawSelf(d: KitDraw) {
        if (o.scrim) d.panel(0, 0, w, h, 0f, d.color(d.theme.surfaceScrim, opened.value(d.now)))
    }
}

/** The tooltip of the hovered node: fades in rising 3 px (the mock's `[data-tt]`). */
internal class TooltipState {
    private var node: Node? = null
    private val shown = Tween(0f)
    private var text = ""
    private var textW = 0f

    fun follow(n: Node?, now: Long) {
        if (n === node) return
        node = n
        if (n == null) {
            shown.snap(0f)
            return
        }
        text = n.tooltip ?: ""
        textW = -1f
        shown.snap(0f)
        shown.to(1f, Tokens.Motion.TOOLTIP, now = now)
    }

    fun running(now: Long): Boolean = shown.running(now)

    fun draw(d: KitDraw, screenW: Int, screenH: Int, offsetY: Float) {
        val n = node ?: return
        if (text.isEmpty()) return
        val p = shown.value(d.now)
        if (p <= 0f) return
        val style = Tokens.Type.SMALL
        if (textW < 0f) textW = d.textWidth(text, style)
        val w = textW.toInt() + 14
        val h = lineHeightOf(style) + 4
        var x = n.x + (n.w - w) / 2
        var y = (n.y - offsetY).toInt() - 6 - h
        if (y < 2) y = (n.y - offsetY).toInt() + n.h + 6
        x = x.coerceIn(2, (screenW - w - 2).coerceAtLeast(2))
        y = y.coerceIn(2, (screenH - h - 2).coerceAtLeast(2))
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(0f, 3f * (1f - p))
        val t = d.theme
        val bg = d.color(t.surfaceTooltip, p)
        SoulPanel.draw(d.g, x, y, x + w, y + h, Tokens.Radius.TOOLTIP, bg, d.color(t.borderTooltip, p), 1f)
        d.text(text, x + 7f, y + 2f, style, d.color(t.textPrimary, p))
        pose.popMatrix()
    }
}

/** Draws [tree] (after [KitTree.update] and [KitTree.updateHover]): the tree, then overlays and the tooltip on top. */
public fun KitTree.draw(g: GuiGraphicsExtractor, now: Long = Motion.now()) {
    val d = drawer
    d.begin(g, now)
    val r = root ?: return
    d.drawNode(r)
    val tipNode = tipNode
    val overlays = overlayRoots()
    if (overlays.isEmpty() && tipNode == null) return
    g.nextStratum()
    if (overlayBlur) g.blurBeforeThisStratum()
    for (o in overlays) {
        d.begin(g, now)
        d.drawNode(o.root)
    }
    if (tipNode != null) {
        d.begin(g, now)
        var off = 0f
        var p = tipNode.parent
        while (p != null) {
            off += p.scrollOffsetY
            p = p.parent
        }
        tip.draw(d, width, height, off)
    }
}
