package com.soulreturns.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.mining.GhostVision;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ghost Vision: a marked ghost is drawn as Soul's ghost model ({@link GhostVision#submit}) and vanilla's submit
 * (invisible body, charge swirl layer) is skipped. Ghosts carry no name tag, so nothing else is lost.
 */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererGhostMixin {
    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void soul$submitGhost(
        LivingEntityRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        CameraRenderState camera,
        CallbackInfo ci
    ) {
        if (GhostVision.submit(state, poseStack, collector)) ci.cancel();
    }
}
