/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Orthographic camera pinned to the player's eye.
 *
 * <p>The camera is NOT moved back or lifted. The frustum is translated back in view space
 * by {@link com.bettermap.api.view.ProjectionMath#orthographic} instead. With a small
 * positive near plane the effective near plane ends up behind the camera and above nearby
 * terrain, so bottom-row rays never originate inside a hill — the cause of the horizontal
 * underground cross-section. Terrain occlusion around the player is handled by HeadCutaway.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch, float roll);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    public abstract float getYRot();

    @Shadow
    public abstract float getXRot();

    @Inject(method = "setup", at = @At("TAIL"))
    private void bettermap$setup(BlockGetter level, Entity entity, boolean vanillaDetached,
                                 boolean mirrored, float partialTick, CallbackInfo ci) {
        float progress = ViewStateManager.progress();
        if (progress <= 0.0f) {
            return;
        }

        // Vanilla look set by setup() from the entity; used to blend during the transition.
        float vanillaYaw = this.getYRot();
        float vanillaPitch = this.getXRot();

        // Independent view heading/pitch — not the player's facing.
        float yaw = ViewStateManager.yaw();
        float pitch = ViewStateManager.rawPitch();

        // Camera sits at the player's eye (partial-tick interpolated). The orthographic
        // frustum is pushed back in ProjectionMath, not by moving this camera.
        Vec3 eye = new Vec3(
                Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()) + entity.getEyeHeight(),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));

        this.setPosition(eye.x, eye.y, eye.z);
        this.setRotation(
                Mth.rotLerp(progress, vanillaYaw, yaw),
                Mth.lerp(progress, vanillaPitch, pitch), 0.0f);

        if (progress > 0.08f) {
            this.detached = true;
        }
    }
}
