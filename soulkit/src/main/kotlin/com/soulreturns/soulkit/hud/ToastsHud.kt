package com.soulreturns.soulkit.hud

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Toast
import com.soulreturns.soulkit.ui.ToastCards
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.toastCard
import com.soulreturns.soulkit.ui.toastStack
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.ceil
import kotlin.math.floor

/**
 * [KitHud.toasts] as a placeable HUD (`soulkit:toasts`, General tab; default top right, where they always were).
 * The box is the stack: a card's width plus the margin on both sides, as tall as the cards shown right now. The
 * stack grows away from the screen edge its anchor names (down from the top, up from the bottom).
 */
internal object ToastsHud : MovableHud(SoulKit.MOD_ID, "toasts", "Toasts", "general") {
    private const val MARGIN = 12
    private const val W = ToastCards.W + 2 * MARGIN

    private val corner = state(ToastCorner.TOP_RIGHT)
    private val live = KitTree { toastStack(KitHud.toasts, corner.value) }
    private val sampleToast = Toast("Toast", "Notifications show here", null, 0, 5000, null)
    private val sample = KitTree { toastCard(sampleToast.title, sampleToast.text, remaining = 0.6f) }

    override fun isEnabled(): Boolean = !KitHud.toasts.isEmpty

    override fun configuredOn(): Boolean = true

    override fun defaultTransform(): HudTransform = HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.START)

    override fun supportsFontOverride(): Boolean = false

    override fun supportsTextShadow(): Boolean = false

    override fun contentSize(preview: Boolean): Pair<Int, Int> =
        if (preview) W to sampleHeight() + 2 * MARGIN else W to stackHeight(Motion.now())

    /** Whole px, like the stack's old full-screen box (its width was the truncated screen width). */
    override fun liveBox(box: HudBox, screenH: Float): HudBox = box.at(floor(box.x0), floor(box.y0))

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val now = Motion.now()
        if (preview) {
            sample.update(ToastCards.W, sampleHeight())
            sample.pointerLeft()
            sample.updateHover(now)
            g.pose().translate(MARGIN.toFloat(), MARGIN.toFloat())
            sample.draw(g, now)
            g.pose().translate(-MARGIN.toFloat(), -MARGIN.toFloat())
            return
        }
        val t = readTransform()
        val c = if (t.vAnchor == HudAnchor.END) {
            if (t.hAnchor == HudAnchor.START) ToastCorner.BOTTOM_LEFT else ToastCorner.BOTTOM_RIGHT
        } else {
            if (t.hAnchor == HudAnchor.START) ToastCorner.TOP_LEFT else ToastCorner.TOP_RIGHT
        }
        if (corner.peek() != c) corner.value = c
        live.update(W, maxOf(stackHeight(now), 1))
        live.pointerLeft()
        live.updateHover(now)
        live.draw(g, now)
    }

    private fun sampleHeight(): Int {
        ToastCards.measure(sampleToast, sample.metrics)
        return sampleToast.cardH
    }

    /** The stack's height at [now]: the margin, then each shown card's slot as it slides in or closes its gap. */
    private fun stackHeight(now: Long): Int {
        val toasts = KitHud.toasts
        toasts.update(now, false)
        val list = toasts.shown
        if (list.isEmpty()) return 0
        val reduced = Motion.reduced
        var h = MARGIN.toFloat()
        for (t in list) {
            ToastCards.measure(t, live.metrics)
            val leaving = t.leavingAt >= 0
            val enter = if (reduced) 1f else Easings.STANDARD.ease((now - t.shownAt).toFloat() / KitToasts.ENTER_MS)
            val collapse =
                if (!leaving) 0f else if (reduced) 1f else Easings.STANDARD.ease((now - t.leavingAt - KitToasts.EXIT_MS).toFloat() / KitToasts.COLLAPSE_MS)
            h += (t.cardH + MARGIN) * if (leaving) 1f - collapse else enter
        }
        return ceil(h).toInt()
    }
}
