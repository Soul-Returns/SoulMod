package com.soulreturns.features.chat

import com.soulreturns.ui.hud.movable.HudAnchor
import kotlin.math.ceil
import kotlin.math.floor

/** Pure layout math of the Soul chat ([ChatHud]). */
object ChatLayout {
    /**
     * Left edge, relative to its box, of a card [width] wide placed on a box [boxWidth] wide: the card grows away
     * from the box's horizontal anchor ([HudAnchor]: from the left edge to the right, from the right edge to the
     * left, from the center both ways), then is pushed back between [minLeft] and [maxRight] (the screen's edges in
     * the same units) where it would leave the screen.
     */
    fun left(hAnchor: Int, boxWidth: Int, width: Int, minLeft: Float, maxRight: Float): Int {
        val extra = width - boxWidth
        var left = if (hAnchor == HudAnchor.END) -extra else if (hAnchor == HudAnchor.CENTER) -extra / 2 else 0
        val right = floor(maxRight).toInt()
        if (left + width > right) left = right - width
        val min = ceil(minLeft).toInt()
        if (left < min) left = min
        return left
    }

    /** Characters Hypixel builds its divider lines from (struck-through dashes, bars). */
    private const val RULE_CHARS = "-▬=━─_"

    /**
     * Whether a displayed chat line is a divider: only rule characters (at least 8; spaces aside). Hypixel draws them
     * to fit Minecraft's 320 px chat, so in another font or width they stop short or wrap; the Soul chat draws a rule.
     */
    fun isDivider(plain: String): Boolean {
        var n = 0
        for (c in plain) {
            if (c == ' ') continue
            if (RULE_CHARS.indexOf(c) < 0) return false
            n++
        }
        return n >= 8
    }

    /** Middle of Minecraft's chat in GUI px as Hypixel centers to it (its CenteredMessage helper aims at 154). */
    private const val HYPIXEL_CENTER = 154

    /**
     * Whether a line of a message was centered by Hypixel: its [leadSpaces] (4 px each in Minecraft's font) put the
     * middle of the [textWidth] px after them on Minecraft's chat middle, within a few spaces. An indented list item
     * (`    +100 Coins`) is far from it.
     */
    fun isCentered(leadSpaces: Int, textWidth: Int): Boolean =
        leadSpaces >= 1 && textWidth > 0 && kotlin.math.abs(leadSpaces * 4 + textWidth / 2 - HYPIXEL_CENTER) <= 16
}
