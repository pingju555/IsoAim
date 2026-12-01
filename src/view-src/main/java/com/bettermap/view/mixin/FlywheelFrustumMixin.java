/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Orthographic fix for Flywheel's GPU depth-pyramid occlusion culling.
 *
 * <p>Only one layer is touched: {@code cull.glsl#projectSphere} uses a perspective-only
 * reprojection {@code depthSphere = 1 + znear/(z+r)} against a LINEAR orthographic depth
 * pyramid, so instances get falsely culled along a view-depth line. Setting
 * {@code _flw_cullData.znear} huge makes its first guard always true, skipping the whole
 * occlusion layer. The six frustum planes are mathematically correct for ortho (verified
 * against JoML) and are left untouched.
 *
 * <p><b>Critical (2026-11-29):</b> {@code FrameUniforms.writeCullData(J)J} reuses its long
 * parameter slot ({@code lstore_0}) eight times; at TAIL the slot holds {@code ptr+32}, not the
 * original base. Mixin binds the {@code long ptr} inject parameter from that slot, so writing
 * through the TAIL parameter lands in the WRONG place. We therefore capture the true base at
 * HEAD (where the slot is still pristine) into a static field and write through that at TAIL.
 */
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.uniform.FrameUniforms", remap = false)
public abstract class FlywheelFrustumMixin {
    private static final float DISABLE_OCCLUSION = 1.0e9f;

    /** True cullData base, captured at HEAD before the method clobbers its parameter slot. */
    private static long bettermap$cullDataBase;

    @Inject(method = "writeCullData(J)J", at = @At("HEAD"), require = 1, remap = false)
    private static void bettermap$captureBase(long ptr, CallbackInfoReturnable<Long> ci) {
        // At HEAD, slot 0 is still the untouched argument => real cullData base (znear at +0).
        bettermap$cullDataBase = ptr;
    }

    @Inject(method = "writeCullData(J)J", at = @At("TAIL"), require = 1, remap = false)
    private static void bettermap$disableDepthPyramid(long ptr, CallbackInfoReturnable<Long> ci) {
        if (!ViewStateManager.renderingOrthographic()) {
            return;
        }
        // Write through the HEAD-captured true base, NOT the clobbered TAIL parameter.
        MemoryUtil.memPutFloat(bettermap$cullDataBase, DISABLE_OCCLUSION);
    }
}
