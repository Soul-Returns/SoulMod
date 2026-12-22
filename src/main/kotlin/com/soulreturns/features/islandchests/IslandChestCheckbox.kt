package com.soulreturns.features.islandchests

import com.soulreturns.features.inventorybuttons.InventoryButtons
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitHost
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceBox
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.state
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen

internal class IslandChestCheckbox(private val screen: ContainerScreen, initial: Boolean) {
    private val control = ChestExclusionControl(initial) { IslandChests.setExcluded(screen.menu, it) }
    private val host = KitHost(control.tree, screen)
    private var captured = -1

    init {
        // A press above the inventory would otherwise drop the carried stack, even on a right click.
        ScreenMouseEvents.allowMouseClick(screen).register { _, click ->
            if (captured != -1) return@register false
            if (IslandChests.excluded(screen.menu) == null) return@register true
            val scale = host.factor()
            if (!control.panel.contains((click.x() / scale).toFloat(), (click.y() / scale).toFloat())) {
                control.tree.setFocus(null, false)
                return@register true
            }
            captured = click.button()
            host.mouseClicked(click)
            false
        }
        ScreenMouseEvents.allowMouseDrag(screen).register { _, _, _, _ -> captured == -1 }
        ScreenMouseEvents.allowMouseRelease(screen).register { _, click ->
            if (click.button() != captured) return@register true
            captured = -1
            host.mouseReleased(click)
            false
        }
        ScreenKeyboardEvents.allowKeyPress(screen).register { _, event ->
            if (screen.focused != null || IslandChests.excluded(screen.menu) == null) return@register true
            val key = KitInput.key(event.key())
            if (key == Keys.TAB && control.tree.focused != null) {
                control.tree.setFocus(null, false)
                return@register true
            }
            if (key != Keys.TAB && control.tree.focused == null) return@register true
            !host.keyPressed(event)
        }
        ScreenKeyboardEvents.allowKeyRelease(screen).register { _, event -> !host.keyReleased(event) }
    }

    fun draw(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, excluded: Boolean) {
        control.checked.value = excluded
        host.maxFactor = control.fit(screen.leftPos, screen.topPos, screen.imageWidth, screen.imageHeight,
            SoulUi.factor(), InventoryButtons.drawnBoxes(screen))
        host.frame(g, control.right, control.bottom, mouseX, mouseY)
    }
}

internal class ChestExclusionControl(initial: Boolean, change: (Boolean) -> Unit) {
    val checked = state(initial)
    lateinit var panel: SurfaceBox
        private set
    val tree = KitTree {
        stack(Align.END, Align.END) {
            panel = surface(SurfaceStyle.POPUP) {
                checkbox(checked, "Exclude from island search", change)
            }.padHV(10, 4)
        }
    }
    var right = 0
        private set
    var bottom = 0
        private set

    fun fit(left: Int, top: Int, width: Int, height: Int, scale: Float, buttons: List<IntArray>): Float {
        if (tree.root == null) tree.update(left + width, top + height)
        right = left + width
        bottom = top - 3
        val factor = minOf(scale, width.toFloat() / panel.w)
        val x = right - panel.w * factor
        val y = bottom - panel.h * factor
        if (y >= 1 && buttons.none { it[0] < right && it[0] + it[2] > x && it[1] < bottom && it[1] + it[3] > y }) return factor

        // At high GUI scales a double chest may leave only 9 px above it. Use the empty end of the inventory label row.
        right -= 7
        bottom = top + height - 84
        return minOf(factor, 12f / panel.h, 104f / panel.w)
    }
}
