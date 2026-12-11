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
}
