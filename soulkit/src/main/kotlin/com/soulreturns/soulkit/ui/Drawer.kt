package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens

private class DrawerState : NodeState() {
    var open = false
    var opener: String? = null
    var keyboard = false
    val slide = Tween(0f)
    val opacity = Tween(0f)

    override fun running(now: Long): Boolean = super.running(now) || slide.running(now) || opacity.running(now)
}

/** A drawer is local to the page: the navigation outside the host remains usable. */
internal class DrawerHost(
    private val open: Boolean,
    private val drawerWidth: Int,
    private val inset: Int,
    private val onClose: () -> Unit,
) : Container(), EscapeTarget, FrameSync {
    override fun newState(): NodeState = DrawerState()

    override fun accepts(state: NodeState): Boolean = state is DrawerState

    override fun beforeMount(tree: KitTree) {
        val st = state as DrawerState
        if (st.open == open) return
        st.open = open
        if (open) {
            st.opener = tree.focused?.path
            st.keyboard = tree.focusVisible
            tree.focusAfterLayout(kids[1], null, st.keyboard)
            val now = Motion.now()
            st.slide.to(1f, Tokens.Motion.QUICK, Easings.STANDARD, now = now)
            st.opacity.to(1f, 160, now = now)
        } else {
            tree.focusAfterLayout(null, st.opener, st.keyboard)
            st.opener = null
            st.slide.snap(0f)
            st.opacity.snap(0f)
        }
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) = Unit

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val content = kids[0]
        measureChild(content, maxW, maxH, ctx)
        return size(measuredW(content), measuredH(content))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = kids[0].minContent

    override fun layoutContent(ctx: LayoutContext) {
        val content = kids[0]
        if (measuredW(content) != contentW) measureChild(content, contentW, contentH, ctx)
        placeChild(content, contentX, contentY, contentW, contentH, ctx)
        if (!open) return
        val panel = kids[1]
        val pw = minOf(drawerWidth, contentW - inset * 2).coerceAtLeast(0)
        val ph = (contentH - inset * 2).coerceAtLeast(0)
        measureChild(panel, pw, ph, ctx)
        placeChild(panel, contentX + contentW - inset - pw, contentY + inset, pw, ph, ctx)
    }

    override fun drawChildren(d: KitDraw) {
        d.drawNode(kids[0])
        if (!open) return
        val st = state as DrawerState
        val outer = d.alpha
        d.alpha = outer * st.opacity.value(d.now)
        d.panel(contentX, contentY, contentX + contentW, contentY + contentH, Tokens.Radius.ROW, 0x660B0C11)
        val offset = 20f * (1f - st.slide.value(d.now))
        if (offset > 0f) {
            val pose = d.g.pose()
            pose.pushMatrix()
            pose.translate(offset, 0f)
            d.drawNode(kids[1])
            pose.popMatrix()
        } else {
            d.drawNode(kids[1])
        }
        d.alpha = outer
    }

    override fun wantsPress(px: Float, py: Float): Boolean = open

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean = true

    override fun pointerUp(px: Float, py: Float) {
        if (open && contains(px, py) && !kids[1].contains(px, py)) onClose()
    }

    override fun scroll(dx: Float, dy: Float): Boolean = open

    override fun escape(): Boolean {
        if (!open) return false
        onClose()
        return true
    }
}

private class DrawerPanel : Flex(false, 0) {
    override val radius: Float get() = 14f

    override fun drawSelf(d: KitDraw) {
        d.shadow(x, y, x + w, y + h, radius, Tokens.Shadow.POPUP)
        d.panel(x, y, x + w, y + h, radius, d.theme.surfacePopup, d.theme.borderWindow)
    }

    override fun wantsPress(px: Float, py: Float): Boolean = true

    override fun scroll(dx: Float, dy: Float): Boolean = true
}

/**
 * Shows [drawer] over the right of [content] without moving or resizing it. The panel is at most [width] px wide,
 * [inset] px from the edges. Give the panel a header and a growing [scroll] for long content. Esc or a click on
 * the dimmed content calls [onClose]. Keyboard focus returns to the opener when the drawer closes.
 */
public fun KitBuilder.drawerHost(
    open: Boolean,
    onClose: () -> Unit,
    width: Int = 380,
    inset: Int = 10,
    drawer: KitBuilder.() -> Unit,
    content: KitBuilder.() -> Unit,
): Container {
    val host = DrawerHost(open, width, inset, onClose)
    val b = KitBuilder(host.kids)
    b.column(block = content).inert = open
    if (open) b.add(DrawerPanel(), drawer)
    return add(host)
}
