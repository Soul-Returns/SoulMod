package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants

/**
 * A key (or mouse button) plus the modifier keys held with it: the value of a [KeyCapture] button. Pure data; it
 * knows nothing of a keybinding system.
 *
 * - [key] is a [Keys] code (letters, digits, F-keys, arrows, Enter, Space ... ), a `Keys.PLATFORM_BASE - code` key
 *   (anything else the keyboard has, see [Keys.platformCode]), or a mouse button: a button is stored as
 *   `MOUSE_BASE - button` (`button(0)` is the left button), a range far below the platform keys, see [mouse].
 * - [modifiers] is a mask of [Keys.SHIFT], [Keys.CTRL], [Keys.ALT] and [Keys.SUPER], for mouse buttons too (the
 *   modifiers held at the press). A modifier key can itself be the [key] (a binding to Left Alt alone).
 *
 * Text form ([serialize], [parse]): the modifiers in the order `ctrl`, `alt`, `shift`, `super`, then the key, joined
 * by `+` and lower case: `ctrl+k`, `ctrl+shift+f5`, `mouse4`. A key SoulKit has no name for is `key<code>`
 * (a platform key) so it still round-trips.
 */
public data class KitKeyCombo(
    /** The key code, see the class comment. */
    public val key: Int,
    /** The held modifiers, a mask of [Keys.SHIFT], [Keys.CTRL], [Keys.ALT] and [Keys.SUPER]. */
    public val modifiers: Int = 0,
) {
    /** Whether this is a mouse button rather than a key. */
    public val isMouse: Boolean get() = key <= MOUSE_BASE

    /** The mouse button (0 left, 1 right, 2 middle, ...) of a mouse combo, else -1. */
    public val mouseButton: Int get() = if (isMouse) MOUSE_BASE - key else -1

    /** The display names of the modifiers then the key, one per key chip: `["Ctrl", "K"]`. */
    public fun parts(): List<String> {
        val out = ArrayList<String>(5)
        for (m in MODIFIERS) if (modifiers and m.bit != 0) out += m.display
        out += keyName(key)
        return out
    }

    /** All the [parts] joined for reading (`Ctrl + K`). */
    public fun label(): String = parts().joinToString(" + ")

    /** The short text form (`ctrl+k`), the inverse of [parse]. */
    public fun serialize(): String {
        val sb = StringBuilder()
        for (m in MODIFIERS) if (modifiers and m.bit != 0) sb.append(m.token).append('+')
        sb.append(keyToken(key))
        return sb.toString()
    }

    /** Key combos and their text form. */
    public companion object {
        /** Mouse button `b` is the key `MOUSE_BASE - b`. */
        public const val MOUSE_BASE: Int = -100_000

        private const val MOD_MASK: Int = Keys.SHIFT or Keys.CTRL or Keys.ALT or Keys.SUPER

        /** The combo of mouse [button] (0 left, 1 right, 2 middle, 3 and up the side buttons) with [modifiers] held. */
        public fun mouse(button: Int, modifiers: Int = 0): KitKeyCombo = KitKeyCombo(MOUSE_BASE - button.coerceAtLeast(0), modifiers and MOD_MASK)

        /** [key] with [modifiers] reduced to the four modifier bits. */
        public fun of(key: Int, modifiers: Int): KitKeyCombo = KitKeyCombo(key, modifiers and MOD_MASK)

        /** The combo [text] names (any letter case, spaces around `+` allowed), or null when it names none. */
        public fun parse(text: String): KitKeyCombo? {
            val tokens = text.trim().lowercase(java.util.Locale.ROOT).split('+').map { it.trim() }
            if (tokens.isEmpty() || tokens.any { it.isEmpty() }) return null
            var mods = 0
            for (i in 0 until tokens.size - 1) {
                val m = MODIFIERS.firstOrNull { it.token == tokens[i] } ?: return null
                if (mods and m.bit != 0) return null
                mods = mods or m.bit
            }
            val key = keyFromToken(tokens[tokens.size - 1]) ?: return null
            return KitKeyCombo(key, mods)
        }

        private class Mod(val bit: Int, val token: String, val display: String)

        private val MODIFIERS = listOf(
            Mod(Keys.CTRL, "ctrl", "Ctrl"), Mod(Keys.ALT, "alt", "Alt"), Mod(Keys.SHIFT, "shift", "Shift"), Mod(Keys.SUPER, "super", "Super"),
        )

        /** Names of the keys SoulKit knows without asking Minecraft; token (lower case) and display name. */
        private val NAMED: List<Triple<Int, String, String>> = listOf(
            Triple(Keys.ENTER, "enter", "Enter"), Triple(Keys.KP_ENTER, "kpenter", "Num Enter"), Triple(Keys.SPACE, "space", "Space"),
            Triple(Keys.TAB, "tab", "Tab"), Triple(Keys.ESCAPE, "esc", "Esc"), Triple(Keys.BACKSPACE, "backspace", "Backspace"),
            Triple(Keys.DELETE, "delete", "Delete"), Triple(Keys.INSERT, "insert", "Insert"), Triple(Keys.HOME, "home", "Home"),
            Triple(Keys.END, "end", "End"), Triple(Keys.PAGE_UP, "pageup", "Page Up"), Triple(Keys.PAGE_DOWN, "pagedown", "Page Down"),
            Triple(Keys.UP, "up", "Up"), Triple(Keys.DOWN, "down", "Down"), Triple(Keys.LEFT, "left", "Left"), Triple(Keys.RIGHT, "right", "Right"),
        )

        private val MOUSE_NAMES = listOf("Left click", "Right click", "Middle click")

        private fun keyName(key: Int): String {
            if (key <= MOUSE_BASE) {
                val b = MOUSE_BASE - key
                return if (b < MOUSE_NAMES.size) MOUSE_NAMES[b] else "Mouse ${b + 1}"
            }
            if (key >= Keys.A && key < Keys.A + 26) return ('A' + (key - Keys.A)).toString()
            if (key >= Keys.DIGIT_0 && key < Keys.DIGIT_0 + 10) return ('0' + (key - Keys.DIGIT_0)).toString()
            if (key >= Keys.F1 && key < Keys.F1 + 12) return "F" + (key - Keys.F1 + 1)
            for (n in NAMED) if (n.first == key) return n.third
            val code = Keys.platformCode(key)
            if (code >= 0) return PlatformKeys.displayName(code) ?: "Key $code"
            return "Key $key"
        }

        private fun keyToken(key: Int): String {
            if (key <= MOUSE_BASE) return "mouse" + (MOUSE_BASE - key + 1)
            if (key >= Keys.A && key < Keys.A + 26) return ('a' + (key - Keys.A)).toString()
            if (key >= Keys.DIGIT_0 && key < Keys.DIGIT_0 + 10) return ('0' + (key - Keys.DIGIT_0)).toString()
            if (key >= Keys.F1 && key < Keys.F1 + 12) return "f" + (key - Keys.F1 + 1)
            for (n in NAMED) if (n.first == key) return n.second
            val code = Keys.platformCode(key)
            return if (code >= 0) "key$code" else "code$key"
        }

        private fun keyFromToken(t: String): Int? {
            if (t.length == 1 && t[0] in 'a'..'z') return Keys.A + (t[0] - 'a')
            if (t.length == 1 && t[0] in '0'..'9') return Keys.DIGIT_0 + (t[0] - '0')
            if (t.length in 2..3 && t[0] == 'f') {
                val n = t.substring(1).toIntOrNull()
                if (n != null && n in 1..12 && t.substring(1) == n.toString()) return Keys.F1 + n - 1
            }
            for (n in NAMED) if (n.second == t) return n.first
            if (t.startsWith("mouse")) {
                val n = t.substring(5).toIntOrNull()
                if (n != null && n >= 1 && t.substring(5) == n.toString()) return MOUSE_BASE - (n - 1)
                return null
            }
            if (t.startsWith("key")) {
                val n = t.substring(3).toIntOrNull()
                if (n != null && n >= 0 && t.substring(3) == n.toString()) return Keys.PLATFORM_BASE - n
                return null
            }
            if (t.startsWith("code")) return t.substring(4).toIntOrNull()?.takeIf { it < 0 && t.substring(4) == it.toString() }
            return null
        }
    }
}

/**
 * What only Minecraft knows about a platform key: its display name and whether it is a modifier. Every call is guarded
 * so code that runs without Minecraft (unit tests) gets null instead of an error.
 */
internal object PlatformKeys {
    /** Minecraft's name of the key with [code] (`Left Shift`, `Caps Lock`), or null when it cannot say. */
    fun displayName(code: Int): String? =
        try {
            InputConstants.Type.KEYSYM.getOrCreate(code).displayName.string.takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            null
        }

    /** Whether [code] is one of the modifier keys themselves (pressed alone they bind nothing). */
    fun isModifier(code: Int): Boolean =
        code == InputConstants.KEY_LSHIFT || code == InputConstants.KEY_RSHIFT ||
            code == InputConstants.KEY_LCONTROL || code == InputConstants.KEY_RCONTROL ||
            code == InputConstants.KEY_LALT || code == InputConstants.KEY_RALT ||
            code == InputConstants.KEY_LSUPER || code == InputConstants.KEY_RSUPER
}
