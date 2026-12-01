/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.HeadCutaway;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Head cutaway also strips particles at/above the plane. The redirect sits right at the
 * per-particle render call, so the batch still begins/ends correctly and only skipped
 * particles contribute no vertices — no Gl state or buffer corruption.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Redirect(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private void bettermap$hideCutawayParticle(Particle particle, VertexConsumer consumer,
                                               Camera camera, float partialTick) {
        double y = ((ParticleAccessorMixin) particle).bettermap$y();
        if (!HeadCutaway.hides(y)) {
            particle.render(consumer, camera, partialTick);
        }
    }
}
