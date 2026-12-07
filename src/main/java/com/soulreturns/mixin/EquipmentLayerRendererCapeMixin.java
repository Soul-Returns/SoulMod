package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.soulreturns.features.cosmetics.cape.CapeTextures;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An elytra wearing an animated Soul cape picks the current frame of the cape's strip on the GPU
 * ({@link CapeTextures#elytraType}); with blend, the next frame is drawn over it translucent at the fade's alpha
 * ({@link CapeTextures#elytraBlend}). Every other texture gets vanilla's render type and one draw.
 */
@Mixin(EquipmentLayerRenderer.class)
public class EquipmentLayerRendererCapeMixin {
    // 26.4 returns the next submit order instead of void.
    private static final String RENDER_LAYERS =
        //? if >=26.4 {
        /*"renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I";
        *///?} else {
        "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";
        //?}

    @WrapOperation(
        method = RENDER_LAYERS,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"
        )
    )
    private RenderType soul$animatedCapeElytra(Identifier texture, Operation<RenderType> original) {
        RenderType animated = CapeTextures.elytraType(texture);
        return animated != null ? animated : original.call(texture);
    }

    // 26.3 draws with a UvMapping instead of the atlas sprite and without the crumbling overlay.
    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(
        method = RENDER_LAYERS,
        at = @At(
            value = "INVOKE",
            //? if >=26.3 {
            /*target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V",
            *///?} else {
            target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
            //?}
            ordinal = 0
        )
    )
    //? if >=26.3 {
    /*private void soul$blendCapeElytra(
        OrderedSubmitNodeCollector collector, Model model, Object state, PoseStack pose, RenderType type, int light,
        int overlay, int color, net.minecraft.client.renderer.texture.UvMapping sprite, int outline, Operation<Void> original
    ) {
        original.call(collector, model, state, pose, type, light, overlay, color, sprite, outline);
        RenderType blend = CapeTextures.elytraBlend(type);
        if (blend != null) {
            int alpha = CapeTextures.elytraBlendAlpha(type);
            original.call(collector, model, state, pose, blend, light, overlay, alpha | (color & 0xFFFFFF), sprite, 0);
        }
    }
    *///?} else {
    private void soul$blendCapeElytra(
        OrderedSubmitNodeCollector collector, Model model, Object state, PoseStack pose, RenderType type, int light,
        int overlay, int color, TextureAtlasSprite sprite, int outline, ModelFeatureRenderer.CrumblingOverlay crumbling,
        Operation<Void> original
    ) {
        original.call(collector, model, state, pose, type, light, overlay, color, sprite, outline, crumbling);
        RenderType blend = CapeTextures.elytraBlend(type);
        if (blend != null) {
            int alpha = CapeTextures.elytraBlendAlpha(type);
            original.call(collector, model, state, pose, blend, light, overlay, alpha | (color & 0xFFFFFF), sprite, 0, null);
        }
    }
    //?}
}
