package com.soulreturns.features.cosmetics.cape

import com.mojang.blaze3d.pipeline.BlendFunction
import com.mojang.blaze3d.pipeline.ColorTargetState
import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.soulreturns.config.gui.render.SoulTextures
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.util.SoulLogger
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.rendertype.LayeringTransform
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.rendertype.TextureTransform
//? if >=26.4 {
/*import com.mojang.renderpearl.api.pipeline.DepthStencilState
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant
*///?}
import net.minecraft.core.ClientAsset
import net.minecraft.resources.Identifier
import net.minecraft.util.Util
import net.minecraft.world.entity.player.PlayerSkin
import org.joml.Matrix4f
import java.nio.file.Files
import java.util.IdentityHashMap

/** One uploaded cape image (a still texture or a whole animation strip): [width] x [height] texels. */
class CapeTexture(val sha: String, val id: Identifier, val width: Int, val height: Int) {
    /** The texture as a skin asset, for the cape and elytra slots of a [PlayerSkin]. */
    val asset = ClientAsset.ResourceTexture(id, id)
    val solid: RenderType = RenderTypes.entityCutoutCull(id)
    val blend: RenderType = RenderTypes.entityTranslucent(id)
    var released = false
}

/**
 * What one cape cosmetic draws with: its params and its loaded texture. Cached per cosmetic, so the per-frame hook
 * allocates nothing; [skinFor] keeps the patched skins it made.
 */
class CapeLook(val cosmeticId: String, val spec: CapeSpec, val texture: CapeTexture) {
    private val skins = IdentityHashMap<PlayerSkin, PlayerSkin>()

    /** [base] with this cape on its cape and elytra slots (so an elytra wears it as it would a Mojang cape). */
    fun skinFor(base: PlayerSkin): PlayerSkin {
        skins[base]?.let { return it }
        if (skins.size > 64) skins.clear()
        return PlayerSkin(base.body(), texture.asset, texture.asset, base.model(), base.secure()).also { skins[base] = it }
    }
}

/**
 * Cape images as textures, render thread only. Loaded from [Cosmetics.assetFile] once per asset hash, checked here
 * whatever the backend allowed (a PNG, frames of 64x32, 128x64 or 256x128, the strip matching the frame count), released
 * a minute after the last frame that drew it. NEAREST sampling like vanilla capes.
 * An animation is one strip on the GPU; the frame is picked by UV (the cloth, the wardrobe) or by a texture matrix
 * (the elytra, [elytraType]), never by uploading.
 */
object CapeTextures {
    private val logger = SoulLogger("Soul/Capes")
    private const val IDLE_MS = 60_000L
    private const val MAX_TEXTURES = 32

    private val textures = IdleCache<String, CapeTexture>(IDLE_MS, MAX_TEXTURES) { release(it) }

    /** Hashes whose image failed, with the revision at the failure: retried after the next bump. */
    private val failed = HashMap<String, Int>()
    private val looks = HashMap<String, CapeLook>()
    private var looksRevision = Int.MIN_VALUE

    /** The animation an uploaded strip is shown with, by texture id (what the elytra's render type is chosen by). */
    private val animations = HashMap<Identifier, CapeAnimation>()
    private val elytraTypes = HashMap<Identifier, ElytraTypes>()

    val loaded: Int get() = textures.size

    /** The look of [cosmetic] when it is a cape whose image is here and valid; null otherwise (draw what vanilla would). */
    fun look(cosmetic: Cosmetic): CapeLook? {
        if (cosmetic.kind != CosmeticKinds.CAPE_TEXTURE) return null
        val rev = Cosmetics.revision
        if (rev != looksRevision) {
            looks.clear()
            looksRevision = rev
        }
        val now = Util.getMillis()
        looks[cosmetic.id]?.let { look ->
            if (!look.texture.released) {
                textures.get(look.texture.sha, now)
                return look
            }
        }
        val spec = CapeSpec.parse(cosmetic.params) ?: return null
        val texture = texture(cosmetic, spec, now) ?: return null
        if (!CapeImage.validStrip(texture.width, texture.height, spec.frames)) return null
        spec.animation?.let { animations[texture.id] = it } ?: animations.remove(texture.id)
        return CapeLook(cosmetic.id, spec, texture).also { looks[cosmetic.id] = it }
    }

    private fun texture(cosmetic: Cosmetic, spec: CapeSpec, now: Long): CapeTexture? {
        val asset = cosmetic.assets[spec.image] ?: return null
        textures.get(asset.sha256, now)?.let { return it }
        if (failed[asset.sha256] == Cosmetics.revision) return null
        if (!RenderSystem.isOnRenderThread()) return null
        val path = Cosmetics.assetFile(cosmetic, spec.image) ?: return null
        return try {
            val bytes = Files.readAllBytes(path)
            val (w, h) = CapeImage.pngSize(bytes) ?: error("not a PNG")
            require(CapeImage.plausible(w, h)) { "${w}x$h is no cape layout (frames of 64x32, 128x64 or 256x128)" }
            val image = NativeImage.read(bytes)
            if (image.width != w || image.height != h) {
                image.close()
                error("decoded ${image.width}x${image.height}, header said ${w}x$h")
            }
            val id = Identifier.fromNamespaceAndPath("soul", "cosmetics/cape/${asset.sha256}")
            SoulTextures.upload(id, { "Soul cape ${asset.sha256.take(12)}" }, image)
            CapeTexture(asset.sha256, id, w, h).also { textures.put(asset.sha256, it, now) }
        } catch (e: Exception) {
            failed[asset.sha256] = Cosmetics.revision
            logger.warn("Cape image ${asset.sha256.take(12)} of ${cosmetic.id} is not usable: ${e.message}")
            null
        }
    }

