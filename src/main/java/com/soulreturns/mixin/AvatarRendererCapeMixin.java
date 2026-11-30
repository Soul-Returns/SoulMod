package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.cape.CapeCosmetic;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Puts a player's cape cosmetic on its render state ({@link CapeCosmetic#extract}). Priority 1500: after other mods'
 * changes in the same hook, so a Soul cape replaces any other cape for its wearer only.
 */
@Mixin(value = AvatarRenderer.class, priority = 1500)
public class AvatarRendererCapeMixin {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$extractCape(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        CapeCosmetic.extract(avatar, state);
    }
}
