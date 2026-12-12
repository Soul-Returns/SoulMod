package com.soulreturns.soulkit.hud

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.KitHud
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement as FabricHudElement

/**
 * The HUD host: ONE Fabric HUD element (`soulkit:hud`, before the chat) that pushes the UI scale
 * ([SoulUi.factor]; HUDs draw at SoulKit's scale, not Minecraft's GUI Scale) and draws every [add]ed [HudElement],
 * then [KitHud]'s parts, then the HUD toasts ([ToastsHud]).
 *
 * Before the chat, never last or next to the subtitles: with an in-game screen open vanilla defers the subtitles
 * element (and Fabric's elements around it) until after the screen, so a HUD there would draw over the inventory's
 * dim and blur. An element that throws is skipped for the session (logged once). While the HUD editor is open the
 * movable HUDs are left out (the editor draws its own previews). Hidden with the rest of the HUD (F1).
 */
public object SoulKitHud {
    private val logger = LoggerFactory.getLogger("SoulKit/Hud")
    private val elements = ArrayList<HudElement>()
    private val crashed = HashSet<String>()

    @Volatile
    private var registered = false

    @Volatile
    private var scheduled = false

    /** True while the HUD editor screen is open (the editor sets it); movable HUDs are not drawn live then. */
    internal var editorOpen: () -> Boolean = { false }

    /** Where a HUD's text weight and shadow come from when its transform says "Default". */
    @Volatile
    public var textDefaults: HudTextDefaults = HudTextDefaults.PLAIN

    /**
     * Adds [element] to the HUD (once per key). Foreground elements draw after every ordinary one. A [MovableHud] is
     * also listed in [HudRegistry] for the editor. Client thread, outside a HUD pass (e.g. at start).
     */
    public fun add(element: HudElement) {
        if (element is MovableHud) HudRegistry.register(element)
        if (elements.any { it.key == element.key }) return
        val firstForeground = if (element.foreground) -1 else elements.indexOfFirst { it.foreground }
        elements.add(if (firstForeground < 0) elements.size else firstForeground, element)
    }

    /** Registers the Fabric HUD element (once; later calls do nothing). SoulKit's entrypoint calls it. Client thread. */
    public fun register() {
        if (registered) return
        registered = true
        HudGroups.register(SoulKit.MOD_ID, HudGroup("general", "General", 0))
        HudRegistry.register(ToastsHud)
        //? if >=26.4 {
        /*HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "hud")) { g ->
        *///?} else {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "hud")) { g, _ ->
        //?}
            frame(g)
        }
    }

    /** Registers on the next client tick unless something did (never from inside a HUD pass). */
    internal fun ensureRegistered() {
        if (registered || scheduled) return
        scheduled = true
        Minecraft.getInstance().schedule { register() }
    }

    /** Swaps vanilla's HUD element [id] for one that draws it only while [shown] holds (read every frame). */
    public fun showVanillaWhen(id: Identifier, shown: () -> Boolean) {
        HudElementRegistry.replaceElement(id) { vanilla ->
            //? if >=26.4 {
            /*FabricHudElement { g -> if (shown()) vanilla.extractRenderState(g) }
            *///?} else {
            FabricHudElement { g, tickCounter -> if (shown()) vanilla.extractRenderState(g, tickCounter) }
            //?}
        }
    }

    private fun frame(g: net.minecraft.client.gui.GuiGraphicsExtractor) {
        val mc = Minecraft.getInstance()
        val factor = SoulUi.factor()
        val editing = editorOpen()
        val t0 = System.nanoTime()
        val a0 = HudFrameCost.allocated()
        g.pose().pushMatrix()
        g.pose().scale(factor, factor)
        HudLayouts.frame {
            if (mc.player != null) {
                for (element in elements) {
                    if (editing && element is MovableHud) continue
                    draw(g, element)
                }
            }
            KitHud.drawParts(g, factor)
            if (!editing) draw(g, ToastsHud)
        }
        g.pose().popMatrix()
        HudFrameCost.add(System.nanoTime() - t0, HudFrameCost.allocated() - a0)
    }

    private fun draw(g: net.minecraft.client.gui.GuiGraphicsExtractor, element: HudElement) {
        if (crashed.contains(element.key)) return
        try {
            if (element.isEnabled()) {
                if (element.foreground) g.nextStratum()
                element.extract(g)
            }
        } catch (t: Throwable) {
            // Disable a throwing element for the session instead of spamming every frame.
            crashed.add(element.key)
            logger.error("HUD element '${element.key}' threw; disabled for this session", t)
        }
    }
}
