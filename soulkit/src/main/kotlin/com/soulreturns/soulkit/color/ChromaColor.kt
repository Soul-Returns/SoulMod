package com.soulreturns.soulkit.color

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * A configurable color: a base ARGB [argb] plus an optional **chroma** (SkyHanni/NEU-style) that, when on, ignores
 * the base color's RGB (its alpha stays) and draws the screen-space rainbow shared by every chroma color ([Chroma]);
 * how it moves and how fast is global ([com.soulreturns.soulkit.settings.ChromaSettings]).
 * [effective] is the color to hand to SoulKit's render layer; [flat] the plain color for vanilla and world drawing.
 *
 * Custom-serialized ([ChromaColorSerializer]) so a legacy plain-int config value still loads (as a non-chroma color).
 */
@Serializable(with = ChromaColorSerializer::class)
public data class ChromaColor(
    /** The base color, ARGB. Only its alpha counts while [chroma] is on. */
    public val argb: Int,
    /** Draws the shared rainbow instead of [argb]'s RGB. */
    public val chroma: Boolean = false,
    /**
     * The per-color speed of older Soul versions. Kept so players' files keep it;
     * [com.soulreturns.soulkit.settings.ChromaSettings.speed] drives every color.
     */
    public val speed: Float = 6f,
) {
    /**
     * The color for SoulKit's render layer (SoulText, SoulRichText, round rects, Shapes, [Chroma.fill]): a chroma color
     * comes back marked ([Chroma.paint]) and is drawn per pixel by the shaders. Changing its alpha keeps it chroma;
     * any other color math (mixing, tinting) loses the mark.
     */
    public fun effective(): Int = if (chroma) Chroma.paint(argb ushr 24) else Chroma.plain(argb)

    /** A plain ARGB for vanilla and world drawing: a chroma color in this frame's hue at the screen's corner. */
    public fun flat(): Int = Chroma.flatten(effective())
}

/**
 * [ChromaColor] as `{"argb": …, "chroma": …, "speed": …}`; a bare int (older files) reads as a plain color.
 * JSON only (kotlinx.serialization's `Json`). [ChromaColor] names it in its `@Serializable`, so a mod's own
 * serializable settings class takes a [ChromaColor] property without naming it.
 */
public object ChromaColorSerializer : KSerializer<ChromaColor> {
    /** The object's shape: `argb`, `chroma`, `speed`. */
    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("ChromaColor") {
            element<Int>("argb")
            element<Boolean>("chroma")
            element<Float>("speed")
        }

    /** Writes [value] as its JSON object. */
    override fun serialize(encoder: Encoder, value: ChromaColor) {
        (encoder as JsonEncoder).encodeJsonElement(
            buildJsonObject {
                put("argb", value.argb)
                put("chroma", value.chroma)
                put("speed", value.speed)
            },
        )
    }

    /** Reads the JSON object (missing fields take their defaults) or a bare ARGB int. */
    override fun deserialize(decoder: Decoder): ChromaColor {
        val el = (decoder as JsonDecoder).decodeJsonElement()
        // Legacy: a bare int → non-chroma color.
        if (el is JsonPrimitive) el.intOrNull?.let { return ChromaColor(it) }
        if (el is JsonObject) {
            val argb = (el["argb"] as? JsonPrimitive)?.intOrNull ?: 0
            val chroma = (el["chroma"] as? JsonPrimitive)?.booleanOrNull ?: false
            val speed = (el["speed"] as? JsonPrimitive)?.floatOrNull ?: 6f
            return ChromaColor(argb, chroma, speed)
        }
        return ChromaColor(0)
    }
}
