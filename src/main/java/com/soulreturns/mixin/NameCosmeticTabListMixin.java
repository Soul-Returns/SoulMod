package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.soulreturns.features.cosmetics.name.NameCosmetics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Name cosmetics in the tab list, at the one call in {@code extractRenderState} whose result is both measured
 * and drawn. Not on {@code getNameForDisplay}'s return: a cancellable {@code @Inject} at that RETURN (Waypointer
 * cancels on every call) returns before any later return-value hook runs, and other mods read tab lines through
 * that method, which must not see the badge.
 */
@Mixin(PlayerTabOverlay.class)
public class NameCosmeticTabListMixin {
    // 26.4 measures and draws the list in extractContents.
    @WrapOperation(
        //? if >=26.4 {
        /*method = "extractContents",
        *///?} else {
        method = "extractRenderState",
        //?}
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;getNameForDisplay(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;"
        )
    )
    private Component soul$nameCosmetics(PlayerTabOverlay overlay, PlayerInfo info, Operation<Component> original) {
        return NameCosmetics.tabName(info, original.call(overlay, info));
    }
}
