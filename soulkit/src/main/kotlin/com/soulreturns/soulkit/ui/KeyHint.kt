package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens

/**
 * A key combination as joined keycaps: `keyHint("Ctrl", "K")` draws `Ctrl + K`, with [joiner] between the caps (null:
 * the caps side by side) and an optional [action] after them in detail text (`Esc close`). The narrator reads
 * "Ctrl+K, close".
 */
public fun KitBuilder.keyHint(vararg keys: String, joiner: String? = "+", action: String? = null): Flex {
    val spoken = keys.joinToString(joiner ?: " ")
    return row(gap = if (joiner == null) 3 else 4) {
        for (i in keys.indices) {
            if (i > 0 && joiner != null) text(joiner, Tokens.Type.SMALL)
            kbd(keys[i])
        }
        if (action != null) {
            gap(w = 2)
            text(action, Tokens.Type.DETAIL)
        }
    }.label(if (action == null) spoken else "$spoken, $action")
}
