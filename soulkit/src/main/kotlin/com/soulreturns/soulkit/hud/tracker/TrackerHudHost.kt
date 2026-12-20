package com.soulreturns.soulkit.hud.tracker

import com.soulreturns.soulkit.hud.HudLayouts
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.ActivationKeys
import com.soulreturns.soulkit.ui.KitHost
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.vanilla.VanillaGui
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import org.slf4j.LoggerFactory
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Shows registered trackers in the player's own inventory. Cards draw after the background but before slots and
 * other mods' item lists, while a reset confirmation is modal and draws over the whole screen. Only a press that
 * started in an interactive card owns the drag and release. A popup stays open on pointer travel; Escape or an
 * outside click closes it, and closing the inventory drops all transient state.
 */
public object TrackerHudHost {
    private val logger = LoggerFactory.getLogger("SoulKit/Tracker")

    private val huds = CopyOnWriteArrayList<TrackerHud<*>>()

    /**
     * Whether the tab strip and footer show in the inventory only while the cursor is over the panel (true, the
     * default) or always. A mod with its own setting plugs it in.
     */
    @Volatile
    public var controlsOnHover: () -> Boolean = { true }

    /** Cursor x in SoulKit px, or NaN when no screen is feeding us one. */
    @Volatile
    public var mouseX: Float = Float.NaN
        private set

    /** Cursor y in SoulKit px, or NaN when no screen is feeding us one. */
    @Volatile
    public var mouseY: Float = Float.NaN
        private set

    /** True while the player's own inventory is open — the gate for the tab strip and the footer. */
    @Volatile
    public var inventoryOpen: Boolean = false
        private set

    /**
     * True only while [draw] is running. [TrackerHud.isEnabled] reads it to suppress the in-game HUD
     * layer's copy of the panel while this pass owns the frame — see its doc for why drawing both
     * would be worse than useless.
     */
    @Volatile
    public var drawingOverlay: Boolean = false
        private set

    private var registered = false
    private var dialog: KitHost? = null
    private var confirming: TrackerHud<*>? = null
    private var captured: TrackerHud<*>? = null
    private var capturedButton = -1

    /**
     * Draws [hud] over the player's inventory too (once per key), with its tab strip and footer controls; it is still
     * added to the HUD with `SoulKitHud.add`. SoulKit hooks the inventory screen itself at startup.
     */
    public fun add(hud: TrackerHud<*>) {
        if (huds.none { it.key == hud.key }) huds.add(hud)
    }

