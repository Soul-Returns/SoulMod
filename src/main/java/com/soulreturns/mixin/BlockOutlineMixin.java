package com.soulreturns.mixin;

import com.soulreturns.features.qol.BlockOutline;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips vanilla's hover outline while Block outline draws its own ({@link BlockOutline}). */
@Mixin(LevelRenderer.class)
public class BlockOutlineMixin {
    @Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
    private void soul$customOutline(CallbackInfo ci) {
        if (BlockOutline.replaces()) ci.cancel();
    }
}
