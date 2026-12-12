package com.soulreturns.soulkit.ui

import net.minecraft.client.Minecraft
import kotlin.math.abs
import kotlin.math.roundToInt

/** Physical pixels under the current pose: the anti-aliasing width of free shapes and snapping textures to the grid. */
internal object PixelSnap {
    private fun guiScale(): Float = Minecraft.getInstance().window.guiScale.toFloat()

    /** One physical pixel in the logical units of [d]'s current pose. */
    fun feather(d: KitDraw): Float {
        val s = abs(d.g.pose().m00()) * guiScale()
        return if (s < 1e-4f) 1f else 1f / s
    }

    /** Logical [x] moved onto the nearest whole physical pixel column. */
    fun x(d: KitDraw, x: Float): Float {
        val m = d.g.pose()
        return snap(x, m.m00(), m.m20())
    }

    /** Logical [y] moved onto the nearest whole physical pixel row. */
    fun y(d: KitDraw, y: Float): Float {
        val m = d.g.pose()
        return snap(y, m.m11(), m.m21())
    }

    private fun snap(v: Float, scale: Float, translate: Float): Float {
        if (abs(scale) < 1e-4f) return v
        val gs = guiScale()
        val physical = ((v * scale + translate) * gs).roundToInt()
        return (physical / gs - translate) / scale
    }
}
