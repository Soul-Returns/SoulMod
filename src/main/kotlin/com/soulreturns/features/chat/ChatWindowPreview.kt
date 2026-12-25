package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.SoulPanel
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
private val GEAR = KitIcons["gear"]
private val SAMPLE_STYLE = Tokens.Type.SMALL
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
    val tabs = general.chatTabs
    val center = soul && general.chatCenter
    val chatWidth = if (soul) general.chatWidth.coerceIn(ChatHud.MIN_WIDTH, ChatHud.MAX_WIDTH) else 320
    val first = SAMPLE.size - lines.coerceIn(0, SAMPLE.size)

    box(radius = Tokens.Radius.TILE, fill = Tokens.Surface.FIELD, ring = Tokens.Border.TILE, horizontal = false, gap = 6) {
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
            if (soul) {
                val radius = if (typing) Tokens.Radius.ICON_BOX else Tokens.Radius.CONTROL
                SoulPanel.draw(d.g, x, messagesTop, right, messagesBottom, radius, d.color(d.theme.surfaceWindow),
                    d.color(Tokens.Border.WINDOW), scissor = d.scissor, corners = if (typing) SoulPanel.BOTTOM else SoulPanel.ALL)
            } else {
                d.panel(x, messagesTop, right, messagesBottom, 0f, d.theme.surfaceScrim)
            }
            if (typing) d.sampleTabs(x, messagesTop, right, tabs, soul)
            for (i in first until SAMPLE.size) {
                val y = (messagesTop + 5 + (i - first) * ROW_HEIGHT).toFloat()
                val textRight = (right - 8).toFloat()
                var textX = x + 8f
                if (stamps) {
                    d.sampleText("18:4$i", textX, y, minOf(textRight, textX + STAMP_WIDTH - 8), d.theme.textDim)
                    textX += STAMP_WIDTH
                }
                val message = SAMPLE[i]
                if (center && i == CRYSTAL_LINE) {
                    textX += ((textRight - textX - d.textWidth(message.single().text, SAMPLE_STYLE)) / 2f).coerceAtLeast(0f)
                }
                for (run in message) {
                    textX += d.sampleText(run.text, textX, y, textRight, run.color ?: d.theme.textStrong)
                    if (textX >= textRight) break
                }
            }
            if (typing) {
                val inputTop = bottom - 15
                if (soul) {
                    d.panel(x, inputTop, right, bottom, SoulPanel.MEDIUM,
                        SoulPanel.over(d.theme.surfaceField, d.theme.surfaceWindow), d.theme.accent)
                } else {
                    d.panel(x, inputTop, right, bottom, 0f, d.theme.surfaceScrim)
                }
                d.sampleText("Message (/ for commands)", x + 8f, inputTop + 1f, right - 8f, d.theme.textDim)
            }
        }
    }.padHV(12, 8)
}

private fun KitDraw.sampleTabs(x: Int, bottom: Int, right: Int, tabs: Boolean, soul: Boolean) {
    val y = bottom - 16
    val settings = !soul && right - x >= 240
    val gearX = right - if (settings) textWidth("Settings", SAMPLE_STYLE).toInt() + 10 else 20
    if (gearX < x) return
    val ink = chatTabSurface(gearX, y, right, bottom, !soul, false)
    if (settings) text("Settings", gearX + 5f, y + 1f, SAMPLE_STYLE, ink)
    else icon(GEAR, gearX + 5f, y + 3f, 10f, ink)
    if (!tabs) return
    var tabX = x
    for ((i, channel) in ChatChannels.LABELS.withIndex()) {
        val end = minOf(tabX + textWidth(channel, SAMPLE_STYLE).toInt() + 10, gearX - 2)
        if (end - tabX < 12) break
        val color = chatTabSurface(tabX, y, end, bottom, !soul, i == 0)
        sampleText(channel, tabX + 5f, y + 1f, end - 4f, color)
        tabX = end + 1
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
