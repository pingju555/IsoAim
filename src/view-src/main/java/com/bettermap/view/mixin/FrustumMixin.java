/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla expands the culling frustum by one camera cube for perspective projection.
 * That expansion is wrong for orthographic rendering and causes sections at the view
 * boundary to be culled (visible as cut-off / clipped terrain).
 */
@Mixin(Frustum.class)
public abstract class FrustumMixin {
    @Inject(method = "offsetToFullyIncludeCameraCube", at = @At("HEAD"), cancellable = true)
    private void bettermap$skipPerspectiveExpansion(int cubeSize, CallbackInfoReturnable<Frustum> cir) {
        if (ViewStateManager.progress() > 0.0f) {
            cir.setReturnValue((Frustum) (Object) this);
        }
    }

}
