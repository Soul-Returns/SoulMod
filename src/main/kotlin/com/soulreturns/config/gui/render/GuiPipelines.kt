package com.soulreturns.config.gui.render

import com.mojang.blaze3d.pipeline.RenderPipeline
import net.minecraft.client.renderer.RenderPipelines
//? if >=26.4 {
/*import com.mojang.blaze3d.pipeline.BlendFunction
import com.mojang.blaze3d.pipeline.ColorTargetState
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.renderer.BindGroupLayouts
*///?}

/**
 * The pipeline type GUI drawing takes: a [RenderPipeline] up to 26.3, from 26.4 a `GuiPipeline` (a pipeline plus
 * the sort key the GUI batches by). Soul code names this type, so it reads the same on every version.
 */
//? if >=26.4 {
/*typealias GuiRenderPipeline = GuiPipeline
*///?} else {
typealias GuiRenderPipeline = RenderPipeline
//?}

/** Vanilla's GUI pipelines and the builders Soul's own GUI pipelines start from. */
object GuiPipelines {
    //? if >=26.4 {
    /*val GUI: GuiRenderPipeline = GuiPipeline.DEFAULT
    val GUI_TEXTURED: GuiRenderPipeline = GuiPipeline.TEXTURED
    val GUI_TEXTURED_PREMULTIPLIED_ALPHA: GuiRenderPipeline = GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA

    // 26.3's GUI_SNIPPET minus shaders and vertex format; 26.4 builds it inline in RenderPipelines.gui.
    private val SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .buildSnippet()

    /** Vanilla's untextured GUI pipeline setup: `core/gui`, POSITION_COLOR, translucent quads. */
    fun builder(): RenderPipeline.Builder =
        RenderPipeline.builder(SNIPPET).withVertexShader("core/gui").withFragmentShader("core/gui")
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)

    /** Vanilla's textured GUI pipeline setup: `core/position_tex_color`, Sampler0, POSITION_TEX_COLOR. */
    fun texturedBuilder(): RenderPipeline.Builder =
        RenderPipeline.builder(SNIPPET).withVertexShader("core/position_tex_color").withFragmentShader("core/position_tex_color")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)

    /** [pipeline] ready for GUI drawing. 26.4 has no registry for late pipelines: it compiles on first use. */
    fun register(pipeline: RenderPipeline): GuiRenderPipeline = GuiPipeline.of { pipeline }
    *///?} else {
    val GUI: GuiRenderPipeline = RenderPipelines.GUI
    val GUI_TEXTURED: GuiRenderPipeline = RenderPipelines.GUI_TEXTURED
    val GUI_TEXTURED_PREMULTIPLIED_ALPHA: GuiRenderPipeline = RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA

    /** Vanilla's untextured GUI pipeline setup: `core/gui`, POSITION_COLOR, translucent quads. */
    fun builder(): RenderPipeline.Builder = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)

    /** Vanilla's textured GUI pipeline setup: `core/position_tex_color`, Sampler0, POSITION_TEX_COLOR. */
    fun texturedBuilder(): RenderPipeline.Builder = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)

    /** [pipeline] ready for GUI drawing, registered so the shader manager precompiles it. */
    fun register(pipeline: RenderPipeline): GuiRenderPipeline = RenderPipelines.register(pipeline)
    //?}
}
