package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.soulreturns.features.mining.DarkMist;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Dark Mist ({@link DarkMist}): the chunk mesher's copy of the world answers black for the Mist's white floor, for
 * the block itself and for its neighbours' face culling alike. Only meshing reads this region; the level is untouched.
 */
@Mixin(RenderSectionRegion.class)
public class RenderSectionRegionMixin {
    @ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
    private BlockState soul$darkMist(BlockState state, BlockPos pos) {
        return DarkMist.swap(pos, state);
    }
}
