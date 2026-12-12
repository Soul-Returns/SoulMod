package com.soulreturns.soulkit.motion

/** Interpolation helpers. */
public object Lerp {
    /** `a` at 0, `b` at 1; not clamped, so an overshooting [t] overshoots. */
    public fun float(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * Blends two ARGB colors per channel; [t] clamps to 0..1. The blend is alpha-weighted (like CSS): fading from a transparent
     * color to an opaque one keeps the opaque color's hue instead of dragging through the transparent one's.
     */
    public fun color(a: Int, b: Int, t: Float): Int {
        if (!(t > 0f)) return a
        if (t >= 1f) return b
        val aa = a ushr 24
        val ba = b ushr 24
        if (aa == 255 && ba == 255) {
            return (0xFF shl 24) or (mix(a shr 16 and 0xFF, b shr 16 and 0xFF, t) shl 16) or
                (mix(a shr 8 and 0xFF, b shr 8 and 0xFF, t) shl 8) or mix(a and 0xFF, b and 0xFF, t)
        }
        val wa = aa * (1f - t)
        val wb = ba * t
        val sum = wa + wb
        if (sum <= 0f) return if (t < 0.5f) a else b
        return (Math.round(sum).coerceIn(0, 255) shl 24) or
            (weighted(a shr 16 and 0xFF, b shr 16 and 0xFF, wa, wb, sum) shl 16) or
            (weighted(a shr 8 and 0xFF, b shr 8 and 0xFF, wa, wb, sum) shl 8) or
            weighted(a and 0xFF, b and 0xFF, wa, wb, sum)
    }

    private fun mix(a: Int, b: Int, t: Float): Int = Math.round(a + (b - a) * t)

    private fun weighted(a: Int, b: Int, wa: Float, wb: Float, sum: Float): Int =
        Math.round((a * wa + b * wb) / sum).coerceIn(0, 255)
}
