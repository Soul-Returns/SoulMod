package com.soulreturns.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.cosmetics.cape.CapeCosmetic;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Remembers the pose at the player's feet before the model's rotations ({@link CapeCosmetic#captureHead}): the cloth
 * cape lives in that frame. AvatarRenderer does not override submit, hence this target.
 */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererCapeMixin {
    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("HEAD")
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void soul$captureCapeFrame(
        LivingEntityRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        CameraRenderState camera,
        CallbackInfo ci
    ) {
        if (state.getData(CapeCosmetic.KEY) == null) return;
        CapeCosmetic.captureHead(state, poseStack, ((EntityRenderer) (Object) this).getRenderOffset(state));
    }
}
