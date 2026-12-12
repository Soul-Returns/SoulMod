package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants

/**
 * Minecraft's input codes as SoulKit's ([Keys]). Minecraft 26.2 reports GLFW's codes (left button 0, right 1, middle 2);
 * from 26.3 it reports SDL's (left button 1, middle 2, right 3, scancodes for keys, SDL modifier masks). A [KitTree] and
 * its nodes only ever see SoulKit's codes, so every host feeding a tree from Minecraft's events translates here.
 */
internal object KitInput {
    /** Minecraft's mouse button as [Keys.MOUSE_LEFT], [Keys.MOUSE_RIGHT], [Keys.MOUSE_MIDDLE] or a side button (3..7). */
    fun button(mc: Int): Int {
        for (i in BUTTONS.indices) if (BUTTONS[i] == mc) return i
        return mc
    }

    /** Minecraft's modifier bits as [Keys]' ([Keys.SHIFT], [Keys.CTRL], [Keys.ALT], [Keys.SUPER]). */
    fun mods(mc: Int): Int {
        var mods = 0
        if (mc and InputConstants.MOD_SHIFT != 0) mods = mods or Keys.SHIFT
        if (mc and InputConstants.MOD_CONTROL != 0) mods = mods or Keys.CTRL
        if (mc and InputConstants.MOD_ALT != 0) mods = mods or Keys.ALT
        if (mc and InputConstants.MOD_SUPER != 0) mods = mods or Keys.SUPER
        return mods
    }

    /** Minecraft's key code as [Keys]' code; keys without one become [Keys.PLATFORM_BASE] minus Minecraft's code. */
    fun key(mc: Int): Int {
        if (mc == InputConstants.KEY_TAB) return Keys.TAB
        if (mc == InputConstants.KEY_RETURN) return Keys.ENTER
        if (mc == InputConstants.KEY_NUMPADENTER) return Keys.KP_ENTER
        if (mc == InputConstants.KEY_SPACE) return Keys.SPACE
        if (mc == InputConstants.KEY_ESCAPE) return Keys.ESCAPE
        if (mc == InputConstants.KEY_RIGHT) return Keys.RIGHT
        if (mc == InputConstants.KEY_LEFT) return Keys.LEFT
        if (mc == InputConstants.KEY_DOWN) return Keys.DOWN
        if (mc == InputConstants.KEY_UP) return Keys.UP
        if (mc == InputConstants.KEY_PAGEUP) return Keys.PAGE_UP
        if (mc == InputConstants.KEY_PAGEDOWN) return Keys.PAGE_DOWN
        if (mc == InputConstants.KEY_HOME) return Keys.HOME
        if (mc == InputConstants.KEY_END) return Keys.END
        if (mc == InputConstants.KEY_BACKSPACE) return Keys.BACKSPACE
        if (mc == InputConstants.KEY_DELETE) return Keys.DELETE
        if (mc == InputConstants.KEY_INSERT) return Keys.INSERT
        // Letters are contiguous in both code sets; digits and function keys are looked up.
        if (mc >= InputConstants.KEY_A && mc <= InputConstants.KEY_Z) return Keys.A + (mc - InputConstants.KEY_A)
        for (i in DIGITS.indices) if (DIGITS[i] == mc) return Keys.DIGIT_0 + i
        for (i in FUNCTION.indices) if (FUNCTION[i] == mc) return Keys.F1 + i
        return Keys.PLATFORM_BASE - mc
    }

    // Index = SoulKit's button.
    private val BUTTONS = intArrayOf(
        InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.MOUSE_BUTTON_MIDDLE,
        InputConstants.MOUSE_BUTTON_4, InputConstants.MOUSE_BUTTON_5, InputConstants.MOUSE_BUTTON_6, InputConstants.MOUSE_BUTTON_7,
        InputConstants.MOUSE_BUTTON_8,
    )
    private val DIGITS = intArrayOf(
        InputConstants.KEY_0, InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4,
        InputConstants.KEY_5, InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9,
    )
    private val FUNCTION = intArrayOf(
        InputConstants.KEY_F1, InputConstants.KEY_F2, InputConstants.KEY_F3, InputConstants.KEY_F4, InputConstants.KEY_F5,
        InputConstants.KEY_F6, InputConstants.KEY_F7, InputConstants.KEY_F8, InputConstants.KEY_F9, InputConstants.KEY_F10,
        InputConstants.KEY_F11, InputConstants.KEY_F12,
    )
}
