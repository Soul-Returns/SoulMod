package com.soulreturns.mixin;

import com.soulreturns.config.ConfigManagerKt;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * "Hide block break particles": the crumbs while a block is mined and the burst when one breaks (level event
 * 2001, also other players' blocks). Only the particle spawns are skipped; the break and hit sounds are played
 * elsewhere (26.3 moved the hit sound into {@code addBreakingBlockEffects}, so there the private particle step is
 * the target).
 */
@Mixin(ClientLevel.class)
public class BlockBreakParticlesMixin {
    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void soul$hideBreakBurst(CallbackInfo ci) {
        if (ConfigManagerKt.getCfg().getGeneral().getHideBlockBreakParticles()) ci.cancel();
    }

    //? if >=26.3 {
    /*@Inject(method = "addBreakingParticles", at = @At("HEAD"), cancellable = true)
    *///?} else {
    @Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
    //?}
    private void soul$hideMiningCrumbs(CallbackInfo ci) {
        if (ConfigManagerKt.getCfg().getGeneral().getHideBlockBreakParticles()) ci.cancel();
    }
}
