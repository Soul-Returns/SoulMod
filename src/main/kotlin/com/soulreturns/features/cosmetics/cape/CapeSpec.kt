package com.soulreturns.features.cosmetics.cape

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

import kotlin.math.abs

/**
 * One `params.cloth` key (rule://cosmetics, "Capes"): its JSON name, the Cape lab's label and hint, the range a value is
 * clamped to and the value a missing or odd one takes. The order is the lab's.
 */
enum class ClothKey(val json: String, val label: String, val min: Float, val max: Float, val default: Float, val hint: String) {
    LENGTH("length", "Length", 0.5f, 1.6f, 1f, "Times the vanilla cape's 16 px"),
    WIDTH("width", "Width", 0.7f, 1.3f, 1f, "Times the vanilla cape's 10 px, at the shoulders"),
    TAPER("taper", "Taper", 0.5f, 1.5f, 1f, "Hem width over shoulder width: 1 = rectangular"),
    ROUND("round", "Round hem", 0f, 1f, 0f, "How round the hem's corners are"),
    STRETCH("stretch", "Stretch", 0f, 0.5f, 0f, "How far the cloth gives along its length"),
    STIFFNESS("stiffness", "Stiffness", 0f, 1f, 0.5f, "Resistance to bending and shearing"),
    WEIGHT("weight", "Weight", 0f, 1f, 0.5f, "Heavy cloth hangs, light cloth lifts in the air"),
    DRAG("drag", "Air drag", 0.3f, 2.5f, 1f, "How hard the air pushes the cloth"),
    DAMPING("damping", "Damping", 0f, 1f, 0.25f, "How fast a swing settles"),
    WIND("wind", "Wind", 0f, 1f, 0.3f, "Wind speed and the resting sway's strength"),
    SWAY("sway", "Idle sway", 0f, 2f, 1f, "The resting sway, times the wind's"),
    RIPPLE("ripple", "Ripple", 0f, 1f, 0.35f, "Waves running down the cloth in motion"),
    RIPPLE_SIZE("rippleSize", "Ripple size", 0.5f, 2f, 1f, "Wave length along the cape"),
    RIPPLE_SPEED("rippleSpeed", "Ripple speed", 0.3f, 2.5f, 1f, "How fast the waves run"),
    BILLOW("billow", "Billow", 0f, 1f, 0.25f, "How much the cloth cups across its width in the airflow"),
}

/**
 * How a cape's cloth behaves (`params.cloth`, every key optional, see [ClothKey]). Immutable; [with] makes a changed copy.
 */
class ClothParams private constructor(private val v: FloatArray) {
    constructor() : this(FloatArray(KEYS.size) { KEYS[it].default })

    operator fun get(key: ClothKey): Float = v[key.ordinal]

    /** A copy with [key] at [value], clamped to its range. */
    fun with(key: ClothKey, value: Float): ClothParams =
        ClothParams(v.copyOf().also { it[key.ordinal] = if (value.isFinite()) value.coerceIn(key.min, key.max) else key.default })

    val length: Float get() = v[ClothKey.LENGTH.ordinal]
    val width: Float get() = v[ClothKey.WIDTH.ordinal]
    val taper: Float get() = v[ClothKey.TAPER.ordinal]
    val round: Float get() = v[ClothKey.ROUND.ordinal]
    val stretch: Float get() = v[ClothKey.STRETCH.ordinal]
    val stiffness: Float get() = v[ClothKey.STIFFNESS.ordinal]
    val weight: Float get() = v[ClothKey.WEIGHT.ordinal]
    val drag: Float get() = v[ClothKey.DRAG.ordinal]
    val damping: Float get() = v[ClothKey.DAMPING.ordinal]
    val wind: Float get() = v[ClothKey.WIND.ordinal]
    val sway: Float get() = v[ClothKey.SWAY.ordinal]
    val ripple: Float get() = v[ClothKey.RIPPLE.ordinal]
    val rippleSize: Float get() = v[ClothKey.RIPPLE_SIZE.ordinal]
    val rippleSpeed: Float get() = v[ClothKey.RIPPLE_SPEED.ordinal]
    val billow: Float get() = v[ClothKey.BILLOW.ordinal]

    /** The grid's shape keys: a change here re-lays the cloth, the others only change how it moves. */
    fun sameShape(o: ClothParams): Boolean = length == o.length && width == o.width && taper == o.taper && round == o.round

    /** The `cloth` object with only the keys that differ from the defaults, values rounded to 3 decimals. */
    fun toJson(): JsonObject = JsonObject(buildMap {
        for (k in KEYS) {
            val x = v[k.ordinal]
            if (abs(x - k.default) > 5e-4f) put(k.json, JsonPrimitive(Math.round(x * 1000.0) / 1000.0))
        }
    })

