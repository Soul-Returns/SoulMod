package com.soulreturns.features.cosmetics.companion

import com.soulreturns.data.items.HeadSkins
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The params of a `head_chain_companion` cosmetic (rule://cosmetics, "Companions"), already clamped to what the
 * client is willing to draw, whatever the backend sent. Lengths are blocks; [spacing] and [amplitude] are at
 * scale 1 and get multiplied by [scale]; the offset is not scaled.
 */
class HeadChainSpec(
    val head: String,
    val body: String,
    val segments: Int,
    val scale: Float,
    val spacing: Float,
    val offsetRight: Float,
    val offsetUp: Float,
    val offsetBack: Float,
    val amplitude: Float,
    val periodMs: Long,
    val phasePerSegment: Float,
) {
    /** Edge length of one drawn head in blocks: a player head worn by a full-size armor stand at scale 1. */
    val headSize: Float get() = HEAD_BLOCKS * scale

    /**
     * Where segment [index] (0 = the head) sits at [timeMs], in the player's frame relative to the feet:
     * `x` right, `y` up, `z` forward (the body yaw's facing). The head segment is at the offset, the others
     * trail behind it [spacing] apart, every one swaying sideways on its own phase.
     */
    fun segment(index: Int, timeMs: Long, out: FloatArray) {
        val turn = (Math.floorMod(timeMs, periodMs).toDouble() / periodMs) * TAU
        // amplitude is the whole sideways swing, so the sway is half of it either way.
        val sway = amplitude * scale * 0.5 * sin(turn - index * phasePerSegment)
        out[0] = offsetRight + sway.toFloat()
        out[1] = offsetUp
        out[2] = -offsetBack - index * spacing * scale
    }

    companion object {
        const val HEAD_BLOCKS = 0.5f * 1.1875f
        const val MAX_SEGMENTS = 16
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 2f
        const val MAX_OFFSET = 4f
        const val MAX_SPACING = 1f
        const val MAX_AMPLITUDE = 2f
        const val MIN_PERIOD_MS = 200L
        const val MAX_PERIOD_MS = 60_000L
        private const val TAU = 2 * PI

        /** The clamped spec, or null when a texture hash is missing or malformed (then nothing is drawn). */
        fun parse(params: JsonObject): HeadChainSpec? {
            val head = hash(params["head"]) ?: return null
            val body = hash(params["body"]) ?: return null
            val offset = params["offset"] as? JsonArray
            var right = number(offset?.getOrNull(0)) ?: 0.75
            var up = number(offset?.getOrNull(1)) ?: 1.35
            var back = number(offset?.getOrNull(2)) ?: -0.2
            val length = sqrt(right * right + up * up + back * back)
            if (length > MAX_OFFSET) {
                val k = MAX_OFFSET / length
                right *= k; up *= k; back *= k
            }
            val wiggle = params["wiggle"] as? JsonObject
            return HeadChainSpec(
                head = head,
                body = body,
                segments = (number(params["segments"]) ?: 6.0).toInt().coerceIn(1, MAX_SEGMENTS),
                scale = (number(params["scale"]) ?: 0.25).toFloat().coerceIn(MIN_SCALE, MAX_SCALE),
                spacing = (number(params["spacing"]) ?: 0.5).toFloat().coerceIn(0f, MAX_SPACING),
                offsetRight = right.toFloat(),
                offsetUp = up.toFloat(),
                offsetBack = back.toFloat(),
                amplitude = (number(wiggle?.get("amplitude")) ?: 0.4).toFloat().coerceIn(0f, MAX_AMPLITUDE),
                periodMs = (number(wiggle?.get("periodMs")) ?: 1600.0).toLong().coerceIn(MIN_PERIOD_MS, MAX_PERIOD_MS),
                phasePerSegment = (number(wiggle?.get("phasePerSegment")) ?: 0.6).toFloat().coerceIn(-TAU.toFloat(), TAU.toFloat()),
            )
        }

        /**
         * A point of the player's frame ([segment]'s `x` right, `y` up, `z` forward) in world axes for body yaw
         * [yawDeg] (Minecraft yaw: 0 faces +Z, right hand towards -X). The renderer gets the same by rotating
         * the pose; this is the reference for tests.
         */
        fun toWorld(local: FloatArray, yawDeg: Float): DoubleArray {
            val yaw = Math.toRadians(yawDeg.toDouble())
            val s = sin(yaw)
            val c = cos(yaw)
            // forward = (-sin, 0, cos), right = (-cos, 0, -sin)
            return doubleArrayOf(-c * local[0] - s * local[2], local[1].toDouble(), -s * local[0] + c * local[2])
        }

        private fun hash(e: JsonElement?): String? =
            ((e as? JsonPrimitive)?.takeIf { it.isString }?.content)?.lowercase(Locale.ROOT)?.takeIf(HeadSkins::valid)

        private fun number(e: JsonElement?): Double? =
            (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
    }
}
