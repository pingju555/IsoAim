/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewStateManager;
import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Flywheel culls each block-entity visual with {@code frustum.testSphere(visualPos, r)}.
 * sable (Create Aeronautics) renders vehicle block entities through a VisualEmbedding whose
 * {@code visualPos} is a LOCAL coordinate relative to the sub-level anchor (~2e7 in X/Z),
 * while the frustum is extracted for the main world. The sphere test flips in and out as
 * the orthographic view rotates — belts, hull panels and decorative parts blink.
 *
 * <p>Vanilla BE culling was already bypassed in LevelRendererMixin, but Flywheel never calls
 * that hook. This targets Flywheel's own {@code isVisible}. While orthographic, every BE
 * visual is forced visible: block entities are few, so the cost is bounded. Normal
 * first-person culling is untouched. Flywheel ships as a JiJ inside Create with no
 * compile-time dependency here, so the target is a string with {@code remap=false} and the
 * injector is {@code require=0} (silently skipped when Flywheel is absent).
 *
 * <p>Note: an earlier revision tried to detect sub-level visuals via a reflected {@code pos}
 * field. That never worked — {@code pos} is protected (getField only finds public), and
 * isVisible tests {@code visualPos} (a small local value) anyway. Removed.
 */
@Mixin(targets = "dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual", remap = false)
public abstract class FlywheelVisualMixin {
    @Inject(method = "isVisible(Lorg/joml/FrustumIntersection;)Z",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bettermap$orthoBeVisible(FrustumIntersection frustum,
                                          CallbackInfoReturnable<Boolean> cir) {
        if (ViewStateManager.renderingOrthographic()) {
            cir.setReturnValue(true);
        }
    }
}
