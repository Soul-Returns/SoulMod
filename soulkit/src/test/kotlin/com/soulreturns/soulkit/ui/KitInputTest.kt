package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Minecraft's input codes differ by version (GLFW on 26.2, SDL from 26.3: the left button is 1 there, the right 3);
 * the tree must get the same SoulKit codes from every version. Runs against each version's own constants.
 */
class KitInputTest {
    @Test
    fun buttons() {
        assertEquals(Keys.MOUSE_LEFT, KitInput.button(InputConstants.MOUSE_BUTTON_LEFT))
        assertEquals(Keys.MOUSE_RIGHT, KitInput.button(InputConstants.MOUSE_BUTTON_RIGHT))
        assertEquals(Keys.MOUSE_MIDDLE, KitInput.button(InputConstants.MOUSE_BUTTON_MIDDLE))
        assertEquals(3, KitInput.button(InputConstants.MOUSE_BUTTON_4))
        assertEquals(7, KitInput.button(InputConstants.MOUSE_BUTTON_8))
    }

    @Test
    fun modifiers() {
        assertEquals(0, KitInput.mods(0))
        assertEquals(Keys.SHIFT or Keys.CTRL, KitInput.mods(InputConstants.MOD_SHIFT or InputConstants.MOD_CONTROL))
        assertEquals(Keys.ALT or Keys.SUPER, KitInput.mods(InputConstants.MOD_ALT or InputConstants.MOD_SUPER))
    }

    @Test
    fun keys() {
        assertEquals(Keys.TAB, KitInput.key(InputConstants.KEY_TAB))
        assertEquals(Keys.ENTER, KitInput.key(InputConstants.KEY_RETURN))
        assertEquals(Keys.ESCAPE, KitInput.key(InputConstants.KEY_ESCAPE))
        assertEquals(Keys.LEFT, KitInput.key(InputConstants.KEY_LEFT))
        assertEquals(Keys.BACKSPACE, KitInput.key(InputConstants.KEY_BACKSPACE))
        assertEquals(Keys.A, KitInput.key(InputConstants.KEY_A))
        assertEquals(Keys.A + 25, KitInput.key(InputConstants.KEY_Z))
        assertEquals(Keys.DIGIT_0, KitInput.key(InputConstants.KEY_0))
        assertEquals(Keys.DIGIT_0 + 9, KitInput.key(InputConstants.KEY_9))
        assertEquals(Keys.F1 + 9, KitInput.key(InputConstants.KEY_F10))
        assertEquals(InputConstants.KEY_LSHIFT, Keys.platformCode(KitInput.key(InputConstants.KEY_LSHIFT)))
    }
}
