package com.soulreturns.soulkit.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Soft shadows and glows ([SoulRenderPipelines.SHADOW], shader `core/kit_shadow`): a rounded box or disc convolved
 * with a Gaussian, computed per pixel (exact along x with erf, integrated along y), so blurs of any size up to well
 * past 130 px cost one quad. Blur follows CSS `box-shadow`: the Gaussian's standard deviation is half the blur. The
 * whole blurred shape is drawn, also under the box: callers draw it before the surface it belongs to.
 */
public object Shadows {
    /**
     * A CSS `box-shadow` (outer) of the box ([x0], [y0])-([x1], [y1]) with corner [radius] ([SoulPanel.PILL] for a
     * pill): [color] blurred by [blur], moved by ([offsetX], [offsetY]), the shape grown by [spread] first (its
     * radius too, as CSS does).
     */
    public fun box(
        g: GuiGraphicsExtractor,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        radius: Float,
        blur: Float,
        color: Int,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        spread: Float = 0f,
        scissor: ScreenRectangle? = null,
    ) {
        val hw = (x1 - x0) * 0.5f + spread
        val hh = (y1 - y0) * 0.5f + spread
        if (hw <= 0f || hh <= 0f) return
        val r = if (radius < 0f) min(hw, hh) else (radius + spread).coerceIn(0f, min(hw, hh))
        add(g, (x0 + x1) * 0.5f + offsetX, (y0 + y1) * 0.5f + offsetY, hw, hh, r, blur * 0.5f, color, scissor)
    }

    /** A soft disc of [radius] at ([cx], [cy]) in [color], blurred by [blur] (CSS `box-shadow` blur): glows, lights. */
    public fun circle(g: GuiGraphicsExtractor, cx: Float, cy: Float, radius: Float, blur: Float, color: Int, scissor: ScreenRectangle? = null) {
        if (radius <= 0f) return
        add(g, cx, cy, radius, radius, radius, blur * 0.5f, color, scissor)
    }

    /** A disc blurred with standard deviation [sigma] (CSS `filter: blur(sigma)`), for [Backdrop]'s lights. */
    internal fun disc(g: GuiGraphicsExtractor, cx: Float, cy: Float, radius: Float, sigma: Float, color: Int) {
        if (radius <= 0f) return
        add(g, cx, cy, radius, radius, radius, sigma, color, null)
    }

    private fun add(g: GuiGraphicsExtractor, cx: Float, cy: Float, hw: Float, hh: Float, r: Float, sigma: Float, color: Int, scissor: ScreenRectangle?) {
        if ((color ushr 24) == 0) return
        g.guiRenderState.addGuiElement(ShadowRenderState(Matrix3x2f(g.pose()), cx, cy, hw, hh, r, sigma.coerceAtLeast(0f), color, scissor))
    }
}

/**
 * One [Shadows] quad: the shape plus three standard deviations (and a pixel) all round. Vertex data
 * ([SoulPanel.FORMAT], unpacked by `core/kit_shadow.vsh`): Color the color, UV1 the shape's half size and UV2 its
 * corner radius and the standard deviation, all in quarter pixels.
 */
private class ShadowRenderState(
    pose: Matrix3x2fc,
    private val cx: Float,
    private val cy: Float,
    private val hw: Float,
    private val hh: Float,
    private val r: Float,
    private val sigma: Float,
    private val color: Int,
    scissor: ScreenRectangle?,
) : KitQuadState(pose, scissor, cx - hw - reach(sigma), cy - hh - reach(sigma), cx + hw + reach(sigma), cy + hh + reach(sigma)) {
    override fun buildVertices(vc: VertexConsumer) {
        val e = reach(sigma)
        quad(
            vc, cx - hw - e, cy - hh - e, cx + hw + e, cy + hh + e, cx, cy, 0f, color,
            quarter(hw), quarter(hh), quarter(r), quarter(sigma), 0f, 0f, 0f, 0f,
        )
    }

    private fun quarter(v: Float): Int = (v * 4f).roundToInt().coerceIn(0, 32767)

    override fun pipeline(): GuiRenderPipeline = SoulRenderPipelines.SHADOW
}

/** How far a blur with standard deviation [sigma] reaches past its shape: three deviations and a pixel. */
private fun reach(sigma: Float): Float = sigma * 3f + 1f
