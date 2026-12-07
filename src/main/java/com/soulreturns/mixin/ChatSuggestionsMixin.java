package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.soulreturns.features.chat.ChatHud;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla opens the chat's command suggestions and usage hints above {@code screen.height}, where its input sits,
 * and keeps them inside the input's width, which spans the screen. With the Soul chat input ({@link ChatHud}) they
 * open just above that field and may run past its right end up to the screen's.
 */
@Mixin(CommandSuggestions.class)
public abstract class ChatSuggestionsMixin {
    @Shadow @Final private EditBox input;

    @ModifyExpressionValue(
        method = {"showSuggestions", "extractUsage"},
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/screens/Screen;height:I")
    )
    private int soul$aboveSoulChatInput(int height) {
        return ChatHud.INSTANCE.suggestionsBottom(input, height);
    }

    // 26.4 measures both in getScreenX.
    @ModifyExpressionValue(
        //? if >=26.4 {
        /*method = "getScreenX(II)I",
        *///?} else {
        method = {"showSuggestions", "updateUsageInfo"},
        //?}
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;getInnerWidth()I")
    )
    private int soul$roomRightOfSoulChatInput(int width) {
        return ChatHud.INSTANCE.suggestionsRoom(input, width);
    }
}
