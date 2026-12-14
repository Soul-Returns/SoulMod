package com.soulreturns.soulkit.scale

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** How [PixelScale] turns a scale into a whole number. */
public enum class PixelRounding {
    /** The nearest whole number, halves up (1.5 -> 2, 1.25 -> 1). */
    NEAREST,

    /** The whole number below: never larger than the UI scale (1.75 -> 1). */
    DOWN,

    /** The whole number above: never smaller than the UI scale (1.25 -> 2). */
    UP,
}

/**
 * Whole-pixel scales for pixel art. SoulKit draws at its UI scale ([SoulUi.scale], 1-6 in quarter steps), so one
 * logical px is 1.25 or 1.5 physical px on many monitors: a texture pixel then covers one screen pixel here and two
 * there, and pixel art (sprites, Minecraft's font) looks uneven. Pixel snapping draws a subtree at the UI scale
 * rounded to a whole number ([snap]) instead, with its origin on a physical pixel, so every logical px is exactly N
 * screen pixels.
 *
 * **With the UI-scale setting**: the setting still decides the size; snapping only rounds it ([PixelRounding]).
 * At a whole UI scale (1, 2, 3) nothing changes. At 1.5 with [PixelRounding.NEAREST] a snapped screen draws at 2: it
 * looks a third larger than the SoulKit screens around it and fits fewer logical px (its tree is laid out in
 * `physical / 2`). Minecraft's GUI Scale plays no part, as everywhere in SoulKit.
 *
 * - A screen: `override val pixelScale` in [com.soulreturns.soulkit.ui.KitScreen] (or
 *   [com.soulreturns.soulkit.ui.KitHost.pixelScale]); layout, drawing and input all use the snapped scale.
 * - A HUD element or any drawing code: [push] before drawing, pop after; size the element's box with [ratio].
 */
public object PixelScale {
    /** [scale] (physical px per unit) as a whole number by [rounding], at least 1. A hair off a whole number counts as it. */
    public fun snap(scale: Float, rounding: PixelRounding = PixelRounding.NEAREST): Int {
        if (!(scale > 0f)) return 1
        val n = if (rounding == PixelRounding.DOWN) {
            floor(scale + EPS).toInt()
        } else if (rounding == PixelRounding.UP) {
            ceil(scale - EPS).toInt()
        } else {
            floor(scale + 0.5f).toInt()
        }
        return n.coerceAtLeast(1)
    }

    /** What content drawn at [scale] is multiplied by when snapped: `snap(scale) / scale` (1 for a whole scale). */
    public fun ratio(scale: Float, rounding: PixelRounding = PixelRounding.NEAREST): Float =
        if (!(scale > 0f)) 1f else snap(scale, rounding) / scale

    /** The UI scale snapped: physical px per logical px on a pixel-snapped screen. */
    public fun uiScale(rounding: PixelRounding = PixelRounding.NEAREST): Int = snap(SoulUi.scale, rounding)

    /** The pose factor of a pixel-snapped screen (the snapped counterpart of [SoulUi.factor]). */
    public fun factor(rounding: PixelRounding = PixelRounding.NEAREST): Float = uiScale(rounding) / guiScale()

    /**
     * Pushes a pose onto [g] under which one unit of the current pose is a whole number of physical px ([snap] of what
     * it is now) and the current origin sits on a physical pixel; returns the factor applied ([ratio]), by which the
     * content's size in the outer units grows. Always pushes: pop it after drawing. A rotated, skewed or mirrored pose
     * cannot snap and is pushed unchanged (returns 1).
     */
    public fun push(g: GuiGraphicsExtractor, rounding: PixelRounding = PixelRounding.NEAREST): Float {
        val pose = g.pose()
        pose.pushMatrix()
        val sx = pose.m00()
        val sy = pose.m11()
        if (pose.m01() != 0f || pose.m10() != 0f || sx <= 0f || abs(sx - sy) > EPS * sx) return 1f
        val gs = guiScale()
        val tx = pose.m20()
        val ty = pose.m21()
        pose.translate((originOnPixel(tx, gs) - tx) / sx, (originOnPixel(ty, gs) - ty) / sy)
        val k = ratio(sx * gs, rounding)
        pose.scale(k, k)
        return k
    }

    /** GUI coordinate [v] moved onto the nearest physical pixel edge at [guiScale] physical px per GUI px. */
    internal fun originOnPixel(v: Float, guiScale: Float): Float = (v * guiScale).roundToInt() / guiScale

    private fun guiScale(): Float = Minecraft.getInstance().window.guiScale.toFloat().coerceAtLeast(1f)

    private const val EPS = 1e-3f
}
