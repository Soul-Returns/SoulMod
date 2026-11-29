package com.soulreturns.features.cosmetics.name

/**
 * Resamples a badge image to the exact pixel size it is drawn at, so GUI text samples it 1:1.
 * Area average over a box mapping (each target pixel = the alpha-weighted mean of the source area it
 * covers): a downscale never drops rows or columns, an integer upscale is exact nearest neighbor, and a
 * fractional upscale (16 px at GUI scale 3 = 24 px) blends only the pixels a boundary falls into.
 */
object BadgeBake {
    /** [src] ARGB, [sw]x[sh] row-major; returns [tw]x[th] ARGB. */
    fun resample(src: IntArray, sw: Int, sh: Int, tw: Int, th: Int): IntArray {
        require(src.size == sw * sh && sw > 0 && sh > 0 && tw > 0 && th > 0)
        val xs = weights(sw, tw)
        val ys = weights(sh, th)
        val out = IntArray(tw * th)
        for (ty in 0 until th) {
            for (tx in 0 until tw) {
                var a = 0.0; var r = 0.0; var g = 0.0; var b = 0.0; var total = 0.0
                for ((sy, wy) in ys[ty]) {
                    for ((sx, wx) in xs[tx]) {
                        val w = wx * wy
                        val p = src[sy * sw + sx]
                        val pa = ((p ushr 24) and 0xFF) / 255.0
                        a += pa * w
                        r += ((p shr 16) and 0xFF) * pa * w
                        g += ((p shr 8) and 0xFF) * pa * w
                        b += (p and 0xFF) * pa * w
                        total += w
                    }
                }
                val alpha = a / total
                out[ty * tw + tx] = if (a <= 0.0) 0 else
                    (channel(alpha * 255) shl 24) or (channel(r / a) shl 16) or (channel(g / a) shl 8) or channel(b / a)
            }
        }
        return out
    }

    /** For each target index, the source indices it covers and their coverage (summing to the box width). */
    private fun weights(source: Int, target: Int): Array<List<Pair<Int, Double>>> = Array(target) { t ->
        val from = t.toDouble() * source / target
        val to = (t + 1).toDouble() * source / target
        val out = ArrayList<Pair<Int, Double>>(3)
        var s = from.toInt()
        while (s < source && s < to) {
            val w = minOf(to, s + 1.0) - maxOf(from, s.toDouble())
            if (w > 1e-9) out += s to w
            s++
        }
        out
    }

    private fun channel(v: Double): Int = (v + 0.5).toInt().coerceIn(0, 255)
}
