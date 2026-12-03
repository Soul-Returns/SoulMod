package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.soulreturns.features.chat.ChatHud;
import com.soulreturns.features.chat.SoulChat;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Chat messages wrapped while the Soul chat is on ({@link ChatHud}) are measured in its card's font: vanilla's own
 * wrap runs unchanged, only its splitter comes from {@link ChatHud#getSplitter} ({@link ChatWrapSplitterMixin}).
 */
@Mixin(GuiMessage.class)
public abstract class ChatWrapMixin {
    @WrapOperation(
        method = "splitLines",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"
        )
    )
    private List<FormattedCharSequence> soul$soulChatWrap(FormattedText message, int maxWidth, Font font,
                                                          Operation<List<FormattedCharSequence>> original) {
        if (!SoulChat.INSTANCE.enabled()) return original.call(message, maxWidth, font);
        ChatHud.wrapping = true;
        try {
            return original.call(message, maxWidth, font);
        } finally {
            ChatHud.wrapping = false;
        }
    }
}
