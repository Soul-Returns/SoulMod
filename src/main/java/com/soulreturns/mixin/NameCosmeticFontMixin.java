package com.soulreturns.mixin;

import com.soulreturns.features.cosmetics.name.NameCosmetics;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Badge images as a font: Minecraft's font provider resolves Soul's {@code BadgeFont} description to the
 * badge glyph source (vanilla sends unknown descriptions to the missing font). Every other description
 * takes the vanilla path.
 */
@Mixin(targets = "net.minecraft.client.gui.font.FontManager$CachedFontProvider")
public class NameCosmeticFontMixin {
    @Inject(method = "getGlyphSource", at = @At("HEAD"), cancellable = true)
    private void soul$badgeGlyphs(FontDescription description, CallbackInfoReturnable<GlyphSource> cir) {
        GlyphSource source = NameCosmetics.glyphSource(description);
        if (source != null) cir.setReturnValue(source);
    }
}
