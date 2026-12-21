package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.AUTO
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.segmented

private val MODES = listOf("Playing", "Typing")
private val CHANNELS = listOf("All", "Guild", "Party", "Messages")
private val GEAR = KitIcons["gear"]
private val SAMPLE_STYLE = Tokens.Type.SMALL
private const val WHITE = -1
private const val STAMP_WIDTH = 36
private const val ROW_HEIGHT = 13
private const val CRYSTAL_LINE = 1
private val SAMPLE = listOf(
    listOf(Run("You sold ", 0xFF55FF55.toInt()), Run("Enchanted Mithril "), Run("for 312,640 coins!", 0xFFFFAA00.toInt())),
    listOf(Run("CRYSTAL FOUND", 0xFFFFE385.toInt())),
    listOf(Run("Party > ", 0xFF7396FF.toInt()), Run("[MVP+] Kaeso", 0xFF55FFFF.toInt()), Run(": GG, warping out")),
    listOf(Run("From ", 0xFFFF75FF.toInt()), Run("[MVP+] Lumi", 0xFF55FFFF.toInt()), Run(": need a mage?")),
)

internal fun KitBuilder.chatWindowPreview(typing: Boolean, lines: Int, onTyping: (Boolean) -> Unit) {
    val general = cfg.general
    val soul = general.soulChat
    val stamps = SoulChat.stampsShown(typing)
    val tabs = typing && general.chatTabs
    val center = soul && general.chatCenter
    val chatWidth = if (soul) general.chatWidth.coerceIn(ChatHud.MIN_WIDTH, ChatHud.MAX_WIDTH) else 320
    val first = SAMPLE.size - lines.coerceIn(0, SAMPLE.size)

    box(radius = Tokens.Radius.TILE, fill = 0x246079DA, ring = 0x14FFFFFF, horizontal = false, gap = 6) {
        row(gap = 8) {
            row(gap = 6, align = Align.CENTER) {
                caption("Preview")
                text("Up to $lines ${if (lines == 1) "line" else "lines"}", Tokens.Type.DETAIL)
            }
            spacer()
            segmented(MODES, if (typing) 1 else 0, label = "Preview chat") { onTyping(it == 1) }
        }.fixedHeight(28)
        custom(AUTO, 96, Redraw.ON_CHANGE) { d, n ->
            val width = minOf(n.w, chatWidth + if (stamps) STAMP_WIDTH else 0)
            if (width <= 0) return@custom
            val x = n.x
            val right = x + width
            val bottom = n.y + n.h
            val messagesBottom = bottom - if (typing) 17 else 0
            val messagesTop = messagesBottom - 10 - (SAMPLE.size - first) * ROW_HEIGHT
            val radius = if (soul) 8f else 0f
            if (tabs) d.sampleTabs(x, messagesTop - 17, right)
            d.panel(x, messagesTop, right, messagesBottom, radius, if (soul) 0xCD0E1016.toInt() else 0x88000000.toInt())
            for (i in first until SAMPLE.size) {
                val y = (messagesTop + 5 + (i - first) * ROW_HEIGHT).toFloat()
                val textRight = (right - 8).toFloat()
                var textX = x + 8f
                if (stamps) {
                    d.sampleText("18:4$i", textX, y, minOf(textRight, textX + STAMP_WIDTH - 8), 0xFFA6A8B2.toInt())
                    textX += STAMP_WIDTH
                }
                val message = SAMPLE[i]
                if (center && i == CRYSTAL_LINE) {
                    textX += ((textRight - textX - d.textWidth(message.single().text, SAMPLE_STYLE)) / 2f).coerceAtLeast(0f)
                }
                for (run in message) {
                    textX += d.sampleText(run.text, textX, y, textRight, run.color ?: WHITE)
                    if (textX >= textRight) break
                }
            }
            if (typing) {
                val inputTop = bottom - 15
                d.panel(x, inputTop, right, bottom, if (soul) 6f else 0f, 0x66000000)
                d.sampleText("Message (/ for commands)", x + 8f, inputTop + 1f, right - 8f, d.theme.textDim)
            }
        }
    }.padHV(12, 8)
}

private fun KitDraw.sampleTabs(x: Int, y: Int, right: Int) {
    val gearX = right - 16f
    if (gearX < x + 6f) return
    icon(GEAR, gearX, y + 2.5f, 10f, theme.textDim)
    val labelsRight = gearX - 10f
    var tabX = x + 6f
    for ((i, channel) in CHANNELS.withIndex()) {
        if (tabX >= labelsRight) break
        tabX += sampleText(channel, tabX, y + 1f, labelsRight, if (i == 0) theme.accentLight else theme.textDim) + 10f
    }
}

private fun KitDraw.sampleText(text: String, x: Float, y: Float, right: Float, color: Int): Float {
    if (x >= right) return 0f
    val width = textWidth(text, SAMPLE_STYLE)
    if (x + width <= right) {
        text(text, x, y, SAMPLE_STYLE, color)
        return width
    }
    for (end in text.lastIndex downTo 0) {
        val clipped = text.substring(0, end).trimEnd() + '…'
        if (x + textWidth(clipped, SAMPLE_STYLE) <= right) {
            text(clipped, x, y, SAMPLE_STYLE, color)
            break
        }
    }
    return right - x
}
