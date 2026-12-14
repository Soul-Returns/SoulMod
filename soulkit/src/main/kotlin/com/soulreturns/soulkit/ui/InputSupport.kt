package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Tween
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f

/** A row of tweens, one per item of a multi-part control (hover or selection of each option), resized with the item count. */
internal class ItemTweens {
    private var tweens = arrayOfNulls<Tween>(0)

    /** Makes room for [n] tweens; a new one starts at 1 for the item [lit] and 0 for the others. */
    fun ensure(n: Int, lit: Int) {
        if (tweens.size == n) return
        val old = tweens
        tweens = arrayOfNulls(n)
        for (i in 0 until n) tweens[i] = if (i < old.size) old[i] else Tween(if (i == lit) 1f else 0f)
    }

    operator fun get(i: Int): Tween = tweens[i]!!

    fun running(now: Long): Boolean {
        for (t in tweens) if (t!!.running(now)) return true
        return false
    }
}

/**
 * The pointer's x within a multi-part control, in the node's coordinates, or null when the pointer is not on it. A
 * node held by [force] with hover or press takes its [Forced.pointerX] share of its width as the pointer.
 */
internal fun pointerXOn(d: KitDraw, n: Node): Float? {
    val f = n.forced
    if (f != null) return if (f.hover || f.press) n.x + f.pointerX * n.w else null
    return if (d.hasPointer && n.state.hovered) d.pointerX else null
}

/** [pointerXOn] for y. */
internal fun pointerYOn(d: KitDraw, n: Node): Float? {
    val f = n.forced
    if (f != null) return if (f.hover || f.press) n.y + f.pointerY * n.h else null
    return if (d.hasPointer && n.state.hovered) d.pointerY else null
}

/**
 * The clip for drawing inside the box ([x], [y], [w], [h]) under the current pose and clip, or null when nothing in it
 * can show (allocates: call while recording only, or once per frame in a node drawn every frame). Skip the drawing on
 * null: see [visibleClip]. A node drawing vanilla content of its own (a picture, items) pushes the result on the
 * extractor's scissor stack around it.
 */
public fun KitDraw.clipBox(x: Int, y: Int, w: Int, h: Int): ScreenRectangle? =
    visibleClip(scissor, ScreenRectangle(x, y, w, h).transformMaxBounds(Matrix3x2f(g.pose())))

/**
 * [box] cut to [outer], or null when nothing of it shows: [box] is empty or lies outside [outer]. Callers then skip the
 * drawing, since the GUI renderer throws on a zero-size scissor (a box squeezed to 0 px while the window resizes) and
 * an unclipped fallback would draw outside [outer].
 */
internal fun visibleClip(outer: ScreenRectangle?, box: ScreenRectangle): ScreenRectangle? {
    if (box.width <= 0 || box.height <= 0) return null
    return if (outer == null) box else outer.intersection(box)
}
