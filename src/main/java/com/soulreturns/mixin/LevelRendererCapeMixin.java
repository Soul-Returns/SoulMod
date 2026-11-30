package com.soulreturns.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.cosmetics.cape.CapeCosmetic;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the world's entity pass, where cloth capes move through the world and share the simulation budget. */
@Mixin(LevelRenderer.class)
public class LevelRendererCapeMixin {
    private static final String SUBMIT_ENTITIES =
        "submitEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V";

    @Inject(method = SUBMIT_ENTITIES, at = @At("HEAD"))
    private void soul$capesBegin(PoseStack poseStack, LevelRenderState state, SubmitNodeCollector collector, CallbackInfo ci) {
        CapeCosmetic.beginWorld();
    }

    @Inject(method = SUBMIT_ENTITIES, at = @At("RETURN"))
    private void soul$capesEnd(PoseStack poseStack, LevelRenderState state, SubmitNodeCollector collector, CallbackInfo ci) {
        CapeCosmetic.endWorld();
    }
}
