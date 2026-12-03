package com.soulreturns.mixin;

import com.soulreturns.features.messages.SoulMessages;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes {@code /msg}, {@code /w}, {@code /tell}, {@code /message} and {@code /r} to a SoulMod user through Soul
 * ({@link SoulMessages#intercept}); every other command, and every case Soul does not take, continues untouched.
 * Before Fabric's message hook (800) and command dispatcher (1000), like the {@code /pv} override.
 */
@Mixin(value = ClientPacketListener.class, priority = 700)
public abstract class DirectMessageCommandMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void soul$directMessage(String command, CallbackInfo ci) {
        if (SoulMessages.intercept(command)) ci.cancel();
    }

    @Inject(method = "sendUnattendedCommand", at = @At("HEAD"), cancellable = true)
    private void soul$unattendedDirectMessage(String command, Screen screen, CallbackInfo ci) {
        if (SoulMessages.intercept(command)) ci.cancel();
    }
}
