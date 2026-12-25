package com.soulreturns.features.updater

import com.soulreturns.soulkit.hud.HudElement
import com.soulreturns.soulkit.hud.HudLayouts
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.toastStack
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor

/** A single update notice, independent of the movable notification stack. */
object UpdateToastHud : HudElement("soul", "update_toast") {
    const val UP = 0
    const val OK = 1
    const val BAD = 2

    private const val SHOW_MS = 8_000

    private class Notice(kind: Int, title: String, text: String) {
        val expires = Motion.now() + SHOW_MS
        val toasts = KitToasts(maxVisible = 1)
        val tree = KitTree { toastStack(toasts, interactive = false) }

        init {
            val symbol = when (kind) {
                OK -> "ok_circle"
                BAD -> "warn"
                else -> "download"
            }
            val tint = when (kind) {
                OK -> Tokens.State.OK
                BAD -> Tokens.State.DANGER
                else -> Tokens.Accent.LIGHT
            }
            toasts.push(title, text, icon(symbol), tint, durationMs = SHOW_MS)
        }
    }

    @Volatile
    private var notice: Notice? = null

    fun show(kind: Int, title: String, text: String) {
        notice = Notice(kind, title, text)
    }

    override fun isEnabled(): Boolean {
        val current = notice ?: return false
        val hidden = Minecraft.getInstance().gui.screen() is KitScreen
        // The eight seconds start at notification, even if a menu delays the stack's first frame.
        val expired = Motion.now() >= current.expires
        if (current.toasts.isEmpty || expired && (hidden || current.tree.root == null)) {
            notice = null
            return false
        }
        if (expired) current.toasts.clear()
        return !hidden
    }

    override fun extract(g: GuiGraphicsExtractor) {
        val tree = notice?.tree ?: return
        val factor = SoulUi.factor()
        val now = Motion.now()
        tree.update((g.guiWidth() / factor).toInt(), (g.guiHeight() / factor).toInt())
        tree.pointerLeft()
        tree.updateHover(now)
        val card = tree.root?.children?.firstOrNull() ?: return
        val offset = HudLayouts.live().clearanceBelow(card.x, card.y, card.w, card.h, 8)
        g.pose().pushMatrix()
        g.pose().translate(0f, offset)
        tree.draw(g, now)
        g.pose().popMatrix()
    }
}
