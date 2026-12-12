package com.soulreturns.soulkit.theme

import com.soulreturns.soulkit.text.MsdfFont

/**
 * One level of the type scale. [px] is the size in the mock's CSS px (Baloo 2); [size] is the same look as a
 * [com.soulreturns.soulkit.text.SoulText] nominal size.
 *
 * @param weight 400 (regular) or 600 (semibold).
 * @param tracking letter spacing in em.
 * @param lineHeight line advance in logical px.
 */
public class TypeStyle(
    public val px: Float,
    public val weight: Int,
    public val tracking: Float,
    public val uppercase: Boolean,
    public val lineHeight: Float,
) {
    /** The nominal text size that draws this level at the mock's look. */
    public val size: Float = px * MsdfFont.LEGACY_EM

    /** True for the semibold weight. */
    public val bold: Boolean get() = weight >= 600

    override fun toString(): String = "TypeStyle($px/$weight)"
}

/** A drop shadow: offset below the shape, blur radius in px and an ARGB [color] that carries its opacity. */
public class ShadowStyle(
    public val offsetY: Float,
    public val blur: Float,
    public val color: Int,
)

/** A soft glow of [blur] px at [alpha] (0..1); the color comes from the tint or accent where it is drawn. */
public class GlowStyle(
    public val blur: Float,
    public val alpha: Float,
)
