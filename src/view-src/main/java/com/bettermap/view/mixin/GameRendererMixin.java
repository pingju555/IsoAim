/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.api.view.ProjectionMath;
import com.bettermap.view.CursorPicking;
import com.bettermap.view.ViewStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Unique
    private boolean bettermap$worldPass;

    /** Aim at the cursor pixel instead of the screen centre. */
    @Inject(method = "pick", at = @At("HEAD"), cancellable = true)
    private void bettermap$pick(float partialTick, CallbackInfo ci) {
        if (ViewStateManager.renderingOrthographic()) {
            CursorPicking.pick(partialTick);
            ci.cancel();
        }
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void bettermap$begin(CallbackInfo ci) {
        ViewStateManager.advance();
        this.bettermap$worldPass = true;
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void bettermap$end(CallbackInfo ci) {
        this.bettermap$worldPass = false;
    }

    @Inject(method = {"bobHurt", "bobView"}, at = @At("HEAD"), cancellable = true)
    private void bettermap$stableCamera(CallbackInfo ci) {
        if (ViewStateManager.renderingOrthographic()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void bettermap$hideFirstPersonHand(CallbackInfo ci) {
        if (ViewStateManager.progress() > 0.08f) {
            ci.cancel();
        }
    }

    @Inject(method = "getProjectionMatrix", at = @At("RETURN"), cancellable = true)
    private void bettermap$projection(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        if (!this.bettermap$worldPass || ViewStateManager.progress() <= 0.0f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float halfHeight = ViewStateManager.span() / 2.0f;
        float halfWidth = halfHeight * (float) mc.getWindow().getWidth()
                / (float) Math.max(1, mc.getWindow().getHeight());
        float eyeY = mc.player != null
                ? (float) (mc.player.getY() + mc.player.getEyeHeight()) : halfHeight;
        float footY = mc.player != null ? (float) mc.player.getY() : 0.0f;
        float standoff = ViewStateManager.standoff(halfHeight, eyeY, footY);
        // Keep the renderer's clip-plane bookkeeping in sync with the projection matrix:
        // a large negative near so roofs above/behind the eye are never sliced off.
        ViewStateManager.setProjectionNear(ProjectionMath.ORTHOGRAPHIC_NEAR);
        float far = Math.max(256.0f, (float) mc.options.getEffectiveRenderDistance() * 32.0f);
        Matrix4f result = ProjectionMath.orthographic(
                cir.getReturnValue(), ViewStateManager.progress(),
                halfWidth, halfHeight, standoff, far);
        ViewStateManager.setProjection(result);
        cir.setReturnValue(result);
    }
}
