package com.soulreturns.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Chat history and scroll state, for re-wrapping lines when a badge becomes known ({@code ChatBadges.rewrap}). */
@Mixin(ChatComponent.class)
public interface NameCosmeticChatAccessor {
    @Accessor("allMessages")
    List<GuiMessage> soul$allMessages();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> soul$trimmedMessages();

    @Accessor("chatScrollbarPos")
    int soul$chatScrollbarPos();

    @Accessor("chatScrollbarPos")
    void soul$setChatScrollbarPos(int pos);

    @Accessor("newMessageSinceScroll")
    boolean soul$newMessageSinceScroll();

    @Accessor("newMessageSinceScroll")
    void soul$setNewMessageSinceScroll(boolean value);

    @Invoker("refreshTrimmedMessages")
    void soul$refreshTrimmedMessages();

    @Invoker("getWidth")
    int soul$width();

    @Invoker("getScale")
    double soul$scale();
}
