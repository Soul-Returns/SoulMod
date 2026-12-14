package com.soulreturns.devbridge.mixin;

import com.soulreturns.devbridge.PacketHook;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla skips the bytes of a custom payload on a channel nobody registered. While the bridge observes packets,
 * copy them first (without moving the reader) so the packet line can show them.
 */
@Mixin(DiscardedPayload.class)
public abstract class DiscardedPayloadMixin {
    @Unique
    private static final ThreadLocal<byte[]> soulBridge$pending = new ThreadLocal<>();

    @Inject(method = "lambda$codec$1", at = @At("HEAD"))
    private static void soulBridge$copyBytes(int maxSize, Identifier id, FriendlyByteBuf buf, CallbackInfoReturnable<DiscardedPayload> cir) {
        if (!PacketHook.getObserving()) return;
        int length = Math.max(0, Math.min(buf.readableBytes(), maxSize));
        byte[] bytes = new byte[length];
        buf.getBytes(buf.readerIndex(), bytes);
        soulBridge$pending.set(bytes);
    }

    @Inject(method = "lambda$codec$1", at = @At("RETURN"))
    private static void soulBridge$rememberBytes(int maxSize, Identifier id, FriendlyByteBuf buf, CallbackInfoReturnable<DiscardedPayload> cir) {
        byte[] bytes = soulBridge$pending.get();
        if (bytes == null) return;
        soulBridge$pending.remove();
        PacketHook.rememberDiscarded(cir.getReturnValue(), bytes);
    }
}
