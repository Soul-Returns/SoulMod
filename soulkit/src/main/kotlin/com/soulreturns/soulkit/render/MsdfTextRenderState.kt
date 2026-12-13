package com.soulreturns.soulkit.render

import com.soulreturns.soulkit.color.Chroma
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2fc

/**
 * A single GUI element that draws a laid-out run of MSDF glyph quads (one string) with the
 * [SoulRenderPipelines.MSDF_TEXT] pipeline + the Inter atlas texture. Emits POSITION_TEX_COLOR
 * vertices (position + atlas UV + color) per glyph. A chroma [color] ([Chroma]) draws with the pipeline's chroma
 * variant: each glyph quad shows its own window of the screen-space rainbow. With a [fade], each vertex's opacity
 * follows it (a scrolled row's edges).
 */
public class MsdfTextRenderState(
    private val pipeline: GuiRenderPipeline,
    private val textureSetup: TextureSetup,
    private val pose: Matrix3x2fc,
    private val quads: List<Quad>,
    private val color: Int,
    private val scissor: ScreenRectangle?,
    private val bnds: ScreenRectangle?,
    private val fade: EdgeFade? = null,
) : GuiElementRenderState {
    /** One glyph: screen rect (x0,y0)-(x1,y1) + atlas UV rect (u0,v0)-(u1,v1). */
    public class Quad(
        /** Left edge, in the pose's units. */
        public val x0: Float,
        /** Top edge. */
        public val y0: Float,
        /** Right edge. */
        public val x1: Float,
        /** Bottom edge. */
        public val y1: Float,
        /** Atlas u at the left edge (0..1). */
        public val u0: Float,
        /** Atlas v at the top edge. */
        public val v0: Float,
        /** Atlas u at the right edge. */
        public val u1: Float,
        /** Atlas v at the bottom edge. */
        public val v1: Float,
    )

    /** The chroma variant, when [color] is chroma and [pipeline] has one. */
    private val chromaPipeline: GuiRenderPipeline? = if (Chroma.isChroma(color)) SoulRenderPipelines.chroma(pipeline) else null

    /** Emits four vertices (position, atlas UV, color) per glyph quad. */
    override fun buildVertices(vertexConsumer: VertexConsumer) {
        if (chromaPipeline != null) {
            val slope = Chroma.slope()
            val phase = Chroma.phase()
            for (q in quads) {
                Chroma.vertex(vertexConsumer, pose, q.x0, q.y0, slope, phase).setUv(q.u0, q.v0).setColor(color)
                Chroma.vertex(vertexConsumer, pose, q.x0, q.y1, slope, phase).setUv(q.u0, q.v1).setColor(color)
                Chroma.vertex(vertexConsumer, pose, q.x1, q.y1, slope, phase).setUv(q.u1, q.v1).setColor(color)
                Chroma.vertex(vertexConsumer, pose, q.x1, q.y0, slope, phase).setUv(q.u1, q.v0).setColor(color)
            }
            return
        }
        val c = if (Chroma.isChroma(color) && quads.isNotEmpty()) Chroma.flatten(color, pose, quads[0].x0, quads[0].y0) else color
        val f = fade
        for (q in quads) {
            val c0 = if (f == null) c else f.apply(c, q.x0)
            val c1 = if (f == null) c else f.apply(c, q.x1)
            vertexConsumer.addVertexWith2DPose(pose, q.x0, q.y0).setUv(q.u0, q.v0).setColor(c0)
            vertexConsumer.addVertexWith2DPose(pose, q.x0, q.y1).setUv(q.u0, q.v1).setColor(c0)
            vertexConsumer.addVertexWith2DPose(pose, q.x1, q.y1).setUv(q.u1, q.v1).setColor(c1)
            vertexConsumer.addVertexWith2DPose(pose, q.x1, q.y0).setUv(q.u1, q.v0).setColor(c1)
        }
    }

    /** The pipeline it was made with, or that pipeline's chroma variant for a chroma color. */
    override fun pipeline(): GuiRenderPipeline = chromaPipeline ?: pipeline

    /** The texture setup it was made with (the font atlas). */
    override fun textureSetup(): TextureSetup = textureSetup

    /** The scissor it was made with, or null. */
    override fun scissorArea(): ScreenRectangle? = scissor

    /** The bounds it was made with. */
    override fun bounds(): ScreenRectangle? = bnds
}
