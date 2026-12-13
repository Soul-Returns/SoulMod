package com.soulreturns.soulkit.theme

import com.soulreturns.soulkit.text.MsdfFont

/**
 * One level of the type scale ([Tokens.Type] holds the levels). [px] is the size in the mock's CSS px (Baloo 2);
 * [size] is the same look as a [com.soulreturns.soulkit.text.SoulText] nominal size.
 */
public class TypeStyle(
    /** The size in the design mock's CSS px. */
    public val px: Float,
    /** 400 (regular) or 600 (semibold). */
    public val weight: Int,
    /** Letter spacing in em. */
    public val tracking: Float,
    /** Whether text in this style is drawn in capitals (captions). */
    public val uppercase: Boolean,
    /** The line advance in logical px. */
    public val lineHeight: Float,
) {
    /** The nominal text size that draws this level at the mock's look. */
    public val size: Float = px * MsdfFont.LEGACY_EM

    /** True for the semibold weight. */
    public val bold: Boolean get() = weight >= 600

    /** `TypeStyle(px/weight)`, for logs and test failures. */
    override fun toString(): String = "TypeStyle($px/$weight)"
}

/** A drop shadow: offset below the shape, blur radius in px and an ARGB [color] that carries its opacity. */
public class ShadowStyle(
    /** How far below the shape the shadow sits, in px. */
    public val offsetY: Float,
    /** The blur radius in px. */
    public val blur: Float,
    /** The shadow's ARGB color; its alpha is the shadow's opacity. */
    public val color: Int,
)

/** A soft glow of [blur] px at [alpha] (0..1); the color comes from the tint or accent where it is drawn. */
public class GlowStyle(
    /** The glow's radius in px. */
    public val blur: Float,
    /** The glow's opacity, 0..1. */
    public val alpha: Float,
)
