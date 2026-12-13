package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Shapes
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A placeholder block for content that is still loading: a soft rounded block with a light band sweeping across it.
 * Every skeleton of a tree shimmers in one wave (the band's position is taken across the whole tree), so a column of
 * them reads as one loading card. Motion reduced: the block alone. Without a fixed width it takes [fraction] of the
 * width it is offered (a shorter last line of text).
 */
public class Skeleton(
    /** Corner radius ([SoulPanel.PILL] for a circle or pill). */
    public val corner: Float,
    /** Share of the offered width taken when no width is set. */
    public val fraction: Float,
) : Node() {
    init {
        label = "Loading"
    }

    override val radius: Float get() = corner

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(if (maxW >= UNBOUNDED) NATURAL_W else (maxW * fraction.coerceIn(0f, 1f)).toInt(), LINE_H)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun dynamic(now: Long): Boolean = !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val x1 = x + w
        val y1 = y + h
        d.panel(x, y, x1, y1, corner, d.theme.surfaceControl)
        if (Motion.reduced) return
        val span = (tree?.width ?: w) + BAND * 2
        val center = -BAND + Motion.loop(PERIOD_MS, d.now) * span
        // The band is a stack of thin slices of the block's own shape, brightest in the middle.
        val step = BAND / SLICES
        for (i in 0 until SLICES) {
            val s0 = (center - BAND / 2f + i * step).toInt()
            val s1 = (center - BAND / 2f + (i + 1) * step).toInt()
            if (s1 <= x || s0 >= x1 || s1 <= s0) continue
            val k = 1f - abs((i + 0.5f) / SLICES * 2f - 1f)
            SoulPanel.slice(d.g, x, y, x1, y1, corner, maxOf(s0, x), y, minOf(s1, x1), y1, d.color(SHINE, PEAK * k * k), d.scissor)
        }
    }

    private companion object {
        const val NATURAL_W = 120
        const val LINE_H = 10
        const val BAND = 140f
        const val SLICES = 10
        const val PEAK = 0.07f
        const val PERIOD_MS = 1600L
        const val SHINE = 0xFFFFFFFF.toInt()
    }
}

/**
 * A spinner: [DOTS] dots on a circle in [tint], a bright head running round and the tail fading out behind it. Motion
 * reduced: the dots stand still in the same fade.
 */
public class Spinner(
    /** Diameter in px. */
    public val size: Int,
    /** The dots' color, or null for the theme's accent. */
    public val tint: Int?,
) : Node() {
    init {
        label = "Loading"
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun dynamic(now: Long): Boolean = !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        draw(d, x + w / 2f, y + h / 2f, size, tint ?: d.theme.accent)
    }

    /** Shared constants. */
    public companion object {
        /** Dots on the circle. */
        public const val DOTS: Int = 8

        /** Draws a spinner of diameter [size] centered on ([cx], [cy]) in [color], for nodes that show one over their own content. */
        public fun draw(d: KitDraw, cx: Float, cy: Float, size: Int, color: Int) {
            val dot = maxOf(1.2f, size * 0.09f)
            val r = size / 2f - dot - 0.5f
            val head = Motion.loop(PERIOD_MS, d.now) * DOTS
            val shapes = Shapes(PixelSnap.feather(d))
            for (i in 0 until DOTS) {
                // How far behind the head this dot is, in dots (0 = the head).
                val behind = ((head - i) % DOTS + DOTS) % DOTS
                val a = 1f - behind / DOTS
                val angle = 2 * PI * i / DOTS
                shapes.disc(cx + r * sin(angle).toFloat(), cy - r * cos(angle).toFloat(), dot, d.color(color, 0.15f + 0.85f * a * a))
            }
            shapes.submit(d.g, d.scissor)
        }

        private const val PERIOD_MS = 900L
    }
}

/** A skeleton block of [w] x [h] px (AUTO: the offered width) with corner [radius]. */
public fun KitBuilder.skeleton(w: Int = AUTO, h: Int = 10, radius: Float = Tokens.Radius.KBD, fraction: Float = 1f): Skeleton =
    add(Skeleton(radius, fraction).also { it.width = w; it.height = h })

/** A round skeleton of [size] px (a face or icon still loading). */
public fun KitBuilder.skeletonCircle(size: Int): Skeleton = skeleton(size, size, SoulPanel.PILL)

/** [lines] skeleton lines of text in a column, the last one [lastLine] of the width (a paragraph still loading). */
public fun KitBuilder.skeletonLines(lines: Int = 3, lineHeight: Int = 9, gap: Int = 7, lastLine: Float = 0.6f): Flex =
    column(gap = gap) {
        for (i in 0 until lines) {
            val last = i == lines - 1 && lines > 1
            val s = skeleton(h = lineHeight, radius = Tokens.Radius.KBD, fraction = if (last) lastLine else 1f)
            if (last) s.alignSelf = Align.START
        }
    }

/** A spinner of [size] px in [tint] (null: the accent). */
public fun KitBuilder.spinner(size: Int = 18, tint: Int? = null): Spinner = add(Spinner(size, tint))
