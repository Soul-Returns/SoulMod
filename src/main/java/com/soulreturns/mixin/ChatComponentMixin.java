package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.soulreturns.config.ConfigManagerKt;
import com.soulreturns.features.chat.ChatHud;
import com.soulreturns.features.chat.CompactChat;
import com.soulreturns.features.chat.SoulChat;
import com.soulreturns.features.chat.VanillaChatExtras;
import com.soulreturns.util.ChatDisplayFilter;
import com.soulreturns.util.RingList;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Hides a chat line's <em>display</em> when a {@link ChatDisplayFilter} predicate matches (e.g. the
 * combo-overlay's "hide combo messages" option). Every add-to-chat path funnels through this private
 * {@code addMessage}, so cancelling here drops the visible entry — but Fabric's
 * {@code ClientReceiveMessageEvents} already fired in the packet listener, so other mods still see
 * the message. Deliberately display-only (the legacy mod's {@code /party list} suppression pattern).
 *
 * <p>The Soul chat ({@link ChatHud}, {@link SoulChat}) keeps its per-message receive time and channel next to
 * vanilla's history, wraps vanilla's lines at its card's width and scrolls its channel tabs here. With the Soul chat
 * off, vanilla's chat walk shows the open channel tab's lines and scroll, and its graphics access is swapped for one
 * that adds the timestamp column and the copy flash ({@link VanillaChatExtras}).
 *
 * <p>Compact chat ({@link CompactChat}) swaps a repeated message's content for the one with its counter, and the
 * history keeps {@code general.chatHistory} messages instead of 100. The displayed lines live in a {@link RingList}
 * so a rebuild of a long history stays linear (vanilla adds every line at index 0 of an ArrayList).
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow
    @Final
    @Mutable
    private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void soul$ringLines(CallbackInfo ci) {
        trimmedMessages = new RingList<>();
    }

    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void soul$beforeMessage(
        Component contents,
        MessageSignature signature,
        GuiMessageSource source,
        GuiMessageTag tag,
        CallbackInfo ci,
        @Local(argsOnly = true) LocalRef<Component> shown
    ) {
        if (ChatDisplayFilter.shouldHide(contents)) {
            ci.cancel();
            return;
        }
        shown.set(CompactChat.onAdd((ChatComponent) (Object) this, contents));
    }

    @ModifyExpressionValue(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, at = @At(value = "CONSTANT", args = "intValue=100"))
    private int soul$historyLength(int vanilla) {
        return Math.max(vanilla, ConfigManagerKt.getCfg().getGeneral().getChatHistory());
    }

    /** Only new messages reach the history queue (a re-wrap or restore does not), after their lines were added. */
    @Inject(method = "addMessageToQueue", at = @At("HEAD"))
    private void soul$messageArrived(GuiMessage message, CallbackInfo ci) {
        CompactChat.onQueued(message);
        SoulChat.INSTANCE.onMessage((ChatComponent) (Object) this, message);
    }

    @Inject(method = "getWidth()I", at = @At("HEAD"), cancellable = true)
    private void soul$soulChatWidth(CallbackInfoReturnable<Integer> cir) {
        if (SoulChat.INSTANCE.enabled()) {
            cir.setReturnValue(ChatHud.INSTANCE.wrapWidth(getScale()));
        }
    }

    @Inject(method = "scrollChat", at = @At("HEAD"), cancellable = true)
    private void soul$scrollChannelTab(int dir, CallbackInfo ci) {
        if (SoulChat.INSTANCE.scrollTab((ChatComponent) (Object) this, dir)) {
            ci.cancel();
        }
    }

    @Inject(method = "resetChatScroll", at = @At("TAIL"))
    private void soul$resetChannelScroll(CallbackInfo ci) {
        SoulChat.INSTANCE.onScrollReset();
    }

    @Inject(method = "refreshTrimmedMessages", at = @At("TAIL"))
    private void soul$linesRebuilt(CallbackInfo ci) {
        SoulChat.INSTANCE.linesChanged();
    }

    @Inject(method = "clearMessages", at = @At("TAIL"))
    private void soul$cleared(boolean history, CallbackInfo ci) {
        SoulChat.INSTANCE.onCleared();
        CompactChat.onCleared();
    }

    @Inject(
        method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
        at = @At("HEAD")
    )
    private void soul$vanillaChatBegin(
        ChatComponent.ChatGraphicsAccess graphics,
        int screenHeight,
        int ticks,
        ChatComponent.DisplayMode mode,
        CallbackInfo ci,
        @Local(argsOnly = true) LocalRef<ChatComponent.ChatGraphicsAccess> access
    ) {
        access.set(VanillaChatExtras.INSTANCE.begin((ChatComponent) (Object) this, graphics, mode));
    }

    @Inject(
        method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
        at = @At("RETURN")
    )
    private void soul$vanillaChatEnd(CallbackInfo ci) {
        VanillaChatExtras.INSTANCE.end();
    }

    @ModifyExpressionValue(
        method = {
            "forEachLine",
            "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        },
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/components/ChatComponent;trimmedMessages:Ljava/util/List;", opcode = Opcodes.GETFIELD)
    )
    private List<GuiMessage.Line> soul$channelTabLines(List<GuiMessage.Line> lines) {
        return VanillaChatExtras.INSTANCE.lines(lines);
    }

    @ModifyExpressionValue(
        method = {
            "forEachLine",
            "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        },
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/components/ChatComponent;chatScrollbarPos:I", opcode = Opcodes.GETFIELD)
    )
    private int soul$channelTabScroll(int pos) {
        return VanillaChatExtras.INSTANCE.scroll(pos);
    }
}
