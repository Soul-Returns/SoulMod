package com.soulreturns.soulkit.hud.editor

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/**
 * The HUD editor: every [com.soulreturns.soulkit.hud.MovableHud] of every mod, drawn 1:1 over the running game, to
 * drag, scale, attach and style. Opening it from a mod's own screen passes that screen as `parent`, so Done and Esc
 * return there.
 */
public object HudEditor {
    init {
        com.soulreturns.soulkit.hud.SoulKitHud.editorOpen = { isOpen }
    }

    /** Opens the editor; closing it returns to [parent] (null: back to the game). */
    @JvmStatic
    public fun open(parent: Screen?) {
        val mc = Minecraft.getInstance()
        mc.execute { mc.setScreenAndShow(HudEditorScreen(parent)) }
    }

    /** The editor as a screen to open yourself (a keybind preset that returns to the screen it was pressed in). */
    @JvmStatic
    public fun screen(parent: Screen?): Screen = HudEditorScreen(parent)

    /** Whether the editor is the current screen: the HUD layer skips movable HUDs then (the editor draws its own). */
    @JvmStatic
    public val isOpen: Boolean get() = Minecraft.getInstance().gui.screen() is HudEditorScreen

    // Session state: kept while the game runs, never saved.
    internal var showAll = true
    internal var snap = true
    internal var styleOpen = false
    internal var advancedOpen = false
    internal var lastTab: EditorTab? = null
}

/** One editor tab: a mod's group of HUDs. */
internal data class EditorTab(val modId: String, val groupId: String)
