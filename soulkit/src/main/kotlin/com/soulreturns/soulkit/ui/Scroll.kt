package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f

/**
 * A vertical scroll container: its one content node is laid out at full height and shown through this node's box,
 * moved by the wheel (smoothly), by dragging the Soul scrollbar's thumb, or by a click on its track (a page). Focus
 * moving to a node inside scrolls it into view. The position survives rebuilds ([ScrollState]).
 * Give the single content column [grow] to fill unused viewport height. A [KitBuilder.spacer] inside it can then
 * push a footer to the bottom without shrinking or pinning it when the content overflows.
 *
 * The scrollbar is Soul's (`mocks/config-menu`): never fading, absent while the content fits, a 3 px track and thumb
 * inset 2 px inside the right edge, thumb at least 20 px, a 9 px wide hit strip.
 *
 * Open for containers that scroll differently laid out content ([VirtualList]); they keep the scrollbar, the wheel,
 * the thumb drag and focus reveal.
 */
public open class Scroll : Container() {
    /** Px one wheel notch moves. */
    public var step: Int = 36

    override fun newState(): NodeState = ScrollState()

    override fun accepts(state: NodeState): Boolean = state is ScrollState

    private val scroll: ScrollState get() = state as ScrollState

    override val clips: Boolean get() = true

    override val scrollOffsetY: Float get() = (retained as? ScrollState)?.pos?.value() ?: 0f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = 0
        var h = 0
        for (c in kids) {
            measureChild(c, maxW, UNBOUNDED, ctx)
            w = maxOf(w, measuredW(c))
            h += measuredH(c)
        }
        return size(w, minOf(h, maxH))
    }

    /** A scroll area can be narrower than its content's natural width: the content lays out at the area's width. */
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        var y = contentY
        for (c in kids) {
            if (measuredW(c) != contentW) measureChild(c, contentW, UNBOUNDED, ctx)
            val height = if (kids.size == 1 && c.grow > 0f && c.height == AUTO) {
                maxOf(measuredH(c), minOf(contentH, c.maxHeight))
            } else measuredH(c)
            placeChild(c, contentX, y, contentW, height, ctx)
            y += height
        }
        val st = scroll
        st.content = y - contentY
        st.view = contentH
        st.clampNow()
    }

    /** Scrolls the least so that [top]..[bottom] (unscrolled tree px) is in view. */
    public fun reveal(top: Int, bottom: Int) {
        val st = scroll
        val a = top - contentY - REVEAL_PAD
        val b = bottom - contentY + REVEAL_PAD
        val pos = st.target
        if (a < pos) st.scrollTo(a.toFloat()) else if (b > pos + st.view) st.scrollTo((b - st.view).toFloat())
    }

    /** Scrolls so that [top]..[bottom] (unscrolled tree px) sits in the middle of the view, as far as the content allows. */
    public fun revealCenter(top: Int, bottom: Int) {
        val st = scroll
        st.scrollTo((top + bottom) / 2f - contentY - st.view / 2f)
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val st = scroll
        if (st.max <= 0 || dy == 0f) return false
        val before = st.target
        st.scrollTo(st.target - dy * step)
        return st.target != before
    }

    override fun wantsPress(px: Float, py: Float): Boolean = scroll.max > 0 && px >= x + w - HIT

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val st = scroll
        val track = trackLength()
        if (track <= MIN_THUMB) return false
        val thumb = thumbLength(track)
        val at = thumbAt(track, thumb)
        val local = py - (y + INSET)
        if (local >= at && local <= at + thumb) {
            st.grab = local - at
            st.dragging = true
            return true
        }
        st.scrollTo(st.target + Math.signum(local - (at + thumb / 2f)) * st.view * PAGE)
        return false
    }

    override fun pointerDrag(px: Float, py: Float) {
        val st = scroll
        val track = trackLength()
        val thumb = thumbLength(track)
        val local = py - (y + INSET) - st.grab
        st.jumpTo(local / (track - thumb).coerceAtLeast(1) * st.max)
    }

    override fun pointerUp(px: Float, py: Float) {
        scroll.dragging = false
    }

    private fun trackLength(): Int = h - INSET * 2

    private fun thumbLength(track: Int): Int = maxOf(MIN_THUMB, (track.toLong() * scroll.view / maxOf(1, scroll.content)).toInt())

    private fun thumbAt(track: Int, thumb: Int): Float = (track - thumb) * scroll.pos.value() / maxOf(1, scroll.max)

    override fun drawChildren(d: KitDraw) {
        val st = scroll
        val offset = st.pos.value(d.now)
        val outerScissor = d.scissor
        d.scissor = st.clipCache.clip(d, x, y, w, h, outerScissor) ?: return
        val outerPointer = d.pointerY
        d.pointerY = outerPointer + offset
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(0f, -offset)
        val outerTop = d.viewTop
        val outerBottom = d.viewBottom
        d.viewTop = innerViewTop(outerTop, y, offset)
        d.viewBottom = innerViewBottom(outerBottom, y, h, offset)
        for (c in kids) d.drawNode(c)
        d.viewTop = outerTop
        d.viewBottom = outerBottom
        pose.popMatrix()
        d.pointerY = outerPointer
        d.scissor = outerScissor
    }

    override fun drawOver(d: KitDraw) {
        val st = scroll
        if (st.content <= st.view + 1) return
        val track = trackLength()
        if (track <= MIN_THUMB) return
        val thumb = thumbLength(track)
        val at = thumbAt(track, thumb).toInt()
        val x1 = x + w - INSET
        val y0 = y + INSET
        val over = d.hasPointer && d.pointerX >= x + w - HIT && d.pointerX < x + w && d.pointerY >= y && d.pointerY < y + h
        val thumbColor = if (st.dragging) d.theme.accent else if (over) THUMB_HOVER else THUMB
        d.panel(x1 - THICK, y0, x1, y0 + track, SoulPanel.PILL, TRACK)
        d.panel(x1 - THICK, y0 + at, x1, y0 + at + thumb, SoulPanel.PILL, thumbColor)
    }

    override fun dynamic(now: Long): Boolean = scroll.dragging || scroll.pos.running(now)

    private companion object {
        const val THICK = 3
        const val INSET = 2
        const val MIN_THUMB = 20
        const val HIT = 9
        const val PAGE = 0.9f
        const val REVEAL_PAD = 8
        const val TRACK = 0xFF2A2A2A.toInt()
        const val THUMB = 0xFF555555.toInt()
        const val THUMB_HOVER = 0xFF777777.toInt()
    }
}

