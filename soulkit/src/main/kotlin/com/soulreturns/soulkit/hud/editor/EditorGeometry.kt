package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudBox
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Screen-space panel bounds (left, top, right, bottom). Only the chrome moves, never the canvas. */
internal object EditorGeometry {
    const val PAD = 12
    private const val GAP = 12
    private const val MIN_HEIGHT = 120

    fun inspectorWidth(width: Int): Int = (width - 2 * PAD).coerceIn(1, 220)

    fun overlaps(a: IntArray, b: IntArray): Boolean = a[0] < b[2] && a[2] > b[0] && a[1] < b[3] && a[3] > b[1]

    fun overlaps(a: IntArray, b: HudBox): Boolean = a[0] < b.x1 && a[2] > b.x0 && a[1] < b.y1 && a[3] > b.y0

    fun toolbarBelow(b: HudBox?, x: Int, width: Int, height: Int): Boolean =
        b != null && b.x0 < x + width + 6 && b.x1 > x - 6 && b.y0 < PAD + height + 8

    fun inspector(b: HudBox, width: Int, height: Int, natural: Int, bar: IntArray?, below: Boolean): IntArray {
        val iw = inspectorWidth(width)
        val left = minOf(PAD, (width - iw).coerceAtLeast(0) / 2)
        val right = (width - left - iw).coerceAtLeast(left)
        val top = if (bar != null && !below) bar[3] + GAP else PAD
        val bottom = if (bar != null && below) bar[1] - GAP else height - PAD
        val target = b.info.target
        var first: IntArray? = null
        var best: IntArray? = null
        val need = minOf(natural, MIN_HEIGHT, (bottom - top).coerceAtLeast(1))
        fun candidate(x: Int, start: Int, end: Int, y: Int, minimum: Int = need) {
            if (best != null || x !in left..right || end - start < minimum) return
            val ih = minOf(natural, end - start)
            val y0 = y.coerceIn(start, end - ih)
            val r = intArrayOf(x, y0, x + iw, y0 + ih)
            if (overlaps(r, b)) return
            if (first == null) first = r
            if (target == null || x >= target[2] || x + iw <= target[0] || y0 >= target[3] || y0 + ih <= target[1]) best = r
        }
        val y = b.y0.roundToInt()
        val after = ceil(b.x1).toInt() + GAP
        val before = floor(b.x0).toInt() - GAP - iw
        candidate(after, top, bottom, y)
        candidate(before, top, bottom, y)
        val x = b.x0.roundToInt().coerceIn(left, right)
        if (target != null && best == null) {
            val aboveTarget = minOf(bottom, floor(target[1]).toInt() - GAP)
            val belowTarget = maxOf(top, ceil(target[3]).toInt() + GAP)
            for (side in intArrayOf(after, before, x)) {
                candidate(side, top, aboveTarget, y)
                candidate(side, belowTarget, bottom, y)
            }
            candidate(ceil(target[2]).toInt() + GAP, top, bottom, y)
            candidate(floor(target[0]).toInt() - iw - GAP, top, bottom, y)
        }
        val under = maxOf(top, ceil(b.y1).toInt() + GAP)
        val over = minOf(bottom, floor(b.y0).toInt() - 46) // Room for the selection label.
        candidate(x, under, bottom, under)
        candidate(x, top, over, over - natural)
        if (best == null && first == null) {
            // A short viewport can still leave the header and a scrollable control visible.
            val compact = minOf(need, 88)
            val above = minOf(bottom, floor(b.y0).toInt() - GAP)
            candidate(x, under, bottom, under, compact)
            candidate(x, top, above, above - natural, compact)
        }
        best?.let { return it }
        first?.let { return it }
        // Both sides are too narrow, and neither vertical slot fits a usable scroll area.
        val x0 = (if (width - b.x1 >= b.x0) after else before).coerceIn(left, right)
        val y0 = top.coerceIn(0, (height - 1).coerceAtLeast(0))
        val ih = minOf(natural, (bottom - y0).coerceAtLeast(1))
        val py = y.coerceIn(y0, maxOf(y0, bottom - ih))
        return intArrayOf(x0, py, x0 + iw, py + ih)
    }

    fun label(b: HudBox, width: Int, height: Int, w: Int, h: Int, bar: IntArray?, inspector: IntArray?): IntArray {
        val x = b.x0.roundToInt().coerceIn(0, (width - w).coerceAtLeast(0))
        val above = floor(b.y0).toInt() - h - 6
        val below = ceil(b.y1).toInt() + 7
        val target = b.info.target
        var fallback: IntArray? = null
        for (y in intArrayOf(above, below)) {
            if (y < 0 || y + h > height) continue
            var left = x
            if (inspector != null && y < inspector[3] && y + h > inspector[1]) {
                if (b.x1 <= inspector[0]) left = minOf(left, inspector[0] - w - 4)
                else if (b.x0 >= inspector[2]) left = maxOf(left, inspector[2] + 4)
            }
            if (left < 0 || left + w > width) continue
            val r = intArrayOf(left, y, left + w, y + h)
            if (bar != null && overlaps(bar, r) || inspector != null && overlaps(inspector, r)) continue
            if (target == null || left >= target[2] || left + w <= target[0] || y >= target[3] || y + h <= target[1]) return r
            if (fallback == null) fallback = r
        }
        val y = (if (above >= 0) above else below).coerceIn(0, (height - h).coerceAtLeast(0))
        return fallback ?: intArrayOf(x, y, x + w, y + h)
    }
}
