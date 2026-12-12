package com.soulreturns.soulkit.settings

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The player's SoulKit settings, shared by every mod that draws with SoulKit: one UI scale, one font choice and one
 * chroma motion for all of them. Stored in `config/soulkit/config.json` ([SoulKitSettings]). Immutable; change it
 * with [SoulKitSettings.update].
 */
@Serializable
public data class KitSettings(
    /**
     * The UI scale every SoulKit screen and HUD renders at, independent of Minecraft's GUI Scale (physical pixels
     * per SoulKit unit, 1-6; [com.soulreturns.soulkit.scale.SoulUi.scale] clamps). Null = never chosen: the first
     * client start stores the pick for the player's monitor ([com.soulreturns.soulkit.scale.AutoUiScale]).
     */
    public val uiScale: Float? = null,
    /** The font of HUDs and overlays; [SoulFont.MINECRAFT] draws with the resource pack's font. */
    public val hudFont: SoulFont = SoulFont.BALOO2,
    /** The font of menus and screens. Always a vector font: [SoulFont.MINECRAFT] draws as [SoulFont.INTER] there. */
    public val menuFont: SoulFont = SoulFont.BALOO2,
    /** How every chroma color moves ([com.soulreturns.soulkit.color.Chroma]). */
    public val chroma: ChromaSettings = ChromaSettings(),
    /**
     * Reduce motion: every SoulKit animation (tweens, springs, loops, count-ups) jumps to its end value instead of
     * moving ([com.soulreturns.soulkit.motion.Motion.reduced]).
     */
    public val reduceMotion: Boolean = false,
)

/**
 * A font family the player can choose. The [ordinal] is the font index [com.soulreturns.soulkit.text.MsdfFonts] and
 * [com.soulreturns.soulkit.text.SoulText] take (`MsdfFonts.BALOO2` … `MsdfFonts.MINECRAFT`); [id] is the stable
 * form in the settings file. Never reorder: the indices are stored by mods (per-HUD font overrides).
 */
@Serializable(with = SoulFontSerializer::class)
public enum class SoulFont(
    /** The name in the settings file. */
    public val id: String,
    /** The name players read in a font picker. */
    public val label: String,
) {
    BALOO2("baloo2", "Baloo 2"),
    NUNITO("nunito", "Nunito"),
    INTER("inter", "Inter"),

    /** Minecraft's own font, as the resource pack draws it (ASCII only); menus use [INTER] instead. */
    MINECRAFT("minecraft", "Minecraft"),
    ;

    /** Lookups by index and by stored name. */
    public companion object {
        /** The font with font index [index], or null outside 0..3. */
        public fun ofIndex(index: Int): SoulFont? = entries.getOrNull(index)

        /** The font stored as [id], or null for a name this SoulKit does not know. */
        public fun ofId(id: String): SoulFont? = entries.firstOrNull { it.id == id }
    }
}

/**
 * How every chroma color moves. One setting for every chroma color in every mod.
 */
@Serializable
public data class ChromaSettings(
    /** [SCREEN] or [TOGETHER]. An unknown value (a later version's) is kept and draws as [SCREEN]. */
    public val motion: String = SCREEN,
    /** [MIN_SPEED]-[MAX_SPEED]; 6 = one rainbow every 3.3 s ([com.soulreturns.soulkit.color.Chroma.cycleSeconds]). */
    public val speed: Float = DEFAULT_SPEED,
) {
    /** The motion names and the speed range. */
    public companion object {
        /** "Across the screen": one diagonal rainbow over the whole screen, moving down-right. */
        public const val SCREEN: String = "screen"

        /** "All together": one hue at a time for every chroma color. */
        public const val TOGETHER: String = "together"

        /** The default [speed]. */
        public const val DEFAULT_SPEED: Float = 6f

        /** The slowest [speed] a settings row offers. */
        public const val MIN_SPEED: Float = 0.5f

        /** The fastest [speed] a settings row offers. */
        public const val MAX_SPEED: Float = 20f
    }
}

/** [SoulFont] by its [SoulFont.id]; an unknown name reads as [SoulFont.BALOO2], the default. */
internal object SoulFontSerializer : KSerializer<SoulFont> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("com.soulreturns.soulkit.SoulFont", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: SoulFont) {
        encoder.encodeString(value.id)
    }

    override fun deserialize(decoder: Decoder): SoulFont = SoulFont.ofId(decoder.decodeString()) ?: SoulFont.BALOO2
}
