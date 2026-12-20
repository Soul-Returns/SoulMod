package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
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
    /** Requests at least the anchor's width, up to the available space between the screen margins. */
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
    internal var fallbackInitialFocus = true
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
        val edge = (sh - MARGIN).coerceAtLeast(MARGIN)
        val below = (ay + ah + gap).coerceIn(MARGIN, edge)
        val aboveEdge = (ay - gap).coerceIn(MARGIN, edge)
        val roomBelow = edge - below
        val roomAbove = aboveEdge - MARGIN
        val preferAbove = placement == Placement.ABOVE || placement == Placement.ABOVE_END
        val above = if (preferAbove) h <= roomAbove || roomAbove >= roomBelow else h > roomBelow && roomAbove > roomBelow
        val hh = minOf(h, if (above) roomAbove else roomBelow)
        val y = if (above) aboveEdge - hh else below
        val x = if (placement == Placement.ABOVE_END || placement == Placement.BELOW_END) ax + aw - w else if (preferAbove) ax + (aw - w) / 2 else ax
        return Placed(x.coerceIn(MARGIN, maxX), y, hh, above)
    }

    /** Opening translation: anchored content moves away from its trigger, never back across the gap onto it. */
    fun openingOffset(placement: Placement, above: Boolean, remaining: Float): Float {
        if (placement == Placement.CENTER) return 0f
        if (placement == Placement.POINTER) return (if (above) 2f else -2f) * remaining
        return (if (above) -2f else 2f) * remaining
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
            opened.to(1f, Tokens.Motion.QUICK, Easings.STANDARD, now = now)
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

    private fun available(width: Int): Int =
        if (o.placement == Placement.CENTER) width else (width - 2 * Anchoring.MARGIN).coerceAtLeast(0)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val room = available(maxW)
        for (c in kids) measureChild(c, room, maxH, ctx)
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
        val room = available(contentW)
        val parentMenu = if (o.placement == Placement.POINTER) anchorNode as? MenuList else null
        for (c in kids) {
            val cw = minOf(maxOf(measuredW(c), if (o.matchAnchorWidth) boxW else 0), room)
            val ch = minOf(measuredH(c), contentH)
            val p = parentMenu?.placeSubmenu(cw, ch, contentW, contentH)
                ?: Anchoring.place(o.placement, boxX, boxY, boxW, boxH, cw, ch, contentW, contentH, o.gap, o.top)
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
        val dy = Anchoring.openingOffset(o.placement, above, q)
        val cy = if (o.placement == Placement.CENTER) k.y + k.h / 2f else if (above) (k.y + k.h).toFloat() else k.y.toFloat()
        val cx = k.x + k.w / 2f
        val s = 1f - 0.01f * q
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

/** Tooltip dwell, dismissal and warm handoff follow the logical target, even across a tree rebuild. */
internal class TooltipState {
    private var node: Node? = null
    private var showAt = 0L
    private var instant = false
    private var dismissed = false
    private var displayed = false
    private var warmUntil = Long.MIN_VALUE
    private var text: String? = null
    private var rich: KitTooltip? = null
    private var layout: TooltipLayout? = null
    private var layoutVersion = -1

    fun follow(n: Node?, now: Long, immediate: Boolean = false) {
        val newText = n?.tooltip?.takeIf { it.isNotBlank() }
        val target = n.takeIf { newText != null }
        val old = node
        val same = target === old || (target != null && old != null && target.path.isNotEmpty() && target.path == old.path)
        node = target
        if (!same) {
            if (displayed) warmUntil = now + WARM_MS
            displayed = false
            dismissed = false
            instant = immediate || now < warmUntil
            showAt = if (instant) now else now + DELAY_MS
        } else if (immediate && !instant) {
            instant = true
            showAt = now
        }
        val newRich = target?.richTooltip
        if (newText != text || newRich !== rich) {
            text = newText
            rich = newRich
            layout = null
        }
    }

    /** Escape is taken only after the current tip was drawn, and latches until the target changes. */
    fun dismiss(now: Long): Boolean {
        if (!displayed) return false
        displayed = false
        dismissed = true
        warmUntil = now + WARM_MS
        return true
    }

    fun running(now: Long): Boolean =
        node != null && !dismissed && (now < showAt || !instant && !Motion.reduced && now - showAt < Tokens.Motion.TOOLTIP)

    /** The text of the tooltip showing at [now] (half faded in or more), or null. */
    fun shownText(now: Long): String? = text.takeIf { opacity(now) >= 0.5f }

    private fun opacity(now: Long): Float {
        if (node == null || dismissed || now < showAt) return 0f
        if (instant || Motion.reduced) return 1f
        val elapsed = now - showAt
        return if (elapsed >= Tokens.Motion.TOOLTIP) 1f else Easings.STANDARD.ease(elapsed.toFloat() / Tokens.Motion.TOOLTIP)
    }

    /** A queued tip does not consume Escape or warm its neighbor until a frame actually presents it. */
    inline fun present(now: Long, draw: (opacity: Float) -> Boolean) {
        val p = opacity(now)
        if (p > 0f && draw(p)) displayed = true
    }

    fun draw(d: KitDraw, screenW: Int, screenH: Int, offsetY: Float) {
        val n = node ?: return
        present(d.now) { p ->
            val maxW = tooltipWidth(screenW)
            if (maxW <= 0) return@present false
            var l = layout
            if (l == null || l.maxWidth != maxW || layoutVersion != d.tree.layoutVersion) {
                val tip = rich ?: KitTooltip(null, listOf(TooltipLine(text.orEmpty())), emptyList())
                l = TooltipLayout(tip, d.tree.metrics, maxW)
                layout = l
                layoutVersion = d.tree.layoutVersion
            }
            val at = placeTooltip(n.x, (n.y - offsetY).toInt(), n.w, n.h, l.w, l.h, screenW, screenH) ?: return@present false
            val slide = if (at.above) 3f else -3f
            val y = (at.y + slide * (1f - p)).coerceIn(
                Anchoring.MARGIN.toFloat(), (screenH - Anchoring.MARGIN - at.h).toFloat(),
            )
            val pose = d.g.pose()
            if (y != at.y.toFloat()) {
                pose.pushMatrix()
                pose.translate(0f, y - at.y)
            }
            val drawn = drawTooltip(d, l, at.x, at.y, p, at.h)
            if (y != at.y.toFloat()) pose.popMatrix()
            drawn
        }
    }

    private companion object {
        const val DELAY_MS = 350L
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
