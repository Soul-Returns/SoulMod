package com.soulreturns.soulkit.hud

import com.soulreturns.soulkit.scale.SoulUi
import net.minecraft.client.Minecraft

/**
 * [HudLayout]s over the running game: the window in SoulKit px, the vanilla HUD ([vanillaTargets]) and the registered
 * [MovableHud]s. One layout per HUD pass ([frame]) so a target's size is measured once a frame.
 */
public object HudLayouts {
    private var framing = false
    private var current: HudLayout? = null

    /** Where vanilla's HUD elements are, for links and snapping; none by default (a mod that knows plugs it in). */
    @Volatile
    public var vanillaTargets: HudVanillaTargets = HudVanillaTargets { _, _, _ -> emptyMap() }

    /** Run one HUD pass; [live] inside it returns the same layout. Client thread only. */
    public fun <T> frame(block: () -> T): T {
        val outer = framing
        framing = true
        if (!outer) current = null
        try {
            return block()
        } finally {
            if (!outer) {
                framing = false
                current = null
            }
        }
    }

    /** The layout the live HUD draws with: shown = [MovableHud.isDrawn], live content sizes. */
    public fun live(): HudLayout {
        if (framing) current?.let { return it }
        val layout = build(LiveSource())
        if (framing) current = layout
        return layout
    }

    /** A layout over [source] at the current window (the editor's); [overrides] pins boxes by HUD key. */
    internal fun build(source: HudSource, overrides: Map<String, HudBox> = emptyMap()): HudLayout {
        val window = Minecraft.getInstance().window
        val f = SoulUi.factor()
        val guiW = window.guiScaledWidth
        val guiH = window.guiScaledHeight
        return HudLayout(guiW / f, guiH / f, vanillaTargets.elements(guiW, guiH, f), source, overrides)
    }

    private class LiveSource : HudSource {
        private val sizes = HashMap<String, FloatArray>()

        override fun transform(id: String): HudTransform? = HudRegistry.byKey(id)?.readTransform()

        override fun size(id: String): FloatArray =
            sizes.getOrPut(id) { HudRegistry.byKey(id)!!.contentSize(false).let { floatArrayOf(it.first.toFloat(), it.second.toFloat()) } }

        override fun shown(id: String): Boolean = HudRegistry.byKey(id)?.isDrawn() == true
    }
}
