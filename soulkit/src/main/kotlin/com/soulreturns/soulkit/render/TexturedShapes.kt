package com.soulreturns.soulkit.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.mojang.blaze3d.textures.GpuTextureView
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Textured shapes the blit cannot draw: a texture region mapped onto a rounded rectangle (player faces, rounded
 * thumbnails), sampled with NEAREST so texels stay crisp at any size, with an anti-aliased rim one physical pixel wide
 * (vertex alpha fading out, the texture clamped at the edge). Drawn with vanilla's textured GUI pipeline.
 */
public object TexturedShapes {
    /**
     * Draws the texture region [u0]..[u1], [v0]..[v1] (0..1) of [texture] over ([x0], [y0])-([x1], [y1]) with corner
     * [radius] (0 = square, [SoulPanel.PILL] = circle), tinted by [color] (0xFFFFFFFF = as is). [feather] is one
     * physical pixel in the current pose's units: the width of the anti-aliased rim.
     */
    public fun roundRect(
        g: GuiGraphicsExtractor,
        texture: GpuTextureView,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        radius: Float,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        color: Int,
        feather: Float,
        scissor: ScreenRectangle? = null,
    ) {
        if (x1 <= x0 || y1 <= y0 || (color ushr 24) == 0) return
        val half = min(x1 - x0, y1 - y0) / 2f
        val rr = if (radius < 0f) half else radius.coerceIn(0f, half)
        val steps = if (rr < 0.01f) 0 else ceil(rr / 2f).toInt().coerceIn(2, 8)
        val points = 4 * (steps + 1)
        val px = FloatArray(points)
        val py = FloatArray(points)
        val nx = FloatArray(points)
        val ny = FloatArray(points)
        // Corner centers clockwise from top-left (screen y down), each a quarter turn of points with its outward normal.
        val ccx = floatArrayOf(x0 + rr, x1 - rr, x1 - rr, x0 + rr)
        val ccy = floatArrayOf(y0 + rr, y0 + rr, y1 - rr, y1 - rr)
        val sqx = floatArrayOf(-1f, 1f, 1f, -1f)
        val sqy = floatArrayOf(-1f, -1f, 1f, 1f)
        var k = 0
        for (c in 0 until 4) {
            for (s in 0..steps) {
                if (steps == 0) {
                    // A square corner: the rim's miter runs along the diagonal.
                    px[k] = ccx[c]
                    py[k] = ccy[c]
                    nx[k] = sqx[c]
                    ny[k] = sqy[c]
                } else {
                    val a = PI + c * PI / 2 + (PI / 2) * s / steps
                    val ca = cos(a).toFloat()
                    val sa = sin(a).toFloat()
                    px[k] = ccx[c] + rr * ca
                    py[k] = ccy[c] + rr * sa
                    nx[k] = ca
                    ny[k] = sa
                }
                k++
            }
        }
        val h = feather / 2f
        val du = (u1 - u0) / (x1 - x0)
        val dv = (v1 - v0) / (y1 - y0)
        val clear = color and 0x00FFFFFF
        // Per quad: four vertices of x, y, u, v, color.
        val quads = points * 2
        val xs = FloatArray(quads * 4)
        val ys = FloatArray(quads * 4)
        val us = FloatArray(quads * 4)
        val vs = FloatArray(quads * 4)
        val cs = IntArray(quads * 4)
        var n = 0
        fun v(x: Float, y: Float, c: Int) {
            xs[n] = x
            ys[n] = y
            us[n] = (u0 + (x - x0) * du).coerceIn(min(u0, u1), maxOf(u0, u1))
            vs[n] = (v0 + (y - y0) * dv).coerceIn(min(v0, v1), maxOf(v0, v1))
            cs[n] = c
            n++
        }
        val mx = (x0 + x1) / 2f
        val my = (y0 + y1) / 2f
        for (i in 0 until points) {
            val j = (i + 1) % points
            val ix = px[i] - nx[i] * h
            val iy = py[i] - ny[i] * h
            val jx = px[j] - nx[j] * h
            val jy = py[j] - ny[j] * h
            // The fan from the center (a triangle as a quad with its last vertex repeated), in vanilla's winding.
            v(mx, my, color)
            v(jx, jy, color)
            v(ix, iy, color)
            v(ix, iy, color)
            // The rim: inner edge opaque, outer edge clear.
            v(ix, iy, color)
            v(jx, jy, color)
            v(px[j] + nx[j] * h, py[j] + ny[j] * h, clear)
            v(px[i] + nx[i] * h, py[i] + ny[i] * h, clear)
        }
        val pose = Matrix3x2f(g.pose())
        val bounds = ScreenRectangle(floor(x0 - 1f).toInt(), floor(y0 - 1f).toInt(), ceil(x1 - x0 + 2f).toInt(), ceil(y1 - y0 + 2f).toInt())
            .transformMaxBounds(pose)
        val setup = TextureSetup.singleTexture(texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
        g.guiRenderState.addGuiElement(TexturedPolygonRenderState(pose, xs, ys, us, vs, cs, n, setup, bounds, scissor))
    }
}

/**
 * Textured quads ([TexturedShapes], [KitSprites]): four vertices per quad of position, texture coordinate and color,
 * drawn with [pipe] (sprites take [SoulRenderPipelines.SPRITE]).
 */
internal class TexturedPolygonRenderState(
    private val pose: Matrix3x2fc,
    private val xs: FloatArray,
    private val ys: FloatArray,
    private val us: FloatArray,
    private val vs: FloatArray,
    private val colors: IntArray,
    private val count: Int,
    private val setup: TextureSetup,
    private val bnds: ScreenRectangle,
    private val scissor: ScreenRectangle?,
    private val pipe: GuiRenderPipeline = GuiPipelines.GUI_TEXTURED,
) : GuiElementRenderState {
    private val clipped: ScreenRectangle? = if (scissor == null) bnds else scissor.intersection(bnds)

    override fun buildVertices(vertexConsumer: VertexConsumer) {
        for (i in 0 until count) vertexConsumer.addVertexWith2DPose(pose, xs[i], ys[i]).setUv(us[i], vs[i]).setColor(colors[i])
    }

    override fun pipeline(): GuiRenderPipeline = pipe

    override fun textureSetup(): TextureSetup = setup

    override fun scissorArea(): ScreenRectangle? = scissor

    override fun bounds(): ScreenRectangle? = clipped
}
