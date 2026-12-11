package com.soulreturns.mixin;

import com.soulreturns.features.chat.ChatCopy;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Right-click copy on chat lines ({@link ChatCopy}) while {@code general.chatCopy} is on. A right click on a line ends
 * here, before anything else in {@code ChatScreen.mouseClicked} runs, so other mods' own right-click copy (SkyHanni's
 * {@code MixinChatScreen}, a HEAD callback at the default priority that reads vanilla's layout and so misses the moved
 * Soul chat) never sees it. HEAD callbacks run in ascending mixin priority (rule://mc-api), hence the low number.
 * Off, or a click elsewhere, everything runs as usual.
 */
@Mixin(value = ChatScreen.class, priority = 100)
public abstract class ChatCopyMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void soul$copyLine(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ChatCopy.INSTANCE.click(event)) cir.setReturnValue(true);
    }
}
