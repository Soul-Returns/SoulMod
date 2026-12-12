package com.soulreturns.soulkit.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2fc
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * One quad of a design-system part ([Surfaces], [Shadows], [Orb], [PulseDot], [Progress], [Backdrop]): every
 * parameter rides in the vertex data ([SoulPanel.FORMAT]), so parts of any size and color batch. The quad's local
 * coordinates (UV0) are pose units relative to [cx], [cy]; the shaders measure their shapes in them and take one
 * physical pixel from the screen-space derivatives, so a rotated or scaled pose stays correct.
 */
internal abstract class KitQuadState(
    protected val pose: Matrix3x2fc,
    private val scissor: ScreenRectangle?,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
) : GuiElementRenderState {
    private val bounds: ScreenRectangle? =
        run {
            val bx = floor(x0).toInt()
            val by = floor(y0).toInt()
            val b = ScreenRectangle(bx, by, ceil(x1).toInt() - bx, ceil(y1).toInt() - by).transformMaxBounds(pose)
            scissor?.intersection(b) ?: b
        }

    /**
     * Emits the quad ([x0], [y0])-([x1], [y1]) (pose units) with local coordinates relative to ([cx], [cy]); [z] is
     * a free per-quad float (never depth), the rest as [SoulPanel.FORMAT].
     */
    protected fun quad(
        vc: VertexConsumer,
        x0: Float, y0: Float, x1: Float, y1: Float, cx: Float, cy: Float, z: Float,
        color: Int, uv1a: Int, uv1b: Int, uv2a: Int, uv2b: Int, nx: Float, ny: Float, nz: Float, lineWidth: Float,
    ) {
        corner(vc, x0, y0, cx, cy, z, color, uv1a, uv1b, uv2a, uv2b, nx, ny, nz, lineWidth)
        corner(vc, x0, y1, cx, cy, z, color, uv1a, uv1b, uv2a, uv2b, nx, ny, nz, lineWidth)
        corner(vc, x1, y1, cx, cy, z, color, uv1a, uv1b, uv2a, uv2b, nx, ny, nz, lineWidth)
        corner(vc, x1, y0, cx, cy, z, color, uv1a, uv1b, uv2a, uv2b, nx, ny, nz, lineWidth)
    }

    private fun corner(
        vc: VertexConsumer, x: Float, y: Float, cx: Float, cy: Float, z: Float,
        color: Int, uv1a: Int, uv1b: Int, uv2a: Int, uv2b: Int, nx: Float, ny: Float, nz: Float, lineWidth: Float,
    ) {
        val gx = pose.m00() * x + pose.m10() * y + pose.m20()
        val gy = pose.m01() * x + pose.m11() * y + pose.m21()
        vc.addVertex(gx, gy, z)
            .setUv(x - cx, y - cy)
            .setColor(color)
            .setUv1(uv1a, uv1b)
            .setUv2(uv2a, uv2b)
            .setNormal(nx, ny, nz)
            .setLineWidth(lineWidth)
    }

    override fun textureSetup(): TextureSetup = TextureSetup.noTexture()

    override fun scissorArea(): ScreenRectangle? = scissor

    override fun bounds(): ScreenRectangle? = bounds
}

/** Red and green of [argb] as one short, for a color packed into two RG16_SINT halves (as `core/panel.vsh` unpacks). */
internal fun packRg(argb: Int): Int = (argb ushr 8) and 0xFFFF

/** Blue and alpha of [argb] as one short. */
internal fun packBa(argb: Int): Int = ((argb and 0xFF) shl 8) or (argb ushr 24)

/** [argb] with its alpha multiplied by [f] (0..1). */
internal fun fade(argb: Int, f: Float): Int {
    val a = ((argb ushr 24) * f.coerceIn(0f, 1f)).roundToInt()
    return (a shl 24) or (argb and 0xFFFFFF)
}

/**
 * The box ([x0], [y0])-([x1], [y1]) with its edges on whole physical pixels into [out] (x0, y0, x1, y1), like
 * [snapQuad] but for fractional boxes; [snapRight] false keeps the right edge where it is (a progress fill's moving
 * end). Unchanged under a pose that is not axis-aligned.
 */
internal fun snapBox(pose: Matrix3x2fc, x0: Float, y0: Float, x1: Float, y1: Float, out: FloatArray, snapRight: Boolean = true) {
    out[0] = x0
    out[1] = y0
    out[2] = x1
    out[3] = y1
    if (pose.m01() != 0f || pose.m10() != 0f || pose.m00() <= 0f || pose.m11() <= 0f) return
    val gs = Minecraft.getInstance().window.guiScale.toFloat()
    val sx = pose.m00() * gs
    val sy = pose.m11() * gs
    val tx = pose.m20() * gs
    val ty = pose.m21() * gs
    val px0 = pixelEdge(x0 * sx + tx)
    val py0 = pixelEdge(y0 * sy + ty)
    val px1 = if (snapRight) maxOf(pixelEdge(x1 * sx + tx), if (x1 > x0) px0 + 1f else px0) else x1 * sx + tx
    val py1 = maxOf(pixelEdge(y1 * sy + ty), if (y1 > y0) py0 + 1f else py0)
    out[0] = (px0 - tx) / sx
    out[1] = (py0 - ty) / sy
    out[2] = (px1 - tx) / sx
    out[3] = (py1 - ty) / sy
}

/** [x], [y] (pose units) moved onto the nearest physical pixel corner into [out]; unchanged when the pose is not axis-aligned. */
internal fun snapPoint(pose: Matrix3x2fc, x: Float, y: Float, out: FloatArray) {
    out[0] = x
    out[1] = y
    if (pose.m01() != 0f || pose.m10() != 0f || pose.m00() <= 0f || pose.m11() <= 0f) return
    val gs = Minecraft.getInstance().window.guiScale.toFloat()
    val sx = pose.m00() * gs
    val sy = pose.m11() * gs
    val tx = pose.m20() * gs
    val ty = pose.m21() * gs
    out[0] = ((x * sx + tx).roundToInt() - tx) / sx
    out[1] = ((y * sy + ty).roundToInt() - ty) / sy
}

/** The pixel boundary the rasterizer's pixel-center rule rounds a physical edge [v] to. */
private fun pixelEdge(v: Float): Float = ceil(v - 0.5f)

