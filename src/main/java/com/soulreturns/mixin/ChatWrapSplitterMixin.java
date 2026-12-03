package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.soulreturns.features.chat.ChatHud;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The splitter of a chat wrap the Soul chat measures ({@link ChatWrapMixin}); every other wrap is untouched. */
@Mixin(ComponentRenderUtils.class)
public abstract class ChatWrapSplitterMixin {
    @ModifyExpressionValue(
        method = "wrapComponents",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;getSplitter()Lnet/minecraft/client/StringSplitter;")
    )
    private static StringSplitter soul$soulChatSplitter(StringSplitter splitter) {
        return ChatHud.wrapping ? ChatHud.INSTANCE.getSplitter() : splitter;
    }
}
