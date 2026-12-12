package com.soulreturns.soulkit.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.roundToInt

/**
 * Glass surfaces: a window or a tile in one quad ([SoulRenderPipelines.SURFACE], shader `core/kit_surface`). Layers,
 * bottom to top as CSS paints them: the fill over the whole rounded box, the top highlight (CSS `inset 0 1px 0`: a
 * hairline along the inside of the top edge that follows the corner arcs and thins out down the sides), the hairline
 * ring inside the edge (CSS `inset 0 0 0 1px`), then the radial light in [tint] around a point: a soft circle over the
 * fill (`radial-gradient(230px circle, rgba(tint, .15), transparent 65%)`) and a brighter one on the hairline band
 * (`radial-gradient(170px circle, rgba(tint, .9), transparent 70%)` masked to the 1 px ring), both times the light
 * amount. Hairlines are whole physical pixels, at least one, so they stay crisp at fractional UI scales.
 */
public object Surfaces {
    /**
     * Draws a surface over ([x0], [y0])-([x1], [y1]) with corner [radius] ([SoulPanel.PILL] for a pill): [fill],
     * [ring] (hairline), [highlight] (top highlight), and the radial light in [tint] (its alpha is ignored) at
     * ([lightX], [lightY]) relative to the box's top-left, [light] 0..1 (a hover fading in). Zero colors and zero
     * light skip their layers.
     */
    public fun draw(
        g: GuiGraphicsExtractor,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radius: Float,
        fill: Int,
        ring: Int = 0,
        highlight: Int = 0,
        tint: Int = 0,
        light: Float = 0f,
        lightX: Float = 0f,
        lightY: Float = 0f,
        scissor: ScreenRectangle? = null,
    ) {
        if (x1 <= x0 || y1 <= y0) return
        if ((fill ushr 24) == 0 && (ring ushr 24) == 0 && (highlight ushr 24) == 0 && light <= 0f) return
        g.guiRenderState.addGuiElement(
            SurfaceRenderState(
                Matrix3x2f(g.pose()), x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), true, true, radius,
                fill, ring, if ((ring ushr 24) == 0) 0f else 1f, highlight, tint, light, lightX, lightY, scissor,
            ),
        )
    }
}

/** Progress bars: a track and a fill of the same shape, the fill as long as the fraction. */
public object Progress {
    /**
     * Draws a bar over ([x0], [y0])-([x1], [y1]): [track] across the whole box and [fill] from the left over
     * [fraction] (0..1) of it, both with corner [radius] (a pill by default; the fill keeps its own corners, so a
     * short fill rounds off like CSS's `width: n%` bar). The fill's end is not snapped to pixels, so an animated
     * fraction moves smoothly.
     */
    public fun bar(
        g: GuiGraphicsExtractor,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        fraction: Float,
        track: Int,
        fill: Int,
        radius: Float = SoulPanel.PILL,
        scissor: ScreenRectangle? = null,
    ) {
        if (x1 <= x0 || y1 <= y0) return
        val pose = Matrix3x2f(g.pose())
        if ((track ushr 24) != 0) {
            g.guiRenderState.addGuiElement(
                SurfaceRenderState(pose, x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), true, true, radius, track, 0, 0f, 0, 0, 0f, 0f, 0f, scissor),
            )
        }
        val f = fraction.coerceIn(0f, 1f)
        if (f <= 0f || (fill ushr 24) == 0) return
        val end = x0 + (x1 - x0) * f
        g.guiRenderState.addGuiElement(
            SurfaceRenderState(pose, x0.toFloat(), y0.toFloat(), end, y1.toFloat(), true, f >= 1f, radius, fill, 0, 0f, 0, 0, 0f, 0f, 0f, scissor),
        )
    }
}

/** The mock's live dot (`.dot`): a small disc and the CSS `pulse` ring growing out of it. */
public object PulseDot {
    /** How far the ring grows past the dot (CSS `0 0 0 6px`). */
    private const val SPREAD = 6f

    /** The ring's starting alpha (CSS `rgba(t, .6)`). */
    private const val ALPHA = 0.6f

