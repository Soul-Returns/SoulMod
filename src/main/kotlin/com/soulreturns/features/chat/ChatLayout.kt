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

    /**
     * Whether a message was centered by Hypixel: it starts with at least 4 spaces (its padding for Minecraft's font and
     * width) and has text after them. All of its displayed lines are then centered in the Soul chat instead.
     */
    fun isCentered(plain: String): Boolean {
        var n = 0
        while (n < plain.length && plain[n] == ' ') n++
        return n >= 4 && n < plain.length && !isDivider(plain)
    }
}
