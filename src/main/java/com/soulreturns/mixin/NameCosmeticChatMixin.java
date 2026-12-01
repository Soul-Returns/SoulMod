package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.soulreturns.features.cosmetics.name.ChatBadges;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Name cosmetics in chat. Vanilla's wrap gets the message with each known badge already in front of its
 * name, so wrapped lines account for the badge's width; the displayed lines are then wrapped so the glint
 * runs at draw time and a line notices when its message's badges changed, which re-wraps only that message
 * at the next tick. The stored message is never changed.
 */
@Mixin(ChatComponent.class)
public class NameCosmeticChatMixin {
    @WrapOperation(
        method = "addMessageToDisplayQueue",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"
        )
    )
    private List<FormattedCharSequence> soul$badgeAwareWrap(GuiMessage message, Font font, int maxWidth,
                                                            Operation<List<FormattedCharSequence>> original) {
        Component withBadges = ChatBadges.wrapInput(message);
        if (withBadges == null) return original.call(message, font, maxWidth);
        GuiMessage decorated = new GuiMessage(message.addedTime(), withBadges, message.signature(), message.source(), message.tag());
        return original.call(decorated, font, maxWidth);
    }

    @ModifyArg(
        method = "addMessageToDisplayQueue",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage$Line;<init>(Lnet/minecraft/client/multiplayer/chat/GuiMessage;Lnet/minecraft/util/FormattedCharSequence;Z)V"
        ),
        index = 1
    )
    private FormattedCharSequence soul$nameCosmetics(FormattedCharSequence line, @Local(argsOnly = true) GuiMessage message) {
        return ChatBadges.line(message, line);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void soul$rewrapBadges(CallbackInfo ci) {
        ChatBadges.tick((ChatComponent) (Object) this);
    }
}
