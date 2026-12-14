package com.soulreturns.soulkit.render

import com.soulreturns.soulkit.SoulKit
import com.soulreturns.soulkit.color.Chroma
import com.soulreturns.soulkit.icon.KitIconAtlas
import com.soulreturns.soulkit.icon.KitIcons
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import net.minecraft.resources.Identifier
import java.util.IdentityHashMap

/**
 * Custom Blaze3D render pipelines for SoulKit UI. Backend-agnostic (compiles for OpenGL + Vulkan).
 *
 * All variants share one SDF shader (`core/round_rect`) and differ only by shader defines, so each
 * (radius / corner-mask / shadow) combination is a per-pipeline token — the GUI batch has no
 * per-element uniform slot, so tokens are the in-batch way to vary rounding. Each is based on vanilla
 * GUI pipeline setup ([GuiPipelines.builder]: standard bind groups + translucent blend + QUADS), overriding the
 * shaders + vertex format (POSITION_TEX_COLOR — the SDF needs a UV channel).
 *
 * Radii / shadow spread / stroke widths are in composable units (they scale with the pose). Every edge's fade is
 * one physical pixel centered on the true boundary, so shapes keep their size and rings their width round the
 * corners. Corner mask bits: 1=top-left, 2=top-right, 4=bottom-right, 8=bottom-left (15 = all).
 *
 * Every pipeline here has a **chroma variant** ([chroma], `CHROMA` define): the render states switch to it for a
 * chroma color ([Chroma]). One more draw call wherever a chroma element sits between plain ones; the plain shaders
 * are unchanged.
 */
public object SoulRenderPipelines {
    // First: every pipeline below registers its chroma variant here while the object initializes.
    private val chromaBuilders = IdentityHashMap<GuiRenderPipeline, () -> GuiRenderPipeline>()
    private val chromaVariants = IdentityHashMap<GuiRenderPipeline, GuiRenderPipeline>()

    // Legacy radii: radiusSmall = 4, radiusMedium = 6.
    /** A filled rounded rectangle of radius 4 ([SoulPanel.SMALL]). */
    public val ROUND_SMALL: GuiRenderPipeline = round("round_small", radius = 4f)

    /** A filled rounded rectangle of radius 6 ([SoulPanel.MEDIUM]). */
    public val ROUND_MEDIUM: GuiRenderPipeline = round("round_medium", radius = 6f)

    /** A filled rounded rectangle of radius 10 ([SoulPanel.LARGE]). */
    public val ROUND_LARGE: GuiRenderPipeline = round("round_large", radius = 10f)

    /** A filled pill: radius half the shorter side. */
    public val ROUND_PILL: GuiRenderPipeline = round("round_pill", pill = true)

    /** Top corners only — nav strip on a rounded card (radiusMedium). */
    public val ROUND_TOP: GuiRenderPipeline = round("round_top", radius = 6f, corners = 0b0011)

    /** Bottom corners only — footer / sidebar-bottom (radiusMedium). */
    public val ROUND_BOTTOM: GuiRenderPipeline = round("round_bottom", radius = 6f, corners = 0b1100)

    /** Bottom-left corner only — sidebar (legacy CornerRounding.BottomLeft). */
    public val ROUND_BL: GuiRenderPipeline = round("round_bl", radius = 6f, corners = 0b1000)

    /** Bottom-right corner only — body footer (meets the card's bottom-right corner). */
    public val ROUND_BR: GuiRenderPipeline = round("round_br", radius = 6f, corners = 0b0100)

    /**
     * Soft outer glow / shadow. Draw behind the content, expanded by the spread (2 px) all around; the SDF fades over
     * that spread outside the (inset) shape. An accent color gives a thin glow; black with a downward offset a drop
     * shadow. Radius matches the card (12).
     */
    public val ROUND_GLOW: GuiRenderPipeline = round("round_glow", radius = 12f, shadow = true, spread = 2f)

    /**
     * Rounded outlines (the SDF's edge band, inside the quad): stroke width / corner radius in the name. Rings that pair
     * with a fill or another shape go through [SoulPanel], which takes any radius. A 2 px ring of radius 10.
     */
    public val STROKE_2_R10: GuiRenderPipeline = round("stroke_2_r10", radius = 10f, stroke = 2f)

    /** A 1 px pill outline. */
    public val STROKE_1_PILL: GuiRenderPipeline = round("stroke_1_pill", pill = true, stroke = 1f)

    /** A 2 px rounded ring of radius 7 (a cell's 4 + 3 px outside it), dashed with a 7 px period. */
    public val DASH_2_R7: GuiRenderPipeline = round("dash_2_r7", radius = 7f, stroke = 2f, dash = 7f)

