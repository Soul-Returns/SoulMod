package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.toastStack
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** The examples besides the dashboard: settings, HUD parts, friends list, a form in a modal, pixel art. */
internal val MORE_EXAMPLES: List<Example> = listOf(
    Example("settings", "Settings", "Search, sections, sliders, colors, keys", "sliders", Tokens.Tint.BLUE) { back -> SettingsExample(back) },
    Example("friends", "Friends", "Search, tabs, 60 faces, a menu per row", "users", Tokens.Tint.GREEN) { back -> FriendsExample(back) },
    Example("form", "Form in a dialog", "Validation, Enter saves, and a prompt", "page", Tokens.Tint.AMBER) { back -> FormExample(back) },
    Example("pixel", "Pixel art", "Sprites and Minecraft's font at a whole-pixel scale", "camera", Tokens.Tint.CYAN) { back -> PixelExample(back) },
    // Opening it toggles the HUD parts and closes the screen so the world shows.
    Example("hud-parts", "HUD parts", "On the HUD; /soulkit hud-off removes it", "monitor", Tokens.Tint.VIOLET) { _ ->
        HudExample.toggle()
        HudExample.Closer()
    },
    Example("hud-off", "HUD parts off", "Removes the HUD example's panel and toast", "eyeoff", Tokens.Tint.PINK) { _ ->
        HudExample.remove()
        HudExample.Closer()
    },
)

/**
 * A full-size example screen: closes to [back] when given (the gallery it was opened from), else to the game, and
 * shows its own [toasts] in the top right corner over the content.
 */
internal abstract class ExampleScreen(private val back: Screen?, title: String) : KitScreen(Component.literal(title)) {
    /** The example's toasts. */
    val toasts: KitToasts = KitToasts(maxVisible = 3)
    private val frameLog = FrameLog { title }

    override fun tick() = frameLog.tick(this)

    /**
     * The example's window centered over the screen and the toast stack over it: [window] gets the size to take, at
     * most [maxW] x [maxH] and never more than the screen leaves (UI scale 2 on 1080p: about 830 x 456).
     */
    protected fun KitBuilder.frame(maxW: Int, maxH: Int, window: KitBuilder.(w: Int, h: Int) -> Unit) {
        val w = minOf(maxW, tree.width - 2 * MARGIN)
        val h = minOf(maxH, tree.height - 2 * MARGIN)
        stack {
            center { window(w, h) }
            toastStack(toasts)
        }
    }

    override fun onClose() {
        if (back != null) Minecraft.getInstance().setScreenAndShow(back) else super.onClose()
    }

    private companion object {
        const val MARGIN = 12
    }
}