    private fun release(texture: CapeTexture) {
        texture.released = true
        animations.remove(texture.id)
        elytraTypes.remove(texture.id)?.let { elytraBlends.remove(it.solid) }
        SoulTextures.release(texture.id)
    }

    /** Releases textures nothing drew for a minute. Client tick (the render thread). */
    fun sweep() {
        textures.sweep(Util.getMillis())
    }

    /**
     * The render type vanilla's elytra layer should use for texture [id]: for an animated cape, the strip with a texture
     * matrix that picks the current frame on the GPU; null for anything else (vanilla's own type then).
     */
    @JvmStatic
    fun elytraType(id: Identifier): RenderType? {
        if (id.namespace != "soul") return null
        val animation = animations[id] ?: return null
        return elytraTypes.getOrPut(id) { ElytraTypes(id, animation).also { elytraBlends[it.solid] = it } }.solid
    }

    /**
     * For an animated elytra drawn with [solid] that blends: the next frame's translucent type and its alpha (0..255) as
     * `alpha shl 24`, so the elytra layer can draw it over the frame (a cross-fade like the cloth's); null otherwise.
     */
    @JvmStatic
    fun elytraBlend(solid: RenderType): RenderType? {
        val types = elytraBlends[solid] ?: return null
        return if (types.animation.fade(System.currentTimeMillis()) > 0.1f) types.blend else null
    }

    /** The blend pass's alpha byte for [solid], shifted into place (0 when nothing to blend). */
    @JvmStatic
    fun elytraBlendAlpha(solid: RenderType): Int {
        val types = elytraBlends[solid] ?: return 0
        return (types.animation.fade(System.currentTimeMillis()) * 255f).toInt().coerceIn(0, 255) shl 24
    }

    private val elytraBlends = IdentityHashMap<RenderType, ElytraTypes>()

    /** The two elytra types of one animated strip: the current frame (cutout) and the next one (translucent). */
    private class ElytraTypes(id: Identifier, val animation: CapeAnimation) {
        private val now = Matrix4f()
        private val next = Matrix4f()
        val solid: RenderType = type("soul_cape_elytra", id, elytraPipeline, TextureTransform("soul_cape_frame") { frame(now, 0) })
        val blend: RenderType = type("soul_cape_elytra_blend", id, elytraBlendPipeline, TextureTransform("soul_cape_next_frame") { frame(next, 1) })

        private fun frame(m: Matrix4f, ahead: Int): Matrix4f {
            val f = (animation.frame(System.currentTimeMillis()) + ahead) % animation.frames
            return m.translation(0f, f.toFloat() / animation.frames, 0f).scale(1f, 1f / animation.frames, 1f)
        }

        private fun type(name: String, id: Identifier, pipeline: RenderPipeline, transform: TextureTransform): RenderType =
            RenderType.create(
                name,
                RenderSetup.builder(pipeline)
                    .withTexture("Sampler0", id)
                    .useLightmap()
                    .useOverlay()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                    .setTextureTransform(transform)
                    .affectsCrumbling()
                    .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                    .createRenderSetup(),
            )
    }

    // Vanilla's armor_cutout_no_cull plus the texture matrix the entity shader already supports (APPLY_TEXTURE_MATRIX).
    private val elytraPipeline: RenderPipeline by lazy {
        //? if >=26.4 {
        /*elytraVariant("soul_cape_elytra_animated", ColorTargetState.DEFAULT)
        *///?} else {
        RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("soul", "pipeline/cape_elytra_animated"))
                .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                .withShaderDefine("NO_OVERLAY")
                .withShaderDefine("PER_FACE_LIGHTING")
                .withShaderDefine("APPLY_TEXTURE_MATRIX")
                .withCull(false)
                .build(),
        )
        //?}
    }

    // The same as vanilla's armor_translucent: the next frame fades in over the current one.
    private val elytraBlendPipeline: RenderPipeline by lazy {
        //? if >=26.4 {
        /*elytraVariant("soul_cape_elytra_animated_blend", ColorTargetState(BlendFunction.TRANSLUCENT))
        *///?} else {
        RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("soul", "pipeline/cape_elytra_animated_blend"))
                .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                .withShaderDefine("NO_OVERLAY")
                .withShaderDefine("PER_FACE_LIGHTING")
                .withShaderDefine("APPLY_TEXTURE_MATRIX")
                .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false)
                .build(),
        )
        //?}
    }

    //? if >=26.4 {
    /*// 26.4 builds entity pipelines from a variant (the same defines as above, compiled on first use). Arguments:
    // depth, lighting, OIT, overlay, alpha cutout, back-face culling, glint, emissive, texture matrix, dissolve, additive.
    private fun elytraVariant(name: String, color: ColorTargetState): RenderPipeline =
        RenderPipelines.entity(
            RenderPipelines.EntityParameters(
                EntityRenderPipelineVariant(
                    name, color, DepthStencilState.DEFAULT, EntityRenderPipelineVariant.Lighting.PER_FACE,
                    false, false, true, false, false, false, true, false, false,
                ),
                null,
            ),
        )
    *///?}

    fun clear() {
        textures.clear()
        looks.clear()
        failed.clear()
    }
}
