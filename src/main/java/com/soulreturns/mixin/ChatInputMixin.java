package com.soulreturns.mixin;

import com.soulreturns.features.chat.ChatHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The open chat's input while the Soul chat draws it ({@link ChatHud#owns}): vanilla keeps the text, caret, history
 * and suggestions, the Soul chat draws the field, and a click and a character's screen x (where command suggestions
 * open) follow the Soul layout and font. Every other edit box is untouched.
 */
@Mixin(EditBox.class)
public abstract class ChatInputMixin {
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    //? if >=26.4 {
    /*private void soul$drawnBySoulChat(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    *///?} else {
    private void soul$drawnBySoulChat(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
    //?}
        if (ChatHud.INSTANCE.owns((EditBox) (Object) this)) ci.cancel();
    }

    @Inject(method = "findClickedPositionInText", at = @At("HEAD"), cancellable = true)
    private void soul$clickedPosition(MouseButtonEvent event, CallbackInfoReturnable<Integer> cir) {
        EditBox self = (EditBox) (Object) this;
        if (ChatHud.INSTANCE.owns(self)) cir.setReturnValue(ChatHud.INSTANCE.inputIndexAt(self, event.x()));
    }

    @Inject(method = "getScreenX", at = @At("HEAD"), cancellable = true)
    private void soul$screenX(int charIndex, CallbackInfoReturnable<Integer> cir) {
        EditBox self = (EditBox) (Object) this;
        if (ChatHud.INSTANCE.owns(self)) cir.setReturnValue(ChatHud.INSTANCE.inputScreenX(self, charIndex));
    }
}
