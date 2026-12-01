/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.BallisticAim;
import com.bettermap.view.CursorPicking;
import com.bettermap.view.ProjectileAim;
import com.bettermap.view.ViewKeys;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MultiPlayerGameMode.class)
abstract class AimedItemUseMixin {
    @WrapMethod(method = "releaseUsingItem")
    private void bettermap$aimProjectile(Player player, Operation<Void> original) {
        if (!(player instanceof LocalPlayer local)
                || !(ProjectileAim.active() && ProjectileAim.charging())) {
            original.call(player);
            return;
        }
        withAim(local, CursorPicking.direction(), local.getUseItem(), () -> {
            original.call(player);
            return null;
        });
    }

    @WrapMethod(method = "useItem")
    private InteractionResult bettermap$aimPlacement(Player player, InteractionHand hand,
                                                     Operation<InteractionResult> original) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof LocalPlayer local) || !CursorPicking.controlling()
                || player.isSpectator()) {
            return original.call(player, hand);
        }

        if (ProjectileAim.firesImmediately(stack)) {
            if (!ProjectileAim.active()) {
                return InteractionResult.PASS;
            }
            return withAim(local, CursorPicking.direction(), stack,
                    () -> original.call(player, hand));
        }

        boolean boat = stack.getItem() instanceof BoatItem;
        boolean filledBucket = stack.getItem() instanceof BucketItem && !stack.is(Items.BUCKET);
        if (!boat && !filledBucket) {
            return original.call(player, hand);
        }
        if (ViewKeys.rotating()) {
            return InteractionResult.PASS;
        }

        ClipContext.Fluid fluids = boat ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE;
        BlockHitResult selected = boat
                ? CursorPicking.cursorBlockHit(fluids)
                : (Minecraft.getInstance().hitResult instanceof BlockHitResult bhr ? bhr : null);
        if (selected == null || selected.getType() != HitResult.Type.BLOCK) {
            return InteractionResult.PASS;
        }
        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange();
        if (eye.distanceToSqr(selected.getLocation()) > reach * reach) {
            return InteractionResult.PASS;
        }
        Vec3 aim = selected.getLocation()
                .subtract(Vec3.atLowerCornerOf((Vec3i) selected.getDirection().getNormal()).scale(0.001));
        Vec3 delta = aim.subtract(eye);
        Vec3 end = eye.add(delta.normalize().scale(reach));
        BlockHitResult actual = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE, fluids, (Entity) player));
        if (actual.getType() != HitResult.Type.BLOCK
                || !actual.getBlockPos().equals(selected.getBlockPos())
                || actual.getDirection() != selected.getDirection()) {
            return InteractionResult.PASS;
        }
        return withAim(local, delta, stack, () -> original.call(player, hand));
    }

    /** Right-click on a block: block placement and on-block item use are the common case. */
    @WrapMethod(method = "useItemOn")
    private InteractionResult bettermap$aimUseOn(LocalPlayer player, InteractionHand hand,
                                                 BlockHitResult hit,
                                                 Operation<InteractionResult> original) {
        if (!CursorPicking.controlling() || ViewKeys.rotating() || player.isSpectator()) {
            return original.call(player, hand, hit);
        }
        Vec3 delta = hit.getLocation().subtract(player.getEyePosition());
        return withAim(player, delta, player.getItemInHand(hand),
                () -> original.call(player, hand, hit));
    }

    /** Left-click on an entity: face it instead of the camera's look-at direction. */
    @WrapMethod(method = "attack")
    private void bettermap$aimAttackEntity(Player player, Entity target, Operation<Void> original) {
        if (!(player instanceof LocalPlayer local) || !CursorPicking.controlling()
                || ViewKeys.rotating() || player.isSpectator()) {
            original.call(player, target);
            return;
        }
        Vec3 delta = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
        withAim(local, delta, player.getMainHandItem(), () -> {
            original.call(player, target);
            return null;
        });
    }

    /**
     * Left-click on a block: turn once when mining starts. {@code continueDestroyBlock} is
     * deliberately left alone — a per-tick turn here would pin the head to the ground.
     */
    @WrapMethod(method = "startDestroyBlock")
    private boolean bettermap$aimStartDestroy(BlockPos pos, Direction side,
                                              Operation<Boolean> original) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !CursorPicking.controlling() || ViewKeys.rotating()
                || player.isSpectator()) {
            return original.call(pos, side);
        }
        Vec3 delta = Vec3.atCenterOf(pos).subtract(player.getEyePosition());
        return withAim(player, delta, player.getMainHandItem(),
                () -> original.call(pos, side));
    }

    /**
     * Face the cursor target for the action and keep that facing afterwards. The yaw and
     * pitch are both left in place; the rotation packet carries the exact aim to the server
     * for projectile direction / block facing. For bows, crossbows and tridents the pitch
     * is raised by {@link BallisticAim} so the projectile drops onto an explicitly picked
     * target instead of sailing under it. The character only turns when an interaction
     * actually happens (no idle per-tick cursor tracking), so a retained downward pitch
     * here is intentional and does not make it stare at the floor all the time.
     */
    @Unique
    private static <T> T withAim(LocalPlayer player, Vec3 delta, ItemStack stack,
                                 Supplier<T> action) {
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalDistance()));
        pitch = BallisticAim.compensate(player, stack, pitch);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        player.setXRot(pitch);
        player.connection.send((Packet) new ServerboundMovePlayerPacket.Rot(
                yaw, pitch, player.onGround()));
        return action.get();
    }
}
