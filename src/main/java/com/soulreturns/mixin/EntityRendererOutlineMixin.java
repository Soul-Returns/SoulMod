package com.soulreturns.mixin;

import com.soulreturns.features.slayer.PackmasterTarget;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Soul's entity outlines (Packmaster Soul target): a non-zero outline color makes vanilla draw the glow outline. */
@Mixin(EntityRenderer.class)
public class EntityRendererOutlineMixin {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
        at = @At("TAIL")
    )
    private void soul$outline(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        int color = PackmasterTarget.outlineColor(entity);
        if (color == PackmasterTarget.HIDE_OUTLINE) state.outlineColor = 0;
        else if (color != 0) state.outlineColor = color;
    }
}
