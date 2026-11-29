package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.companion.HeadChainCompanion;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carries a player's companion cosmetic into its render state ({@link HeadChainCompanion#extract}). */
@Mixin(AvatarRenderer.class)
public class AvatarRendererCompanionMixin {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$extractCompanion(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        HeadChainCompanion.extract(avatar, state);
    }
}
