package com.soulreturns.soulkit.mixin;

import com.soulreturns.soulkit.ui.KitCapture;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets a SoulKit node record the elements it submits, so an unchanged node replays them next frame ({@link KitCapture}).
 * Text, items and pictures-in-picture are not elements: submitted while recording, they mark the node as live instead.
 */
@Mixin(GuiRenderState.class)
public class GuiRenderStateMixin {
    @Inject(method = "addGuiElement", at = @At("HEAD"))
    private void soulkit$capture(GuiElementRenderState element, CallbackInfo ci) {
        if (KitCapture.sink != null) KitCapture.sink.add(element);
    }

    @Inject(method = "addText", at = @At("HEAD"))
    private void soulkit$liveText(GuiTextRenderState text, CallbackInfo ci) {
        if (KitCapture.sink != null) KitCapture.live = true;
    }

    @Inject(method = "addItem", at = @At("HEAD"))
    private void soulkit$liveItem(GuiItemRenderState item, CallbackInfo ci) {
        if (KitCapture.sink != null) KitCapture.live = true;
    }

    @Inject(method = "addPicturesInPictureState", at = @At("HEAD"))
    private void soulkit$livePip(PictureInPictureRenderState pip, CallbackInfo ci) {
        if (KitCapture.sink != null) KitCapture.live = true;
    }
}
