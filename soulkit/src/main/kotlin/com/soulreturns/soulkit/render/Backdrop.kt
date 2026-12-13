package com.soulreturns.soulkit.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc

/**
 * The scrim behind a SoulKit window (the mock's `.d-scrim`, minus the blur the host applies): a radial dim
 * (`radial-gradient(120% 90% at 50% 38%, rgba(9, 11, 18, .34), rgba(3, 4, 8, .74))`, shader `core/kit_backdrop`) and
 * two drifting lights, 900 px discs blurred by 130 px at opacity .2: one at left 6 %, top -30 %, the other at right
 * 2 %, bottom -40 %, each moving by `translate(180px, 110px) scale(1.15)` and back (CSS `ease-in-out`, 26 s and 34 s,
 * the second starting at the far end).
 */
public object Backdrop {
    private const val LIGHT = 900f
    private const val BLUR = 130f
    private const val OPACITY = 0.2f

    /**
     * Draws the scrim over (0, 0)-([width], [height]) in the current pose. [timeMs] drives the drift and is the only
     * input to it (pass a fixed 0 with reduced motion); [colorA] and [colorB] color the two lights (their alpha is
     * ignored); [alpha] 0..1 fades the whole scrim (an opening screen). [worldDim] adds a flat black of that opacity
     * under the radial dim: the mock's dim was tuned over a dark scene, and over a daylight world the sky would
     * otherwise stay brighter than the window ([WORLD_DIM] is SoulKit's value when a world is behind the screen).
     * [lights] false leaves the two colored lights out (a scrim over the world without a tint).
     */
    public fun draw(g: GuiGraphicsExtractor, width: Int, height: Int, timeMs: Long, colorA: Int, colorB: Int, alpha: Float = 1f, worldDim: Float = 0f, lights: Boolean = true) {
        val a = alpha.coerceIn(0f, 1f)
        if (a <= 0f || width <= 0 || height <= 0) return
        if (worldDim > 0f) g.fill(0, 0, width, height, fade(OPAQUE, worldDim.coerceAtMost(1f) * a))
        g.guiRenderState.addGuiElement(DimRenderState(Matrix3x2f(g.pose()), width.toFloat(), height.toFloat(), fade(DIM_CENTER, a), fade(DIM_EDGE, a)))
        if (!lights) return
        val w = width.toFloat()
        val h = height.toFloat()
        light(g, w * 0.06f, h * -0.30f, drift(timeMs, 26_000L, false), colorA, a)
        light(g, w - w * 0.02f - LIGHT, h + h * 0.40f - LIGHT, drift(timeMs, 34_000L, true), colorB, a)
    }

    private fun light(g: GuiGraphicsExtractor, left: Float, top: Float, e: Float, color: Int, a: Float) {
        val scale = 1f + 0.15f * e
        val half = LIGHT * 0.5f
        // CSS filters blur in the element's own space, so the transform's scale grows the blur too.
        Shadows.disc(g, left + half + 180f * e, top + half + 110f * e, half * scale, BLUR * scale, fade(color or OPAQUE, OPACITY * a))
    }

    /** CSS `alternate` (or `alternate-reverse`) iterations of [periodMs] each, eased with `ease-in-out`, at [timeMs]. */
    private fun drift(timeMs: Long, periodMs: Long, reverse: Boolean): Float {
        val cycle = Math.floorMod(timeMs, 2 * periodMs)
        var p = (if (cycle < periodMs) cycle else 2 * periodMs - cycle).toFloat() / periodMs
        if (reverse) p = 1f - p
        return com.soulreturns.soulkit.motion.Easings.EASE_IN_OUT.ease(p)
    }

    /** The extra flat dim over a world (see [draw]): sky at the screen's edge ends near the window's own brightness. */
    public const val WORLD_DIM: Float = 0.4f

    private const val OPAQUE = 0xFF000000.toInt()
    private const val DIM_CENTER = 0x57090B12 // rgba(9, 11, 18, .34)
    private const val DIM_EDGE = 0xBD030408.toInt() // rgba(3, 4, 8, .74)
}

/**
 * The radial dim. Local coordinates are the ellipse's: (x - 50 %) / 120 %, (y - 38 %) / 90 % of the screen, so
 * the shader's gradient position is just their length. Color the center color, UV1 the edge color (packed).
 */
private class DimRenderState(
    pose: Matrix3x2fc,
    private val w: Float,
    private val h: Float,
    private val center: Int,
    private val edge: Int,
) : KitQuadState(pose, null, 0f, 0f, w, h) {
    override fun buildVertices(vc: VertexConsumer) {
        val sx = 1f / (1.2f * w)
        val sy = 1f / (0.9f * h)
        val cx = 0.5f * w
        val cy = 0.38f * h
        vertex(vc, 0f, 0f, cx, cy, sx, sy)
        vertex(vc, 0f, h, cx, cy, sx, sy)
        vertex(vc, w, h, cx, cy, sx, sy)
        vertex(vc, w, 0f, cx, cy, sx, sy)
    }

    private fun vertex(vc: VertexConsumer, x: Float, y: Float, cx: Float, cy: Float, sx: Float, sy: Float) {
        val gx = pose.m00() * x + pose.m10() * y + pose.m20()
        val gy = pose.m01() * x + pose.m11() * y + pose.m21()
        vc.addVertex(gx, gy, 0f)
            .setUv((x - cx) * sx, (y - cy) * sy)
            .setColor(center)
            .setUv1(packRg(edge), packBa(edge))
            .setUv2(0, 0)
            .setNormal(0f, 0f, 0f)
            .setLineWidth(0f)
    }

    override fun pipeline(): GuiRenderPipeline = SoulRenderPipelines.BACKDROP
}
