package com.soulreturns.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.cosmetics.companion.HeadChainCompanion;
import com.soulreturns.features.cosmetics.companion.HeadChainSpec;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a player's companion cosmetic next to it ({@link HeadChainCompanion#submit}). The pose here is the
 * player's feet (plus its render offset), before the model's rotations, so the companion keeps its spot when
 * the player swims, flies or sleeps. AvatarRenderer does not override submit, hence this target.
 */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererCompanionMixin {
    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("HEAD")
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void soul$submitCompanion(
        LivingEntityRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        CameraRenderState camera,
        CallbackInfo ci
    ) {
        if (!(state instanceof AvatarRenderState)) return;
        HeadChainSpec spec = state.getData(HeadChainCompanion.KEY);
        if (spec == null) return;
        HeadChainCompanion.submit(spec, state, ((EntityRenderer) (Object) this).getRenderOffset(state), poseStack, collector);
    }
}
