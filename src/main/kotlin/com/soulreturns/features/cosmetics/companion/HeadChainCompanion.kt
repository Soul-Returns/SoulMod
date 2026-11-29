package com.soulreturns.features.cosmetics.companion

import com.google.common.collect.ImmutableMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.model.geom.EntityModelSet
import net.minecraft.client.model.`object`.skull.SkullModelBase
import net.minecraft.client.renderer.PlayerSkinRenderCache
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.util.Util
import net.minecraft.world.entity.Avatar
import net.minecraft.world.item.component.ResolvableProfile
import net.minecraft.world.level.block.SkullBlock
import net.minecraft.world.phys.Vec3
import java.util.Base64
import java.util.UUID

/**
 * Renderer of kind `head_chain_companion` (rule://cosmetics, "Companions"): a row of player heads floating at a
 * fixed spot beside a player, wiggling sideways. Extraction ([extract], `AvatarRendererCompanionMixin`) puts the
 * parsed spec into the player's render state; submission ([submit], `LivingEntityRendererCompanionMixin`) draws
 * it in the player's frame, so it follows the interpolated position and body yaw and is culled with the player.
 * Render thread only.
 */
object HeadChainCompanion {
    @JvmField
    val KEY: RenderStateDataKey<HeadChainSpec> = RenderStateDataKey.create { "soul:head_chain_companion" }

    private val INVALID = Any()
    private var revision = Int.MIN_VALUE
    private val specs = HashMap<String, Any>()
    private val profiles = HashMap<String, ResolvableProfile>()
    private var modelSet: EntityModelSet? = null
    private var model: SkullModelBase? = null
    private val local = FloatArray(3)

    @JvmStatic
    fun extract(avatar: Avatar, state: AvatarRenderState) {
        val cosmetic = Cosmetics.equipped(avatar.uuid, CosmeticSlots.COMPANION) ?: return
        if (cosmetic.kind != CosmeticKinds.HEAD_CHAIN || state.isInvisible || state.isSpectator) return
        state.setData(KEY, spec(cosmetic) ?: return)
    }

    /** [pose] is at the player's feet plus [renderOffset] (the sneak dip), which the companion does not take. */
    @JvmStatic
    fun submit(spec: HeadChainSpec, state: LivingEntityRenderState, renderOffset: Vec3, pose: PoseStack, collector: SubmitNodeCollector) {
        val mc = Minecraft.getInstance()
        val skins = mc.playerSkinRenderCache()
        // Both textures or nothing: never a Steve head while a skin downloads.
        val headType = renderType(skins, spec.head) ?: return
        val bodyType = if (spec.segments > 1) renderType(skins, spec.body) ?: return else headType
        val model = model(mc) ?: return
        val time = Util.getMillis()
        // The skull model is 0.5 blocks; scale it to the spec's head size.
        val k = spec.headSize / 0.5f
        pose.pushPose()
        pose.translate(-renderOffset.x, -renderOffset.y, -renderOffset.z)
        // As LivingEntityRenderer: afterwards +X is the player's right and -Z their facing.
        pose.mulPose(Axis.YP.rotationDegrees(180f - state.bodyRot))
        for (i in 0 until spec.segments) {
            spec.segment(i, time, local)
            pose.pushPose()
            pose.translate(local[0], local[1], -local[2])
            pose.scale(k, k, k)
            pose.translate(0f, -0.25f, 0f)
            pose.scale(-1f, -1f, 1f)
            SkullBlockRenderer.submitSkull(0f, pose, collector, state.lightCoords, model, if (i == 0) headType else bodyType, state.outlineColor, null)
            pose.popPose()
        }
        pose.popPose()
    }

    /** The parsed spec of [cosmetic] when it is this kind, else null (the wardrobe puts it on its own preview state). */
    fun specOf(cosmetic: Cosmetic?): HeadChainSpec? = if (cosmetic?.kind == CosmeticKinds.HEAD_CHAIN) spec(cosmetic) else null

    private fun spec(cosmetic: Cosmetic): HeadChainSpec? {
        val rev = Cosmetics.revision
        if (rev != revision) {
            specs.clear()
            profiles.clear()
            revision = rev
        }
        specs[cosmetic.id]?.let { return it as? HeadChainSpec }
        val parsed = HeadChainSpec.parse(cosmetic.params)
        specs[cosmetic.id] = parsed ?: INVALID
        return parsed
    }

    /** The skull render type of a loaded texture, null while it downloads (or failed). Same path as a worn player head. */
    private fun renderType(skins: PlayerSkinRenderCache, hash: String): RenderType? =
        skins.lookup(profiles.getOrPut(hash) { profile(hash) }).getNow(null)?.orElse(null)?.renderType()

    // Same profile shape and id scheme as HeadSkins.profileJson, so the item icons and this share one download.
    internal fun profile(hash: String): ResolvableProfile {
        val value = Base64.getEncoder()
            .encodeToString("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/$hash\"}}}".toByteArray())
        val id = UUID.nameUUIDFromBytes("soul-head:$hash".toByteArray())
        return ResolvableProfile.createResolved(GameProfile(id, "", PropertyMap(ImmutableMultimap.of("textures", Property("textures", value)))))
    }

    private fun model(mc: Minecraft): SkullModelBase? {
        val set = mc.entityModels
        model?.let { if (set === modelSet) return it }
        return SkullBlockRenderer.createModel(set, SkullBlock.Types.PLAYER).also {
            model = it
            modelSet = set
        }
    }
}
