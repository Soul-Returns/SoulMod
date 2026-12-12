package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.motion.Motion
import net.minecraft.client.gui.GuiGraphicsExtractor
import org.slf4j.LoggerFactory

/**
 * SoulKit trees on the HUD: [add]ed parts, each a [KitTree] box the size of the screen drawn over the world every
 * frame at the SoulKit UI scale without input, and the HUD [toasts] (placed like any HUD: element `soulkit:toasts`,
 * default top right). [SoulKitHud] draws both in its one HUD layer; while there are no parts and no toasts they cost
 * nothing. Hidden with the rest of the HUD (F1).
 */
public object KitHud {
    private val log = LoggerFactory.getLogger("SoulKit/Hud")
    private val parts = state<List<Pair<String, KitBuilder.() -> Unit>>>(emptyList())
    private var failed = false

    /** Toasts shown on the HUD, over the world and outside any screen. Push from any thread. */
    public val toasts: KitToasts = KitToasts().also { it.onPush = { SoulKitHud.ensureRegistered() } }

    /** The HUD parts' tree: each part fills the screen (place content in it with `center`, `stack` alignment, padding). */
    public val tree: KitTree = KitTree {
        stack {
            for ((key, part) in parts.value) stack { part() }.key("part-$key")
        }
    }

    /** Adds (or replaces) the HUD part [key]: [content] built into a box the size of the screen. */
    public fun add(key: String, content: KitBuilder.() -> Unit) {
        parts.update { list -> list.filter { it.first != key } + (key to content) }
        SoulKitHud.ensureRegistered()
    }

    /** Removes the HUD part [key]. */
    public fun remove(key: String) {
        parts.update { list -> list.filter { it.first != key } }
    }

    /** Draws the parts; [SoulKitHud] calls it with the UI scale ([factor]) already pushed. */
    internal fun drawParts(g: GuiGraphicsExtractor, factor: Float) {
        if (failed || parts.peek().isEmpty()) return
        try {
            val now = Motion.now()
            tree.update((g.guiWidth() / factor).toInt(), (g.guiHeight() / factor).toInt())
            tree.pointerLeft()
            tree.updateHover(now)
            tree.draw(g, now)
        } catch (t: Throwable) {
            // One failing part must not take the HUD down every frame.
            failed = true
            log.error("[SoulKit/Hud] drawing the HUD parts failed; they are off for this session", t)
        }
    }
}
