package com.soulreturns.mixin;

import com.soulreturns.features.chat.ChatHud;
import com.soulreturns.features.chat.SoulChat;
import com.soulreturns.util.ChatDisplayFilter;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides a chat line's <em>display</em> when a {@link ChatDisplayFilter} predicate matches (e.g. the
 * combo-overlay's "hide combo messages" option). Every add-to-chat path funnels through this private
 * {@code addMessage}, so cancelling here drops the visible entry — but Fabric's
 * {@code ClientReceiveMessageEvents} already fired in the packet listener, so other mods still see
 * the message. Deliberately display-only (the legacy mod's {@code /party list} suppression pattern).
 *
 * <p>The Soul chat ({@link ChatHud}, {@link SoulChat}) keeps its per-message receive time and channel next to
 * vanilla's history, wraps vanilla's lines at its card's width and scrolls its channel tabs here.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void soul$hideFilteredMessages(
        Component contents,
        MessageSignature signature,
        GuiMessageSource source,
        GuiMessageTag tag,
        CallbackInfo ci
    ) {
        if (ChatDisplayFilter.shouldHide(contents)) {
            ci.cancel();
        }
    }

    /** Only new messages reach the history queue (a re-wrap or restore does not), after their lines were added. */
    @Inject(method = "addMessageToQueue", at = @At("HEAD"))
    private void soul$messageArrived(GuiMessage message, CallbackInfo ci) {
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
    }
}