    /**
     * [SoulPanel]: a fill and an optional (gradient) ring of any radius in one quad, every parameter in the vertex data
     * ([SoulPanel.FORMAT], 40 bytes a vertex against 24) instead of a define, so all panels share this one pipeline.
     * Chroma is resolved in the shader per color, so it has no chroma variant.
     */
    internal val PANEL: GuiRenderPipeline =
        GuiPipelines.register(
            GuiPipelines.builder()
                .withLocation(loc("panel", false))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/panel"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/panel"))
                .withVertexBinding(0, SoulPanel.FORMAT)
                .build(),
        )

    /** [Surfaces], [Progress] and [PulseDot]: fill, hairline ring, top highlight and radial light ([SoulPanel.FORMAT]). */
    internal val SURFACE: GuiRenderPipeline = kit("surface")

    /** [Shadows]: a rounded box or disc convolved with a Gaussian ([SoulPanel.FORMAT]). */
    internal val SHADOW: GuiRenderPipeline = kit("shadow")

    /** [Orb]: the brand orb's shaded disc ([SoulPanel.FORMAT]). */
    internal val ORB: GuiRenderPipeline = kit("orb")

    /** [Backdrop]'s radial dim ([SoulPanel.FORMAT]). */
    internal val BACKDROP: GuiRenderPipeline = kit("backdrop")

    /** [KitIcons][com.soulreturns.soulkit.icon.KitIcons]: line icons from the distance atlas, any size and stroke width. */
    internal val ICON: GuiRenderPipeline =
        GuiPipelines.register(
            GuiPipelines.texturedBuilder()
                .withLocation(loc("kit_icon", false))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/kit_icon"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/kit_icon"))
                .withVertexBinding(0, KitIcons.FORMAT)
                .withShaderDefine("TEXELS_PER_UNIT", KitIconAtlas.TEXELS_PER_UNIT)
                .withShaderDefine("STROKE_RANGE", KitIconAtlas.STROKE_RANGE)
                .withShaderDefine("FILL_OFFSET", KitIconAtlas.FILL_OFFSET)
                .withShaderDefine("FILL_RANGE", KitIconAtlas.FILL_RANGE)
                .build(),
        )

    /**
     * The pipelines of one terminal-cell shape: [fill] the cell, [under] a fill 1 px inside it with the ring's inner
     * radius + 1 (it sits under [ring], concentric), [ring] a 2 px outline inside the cell's edge, [dash] the same ring
     * dashed (period about 7 px, stretched to fit, one dash centered on every corner arc).
     */
    public class CellStyle internal constructor(radius: Float, name: String, fill: GuiRenderPipeline? = null, ring: GuiRenderPipeline? = null) {
        /** The cell's fill. */
        public val fill: GuiRenderPipeline = fill ?: round("cell_fill_$name", radius = radius)

        /** A fill 1 px inside the cell, under [ring]. */
        public val under: GuiRenderPipeline = round("cell_under_$name", radius = radius - 1f)

        /** A 2 px outline inside the cell's edge. */
        public val ring: GuiRenderPipeline = ring ?: round("cell_ring_$name", radius = radius, stroke = 2f)

        /** [ring], dashed. */
        public val dash: GuiRenderPipeline = round("cell_dash_$name", radius = radius, stroke = 2f, dashp = 7f)
    }

    private val CELL_R10 = CellStyle(10f, "r10", fill = ROUND_LARGE, ring = STROKE_2_R10)
    private val CELL_R14 = CellStyle(14f, "r14")
    private val CELL_R17 = CellStyle(17f, "r17")

    /** The cell shape for a cell of [size] Soul px: the corner radius is about 0.29 of the size (14 on 48), from fixed variants. */
    public fun cellStyle(size: Int): CellStyle = if (size < 44) CELL_R10 else if (size < 54) CELL_R14 else CELL_R17

    /**
     * MSDF text pipeline — samples the Inter MSDF atlas (Sampler0) for crisp glyphs at any scale.
     * Based on GUI_TEXTURED_SNIPPET (POSITION_TEX_COLOR + standard UBOs + SAMPLER0 + translucent),
     * swapping in the MSDF shaders.
     */
    public val MSDF_TEXT: GuiRenderPipeline = withChroma { chroma -> msdf("msdf_text", soft = false, chroma) }

    /** [MSDF_TEXT] with a soft edge (the glyph's whole distance band), stacked at offsets for glows. */
    public val MSDF_SOFT: GuiRenderPipeline = withChroma { chroma -> msdf("msdf_soft", soft = true, chroma) }

    /**
     * Sprites ([KitSprites]): vanilla's textured GUI pipeline (POSITION_TEX_COLOR, Sampler0, translucent) under
     * SoulKit's own shaders, `core/msdf_text` (a copy of vanilla's `position_tex_color` vertex shader) and
     * `core/kit_sprite` (a copy of its fragment shader). Server resource packs override vanilla's core shaders, and
     * sprites are often their textures: Hypixel's Ravengard pack re-places every GUI quad drawn with vanilla's
     * `position_tex_color` whose texture has a marker texel at (0, 0) (its menu buttons and overlays), so such a sprite
     * drawn through vanilla's pipeline lands where the pack puts it, not in its box. SoulKit's shaders are its own.
     */
    public val SPRITE: GuiRenderPipeline = withChroma { chroma ->
        var b =
            GuiPipelines.texturedBuilder()
                .withLocation(loc("kit_sprite", chroma))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/msdf_text"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, if (chroma) "core/chroma_textured" else "core/kit_sprite"))
        if (chroma) b = b.withShaderDefine("CHROMA")
        GuiPipelines.register(b.build())
    }

    // ---------------------------------------------------------------- chroma variants

    init {
        // Vanilla's GUI pipelines, for Soul's shapes and fills (ShapeRenderState, Chroma.fill) and tinted textures.
        chromaBuilders[GuiPipelines.GUI] = {
            GuiPipelines.register(
                GuiPipelines.builder()
                    .withLocation(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "pipeline/chroma_gui"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/chroma_gui"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/chroma_gui"))
                    .build(),
            )
        }
        chromaBuilders[GuiPipelines.GUI_TEXTURED] = {
            GuiPipelines.register(
                GuiPipelines.texturedBuilder()
                    .withLocation(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "pipeline/chroma_textured"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/msdf_text"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/chroma_textured"))
                    .withShaderDefine("CHROMA")
                    .build(),
            )
        }
    }

    /**
     * Builds a pipeline with [build]`(false)` and remembers [build]`(true)` as its chroma variant (the same shaders with
     * the `CHROMA` define and its own location), created and registered the first time something draws in chroma
     * with it, so variants nobody uses never compile.
     */
    public fun withChroma(build: (chroma: Boolean) -> GuiRenderPipeline): GuiRenderPipeline {
        val base = build(false)
        chromaBuilders[base] = { build(true) }
        return base
    }

    /**
     * The chroma variant of [base] (see [Chroma]), or null when it has none: the caller then draws [Chroma.flatten]ed.
     * Render thread only (render states resolve it while the GUI is extracted).
     */
    public fun chroma(base: GuiRenderPipeline): GuiRenderPipeline? =
        chromaVariants[base] ?: chromaBuilders[base]?.invoke()?.also { chromaVariants[base] = it }

    /** `name` plus `_chroma` for the chroma variant: every registered pipeline needs its own location. */
    private fun loc(name: String, chroma: Boolean): Identifier =
        Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "pipeline/" + name + if (chroma) "_chroma" else "")

    private fun msdf(name: String, soft: Boolean, chroma: Boolean): GuiRenderPipeline {
        var b =
            GuiPipelines.texturedBuilder()
                .withLocation(loc(name, chroma))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/msdf_text"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/msdf_text"))
        if (soft) b = b.withShaderDefine("SOFT")
        if (chroma) b = b.withShaderDefine("CHROMA")
        return GuiPipelines.register(b.build())
    }

    /** A design-system part's pipeline: shader `core/kit_<name>`, every parameter in [SoulPanel.FORMAT]'s vertex data. */
    private fun kit(name: String): GuiRenderPipeline =
        GuiPipelines.register(
            GuiPipelines.builder()
                .withLocation(loc("kit_$name", false))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/kit_$name"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/kit_$name"))
                .withVertexBinding(0, SoulPanel.FORMAT)
                .build(),
        )

    private fun round(
        name: String,
        radius: Float = 0f,
        pill: Boolean = false,
        corners: Int = 15,
        shadow: Boolean = false,
        spread: Float = 0f,
        stroke: Float = 0f,
        dash: Float = 0f,
        dashp: Float = 0f,
    ): GuiRenderPipeline = withChroma { chroma ->
        var b =
            GuiPipelines.builder()
                .withLocation(loc(name, chroma))
                .withVertexShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/round_rect"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(SoulKit.MOD_ID, "core/round_rect"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
        b =
            if (pill) {
                b.withShaderDefine("PILL")
            } else {
                b.withShaderDefine("RADIUS", radius).withShaderDefine("CORNERS", corners)
            }
        if (shadow) b = b.withShaderDefine("SHADOW").withShaderDefine("SPREAD", spread)
        if (stroke > 0f) b = b.withShaderDefine("STROKE", stroke)
        if (dash > 0f) b = b.withShaderDefine("DASH", dash)
        if (dashp > 0f) b = b.withShaderDefine("DASHP", dashp)
        if (chroma) b = b.withShaderDefine("CHROMA")
        GuiPipelines.register(b.build())
    }
}
