/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(CrossbowItem.class)
abstract class CrossbowAimMixin {
    /** Crossbows use the body yaw we temporarily set for cursor aiming, not the head yaw. */
    @WrapMethod(method = "shootProjectile")
    private void bettermap$useCurrentPlayerAim(LivingEntity shooter, Projectile projectile,
                                               int index, float velocity, float inaccuracy,
                                               float spread, LivingEntity target,
                                               Operation<Void> original) {
        if (!(shooter instanceof ServerPlayer player) || target != null) {
            original.call(shooter, projectile, index, velocity, inaccuracy, spread, target);
            return;
        }
        float previousHeadYaw = player.getYHeadRot();
        player.setYHeadRot(player.getYRot());
        try {
            original.call(shooter, projectile, index, velocity, inaccuracy, spread, target);
        } finally {
            player.setYHeadRot(previousHeadYaw);
        }
    }
}
