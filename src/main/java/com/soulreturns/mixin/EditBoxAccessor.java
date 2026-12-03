package com.soulreturns.mixin;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What the Soul chat draws of the chat input it takes over ({@code ChatHud}): selection, ghost suggestion, blink, formatting. */
@Mixin(EditBox.class)
public interface EditBoxAccessor {
    @Accessor("highlightPos")
    int soul$highlightPos();

    @Accessor("suggestion")
    String soul$suggestion();

    @Accessor("focusedTime")
    long soul$focusedTime();

    @Invoker("applyFormat")
    FormattedCharSequence soul$applyFormat(String text, int offset);
}