    override fun equals(other: Any?): Boolean = other is ClothParams && v.contentEquals(other.v)
    override fun hashCode(): Int = v.contentHashCode()
    override fun toString(): String = toJson().toString()

    companion object {
        val KEYS: List<ClothKey> = ClothKey.entries

        /** Tolerant: every key clamps to its range; missing, odd or unknown ones are the defaults (or ignored). */
        fun parse(o: JsonObject?): ClothParams = ClothParams(FloatArray(KEYS.size) { i ->
            val k = KEYS[i]
            val x = (o?.get(k.json) as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
            if (x == null || !x.isFinite()) k.default else x.toFloat().coerceIn(k.min, k.max)
        })
    }
}

/**
 * An animated cape (`params.animation`): the image is a vertical strip of [frames] equal frames, one shown after the other
 * for [frameMs] each, on wall-clock time so every viewer sees the same frame at the same moment. [blend] cross-fades
 * into the next frame.
 */
data class CapeAnimation(val frames: Int, val frameMs: Int, val blend: Boolean) {
    private val cycle = frames.toLong() * frameMs

    /** The frame shown at [nowMs] (wall clock). */
    fun frame(nowMs: Long): Int = (Math.floorMod(nowMs, cycle) / frameMs).toInt()

    /** How far [frame] has faded into the next one, 0..1; always 0 without [blend]. */
    fun fade(nowMs: Long): Float = if (!blend) 0f else (Math.floorMod(nowMs, frameMs.toLong()).toFloat() / frameMs)
}

/**
 * The parsed params of kind `cape_texture` (rule://cosmetics, "Capes"). [image] is the key of the texture in the
 * cosmetic's assets. Later kinds of capes (glow masks, shader capes) add their own keys here; the cloth stays the same.
 */
data class CapeSpec(val image: String, val cloth: ClothParams, val animation: CapeAnimation?) {
    /** Frames stacked in the image: 1 for a still cape. */
    val frames: Int get() = animation?.frames ?: 1

    companion object {
        const val MIN_FRAMES = 2
        const val MAX_FRAMES = 32

        /**
         * Tolerant of anything the backend sends: cloth values are clamped and missing or odd ones fall back to the
         * defaults. Null only when the params describe an animation this client cannot show (a frame count outside
         * 2..32): the strip could not be cut right, so no cape at all.
         */
        fun parse(params: JsonObject): CapeSpec? {
            val image = (params["image"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } ?: "image"
            val cloth = ClothParams.parse(params["cloth"] as? JsonObject)
            val a = params["animation"]
            val animation = when {
                a == null || a is kotlinx.serialization.json.JsonNull -> null
                a !is JsonObject -> return null
                else -> {
                    val frames = (a["frames"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return null
                    if (frames !in MIN_FRAMES..MAX_FRAMES) return null
                    val ms = (a["frameMs"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                    val frameMs = if (ms == null || !ms.isFinite()) 100 else ms.toInt().coerceIn(30, 2000)
                    val blend = (a["blend"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false
                    CapeAnimation(frames, frameMs, blend)
                }
            }
            return CapeSpec(image, cloth, animation)
        }
    }
}

/** Cape image checks, pure: the client validates every image itself, whatever the backend allowed. */
object CapeImage {
    /** Frame sizes vanilla's cape layout comes in (64 x 32 and its exact 2x and 4x). */
    private val FRAME_SIZES = listOf(64 to 32, 128 to 64, 256 to 128)

    /** Width and height from a PNG's IHDR chunk, or null when [bytes] is not a PNG. */
    fun pngSize(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24) return null
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) if (bytes[i] != sig[i]) return null
        if (bytes[12] != 'I'.code.toByte() || bytes[13] != 'H'.code.toByte() || bytes[14] != 'D'.code.toByte() || bytes[15] != 'R'.code.toByte()) return null
        fun int(at: Int) = ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
        val w = int(16)
        val h = int(20)
        return if (w > 0 && h > 0) w to h else null
    }

    /** True when a [width] x [height] image is exactly [frames] stacked frames of an allowed cape size. */
    fun validStrip(width: Int, height: Int, frames: Int): Boolean =
        frames in 1..CapeSpec.MAX_FRAMES && height % frames == 0 && (width to height / frames) in FRAME_SIZES

    /** True when the image could be a cape with some frame count (checked again against the spec when drawn). */
    fun plausible(width: Int, height: Int): Boolean = (1..CapeSpec.MAX_FRAMES).any { validStrip(width, height, it) }
}