    /**
     * Draws a dot of [radius] at ([cx], [cy]) in [color] and, for [phase] in 0..1 (one 2 s CSS `pulse` cycle; from
     * `Motion.loop`), the ring: from 0 to 6 px wide and from .6 alpha to clear by 70 % of the cycle, eased like CSS
     * `ease`, then nothing until the cycle restarts. [phase] below 0: the dot alone (reduced motion).
     */
    public fun draw(g: GuiGraphicsExtractor, cx: Float, cy: Float, radius: Float, color: Int, phase: Float, scissor: ScreenRectangle? = null) {
        if (radius <= 0f || (color ushr 24) == 0) return
        val pose = Matrix3x2f(g.pose())
        if (phase in 0f..1f && phase < 0.7f) {
            val e = com.soulreturns.soulkit.motion.Easings.EASE.ease(phase / 0.7f)
            val w = SPREAD * e
            val ringColor = fade(color, ALPHA * (1f - e))
            if (w > 0f && (ringColor ushr 24) != 0) {
                val r = radius + w
                g.guiRenderState.addGuiElement(
                    SurfaceRenderState(pose, cx - r, cy - r, cx + r, cy + r, false, false, SoulPanel.PILL, 0, ringColor, w, 0, 0, 0f, 0f, 0f, scissor),
                )
            }
        }
        g.guiRenderState.addGuiElement(
            SurfaceRenderState(pose, cx - radius, cy - radius, cx + radius, cy + radius, false, false, SoulPanel.PILL, color, 0, 0f, 0, 0, 0f, 0f, 0f, scissor),
        )
    }
}

/**
 * One [Surfaces]/[Progress]/[PulseDot] quad. Vertex data ([SoulPanel.FORMAT], unpacked by `core/kit_surface.vsh`):
 * Color fill, UV1 ring, UV2 highlight (both RGBA8 packed into two shorts), Normal the tint's RGB, Position.z the
 * light's center (two 12-bit fields of half pixels relative to the quad center), LineWidth radius * 2 (255 = pill),
 * light * 255 and ring width * 4, one byte each, as a whole number.
 */
internal class SurfaceRenderState(
    pose: Matrix3x2fc,
    private val x0: Float,
    private val y0: Float,
    private val x1: Float,
    private val y1: Float,
    private val snap: Boolean,
    private val snapRight: Boolean,
    private val radius: Float,
    private val fill: Int,
    private val ring: Int,
    private val ringWidth: Float,
    private val highlight: Int,
    private val tint: Int,
    private val light: Float,
    private val lightX: Float,
    private val lightY: Float,
    scissor: ScreenRectangle?,
) : KitQuadState(pose, scissor, x0, y0, x1, y1) {
    override fun buildVertices(vc: VertexConsumer) {
        val q = BOX
        if (snap) snapBox(pose, x0, y0, x1, y1, q, snapRight) else { q[0] = x0; q[1] = y0; q[2] = x1; q[3] = y1 }
        val cx = (q[0] + q[2]) * 0.5f
        val cy = (q[1] + q[3]) * 0.5f
        val r2 = if (radius < 0f) 255 else (radius.coerceIn(0f, 127f) * 2f).roundToInt().coerceAtMost(254)
        val lit = (light.coerceIn(0f, 1f) * 255f).roundToInt()
        val w4 = if ((ring ushr 24) == 0) 0 else (ringWidth.coerceIn(0f, 63.75f) * 4f).roundToInt()
        val packed = (r2 + 256 * lit + 65536 * w4).toFloat()
        val lx = ((x0 + lightX - cx) * 2f).roundToInt().coerceIn(-2048, 2047) + 2048
        val ly = ((y0 + lightY - cy) * 2f).roundToInt().coerceIn(-2048, 2047) + 2048
        val z = (lx * 4096 + ly).toFloat()
        quad(
            vc, q[0], q[1], q[2], q[3], cx, cy, z, fill, packRg(ring), packBa(ring), packRg(highlight), packBa(highlight),
            ((tint ushr 16) and 0xFF) / 255f, ((tint ushr 8) and 0xFF) / 255f, (tint and 0xFF) / 255f, packed,
        )
    }

    override fun pipeline(): GuiRenderPipeline = SoulRenderPipelines.SURFACE

    private companion object {
        /** [snapBox]'s output: vertices are built on the render thread only. */
        val BOX = FloatArray(4)
    }
}
