/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.HeadCutaway;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Present cutaway blocks as air while a chunk mesh is being built. */
@Mixin(RenderChunkRegion.class)
public abstract class RenderChunkRegionMixin {
    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void bettermap$meshAir(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        if (HeadCutaway.hidesDuringCompile(pos)) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void bettermap$meshEmptyFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (HeadCutaway.hidesDuringCompile(pos)) {
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
        }
    }
}
