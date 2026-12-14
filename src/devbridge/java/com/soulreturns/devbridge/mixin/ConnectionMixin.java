package com.soulreturns.devbridge.mixin;

import com.soulreturns.devbridge.Gate;
import com.soulreturns.devbridge.PacketHook;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The bridge's packet tap ({@link PacketHook}): every packet the client's connection receives (where a bundle is still
 * one packet: the lone pings the clock counts) and every packet it is about to send. Observe only; never cancels or
 * changes a packet.
 */
@Mixin(Connection.class)
public abstract class ConnectionMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void soulBridge$inbound(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
        if (Gate.on) PacketHook.inbound((Connection) (Object) this, packet);
    }

    @Inject(method = "doSendPacket", at = @At("HEAD"))
    private void soulBridge$outbound(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (Gate.on) PacketHook.outbound((Connection) (Object) this, packet);
    }
}
