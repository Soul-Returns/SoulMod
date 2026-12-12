package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.soulreturns.features.slayer.PackmasterTarget;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Faded entities (Packmaster Soul: the wolves not to hit): drawn like an invisible mob seen by a spectator, vanilla's
 * translucent body path, at {@link PackmasterTarget#fadeTint()} instead of vanilla's 15% alpha.
 */
@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererFadeMixin {
    /** Vanilla's tint for a translucent (invisible but shown) body: 0x26FFFFFF. */
    private static final int VANILLA_TRANSLUCENT = 654311423;

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$fade(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (PackmasterTarget.fade(entity, state)) {
            state.isInvisible = true;
            state.isInvisibleToPlayer = false;
        }
    }

    @ModifyExpressionValue(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "CONSTANT", args = "intValue=" + VANILLA_TRANSLUCENT)
    )
    private int soul$fadeAlpha(int original, @Local(argsOnly = true) LivingEntityRenderState state) {
        return PackmasterTarget.isFaded(state) ? PackmasterTarget.fadeTint() : original;
    }

    @ModifyExpressionValue(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getModelTint(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)I")
    )
    private int soul$tint(int original, @Local(argsOnly = true) LivingEntityRenderState state) {
        return PackmasterTarget.modelTint(state, original);
    }
}
