package com.soulreturns.soulkit.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.soulreturns.soulkit.ui.PreviewTints;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PictureInPictureRenderer.class)
abstract class PictureInPictureRendererMixin {
    @ModifyExpressionValue(method = "blitTexture", at = @At(value = "CONSTANT", args = "intValue=-1"))
    private int soulkit$previewTint(int color, @Local(argsOnly = true) PictureInPictureRenderState picture,
                                    @Local(argsOnly = true) GuiRenderState frame) {
        if (!(picture instanceof GuiEntityRenderState entity)) return color;
        PreviewTints tints = frame.getData(PreviewTints.KEY);
        return tints == null ? color : tints.apply(entity, color);
    }
}