/** What a [Scroll] keeps across rebuilds: the position (animated), content and view lengths, a thumb drag. */
public open class ScrollState : NodeState() {
    /** The shown position in px (animates toward [target]). */
    public val pos: Tween = Tween(0f)

    /** The position scrolled to. */
    public val target: Float get() = pos.target

    /** Content length in px. */
    public var content: Int = 0
        internal set

    /** Visible length in px. */
    public var view: Int = 0
        internal set

    /** Largest position. */
    public val max: Int get() = maxOf(0, content - view)

    internal var dragging = false
    internal var grab = 0f
    internal val clipCache = ClipCache()

    /** Scrolls smoothly to [p] (clamped). */
    public fun scrollTo(p: Float) {
        pos.to(p.coerceIn(0f, max.toFloat()), SCROLL_MS, Easings.OUT_CUBIC)
    }

    /** Moves to [p] (clamped) at once. */
    public fun jumpTo(p: Float) {
        pos.snap(p.coerceIn(0f, max.toFloat()))
    }

    /**
     * Moves the position and any running scroll by [d] px at once, without restarting the motion's feel: content above
     * the view changed height by [d] and what shows must not move (a virtualized list measuring rows as they come in).
     */
    internal fun shift(d: Float, now: Long) {
        if (d == 0f) return
        val v = pos.value(now)
        val running = pos.running(now)
        val t = pos.target
        pos.snap(v + d)
        if (running) pos.to(t + d, SCROLL_MS, Easings.OUT_CUBIC, now = now)
    }

    internal fun clampNow() {
        if (pos.target > max) pos.snap(max.toFloat())
    }

    override fun running(now: Long): Boolean = super.running(now) || pos.running(now)

    private companion object {
        const val SCROLL_MS = 160
    }
}

/** The clip rectangle of a node's box under the current pose, kept while box, pose and outer clip stay the same. */
internal class ClipCache {
    private var clip: ScreenRectangle? = null
    private var valid = false
    private var outer: ScreenRectangle? = null
    private var x = 0
    private var y = 0
    private var w = 0
    private var h = 0
    private val m = FloatArray(4)

    /**
     * The clip of the box [x], [y], [w] x [h] intersected with [outer], or null when nothing of it shows (skip drawing
     * then, see [visibleClip]). Allocates only when something changed.
     */
    fun clip(d: KitDraw, x: Int, y: Int, w: Int, h: Int, outer: ScreenRectangle?): ScreenRectangle? {
        val pose = d.g.pose()
        if (valid && this.x == x && this.y == y && this.w == w && this.h == h &&
            m[0] == pose.m00() && m[1] == pose.m11() && m[2] == pose.m20() && m[3] == pose.m21() && this.outer === outer
        ) {
            return clip
        }
        val next = visibleClip(outer, ScreenRectangle(x, y, w, h).transformMaxBounds(Matrix3x2f(pose)))
        clip = next
        valid = true
        this.x = x; this.y = y; this.w = w; this.h = h
        m[0] = pose.m00(); m[1] = pose.m11(); m[2] = pose.m20(); m[3] = pose.m21()
        this.outer = outer
        return next
    }
}

/**
 * The top of what a scroll box at [y] scrolled by [offset] shows, in its content's coordinates, within an outer view
 * starting at [outerTop] (in the outer content's coordinates). Content at y shows at y - offset in the outer
 * coordinates, so the outer bound moves by the offset too; comparing it unshifted culled a scrolled inner list's rows.
 */
internal fun innerViewTop(outerTop: Float, y: Int, offset: Float): Float = maxOf(outerTop + offset, y + offset)

/** The bottom matching [innerViewTop], for a box [h] px tall within an outer view ending at [outerBottom]. */
internal fun innerViewBottom(outerBottom: Float, y: Int, h: Int, offset: Float): Float = minOf(outerBottom + offset, y + offset + h)
