package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.render.SoulPanel

/**
 * One child that can be pointed at: when [token] changes to a new non-null value, the nearest scroll area around it
 * scrolls it to the middle of its view and an accent ring flashes around it, fading out over [FLASH_MS] ms (a search
 * result or a link landing on a setting). The same token does not flash again across rebuilds.
 */
internal class FlashBox(private val token: Any?, private val flashRadius: Float) : Container(), FrameSync {
    override fun newState(): NodeState = FlashState()

    override fun accepts(state: NodeState): Boolean = state is FlashState

    override val radius: Float get() = flashRadius

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val c = kids.getOrNull(0) ?: return size(0, 0)
        measureChild(c, maxW, maxH, ctx)
        return size(measuredW(c), measuredH(c))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = kids.getOrNull(0)?.minContent ?: 0

    override fun layoutContent(ctx: LayoutContext) {
        val c = kids.getOrNull(0) ?: return
        if (measuredW(c) != contentW) measureChild(c, contentW, contentH, ctx)
        placeChild(c, contentX, contentY, contentW, contentH, ctx)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val st = retained as? FlashState ?: return
        if (token == null || token == st.token) return
        st.token = token
        st.start = now
        var p = parent
        while (p != null && p !is Scroll) p = p.parent
        (p as? Scroll)?.revealCenter(y, y + h)
    }

    override fun dynamic(now: Long): Boolean {
        val st = retained as? FlashState ?: return false
        return st.start != 0L && now - st.start < FLASH_MS
    }

    override fun drawOver(d: KitDraw) {
        val st = retained as? FlashState ?: return
        if (st.start == 0L) return
        val k = strength(d.now - st.start)
        if (k <= 0f) return
        val accent = d.theme.accent
        val o = 3
        d.panel(x - o, y - o, x + w + o, y + h + o, SoulPanel.outer(flashRadius, o.toFloat()), 0, d.color(accent, 0.3f * k), 3f)
        d.panel(x, y, x + w, y + h, flashRadius, d.color(accent, 0.18f * k), d.color(accent, k))
    }

    companion object {
        /** How long a flash lasts. */
        const val FLASH_MS = 1800L

        /** The ring's strength [elapsed] ms into a flash: full for the first 45 %, then fading to 0. */
        fun strength(elapsed: Long): Float {
            if (elapsed < 0 || elapsed >= FLASH_MS) return 0f
            val t = elapsed.toFloat() / FLASH_MS
            return if (t < 0.45f) 1f else 1f - (t - 0.45f) / 0.55f
        }
    }
}

/** A [FlashBox]'s last token and when its flash started. */
internal class FlashState : NodeState() {
    var token: Any? = null
    var start = 0L
}

/**
 * [block]'s one child, flashed when [token] changes to a new non-null value: the nearest [scroll] around it brings it
 * to the middle of the view and an accent ring (corner radius [radius]) fades out around it over 1.8 s. Give the node
 * a search or link lands on a fresh token (a counter) and every other node null.
 */
public fun KitBuilder.flash(token: Any?, radius: Float = 12f, block: KitBuilder.() -> Unit): Container {
    val f = FlashBox(token, radius)
    KitBuilder(f.kids).block()
    return add(f)
}