    /** Hooks the inventory screen (once; later calls do nothing). SoulKit's entrypoint calls it; client thread. */
    internal fun register() {
        if (registered) return
        registered = true
        ScreenEvents.AFTER_INIT.register(
            ScreenEvents.AfterInit { _, screen, _, _ ->
                if (screen !is InventoryScreen) return@AfterInit

                clear()
                val host = KitHost(KitTree {}, screen)
                // A held Escape/Enter must not activate another layer when the first one closes.
                val activations = ActivationKeys()
                val claimedKeys = mutableSetOf<Int>()
                dialog = host

                VanillaGui.afterBackground(screen) { _, g, mx, my, _ -> draw(g, mx, my) }
                VanillaGui.afterExtract(screen) { s, g, mx, my, _ ->
                    if (host.tree.hasOverlay || host.tree.closingOverlays.isNotEmpty()) host.frame(g, s.width, s.height, mx, my)
                    if (!host.tree.hasOverlay) confirming = null
                }
                ScreenEvents.remove(screen).register(ScreenEvents.Remove { _ -> if (dialog === host) clear() })
                ScreenMouseEvents.allowMouseClick(screen).register(ScreenMouseEvents.AllowMouseClick { _, click ->
                    if (host.tree.hasOverlay) {
                        host.mouseClicked(click)
                        return@AllowMouseClick false
                    }
                    if (captured != null) return@AllowMouseClick false
                    val factor = SoulUi.factor()
                    val x = (click.x() / factor).toFloat()
                    val y = (click.y() / factor).toFloat()
                    val button = KitInput.button(click.button())
                    val mods = KitInput.mods(click.modifiers())
                    val owner = huds.lastOrNull { it.hasPopup && it.contains(x, y) }
                    for (hud in huds) if (hud !== owner) hud.dismissPopup()
                    val target = owner ?: huds.lastOrNull { it.contains(x, y) && it.spec.isVisible() }
                    for (hud in huds) if (hud !== target) hud.clearFocus()
                    if (target?.handlePress(x, y, button, mods) != true) return@AllowMouseClick true
                    captured = target
                    capturedButton = button
                    false
                })
                ScreenMouseEvents.allowMouseRelease(screen).register(ScreenMouseEvents.AllowMouseRelease { _, click ->
                    if (host.tree.hasOverlay) {
                        host.mouseReleased(click)
                        return@AllowMouseRelease false
                    }
                    val hud = captured ?: return@AllowMouseRelease true
                    val button = KitInput.button(click.button())
                    if (button == capturedButton) {
                        captured = null
                        val factor = SoulUi.factor()
                        hud.handleRelease((click.x() / factor).toFloat(), (click.y() / factor).toFloat(), button)
                    }
                    false
                })
                ScreenMouseEvents.allowMouseDrag(screen).register(ScreenMouseEvents.AllowMouseDrag { _, click, _, _ ->
                    if (host.tree.hasOverlay) {
                        host.mouseDragged(click)
                        return@AllowMouseDrag false
                    }
                    val hud = captured ?: return@AllowMouseDrag true
                    val factor = SoulUi.factor()
                    hud.handleDrag((click.x() / factor).toFloat(), (click.y() / factor).toFloat())
                    false
                })
                ScreenMouseEvents.allowMouseScroll(screen).register(ScreenMouseEvents.AllowMouseScroll { _, mx, my, dx, dy ->
                    if (host.tree.hasOverlay) {
                        host.mouseScrolled(mx, my, dx, dy, false)
                        return@AllowMouseScroll false
                    }
                    val factor = SoulUi.factor()
                    val x = (mx / factor).toFloat()
                    val y = (my / factor).toFloat()
                    huds.lastOrNull { it.contains(x, y) && it.spec.isVisible() }?.handleScroll(x, y, dx.toFloat(), dy.toFloat()) != true
                })
                ScreenKeyboardEvents.allowKeyPress(screen).register(ScreenKeyboardEvents.AllowKeyPress { _, event ->
                    val key = KitInput.key(event.key())
                    if (activations.repeated(key)) return@AllowKeyPress false
                    val taken = if (host.tree.hasOverlay) {
                        host.keyPressed(event)
                        true
                    } else {
                        val hud = huds.lastOrNull { it.hasPopup } ?: huds.lastOrNull { it.keyboardFocus }
                            ?: huds.lastOrNull { it.contains(mouseX, mouseY) && it.spec.isVisible() }
                        hud?.handleKey(key, KitInput.mods(event.modifiers())) == true
                    }
                    if (taken) claimedKeys.add(key) else activations.release(key)
                    !taken
                })
                ScreenKeyboardEvents.allowKeyRelease(screen).register(ScreenKeyboardEvents.AllowKeyRelease { _, event ->
                    val key = KitInput.key(event.key())
                    activations.release(key)
                    var taken = claimedKeys.remove(key) || host.tree.hasOverlay
                    if (host.keyReleased(event)) taken = true
                    for (hud in huds) if (hud.handleKeyRelease(key)) taken = true
                    !taken
                })
            },
        )
    }

    internal fun askReset(hud: TrackerHud<*>) {
        val tree = dialog?.tree ?: return
        if (!tree.hasOverlay && hud.spec.isVisible()) {
            hud.confirmReset(tree)
            if (tree.hasOverlay) confirming = hud
        }
    }

    private fun clear() {
        inventoryOpen = false
        mouseX = Float.NaN
        mouseY = Float.NaN
        dialog?.removed()
        dialog = null
        captured = null
        confirming = null
        for (hud in huds) hud.collapse()
    }

    private fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int) {
        if (Minecraft.getInstance().player == null) return
        inventoryOpen = true
        val factor = SoulUi.factor()
        mouseX = mx / factor
        mouseY = my / factor
        // A linked tracker can be measured by another panel before its own turn to draw.
        val always = !controlsOnHover()
        val now = System.nanoTime() / 1_000_000L
        for (hud in huds) hud.updateHover(always, hud.contains(mouseX, mouseY), hud === confirming || hud === captured, now)
        drawingOverlay = true
        g.pose().pushMatrix()
        g.pose().scale(factor, factor)
        try {
            HudLayouts.frame {
                for (hud in huds) {
                    try {
                        if (hud.isEnabled()) {
                            hud.extract(g)
                        } else {
                            hud.collapse()
                            if (hud === confirming) dialog?.tree?.closeTop()
                        }
                    } catch (t: Throwable) {
                        logger.error("Tracker '${hud.key}' threw while drawing over a screen", t)
                    }
                }
            }
        } finally {
            g.pose().popMatrix()
            drawingOverlay = false
        }
    }
}
