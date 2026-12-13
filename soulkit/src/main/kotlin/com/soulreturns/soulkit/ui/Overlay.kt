package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import net.minecraft.client.gui.GuiGraphicsExtractor

/** Where an overlay's content sits. */
public enum class Placement {
    /** Centered on the screen (modals, palettes; [KitOverlay.top] moves it up). */
    CENTER,

    /** Under the anchor, left edges aligned; above it when there is more room there (dropdowns, popovers). */
    BELOW,

    /** Above the anchor, centered on it; below it when there is more room there. */
    ABOVE,

    /** Above the anchor, right edges aligned (a menu opening up from a button at the end of a row); below it when there is more room there. */
    ABOVE_END,

    /** Under the anchor, right edges aligned (a panel opening from a button at the end of a header); above it when there is more room there. */
    BELOW_END,

    /** At a point (the anchor's top-left, e.g. the pointer), opening right and down, flipping left and up at the edges (context menus). */
    POINTER,
}

/**
 * A layer over the tree: a dropdown, a popover, a context menu, a modal, a palette. The host draws overlays after the
 * tree, in their own stratum, so they are always on top. Esc closes the topmost; a click outside a non-[modal] overlay
 * closes it. Overlays fade in (and out when closed), moving a few px from their anchor.
 *
 * Focus moves into an overlay once it is laid out ([autoFocus]: [initialFocus] or its first focusable node) and back to
 * where it was when the overlay closes.
 */
public class KitOverlay(
    /** Identity: opening another overlay with the same key replaces it. */
    public val key: String,
    /** Where the content sits. */
    public val placement: Placement = Placement.CENTER,
    /** The anchor box (logical px, as shown on screen) when no [anchor] node is given. */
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
    /**
     * A node to anchor to instead of the anchor box: its on-screen box (scroll offsets applied) is read again on every
     * layout and while its scroll moves, so the overlay follows it.
     */
    anchor: Node? = null,
    /** Makes the content at least as wide as the anchor (a dropdown's list). */
    public val matchAnchorWidth: Boolean = false,
    /** Px between the anchor and the content. */
    public val gap: Int = 4,
    /** Whether focus moves into the overlay when it opens. */
    public val autoFocus: Boolean = true,
    /** Picks the node to focus among the overlay's focusable nodes (in Tab order); null or no pick: the first. */
    public val initialFocus: ((List<Node>) -> Node?)? = null,
    /** Keys the overlay takes when the focused node did not (a dialog's Enter); return true when taken. */
    public val onKey: ((key: Int, modifiers: Int) -> Boolean)? = null,
    /** The content. */
    public val content: KitBuilder.() -> Unit,
) {
    internal val root = OverlayRoot(this)
    internal val anchorPath: String? = anchor?.takeIf { it.tree != null }?.path
    internal var returnFocus: String? = null
    internal var returnVisible = false
    internal var pendingFocus = false
}

/** Where [Anchoring.place] put a box: its top-left, the height it may take on that side, and whether it flipped above. */
internal class Placed(val x: Int, val y: Int, val h: Int, val above: Boolean)

/** Placement math of overlays and tooltips: next to an anchor, flipped to the roomier side, kept on screen. */
internal object Anchoring {
    /** Px kept free along the screen's edges. */
    const val MARGIN = 4

    /**
     * Places a [w] x [h] box for [placement] next to the anchor ([ax], [ay], [aw], [ah]) on a [sw] x [sh] screen with
     * [gap] px between: below (or above) where it fits, else on the side with more room, its height cut to that room;
     * horizontally kept [MARGIN] px inside the screen. [top] is [KitOverlay.top] for [Placement.CENTER].
     */
    fun place(placement: Placement, ax: Int, ay: Int, aw: Int, ah: Int, w: Int, h: Int, sw: Int, sh: Int, gap: Int, top: Int = -1): Placed {
        val maxX = (sw - w - MARGIN).coerceAtLeast(MARGIN)
        if (placement == Placement.CENTER) {
            val hh = minOf(h, sh)
            val y = if (top >= 0) top else (sh - hh) / 2
            return Placed(((sw - w) / 2).coerceAtLeast(0), y.coerceIn(0, (sh - hh).coerceAtLeast(0)), hh, false)
        }
        if (placement == Placement.POINTER) {
            var x = ax
            if (x + w > sw - MARGIN && ax - w >= MARGIN) x = ax - w
            val hh = minOf(h, (sh - 2 * MARGIN).coerceAtLeast(0))
            var y = ay
            var above = false
            if (y + hh > sh - MARGIN) {
                if (ay - hh >= MARGIN) {
                    y = ay - hh
                    above = true
                } else {
                    y = sh - MARGIN - hh
                }
            }
            return Placed(x.coerceIn(MARGIN, maxX), y.coerceAtLeast(MARGIN), hh, above)
        }
        val below = ay + ah + gap
        val roomBelow = (sh - MARGIN - below).coerceAtLeast(0)
        val roomAbove = (ay - gap - MARGIN).coerceAtLeast(0)
        val preferAbove = placement == Placement.ABOVE || placement == Placement.ABOVE_END
        val above = if (preferAbove) h <= roomAbove || roomAbove >= roomBelow else h > roomBelow && roomAbove > roomBelow
        val hh = minOf(h, if (above) roomAbove else roomBelow)
        val y = if (above) ay - gap - hh else below
        val x = if (placement == Placement.ABOVE_END || placement == Placement.BELOW_END) ax + aw - w else if (preferAbove) ax + (aw - w) / 2 else ax
        return Placed(x.coerceIn(MARGIN, maxX), y, hh, above)
    }

