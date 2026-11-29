package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.name.NameCosmetics;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Name cosmetics on the nametag above a player's head: the extracted {@code nameTag} (vanilla's visibility
 * rules already applied, Hypixel's team prefix/suffix included) is swapped for a decorated copy when its
 * player wears a glint or badge. Late priority so other mods' nametag changes made in the same hook come first.
 */
@Mixin(value = AvatarRenderer.class, priority = 1500)
public class NameCosmeticAvatarRendererMixin {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$nameCosmetics(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (state.nameTag != null) state.nameTag = NameCosmetics.nameTag(entity, state.nameTag);
    }
}
