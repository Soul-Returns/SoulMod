package com.soulreturns.features.qol

import com.soulreturns.config.cfg
import com.soulreturns.features.dashboard.DashboardScreen
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.vanilla.KitButtonWidget
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.Screens
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.network.chat.Component

/**
 * "Soul GUI" (Move GUI) and "Soul" (the dashboard) in the pause menu's bottom left corner, each with
 * the pause menu as parent so closing returns to it. Vanilla-sized buttons, side by side; stacked
 * when that would touch another widget, and left out when even that would (a tiny window).
 */
object PauseMenuButtons {
    private const val MARGIN = 4
    private const val GAP = 4
    private const val PAD_X = 16
    private const val MIN_W = 44

    fun register() {
        ScreenEvents.AFTER_INIT.register(
            ScreenEvents.AfterInit { client, screen, _, height ->
                if (screen !is PauseScreen || !screen.showsPauseMenu() || !cfg.general.pauseMenuButtons) return@AfterInit
                val font = Screens.getFont(screen)
                val gui = button(Component.literal("Soul GUI"), font.width("Soul GUI")) { HudEditor.open(screen) }
                val soul = button(Component.literal("Soul"), font.width("Soul")) { client.setScreenAndShow(DashboardScreen.screen(screen)) }
                val widgets = Screens.getWidgets(screen)
                val bottom = height - MARGIN - Button.DEFAULT_HEIGHT
                val placed =
                    place(widgets, gui to (MARGIN to bottom), soul to (MARGIN + gui.width + GAP to bottom)) ||
                        place(widgets, gui to (MARGIN to bottom - GAP - Button.DEFAULT_HEIGHT), soul to (MARGIN to bottom))
                if (placed) {
                    widgets.add(gui)
                    widgets.add(soul)
                }
            },
        )
    }

    private fun button(label: Component, textWidth: Int, onPress: () -> Unit): Button =
        KitButtonWidget(0, 0, maxOf(MIN_W, textWidth + PAD_X), Button.DEFAULT_HEIGHT, label, onClick = onPress)

    /** Moves the buttons to their spots when none of them touches an existing widget. */
    private fun place(widgets: List<AbstractWidget>, vararg spots: Pair<Button, Pair<Int, Int>>): Boolean {
        for ((button, at) in spots) {
            val (x, y) = at
            if (y < 0) return false
            for (other in widgets) {
                if (!other.visible) continue
                val clear =
                    x + button.width + GAP <= other.x || other.x + other.width + GAP <= x ||
                        y + button.height + GAP <= other.y || other.y + other.height + GAP <= y
                if (!clear) return false
            }
        }
        for ((button, at) in spots) button.setPosition(at.first, at.second)
        return true
    }
}
