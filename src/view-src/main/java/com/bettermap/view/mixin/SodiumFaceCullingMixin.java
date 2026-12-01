/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sodium's optional "block face culling" decides which quad facings of a 16^3 section may be
 * drawn by comparing the CAMERA position with that section's bounds (DefaultChunkRenderer.
 * getVisibleFaces). That is a perspective-only shortcut: our orthographic frustum is translated
 * back and rotated while CameraMixin leaves the camera at the player's eye, so the camera is no
 * longer on the side of the section we are actually looking from. Whole facings get dropped,
 * which shows up as shredded tree crowns and missing block faces in the screenshots.
 *
 * <p>While the orthographic view is active, keep every facing. The per-section slice mask still
 * limits drawing to quads that actually exist, and the existing frustum test still culls whole
 * off-screen sections, so this costs only a little extra draw work in a mode that is already
 * a diagnostic overview. Outside that mode the original shortcut is untouched.
 *
 * <p>String target with remap=false and require=0: a no-op when Sodium is absent.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer", remap = false)
public abstract class SodiumFaceCullingMixin {
    @Inject(
            method = "getVisibleFaces(IIIIII)I",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void bettermap$orthoAllFacings(int camX, int camY, int camZ,
                                                  int sectionX, int sectionY, int sectionZ,
                                                  CallbackInfoReturnable<Integer> cir) {
        if (ViewStateManager.renderingOrthographic()) {
            // -1 sets every ModelQuadFacing bit, including UNASSIGNED (which Sodium always
            // keeps anyway). Intersected with the section's slice mask, nothing extra is drawn
            // beyond the faces that really exist.
            cir.setReturnValue(-1);
        }
    }
}
