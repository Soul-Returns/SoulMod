package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.companion.HeadChainCompanion;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//? if >=26.4 {
/*import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.world.entity.Entity;
*///?} else {
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
//?}

/**
 * No companion on the inventory's player preview: it floats beside the player, so the preview's scissor box cut
 * it into a stray dark sliver at the box's edge. From 26.4 every entity portrait (inventory, Soul's previews, the
 * player options screen) builds its render state in EntityPortraitWidget.
 */
//? if >=26.4 {
/*@Mixin(EntityPortraitWidget.class)
public class InventoryScreenCompanionMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
    private static void soul$noCompanionInPreview(Entity entity, CallbackInfoReturnable<EntityRenderState> cir) {
        cir.getReturnValue().setData(HeadChainCompanion.KEY, null);
    }
}
*///?} else {
@Mixin(InventoryScreen.class)
public class InventoryScreenCompanionMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
    private static void soul$noCompanionInPreview(LivingEntity entity, CallbackInfoReturnable<EntityRenderState> cir) {
        cir.getReturnValue().setData(HeadChainCompanion.KEY, null);
    }
}
//?}
