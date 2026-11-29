package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.soulreturns.features.cosmetics.name.NameCosmetics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Name cosmetics in the tab list: every entry's name goes through here for both measuring and drawing. */
@Mixin(value = PlayerTabOverlay.class, priority = 1500)
public class NameCosmeticTabListMixin {
    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
    private Component soul$nameCosmetics(Component name, PlayerInfo info) {
        return NameCosmetics.tabName(info, name);
    }
}
