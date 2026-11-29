package com.soulreturns.features.cosmetics.name

import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Params of a `name_glint` cosmetic (rule://cosmetics): letters are [base] (null = keep their own color), a band
 * [bandWidth] letters wide blends to [highlight] and sweeps left to right in [periodMs], then waits [pauseMs].
 */
data class GlintParams(
    val base: Int?,
    val highlight: Int,
    val periodMs: Long,
    val pauseMs: Long,
    val bandWidth: Double,
) {
    companion object {
        val DEFAULT = GlintParams(base = null, highlight = 0xFFFFFF, periodMs = 2400, pauseMs = 600, bandWidth = 3.5)

        fun parse(params: JsonObject): GlintParams = GlintParams(
            base = color(params["base"]),
            highlight = color(params["highlight"]) ?: DEFAULT.highlight,
            periodMs = (params["periodMs"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: DEFAULT.periodMs,
            pauseMs = (params["pauseMs"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 } ?: DEFAULT.pauseMs,
            bandWidth = (params["bandWidth"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 } ?: DEFAULT.bandWidth,
        )

        /** `#RRGGBB` (or `RRGGBB`) to 0xRRGGBB; anything else, JSON null included, is null. */
        fun color(element: Any?): Int? {
            val p = element as? JsonPrimitive ?: return null
            if (!p.isString) return null
            val hex = p.content.removePrefix("#")
            if (hex.length != 6) return null
            return hex.toIntOrNull(16)
        }

        private val cache = ConcurrentHashMap<String, Pair<Cosmetic, GlintParams>>()

        /** Parsed params of a glint cosmetic, cached per instance; null for any other kind. */
        fun of(cosmetic: Cosmetic?): GlintParams? {
            if (cosmetic == null || cosmetic.kind != CosmeticKinds.NAME_GLINT) return null
            cache[cosmetic.id]?.let { (c, p) -> if (c === cosmetic) return p }
            return parse(cosmetic.params).also { cache[cosmetic.id] = cosmetic to it }
        }
    }
}

/** The glint's color math, pure so it is testable over time. */
object GlintMath {
    /** Letters of soft edge on each side of the band: the weight falls from 1 to 0 over this many letters. */
    private const val EDGE = 1.0

    /**
     * How far letter [index] of a [length]-letter name is blended to the highlight at [nowMs]: 0..1.
     * The band center starts fully left of the name and ends fully right of it within one period, so the
     * first and last letters are reached as fully as the middle ones; during the pause every weight is 0.
     */
    fun weight(index: Int, length: Int, nowMs: Long, p: GlintParams): Double {
        val cycle = p.periodMs + p.pauseMs
        val t = Math.floorMod(nowMs, cycle)
        if (t >= p.periodMs) return 0.0
        val half = p.bandWidth / 2.0
        val reach = half + EDGE / 2.0
        val center = -reach + (t.toDouble() / p.periodMs) * (length + 2 * reach)
        val d = Math.abs(index + 0.5 - center)
        return 1.0 - smoothstep(half - EDGE / 2.0, half + EDGE / 2.0, d)
    }

    /** 0xRRGGBB of letter [index]; [own] is the letter's own color, used when the params have no base. */
    fun color(index: Int, length: Int, nowMs: Long, p: GlintParams, own: Int): Int {
        val base = p.base ?: own
        val w = weight(index, length, nowMs, p)
        if (w <= 0.0) return base and 0xFFFFFF
        return lerp(base, p.highlight, w)
    }

    fun lerp(a: Int, b: Int, w: Double): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * w + 0.5).toInt().coerceIn(0, 255)
        }
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun smoothstep(e0: Double, e1: Double, x: Double): Double {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
}
