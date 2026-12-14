package com.soulreturns.devbridge

import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.KitScreen
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/**
 * The `kit` part of the `screen` provider for a SoulKit screen (Soul's, or another mod's that nests SoulKit). SoulKit
 * is optional: only [KitNodes] references it, and it is loaded only when the `soulkit` mod is.
 */
object KitDump {
    private val present = FabricLoader.getInstance().isModLoaded("soulkit")

    /** Null when [screen] is no SoulKit screen (or SoulKit is absent). */
    fun of(screen: Screen): JsonElement? {
        if (!present) return null
        return try {
            KitNodes.of(screen)
        } catch (e: LinkageError) {
            JsonObject(mapOf("error" to JsonPrimitive("this SoulKit does not match the one the bridge was built with: $e")))
        }
    }
}

/**
 * A SoulKit screen's nodes that say something (narration or text) with their boxes in window pixels (what `c click`
 * takes), the last input event raw and translated, and the screen's own state ([KitScreen.inspectState]).
 */
private object KitNodes {
    fun of(screen: Screen): JsonElement? {
        if (screen !is KitScreen) return null
        val px = SoulUi.factor() * Minecraft.getInstance().window.guiScale
        fun p(v: Int): Int = Math.round(v * px)
        val nodes = screen.tree.inspect().map { n ->
            linkedMapOf(
                "kind" to n.kind, "text" to n.text, "x" to p(n.x), "y" to p(n.y), "w" to p(n.w), "h" to p(n.h),
                "layer" to n.layer, "visible" to n.visible, "enabled" to n.enabled, "interactive" to n.interactive, "forced" to n.forced,
                "focused" to n.focused, "hovered" to n.hovered,
            )
        }
        return json(
            linkedMapOf(
                "px" to px, "lastInput" to screen.lastInput, "focused" to screen.tree.focused?.narration(),
                "overlay" to screen.tree.hasOverlay, "tooltip" to screen.tree.shownTooltip(), "clicked" to screen.tree.lastClicked,
                "state" to screen.inspectState(), "nodes" to nodes,
            ),
        )
    }
}
