package com.soulreturns.mixin;

import com.soulreturns.features.mining.GhostVision;
import net.minecraft.client.renderer.entity.CreeperRenderer;
import net.minecraft.client.renderer.entity.state.CreeperRenderState;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ghost Vision: marks the Mist's ghosts in their render state ({@link GhostVision#extract}). */
@Mixin(CreeperRenderer.class)
public class CreeperRendererGhostMixin {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/monster/Creeper;Lnet/minecraft/client/renderer/entity/state/CreeperRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$markGhost(Creeper creeper, CreeperRenderState state, float partialTick, CallbackInfo ci) {
        GhostVision.extract(creeper, state);
    }
}
