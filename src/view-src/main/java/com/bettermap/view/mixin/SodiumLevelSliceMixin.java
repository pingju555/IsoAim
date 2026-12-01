/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.HeadCutaway;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sodium's chunk mesher never touches RenderChunkRegion or SectionCompiler.compile():
 * ChunkBuilderMeshingTask.execute() reads blocks straight from LevelSlice. That leaves the
 * vanilla cutaway mixin with zero applications and the compile-scoped ThreadLocal empty,
 * which is why roofs above the cut plane stayed solid in the Slate instance.
 *
 * <p>Present cutaway blocks as air at the same input boundary Sodium actually uses.
 * HeadCutaway.hidesDuringCompile() falls back to the live snapshot when no compile scope
 * exists, so the predicate is identical to the vanilla path. Targets are strings with
 * remap=false and injectors are optional: without Sodium this mixin is a no-op.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
public abstract class SodiumLevelSliceMixin {
    @Inject(
            method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bettermap$sodiumMeshAir(int x, int y, int z,
                                         CallbackInfoReturnable<BlockState> cir) {
        if (HeadCutaway.hidesDuringCompile(new BlockPos(x, y, z))) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }

    @Inject(
            method = "getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bettermap$sodiumMeshAirPos(BlockPos pos,
                                            CallbackInfoReturnable<BlockState> cir) {
        if (HeadCutaway.hidesDuringCompile(pos)) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }

    @Inject(
            method = "getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bettermap$sodiumMeshEmptyFluid(BlockPos pos,
                                                CallbackInfoReturnable<FluidState> cir) {
        if (HeadCutaway.hidesDuringCompile(pos)) {
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
        }
    }
}
