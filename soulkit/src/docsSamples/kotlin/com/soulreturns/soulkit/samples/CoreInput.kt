package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node

// region stepper
/** A focusable value: Up/Down change it, Ctrl+C copies it. Arrows it does not take move focus as usual. */
class Stepper(private var value: Int, private val onChange: (Int) -> Unit) : Node() {
    // Hoverable, pressable and focusable come from having a click action.
    init {
        onClick = { set(value + 1) }
    }

    private fun set(v: Int) {
        value = v
        drawVersion++ // what it draws changed without a rebuild
        onChange(v)
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.UP) set(value + 1)
        else if (key == Keys.DOWN) set(value - 1)
        else if (key == Keys.A + ('C' - 'A') && modifiers and Keys.CTRL != 0) KitClipboard.write(value.toString())
        else return false
        return true
    }

    override fun narration(): String = named(label, "stepper") + ", $value"

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(40, 20)

    override fun drawSelf(d: KitDraw) {
        val hover = state.hover.value(d.now)
        d.panel(x, y, x + w, y + h, radius, Lerp.color(d.theme.surfaceControl, d.theme.surfaceControlHover, hover))
        d.text(value.toString(), contentX + 6f, contentY + 2f, Tokens.Type.LABEL, d.theme.textPrimary)
    }
}
// endregion

// region capture
/** While listening it takes every key first, Esc and Tab included: the next key pressed becomes the binding. */
class BindButton(private val onBound: (Int) -> Unit) : Node() {
    private var listening = false

    init {
        onClick = { listening = true; drawVersion++ }
    }

    override val capturesKeys: Boolean get() = listening

    override fun key(key: Int, modifiers: Int): Boolean {
        if (!listening) return false
        listening = false
        drawVersion++
        // Keys without a SoulKit code arrive below Keys.PLATFORM_BASE; platformCode gives Minecraft's own code back.
        onBound(if (key <= Keys.PLATFORM_BASE) Keys.platformCode(key) else key)
        return true
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(90, 20)

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + h, radius, d.theme.surfaceControl, d.theme.borderControl)
        d.text(if (listening) "Press a key" else "Bind", contentX + 6f, contentY + 2f, Tokens.Type.LABEL, d.theme.textPrimary)
    }
}
// endregion

// region text
/** A node that takes typed text: KitScreen asks Minecraft for text input while it is focused (needed on SDL). */
class Initials : Node() {
    private val typed = StringBuilder()

    init {
        onClick = {}
    }

    override val takesText: Boolean get() = true

    override fun char(codepoint: Int): Boolean {
        if (typed.length >= 3 || !Character.isLetter(codepoint)) return false
        typed.appendCodePoint(Character.toUpperCase(codepoint))
        drawVersion++
        return true
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key != Keys.BACKSPACE || typed.isEmpty()) return false
        typed.setLength(typed.length - 1)
        drawVersion++
        return true
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(60, 20)

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + h, radius, d.theme.surfaceField, d.theme.borderControl)
        d.text(typed.toString(), contentX + 6f, contentY + 2f, Tokens.Type.LABEL, d.theme.textPrimary)
    }
}
// endregion
