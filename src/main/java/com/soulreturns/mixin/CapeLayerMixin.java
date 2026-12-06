package com.soulreturns.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.cosmetics.cape.CapeCosmetic;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The cloth cape replaces vanilla's cape plate for a Soul cape's wearer ({@link CapeCosmetic#submit}). The draw is taken
 * over at vanilla's own submitModel call, after every vanilla check (invisible, cape part off, elytra worn) and its
 * chest-armor offset; the layer's pushed pose is popped before cancelling. Without a Soul cape vanilla runs untouched.
 */
@Mixin(CapeLayer.class)
public class CapeLayerMixin {
    private static final String SUBMIT =
        "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V";

    @Inject(method = SUBMIT, at = @At("HEAD"))
    private void soul$captureCapeRoot(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
        CapeCosmetic.captureRoot(state, poseStack);
    }

    @Inject(
        method = SUBMIT,
        at = @At(
            value = "INVOKE",
            //? if >=26.3 {
            /*target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;III)V"
            *///?} else {
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"
            //?}
        ),
        cancellable = true
    )
    private void soul$submitClothCape(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
        if (CapeCosmetic.submit(state, poseStack, collector, light)) {
            poseStack.popPose();
            ci.cancel();
        }
    }
}
