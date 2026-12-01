/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Cheap read of a particle's world Y without allocating a Vec3 every frame. */
@Mixin(Particle.class)
public interface ParticleAccessorMixin {
    @Accessor("y")
    double bettermap$y();
}