    /** Opening translation: anchored content moves away from its trigger, never back across the gap onto it. */
    fun openingOffset(placement: Placement, above: Boolean, remaining: Float): Float {
        if (placement == Placement.CENTER) return -10f * remaining
        if (placement == Placement.POINTER) return (if (above) 4f else -4f) * remaining
        return (if (above) -6f else 6f) * remaining
    }
}

/** The full-screen root of an overlay: places its content next to its anchor, draws the scrim, fades in and out. */
internal class OverlayRoot(private val o: KitOverlay) : Container() {
    var overlay: KitOverlay = o
    val opened = Tween(0f)
    private var closing = false
    private var above = false
    private var anchorNode: Node? = null
    private var anchorShownY = 0f

    internal var reader: StateReader? = null

    override val scopeReader: StateReader? get() = reader
    private var boxX = o.anchorX
    private var boxY = o.anchorY
    private var boxW = o.anchorW
    private var boxH = o.anchorH

    fun startOpen(now: Long, animate: Boolean) {
        closing = false
        if (animate) {
            opened.snap(0f)
            opened.to(1f, if (o.placement == Placement.CENTER) Tokens.Motion.FADE else Tokens.Motion.QUICK, Easings.STANDARD, now = now)
        } else {
            opened.snap(1f)
        }
    }

    fun startClose(now: Long) {
        closing = true
        opened.to(0f, Tokens.Motion.QUICK, Easings.OUT_CUBIC, now = now)
    }

