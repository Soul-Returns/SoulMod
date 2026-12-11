package com.soulreturns.features.chat

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.cfg
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.toLegacyText
import net.minecraft.client.Minecraft
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.util.Util

/**
 * Right-click copy on chat lines (`general.chatCopy`), in the Soul chat ([ChatHud]) and Minecraft's ([VanillaChatExtras]):
 * a right click copies the line's whole message as plain text, Ctrl only the line as displayed, Shift the message
 * with its `§` color codes. The copied lines flash and name what was copied (the mock's "Copied" on the line, in place
 * of a chat message that would itself land in the history).
 *
 * `ChatCopyMixin` calls [click] first thing in `ChatScreen.mouseClicked`, ahead of other mods' right-click copy
 * hooks, and a click on a line ends there.
 */
object ChatCopy {
    private const val FLASH_MS = 900L

    private var flashLine: GuiMessage.Line? = null
    private var flashMessage: GuiMessage? = null
    private var flashAt = 0L

    /** What the last copy took, drawn on its line while it flashes. */
    var label = ""
        private set

    /** A click in the open chat at GUI ([MouseButtonEvent.x], [MouseButtonEvent.y]); true = it copied a line. */
    fun click(event: MouseButtonEvent): Boolean {
        if (!cfg.general.chatCopy || event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return false
        val line = (if (SoulChat.enabled()) ChatHud.lineAt(event.x(), event.y()) else VanillaChatExtras.lineAt(event.x(), event.y())) ?: return false
        val message = line.parent()
        val text: String
        if (event.hasControlDown()) {
            val sb = StringBuilder()
            line.content().accept { _, _, cp -> sb.appendCodePoint(cp); true }
            text = MessageDetector.stripColorCodes(sb.toString())
            label = "Copied line"
            flashMessage = null
        } else {
            if (event.hasShiftDown()) {
                text = message.content().toLegacyText()
                label = "Copied with colors"
            } else {
                text = MessageDetector.stripColorCodes(message.content().string)
                label = "Copied"
            }
            flashMessage = message
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(text)
        flashLine = line
        flashAt = Util.getMillis()
        return true
    }

    /** How far the flash has run (0 at the click, 1 at its end), or -1 with none running. */
    fun progress(): Float {
        if (flashLine == null) return -1f
        val t = (Util.getMillis() - flashAt).toFloat() / FLASH_MS
        if (t < 1f) return t
        flashLine = null
        flashMessage = null
        return -1f
    }

    /** Whether [line] flashes: the copied line, and with a whole message copied every line of it. */
    fun flashes(line: GuiMessage.Line): Boolean = line === flashLine || (flashMessage != null && line.parent() === flashMessage)

    /** The line the label goes on: the one clicked. */
    fun labelled(line: GuiMessage.Line): Boolean = line === flashLine

    /** The flash's background alpha factor at [t] (the mock's 0.9 s fade from 35 %). */
    fun backgroundAlpha(t: Float): Float = 0.35f * (1f - t)

    /** The label's alpha factor at [t]: full for 70 % of the flash, then out. */
    fun labelAlpha(t: Float): Float = if (t < 0.7f) 1f else (1f - t) / 0.3f
}
