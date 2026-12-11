package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.soulreturns.features.chat.ChatHud;
import com.soulreturns.features.chat.SoulChat;
import com.soulreturns.features.chat.VanillaChatExtras;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The open chat. While the Soul chat is on ({@link ChatHud}) its card replaces vanilla's message list and the input
 * bar's backdrop, a left click picks a channel tab, the cog or the clickable text under the cursor in its layout, and
 * vanilla's handling of that click (links, commands, suggestions, insertions, the restrictions screen) runs as usual.
 * Off, vanilla draws its chat (with {@link VanillaChatExtras}' stamps and channel filter, {@code ChatComponentMixin})
 * and the tab row goes above it; a left click on a tab or the cog is taken before vanilla looks for clickable text.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void soul$soulChatInit(CallbackInfo ci) {
        ChatHud.INSTANCE.onChatInit((ChatScreen) (Object) this);
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V")
    )
    private void soul$inputBackdrop(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
        if (!SoulChat.INSTANCE.enabled()) original.call(graphics, x0, y0, x1, y1, color);
    }

    // 26.4's chat reads the pointer from the extractor.
    @WrapOperation(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            //? if >=26.4 {
            /*target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"
            *///?} else {
            target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"
            //?}
        )
    )
    //? if >=26.4 {
    /*private void soul$drawChat(ChatComponent chat, GuiGraphicsExtractor graphics, Font font, int ticks,
                               ChatComponent.DisplayMode mode, boolean insertions, Operation<Void> original) {
        if (SoulChat.INSTANCE.enabled()) {
            ChatHud.INSTANCE.drawOpen(graphics, (ChatScreen) (Object) this, graphics.mouseX(), graphics.mouseY());
        } else {
            original.call(chat, graphics, font, ticks, mode, insertions);
            VanillaChatExtras.INSTANCE.drawOpen(graphics, graphics.mouseX(), graphics.mouseY());
        }
    }
    *///?} else {
    private void soul$drawChat(ChatComponent chat, GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY,
                               ChatComponent.DisplayMode mode, boolean insertions, Operation<Void> original) {
        if (SoulChat.INSTANCE.enabled()) {
            ChatHud.INSTANCE.drawOpen(graphics, (ChatScreen) (Object) this, mouseX, mouseY);
        } else {
            original.call(chat, graphics, font, ticks, mouseX, mouseY, mode, insertions);
            VanillaChatExtras.INSTANCE.drawOpen(graphics, mouseX, mouseY);
        }
    }
    //?}

    @Inject(
        method = "mouseClicked",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        ),
        cancellable = true
    )
    private void soul$clickTab(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        boolean handled = SoulChat.INSTANCE.enabled()
            ? ChatHud.INSTANCE.clickTab(event.x(), event.y())
            : VanillaChatExtras.INSTANCE.clickTab(event.x(), event.y());
        if (handled) cir.setReturnValue(true);
    }

    @WrapOperation(
        method = "mouseClicked",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        )
    )
    private void soul$vanillaLayout(ChatComponent chat, ActiveTextCollector collector, int screenHeight, int ticks,
                                    ChatComponent.DisplayMode mode, Operation<Void> original) {
        if (!SoulChat.INSTANCE.enabled()) original.call(chat, collector, screenHeight, ticks, mode);
    }

    @WrapOperation(
        method = "mouseClicked",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/ActiveTextCollector$ClickableStyleFinder;result()Lnet/minecraft/network/chat/Style;"
        )
    )
    private Style soul$clickedStyle(ActiveTextCollector.ClickableStyleFinder finder, Operation<Style> original,
                                    @Local(argsOnly = true) MouseButtonEvent event) {
        if (!SoulChat.INSTANCE.enabled()) return original.call(finder);
        return ChatHud.INSTANCE.styleAt(event.x(), event.y(), Minecraft.getInstance().hasShiftDown());
    }
}