    /** Whether a closing overlay has faded out. */
    fun gone(now: Long): Boolean = closing && !opened.running(now)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        for (c in kids) measureChild(c, maxW, maxH, ctx)
        return size(maxW, maxH)
    }

    private fun resolveAnchor() {
        val path = o.anchorPath ?: return
        val t = tree ?: return
        val n = anchorNode?.takeUnless { it.unmounted } ?: t.nodeAt(path) ?: return
        anchorNode = n
        anchorShownY = n.y - t.scrollAbove(n)
        boxX = n.x
        boxY = anchorShownY.toInt()
        boxW = n.w
        boxH = n.h
    }

    /** Whether the current anchor box differs from the one last laid out (checked before input and before drawing). */
    fun anchorMoved(): Boolean {
        val path = o.anchorPath ?: return false
        val t = tree ?: return false
        val n = anchorNode?.takeUnless { it.unmounted } ?: t.nodeAt(path) ?: return false
        return n !== anchorNode || n.x != boxX || n.y - t.scrollAbove(n) != anchorShownY || n.w != boxW || n.h != boxH
    }

    override fun layoutContent(ctx: LayoutContext) {
        resolveAnchor()
        for (c in kids) {
            var cw = minOf(measuredW(c), contentW)
            val ch = minOf(measuredH(c), contentH)
            if (o.matchAnchorWidth && cw < boxW) cw = minOf(boxW, contentW)
            val p = Anchoring.place(o.placement, boxX, boxY, boxW, boxH, cw, ch, contentW, contentH, o.gap, o.top)
            if (p.h < measuredH(c)) measureChild(c, cw, p.h, ctx)
            above = p.above
            placeChild(c, contentX + p.x, contentY + p.y, cw, p.h, ctx)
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

    override fun drawChildren(d: KitDraw) {
        val p = opened.value(d.now)
        if (p >= 0.999f) {
            super.drawChildren(d)
            return
        }
        if (p <= 0.002f || kids.isEmpty()) return
        val k = kids[0]
        val q = 1f - p
        val dy: Float
        val cy: Float
        if (o.placement == Placement.CENTER) {
            dy = Anchoring.openingOffset(o.placement, above, q)
            cy = k.y + k.h / 2f
        } else {
            dy = Anchoring.openingOffset(o.placement, above, q)
            cy = if (above) (k.y + k.h).toFloat() else k.y.toFloat()
        }
        val cx = k.x + k.w / 2f
        val s = 1f - 0.035f * q
        val outer = d.alpha
        d.alpha = outer * p
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(cx, cy + dy)
        pose.scale(s, s)
        pose.translate(-cx, -cy)
        super.drawChildren(d)
        pose.popMatrix()
        d.alpha = outer
    }
}

/**
 * The tooltip of the hovered node: after a short hover delay (none while moving from one tooltip to the next) it fades
 * in rising 3 px (the mock's `[data-tt]`), above the node or below it at the top edge. A plain [Node.tooltip] is one
 * line; a [Node.richTooltip] has a title, lines and key chips.
 */
internal class TooltipState {
    private var node: Node? = null
    private val shown = Tween(0f)
    private var text = ""
    private var textW = 0f
    private var rich: KitTooltip? = null
    private var richLayout: TooltipLayout? = null
    private var hiddenAt = Long.MIN_VALUE / 2

    fun follow(n: Node?, now: Long) {
        val old = node
        if (n === old) return
        // A rebuild made a new node at the same identity: keep showing.
        if (n != null && old != null && n.path == old.path && n.tooltip == text && (n.richTooltip == null) == (rich == null)) {
            node = n
            return
        }
        val warm = old != null || now - hiddenAt < WARM_MS
        node = n
        if (n == null) {
            if (shown.value(now) > 0f) hiddenAt = now
            shown.snap(0f)
            return
        }
        text = n.tooltip ?: ""
        rich = n.richTooltip
        richLayout = null
        textW = -1f
        shown.snap(0f)
        shown.to(1f, Tokens.Motion.TOOLTIP, delayMs = if (warm) 0 else DELAY_MS, now = now)
    }

    fun running(now: Long): Boolean = shown.running(now)

    /** The text of the tooltip showing at [now] (half faded in or more), or null. */
    fun shownText(now: Long): String? = if (node != null && text.isNotEmpty() && shown.value(now) >= 0.5f) text else null

    fun draw(d: KitDraw, screenW: Int, screenH: Int, offsetY: Float) {
        val n = node ?: return
        val r = rich
        if (r == null && text.isEmpty()) return
        val p = shown.value(d.now)
        if (p <= 0f) return
        val w: Int
        val h: Int
        val layout: TooltipLayout?
        if (r != null) {
            layout = richLayout ?: TooltipLayout(r, d.tree.metrics).also { richLayout = it }
            w = layout.w
            h = layout.h
        } else {
            layout = null
            if (textW < 0f) textW = d.textWidth(text, PLAIN)
            w = textW.toInt() + 14
            h = lineHeightOf(PLAIN) + 4
        }
        val at = Anchoring.place(Placement.ABOVE, n.x, (n.y - offsetY).toInt(), n.w, n.h, w, h, screenW, screenH, GAP)
        val x = at.x.coerceIn(2, (screenW - w - 2).coerceAtLeast(2))
        val y = at.y.coerceIn(2, (screenH - h - 2).coerceAtLeast(2))
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(0f, (if (at.above) 3f else -3f) * (1f - p))
        if (layout != null) {
            drawTooltip(d, layout, x, y, p)
        } else {
            val t = d.theme
            SoulPanel.draw(d.g, x, y, x + w, y + h, Tokens.Radius.TOOLTIP, d.color(t.surfaceTooltip, p), d.color(t.borderTooltip, p), 1f)
            d.text(text, x + 7f, y + 2f, PLAIN, d.color(t.textPrimary, p))
        }
        pose.popMatrix()
    }

    private companion object {
        val PLAIN = Tokens.Type.SMALL
        const val GAP = 6
        const val DELAY_MS = 350
        const val WARM_MS = 500L
    }
}

/** Draws the tree (after [KitTree.update] and [KitTree.updateHover]): the tree, then overlays and the tooltip on top. */
public fun KitTree.draw(g: GuiGraphicsExtractor, now: Long = Motion.now()) {
    val d = drawer
    d.begin(g, now)
    followAnchors()
    val r = root ?: return
    d.drawNode(r)
    val tipNode = tipNode
    val overlays = overlayRoots()
    val closing = closingOverlays
    if (overlays.isEmpty() && closing.isEmpty() && tipNode == null) return
    g.nextStratum()
    if (overlayBlur) g.blurBeforeThisStratum()
    var i = 0
    while (i < closing.size) {
        val o = closing[i]
        if (o.root.gone(now)) {
            closing.removeAt(i)
            continue
        }
        d.begin(g, now)
        d.drawNode(o.root)
        i++
    }
    for (o in overlays) {
        d.begin(g, now)
        d.drawNode(o.root)
    }
    if (tipNode != null) {
        d.begin(g, now)
        tip.draw(d, width, height, scrollAbove(tipNode))
    }
}
