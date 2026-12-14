package com.soulreturns.soulkit.render

import kotlin.math.ceil

/** How a stretchable part of a [NineSlice] fills its box. */
public enum class SliceFill {
    /** The source part is stretched over the whole box. */
    STRETCH,

    /** The source part repeats at its own size ([KitSprites.draw]'s `scale`); the last copy is cut off. */
    TILE,
}

/**
 * Nine-slice borders of a [KitSprite], in texture pixels: the corners keep their size, the edges stretch or tile along
 * their side ([edges]) and the centre fills the rest ([center]). All-zero borders with [SliceFill.TILE] tile the whole
 * region ([TILED]). When the box is smaller than two opposite borders, both shrink in proportion.
 */
public class NineSlice(
    /** Left border width in texture pixels. */
    public val left: Int,
    /** Top border height in texture pixels. */
    public val top: Int,
    /** Right border width in texture pixels. */
    public val right: Int,
    /** Bottom border height in texture pixels. */
    public val bottom: Int,
    /** How the four edges fill their side. */
    public val edges: SliceFill = SliceFill.STRETCH,
    /** How the centre fills the middle. */
    public val center: SliceFill = SliceFill.STRETCH,
) {
    init {
        require(left >= 0 && top >= 0 && right >= 0 && bottom >= 0) { "negative nine-slice border" }
    }

    /** Factories. */
    public companion object {
        /** The same [border] on every side (vanilla's `"border": n`). */
        public fun all(border: Int, edges: SliceFill = SliceFill.STRETCH, center: SliceFill = SliceFill.STRETCH): NineSlice =
            NineSlice(border, border, border, border, edges, center)

        /** No borders, the whole region tiled (a repeating background). */
        public val TILED: NineSlice = NineSlice(0, 0, 0, 0, SliceFill.TILE, SliceFill.TILE)
    }
}

/**
 * Quads of a sprite draw: each one a box in draw units and its source rectangle in texture pixels, eight floats per quad
 * (`x0 y0 x1 y1 u0 v0 u1 v1`). Reused by the caller; [SpriteQuads.build] fills it.
 */
internal class QuadList {
    var data = FloatArray(8 * 9)
        private set
    var count = 0
        private set

    fun clear() {
        count = 0
    }

    fun add(x0: Float, y0: Float, x1: Float, y1: Float, u0: Float, v0: Float, u1: Float, v1: Float) {
        val i = count * 8
        if (i + 8 > data.size) data = data.copyOf(data.size * 2)
        val d = data
        d[i] = x0; d[i + 1] = y0; d[i + 2] = x1; d[i + 3] = y1
        d[i + 4] = u0; d[i + 5] = v0; d[i + 6] = u1; d[i + 7] = v1
        count++
    }
}

/** The pure geometry of a sprite draw: where each part of a (nine-sliced, tiled) source region goes. */
internal object SpriteQuads {
    /** Most copies along one side of a tiled part; past it the part stretches (a tiny scale would make thousands). */
    const val MAX_TILES = 256

    /**
     * Fills [out] with the quads that draw the source region [u], [v], [w] x [h] (texture px) over ([x0], [y0])-([x1],
     * [y1]), nine-sliced by [slice] (null: one stretched quad). [scale] is draw units per texture pixel: the size of
     * the borders and of each tile.
     */
    fun build(
        x0: Float, y0: Float, x1: Float, y1: Float,
        u: Float, v: Float, w: Float, h: Float,
        slice: NineSlice?, scale: Float, out: QuadList,
    ) {
        out.clear()
        if (x1 <= x0 || y1 <= y0 || w <= 0f || h <= 0f || scale <= 0f) return
        if (slice == null) {
            out.add(x0, y0, x1, y1, u, v, u + w, v + h)
            return
        }
        val l = slice.left.toFloat().coerceAtMost(w)
        val r = slice.right.toFloat().coerceAtMost(w - l)
        val t = slice.top.toFloat().coerceAtMost(h)
        val b = slice.bottom.toFloat().coerceAtMost(h - t)
        // Border sizes on screen, shrunk in proportion when the box is narrower than both together.
        var dl = l * scale
        var dr = r * scale
        if (dl + dr > x1 - x0) {
            val f = (x1 - x0) / (dl + dr)
            dl *= f
            dr *= f
        }
        var dt = t * scale
        var db = b * scale
        if (dt + db > y1 - y0) {
            val f = (y1 - y0) / (dt + db)
            dt *= f
            db *= f
        }
        val xs = floatArrayOf(x0, x0 + dl, x1 - dr, x1)
        val ys = floatArrayOf(y0, y0 + dt, y1 - db, y1)
        val us = floatArrayOf(u, u + l, u + w - r, u + w)
        val vs = floatArrayOf(v, v + t, v + h - b, v + h)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val tileX = (if (row == 1 && col == 1) slice.center else slice.edges) == SliceFill.TILE && col == 1
                val tileY = (if (row == 1 && col == 1) slice.center else slice.edges) == SliceFill.TILE && row == 1
                part(xs[col], ys[row], xs[col + 1], ys[row + 1], us[col], vs[row], us[col + 1], vs[row + 1], tileX, tileY, scale, out)
            }
        }
    }

    /** One of the nine parts: stretched, or tiled along x and/or y from its top-left corner. */
    private fun part(
        x0: Float, y0: Float, x1: Float, y1: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        tileX: Boolean, tileY: Boolean, scale: Float, out: QuadList,
    ) {
        if (x1 - x0 <= EPS || y1 - y0 <= EPS || u1 - u0 <= 0f || v1 - v0 <= 0f) return
        val stepX = (u1 - u0) * scale
        val stepY = (v1 - v0) * scale
        val tx = tileX && ceil((x1 - x0) / stepX - EPS) <= MAX_TILES
        val ty = tileY && ceil((y1 - y0) / stepY - EPS) <= MAX_TILES
        if (!tx && !ty) {
            out.add(x0, y0, x1, y1, u0, v0, u1, v1)
            return
        }
        var y = y0
        while (y < y1 - EPS) {
            val yEnd = if (ty) minOf(y + stepY, y1) else y1
            val vEnd = if (ty) v0 + (yEnd - y) / scale else v1
            var x = x0
            while (x < x1 - EPS) {
                val xEnd = if (tx) minOf(x + stepX, x1) else x1
                val uEnd = if (tx) u0 + (xEnd - x) / scale else u1
                out.add(x, y, xEnd, yEnd, u0, v0, uEnd, vEnd)
                x = xEnd
            }
            y = yEnd
        }
    }

    private const val EPS = 1e-4f
}
