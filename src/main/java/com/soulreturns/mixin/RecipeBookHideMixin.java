package com.soulreturns.mixin;

import com.soulreturns.config.ConfigManagerKt;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
//? if >=26.4 {
/*import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.network.chat.Component;
*///?} else {
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

/**
 * "Hide recipe book": the player inventory's book reports itself closed. Every draw, input and
 * layout path asks {@code isVisible}, so the inventory also stays centered instead of shifted.
 * Only {@link InventoryMenu}: a crafting table keeps its book.
 */
//? if >=26.4 {
/*// 26.4's book is a widget that inherits isVisible, so the mixin adds the override.
@Mixin(RecipeBookComponent.class)
public abstract class RecipeBookHideMixin<T extends RecipeBookMenu> extends AbstractContainerWidget {
    @Shadow @Final protected T menu;

    private RecipeBookHideMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Override
    public boolean isVisible() {
        if (menu instanceof InventoryMenu && ConfigManagerKt.getCfg().getGeneral().getRecipeBookHidden()) return false;
        return super.isVisible();
    }
}
*///?} else {
@Mixin(RecipeBookComponent.class)
public class RecipeBookHideMixin<T extends RecipeBookMenu> {
    @Shadow @Final protected T menu;

    @Inject(method = "isVisible", at = @At("HEAD"), cancellable = true)
    private void soul$hideInInventory(CallbackInfoReturnable<Boolean> cir) {
        if (menu instanceof InventoryMenu && ConfigManagerKt.getCfg().getGeneral().getRecipeBookHidden()) {
            cir.setReturnValue(false);
        }
    }
}
//?}
