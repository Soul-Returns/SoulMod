package com.soulreturns.soulkit.mixin;

import com.soulreturns.soulkit.item.CrispItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scaled GUI items are rasterized at their shown pixel size instead of resampling vanilla's atlas ({@link CrispItems}).
 * Also skips a draw whose scissor lies off the window, which 26.2/26.3 turn into a zero-size scissor and a crash.
 */
@Mixin(GuiRenderer.class)
public class GuiRendererMixin {
    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;

    @Inject(method = "prepareItemElements", at = @At("HEAD"))
    private void soulkit$crispBegin(CallbackInfo ci) {
        CrispItems.beginFrame(renderState, featureRenderDispatcher);
    }

    @Inject(method = "submitBlitFromItemAtlas", at = @At("HEAD"), cancellable = true)
    private void soulkit$crispBlit(GuiItemRenderState itemState, GuiItemAtlas.SlotView slotView, CallbackInfo ci) {
        if (CrispItems.submit(renderState, itemState)) ci.cancel();
    }

    @Inject(method = "endFrame", at = @At("TAIL"))
    private void soulkit$crispEnd(CallbackInfo ci) {
        CrispItems.endFrame();
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void soulkit$crispClose(CallbackInfo ci) {
        CrispItems.close();
    }

    /**
     * Vanilla 26.2/26.3 clamps a draw's scissor to the window and passes it on even when nothing is left
     * ({@code RenderPass.enableScissor} then throws "Scissor size must be >0"). It happens while the window shrinks: a
     * clip laid out for the old size lies beyond the new edge for a frame. Nothing of such a draw shows, so skip it,
     * as 26.4's {@code tryEnableScissor} does.
     */
    @Inject(method = "executeDraw", at = @At("HEAD"), cancellable = true)
    private void soulkit$skipOffWindowScissor(@Coerce Object draw, @Coerce Object pass, CallbackInfo ci) {
        ScreenRectangle s = ((GuiDrawAccessor) draw).soulkit$scissorArea();
        if (s == null) return;
        WindowRenderState w = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState;
        int scale = w.guiScale;
        int x0 = s.left() * scale;
        int y0 = s.top() * scale;
        if (x0 < 0 || y0 < 0 || Math.min(s.right() * scale, w.width) <= x0 || Math.min(s.bottom() * scale, w.height) <= y0) ci.cancel();
    }
}
