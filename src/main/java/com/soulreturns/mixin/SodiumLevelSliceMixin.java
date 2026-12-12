package com.soulreturns.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.soulreturns.features.mining.DarkMist;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Dark Mist ({@link DarkMist}) under Sodium: Sodium meshes chunks from its own {@code LevelSlice} copy instead of
 * {@code RenderSectionRegion} ({@link RenderSectionRegionMixin}), so the swap hooks both of its lookups. A no-op
 * without Sodium.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
public abstract class SodiumLevelSliceMixin {
    @ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"), require = 0, remap = false)
    private BlockState soul$darkMist(BlockState state, int x, int y, int z) {
        return DarkMist.swap(x, y, z, state);
    }

    @ModifyReturnValue(method = "getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"), require = 0, remap = false)
    private BlockState soul$darkMistPos(BlockState state, BlockPos pos) {
        return DarkMist.swap(pos.getX(), pos.getY(), pos.getZ(), state);
    }
}
