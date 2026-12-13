package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants

/**
 * Minecraft's input codes as SoulKit's ([Keys]) and back. Minecraft 26.2 reports GLFW's codes (left button 0, right 1,
 * middle 2); from 26.3 it reports SDL's (left button 1, middle 2, right 3, scancodes for keys, SDL modifier masks). A
 * [KitTree] and its nodes only ever see SoulKit's codes, so every host feeding a tree from Minecraft's events translates
 * here; a mod storing bindings in Minecraft's codes converts a [KitKeyCombo] back with [minecraftKey] and
 * [minecraftButton].
 */
public object KitInput {
    /** Minecraft's mouse button as [Keys.MOUSE_LEFT], [Keys.MOUSE_RIGHT], [Keys.MOUSE_MIDDLE] or a side button (3..7). */
    public fun button(mc: Int): Int {
        for (i in BUTTONS.indices) if (BUTTONS[i] == mc) return i
        return mc
    }

    /** SoulKit's mouse [button] (0 left, 1 right, 2 middle, 3.. side buttons) as Minecraft's, the inverse of [button]. */
    public fun minecraftButton(button: Int): Int = if (button in BUTTONS.indices) BUTTONS[button] else button

    /** Minecraft's modifier bits as [Keys]' ([Keys.SHIFT], [Keys.CTRL], [Keys.ALT], [Keys.SUPER]). */
    public fun mods(mc: Int): Int {
        var mods = 0
        if (mc and InputConstants.MOD_SHIFT != 0) mods = mods or Keys.SHIFT
        if (mc and InputConstants.MOD_CONTROL != 0) mods = mods or Keys.CTRL
        if (mc and InputConstants.MOD_ALT != 0) mods = mods or Keys.ALT
        if (mc and InputConstants.MOD_SUPER != 0) mods = mods or Keys.SUPER
        return mods
    }

    /** SoulKit's [key] code as Minecraft's, the inverse of [key] (a mouse combo's key has none: -1). */
    public fun minecraftKey(key: Int): Int {
        if (key <= KitKeyCombo.MOUSE_BASE) return -1
        val platform = Keys.platformCode(key)
        if (platform >= 0) return platform
        for (i in NAMED_KIT.indices) if (NAMED_KIT[i] == key) return NAMED_MC[i]
        if (key >= Keys.A && key < Keys.A + 26) return InputConstants.KEY_A + (key - Keys.A)
        if (key >= Keys.DIGIT_0 && key < Keys.DIGIT_0 + 10) return DIGITS[key - Keys.DIGIT_0]
        if (key >= Keys.F1 && key < Keys.F1 + 12) return FUNCTION[key - Keys.F1]
        return -1
    }

    /** Minecraft's key code as [Keys]' code; keys without one become [Keys.PLATFORM_BASE] minus Minecraft's code. */
    public fun key(mc: Int): Int {
        for (i in NAMED_MC.indices) if (NAMED_MC[i] == mc) return NAMED_KIT[i]
        // Letters are contiguous in both code sets; digits and function keys are looked up.
        if (mc >= InputConstants.KEY_A && mc <= InputConstants.KEY_Z) return Keys.A + (mc - InputConstants.KEY_A)
        for (i in DIGITS.indices) if (DIGITS[i] == mc) return Keys.DIGIT_0 + i
        for (i in FUNCTION.indices) if (FUNCTION[i] == mc) return Keys.F1 + i
        return Keys.PLATFORM_BASE - mc
    }

    // The named keys, pairwise: SoulKit's code and Minecraft's.
    private val NAMED_KIT = intArrayOf(
        Keys.TAB, Keys.ENTER, Keys.KP_ENTER, Keys.SPACE, Keys.ESCAPE, Keys.RIGHT, Keys.LEFT, Keys.DOWN, Keys.UP,
        Keys.PAGE_UP, Keys.PAGE_DOWN, Keys.HOME, Keys.END, Keys.BACKSPACE, Keys.DELETE, Keys.INSERT,
    )
    private val NAMED_MC = intArrayOf(
        InputConstants.KEY_TAB, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE,
        InputConstants.KEY_ESCAPE, InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT, InputConstants.KEY_DOWN,
        InputConstants.KEY_UP, InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN, InputConstants.KEY_HOME,
        InputConstants.KEY_END, InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE, InputConstants.KEY_INSERT,
    )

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
