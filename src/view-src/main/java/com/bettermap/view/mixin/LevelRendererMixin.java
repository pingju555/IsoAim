/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 2500)
public abstract class LevelRendererMixin {
    @Shadow
    @Final
    private SectionOcclusionGraph sectionOcclusionGraph;

    @Shadow
    private void applyFrustum(Frustum frustum) {
        throw new AssertionError();
    }

    @Unique
    private boolean bettermap$previousMode;

    @Inject(method = "setupRender", at = @At("HEAD"))
    private void bettermap$refreshVisibility(CallbackInfo ci) {
        boolean active = ViewStateManager.renderingOrthographic();
        if (active != this.bettermap$previousMode) {
            this.sectionOcclusionGraph.invalidate();
            this.bettermap$previousMode = active;
        }
    }

    // Sodium/Iris rewrite LevelRenderer.setupRender and may remove the
    // SectionOcclusionGraph.update call entirely. Keep this injection optional:
    // when absent, Sodium's own occlusion culling takes over. A hard requirement
    // here turns a harmless renderer swap into a bootstrap crash.
    @ModifyArg(method = "setupRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Ljava/util/List;)V"),
            index = 0, require = 0)
    private boolean bettermap$orthographicVisibility(boolean smartCull) {
        return !ViewStateManager.renderingOrthographic() && smartCull;
    }

    /**
     * sable (Create Aeronautics) transforms a vehicle block entity's sub-level AABB into
     * main-world space, then asks the frustum to cull it. Under the orthographic frustum
     * (near plane pushed far behind the camera) that test flips with camera rotation, so
     * conveyors/seats on a vehicle blink in and out while the view is rotated. Block
     * entities are few; skip the cull while orthographic. Outside that mode defer to the
     * original call (sable's higher-priority redirect included) unchanged.
     */
    @WrapOperation(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/client/ClientHooks;isBlockEntityRendererVisible(Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/renderer/culling/Frustum;)Z"),
            require = 0)
    private static boolean bettermap$orthoBeVisible(BlockEntityRenderDispatcher dispatcher,
                                                    BlockEntity blockEntity, Frustum frustum,
                                                    Operation<Boolean> original) {
        if (ViewStateManager.renderingOrthographic()) {
            return true;
        }
        return original.call(dispatcher, blockEntity, frustum);
    }
}
