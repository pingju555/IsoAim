/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.HeadCutaway;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hiding a block's mesh is not enough: its block entity (chest, sign, ...) still renders. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"), cancellable = true)
    private void bettermap$hideCutawayBlockEntity(BlockEntity entity, float partialTick,
                                                  PoseStack pose, MultiBufferSource buffers,
                                                  CallbackInfo ci) {
        BlockPos pos = entity.getBlockPos();
        // Create Aeronautics sub-level vehicles (conveyors, seats, ...) live at ~2e7 X/Z.
        // Their Y is an ordinary build height, so the head-plane cut would wrongly hide
        // them; the cutaway is only for the main world around the player.
        if (HeadCutaway.isSubLevel(pos.getX(), pos.getZ())) {
            return;
        }
        if (HeadCutaway.hides(pos)) {
            ci.cancel();
        }
    }
}
