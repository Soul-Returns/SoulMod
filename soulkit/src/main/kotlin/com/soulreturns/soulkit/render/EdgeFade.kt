package com.soulreturns.soulkit.render

/**
 * A horizontal fade at the edges of a scrolled row (a strip of tabs too wide for its box): within [width] px of [left]
 * and [right] (pose units) content goes transparent toward the edge, so a label the row's clip cuts ends invisibly
 * instead of mid-letter. [leftAmount] and [rightAmount] (0..1) scale each side: 0 where nothing lies beyond that edge.
 */
public class EdgeFade(
    /** The row's left edge. */
    public val left: Float,
    /** The row's right edge. */
    public val right: Float,
    /** How far in from each edge the fade reaches. */
    public val width: Float,
    /** Strength of the left fade (0..1). */
    public val leftAmount: Float,
    /** Strength of the right fade (0..1). */
    public val rightAmount: Float,
) {
    /** The opacity factor at [x]: 1 inside, falling to 1 − amount at an edge. */
    public fun alpha(x: Float): Float {
        var a = 1f
        if (leftAmount > 0f) a *= 1f - leftAmount * (1f - ((x - left) / width).coerceIn(0f, 1f))
        if (rightAmount > 0f) a *= 1f - rightAmount * (1f - ((right - x) / width).coerceIn(0f, 1f))
        return a
    }

    /** [argb] with its alpha times [alpha] at [x]. */
    public fun apply(argb: Int, x: Float): Int = fade(argb, alpha(x))
}
