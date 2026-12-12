package com.soulreturns.soulkit.mixin;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads a queued GUI draw's scissor (the record is private to {@code GuiRenderer}) for {@link GuiRendererMixin}. */
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer$Draw")
public interface GuiDrawAccessor {
    @Accessor("scissorArea")
    ScreenRectangle soulkit$scissorArea();
}
