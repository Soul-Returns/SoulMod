package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory

/**
 * SoulKit on the HUD: one Fabric HUD element (before the chat, so chat and the tab list stay on top) that draws a
 * [KitTree] over the world every frame at the SoulKit UI scale, without input. It holds the HUD [toasts] and any
 * [add]ed parts; while both are empty it does no work at all. Hidden with the rest of the HUD (F1).
 *
 * The element is registered once with [register] (SoulKit's entrypoint should call it at start); pushing a toast
 * registers it too, on the next client tick, if nothing did.
 */
public object KitHud {
    private val log = LoggerFactory.getLogger("SoulKit/Hud")
    private val parts = state<List<Pair<String, KitBuilder.() -> Unit>>>(emptyList())
    private val corner = state(ToastCorner.TOP_RIGHT)

    @Volatile
    private var registered = false

    @Volatile
    private var scheduled = false
    private var failed = false

    /** Toasts shown on the HUD, over the world and outside any screen. Push from any thread. */
    public val toasts: KitToasts = KitToasts().also { it.onPush = { ensureRegistered() } }

    /** The corner the HUD toasts grow from. */
    public var toastCorner: ToastCorner
        get() = corner.peek()
        set(value) {
            corner.value = value
        }

    /** The HUD's tree: the parts, each filling the screen (place content in it with `center`, `stack` alignment, padding), then the toasts. */
    public val tree: KitTree = KitTree {
        stack {
            for ((key, part) in parts.value) stack { part() }.key("part-$key")
            toastStack(toasts, corner.value)
        }
    }

    /** Adds (or replaces) the HUD part [key]: [content] built into a box the size of the screen. Registers the HUD element. */
    public fun add(key: String, content: KitBuilder.() -> Unit) {
        parts.update { list -> list.filter { it.first != key } + (key to content) }
        ensureRegistered()
    }

    /** Removes the HUD part [key]. */
    public fun remove(key: String) {
        parts.update { list -> list.filter { it.first != key } }
    }

    /** Registers the HUD element (once; later calls do nothing). Call on the client thread outside rendering, e.g. at start. */
    public fun register() {
        if (registered) return
        registered = true
        //? if >=26.4 {
        /*HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "hud")) { g ->
        *///?} else {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "hud")) { g, _ ->
        //?}
            frame(g)
        }
    }

    private fun ensureRegistered() {
        if (registered || scheduled) return
        scheduled = true
        // Never from inside a HUD pass (the registry's lists are being walked): on the next client tick.
        Minecraft.getInstance().schedule { register() }
    }

    private fun frame(g: GuiGraphicsExtractor) {
        if (failed || toasts.isEmpty && parts.peek().isEmpty()) return
        val f = SoulUi.factor()
        val pose = g.pose()
        pose.pushMatrix()
        try {
            val now = Motion.now()
            pose.scale(f, f)
            tree.update((g.guiWidth() / f).toInt(), (g.guiHeight() / f).toInt())
            tree.pointerLeft()
            tree.updateHover(now)
            tree.draw(g, now)
        } catch (t: Throwable) {
            // One failing part must not take the HUD down every frame.
            failed = true
            log.error("[SoulKit/Hud] drawing the HUD failed; the SoulKit HUD is off for this session", t)
        } finally {
            pose.popMatrix()
        }
    }
}
