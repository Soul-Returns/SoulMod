package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens

/**
 * A content area with a drawer at its right edge (a settings card's details beside a grid of cards). While [open] the
 * drawer docks beside the content when the content keeps at least [dockMin] px, else it floats over the content's
 * right side, [inset] px inside the edges. It slides in when it opens; Esc closes it (after overlays and the focused
 * node) through [onClose]. A floating drawer takes the pointer over its box: the content under it shows no hover and
 * gets no press or wheel there.
 */
internal class DrawerHost(
    private val open: Boolean,
    private val drawerWidth: Int,
    private val dockMin: Int,
    private val inset: Int,
    private val onClose: () -> Unit,
) : Container(), EscapeTarget {
    /** Whether the drawer sits beside the content (after layout). */
    var docked: Boolean = false
        private set

    private fun dockAt(width: Int): Boolean = open && width - drawerWidth - inset >= dockMin

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val content = kids.getOrNull(0) ?: return size(0, 0)
        val dock = dockAt(maxW)
        measureChild(content, if (dock) maxW - drawerWidth - inset else maxW, maxH, ctx)
        val panel = kids.getOrNull(1)
        if (panel != null) measureChild(panel, drawerWidth, maxH, ctx)
        val w = measuredW(content) + if (dock) drawerWidth + inset else 0
        return size(w, measuredH(content))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = kids.getOrNull(0)?.minContent ?: 0

    override fun layoutContent(ctx: LayoutContext) {
        val content = kids.getOrNull(0) ?: return
        docked = dockAt(contentW)
        val cw = if (docked) contentW - drawerWidth - inset else contentW
        if (measuredW(content) != cw) measureChild(content, cw, contentH, ctx)
        placeChild(content, contentX, contentY, cw, contentH, ctx)
        val panel = kids.getOrNull(1) as? DrawerPanel ?: return
        panel.floating = !docked
        if (docked) {
            measureChild(panel, drawerWidth, contentH, ctx)
            placeChild(panel, contentX + contentW - drawerWidth, contentY, drawerWidth, contentH, ctx)
        } else {
            val pw = minOf(drawerWidth, contentW - inset * 2).coerceAtLeast(0)
            val ph = (contentH - inset * 2).coerceAtLeast(0)
            measureChild(panel, pw, ph, ctx)
            placeChild(panel, contentX + contentW - inset - pw, contentY + inset, pw, ph, ctx)
        }
    }

    override fun drawChildren(d: KitDraw) {
        val content = kids.getOrNull(0) ?: return
        d.drawNode(content)
        val panel = kids.getOrNull(1) as? DrawerPanel ?: return
        val p = panel.appear(d.now)
        if (p >= 0.999f) {
            d.drawNode(panel)
            return
        }
        val outer = d.alpha
        d.alpha = outer * p
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(SLIDE * (1f - p), 0f)
        d.drawNode(panel)
        pose.popMatrix()
        d.alpha = outer
    }

    override fun dynamic(now: Long): Boolean = (kids.getOrNull(1) as? DrawerPanel)?.let { it.appear(now) < 0.999f } ?: false

    override fun escape(): Boolean {
        if (!open) return false
        onClose()
        return true
    }

    companion object {
        const val SLIDE = 24f
    }
}

/** The drawer's surface: an opaque rounded panel holding a column; it slides in once when first shown. */
internal class DrawerPanel : Flex(false, 0) {
    /** Over the content rather than beside it. */
    var floating = false

    init {
        key = "soulkit-drawer"
    }

    override val radius: Float get() = RADIUS

    override fun newState(): NodeState = DrawerState()

    override fun accepts(state: NodeState): Boolean = state is DrawerState

    fun appear(now: Long): Float {
        val st = retained as? DrawerState ?: return 1f
        if (!st.started) {
            st.started = true
            st.appear.to(1f, Tokens.Motion.ICON, Easings.STANDARD, now = now)
        }
        return st.appear.value(now)
    }

    override fun drawSelf(d: KitDraw) {
        d.shadow(x, y, x + w, y + h, RADIUS, Tokens.Shadow.POPUP)
        d.panel(x, y, x + w, y + h, RADIUS, FILL, RING)
    }

    // The panel's own background takes presses and the wheel, so nothing under a floating drawer reacts.
    override fun wantsPress(px: Float, py: Float): Boolean = true

    override fun scroll(dx: Float, dy: Float): Boolean = floating

    override fun occludes(px: Float, py: Float): Boolean = floating && contains(px, py)

    companion object {
        const val RADIUS = 14f
        const val FILL = 0xF718191E.toInt()
        const val RING = 0x17FFFFFF
    }
}

/** A [DrawerPanel]'s slide-in. */
internal class DrawerState : NodeState() {
    val appear = Tween(0f)
    var started = false

    override fun running(now: Long): Boolean = super.running(now) || appear.running(now)
}

/**
 * A content area ([content]) with a drawer ([drawer]) at its right edge while [open]: the drawer docks beside the
 * content when the content keeps at least [dockMin] px, else floats over it [inset] px inside the edges, [width] px
 * wide. It slides in when it opens; Esc closes it after overlays and the focused node ([onClose]). The drawer is a
 * column: put a header first and a [scroll] that [grow]s for long content.
 */
public fun KitBuilder.drawerHost(
    open: Boolean,
    onClose: () -> Unit,
    width: Int = 380,
    dockMin: Int = 440,
    inset: Int = 10,
    drawer: KitBuilder.() -> Unit,
    content: KitBuilder.() -> Unit,
): Container {
    val host = DrawerHost(open, width, dockMin, inset, onClose)
    val b = KitBuilder(host.kids)
    b.column { content() }
    if (open) b.add(DrawerPanel()).also { KitBuilder(it.kids).drawer() }
    return add(host)
}
