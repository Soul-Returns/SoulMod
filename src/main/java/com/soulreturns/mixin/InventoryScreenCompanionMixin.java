package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.companion.HeadChainCompanion;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No companion on the inventory's player preview: it floats beside the player, so the preview's scissor box cut
 * it into a stray dark sliver at the box's edge.
 */
@Mixin(InventoryScreen.class)
public class InventoryScreenCompanionMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
    private static void soul$noCompanionInPreview(LivingEntity entity, CallbackInfoReturnable<EntityRenderState> cir) {
        cir.getReturnValue().setData(HeadChainCompanion.KEY, null);
    }
}
