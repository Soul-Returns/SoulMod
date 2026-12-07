package com.soulreturns.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if >=26.4 {
/*import com.soulreturns.features.darkui.DarkUi;
import com.soulreturns.features.dungeons.terminals.TerminalSolver;
import com.soulreturns.features.sacks.SackMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * From 26.4 a container slot is a {@code SlotWidget} that draws itself at screen coordinates; up to 26.3 these hooks
 * live on {@code AbstractContainerScreen.extractSlot} ({@link AbstractContainerScreenMixin}), and this mixin has no
 * target (pseudo). The hooks draw in the container's coordinates, as there.
 */
//? if >=26.4 {
/*@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
    @Shadow public abstract Slot slot();

    // Dark UI: SkyBlock's filler panes become plain background, frame included.
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void soul$darkFiller(GuiGraphicsExtractor g, CallbackInfo ci) {
        Slot slot = slot();
        if (slot.isActive() && DarkUi.INSTANCE.isFiller(slot.getItem())) {
            SlotWidget self = (SlotWidget) (Object) this;
            g.fill(self.getX(), self.getY(), self.getX() + 18, self.getY() + 18, DarkUi.INSTANCE.getBACKGROUND());
            ci.cancel();
        }
    }

    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void soul$highlightSlot(GuiGraphicsExtractor g, CallbackInfo ci) {
        Slot slot = slot();
        if (!slot.isActive() || !(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
        SlotWidget self = (SlotWidget) (Object) this;
        g.pose().pushMatrix();
        g.pose().translate(self.getX() + 1 - slot.x, self.getY() + 1 - slot.y);
        SackMenus.onExtractSlot(g, slot);
        TerminalSolver.onExtractSlot(screen, g, slot);
        g.pose().popMatrix();
    }
}
*///?} else {
@Pseudo
@Mixin(targets = "net.minecraft.client.gui.components.inventory.SlotWidget")
public abstract class SlotWidgetMixin {
}
//?}
