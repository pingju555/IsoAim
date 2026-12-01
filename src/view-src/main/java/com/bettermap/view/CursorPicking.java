/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import com.bettermap.api.view.ProjectionMath;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Picks the block/entity under the free cursor instead of the screen centre.
 *
 * <p>Adapted from IsometricProjection's IsometricControls.cursorRay/pick, with the ray
 * geometry derived from our actual camera position and orthographic span instead of a
 * fixed 32-block standoff and 35.264-degree pitch.
 */
public final class CursorPicking {

    public record CursorRay(Vec3 origin, Vec3 end) {
    }

    private CursorPicking() {
    }

    /** Whether the view is fully active and the player can act with the cursor. */
    public static boolean controlling() {
        Minecraft mc = Minecraft.getInstance();
        return ViewStateManager.renderingOrthographic()
                && mc.level != null && mc.player != null && mc.player.isAlive()
                && mc.screen == null && mc.getOverlay() == null && mc.isWindowActive();
    }

    /** Replace GameRenderer.pick while the orthographic view is active. */
    public static void pick(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (!ViewStateManager.renderingOrthographic()) {
            return;
        }
        // No interaction during the transition, or while the rotate key has the pointer.
        if (ViewStateManager.progress() < 1.0f || !controlling()) {
            mc.hitResult = null;
            mc.crosshairPickEntity = null;
            return;
        }
        Vec3 eye = mc.player.getEyePosition(partialTick);
        // While flying the cursor is a flight director, not an interaction target. Using it
        // for both would make one pointer position mean two things at once.
        if (ViewKeys.rotating() || FlightControl.flying()) {
            mc.hitResult = BlockHitResult.miss(eye, Direction.UP, BlockPos.containing(eye));
            mc.crosshairPickEntity = null;
            return;
        }

        CursorRay ray = cursorRay(partialTick);
        Vec3 origin = ray.origin();
        Vec3 end = ray.end();
        Vec3 direction = end.subtract(origin).normalize();

        BlockHitResult block = mc.level.clip(HeadCutaway.selectionContext(
                origin, end, mc.player, ClipContext.Fluid.NONE));

        // sable (Create Aeronautics) keeps vehicle blocks in a sub-level ~2e7 blocks away.
        // Its clip() reports a hit in that LOCAL space, whose coordinates cannot be compared
        // with the world-space eye/camera. Using them for distance or AABB math makes every
        // vehicle hit look unreachable (crosshair hidden) and builds a ~4e7-wide AABB that
        // sable rejects outright. Trust the block hit directly instead.
        boolean subLevel = block.getType() == HitResult.Type.BLOCK
                && HeadCutaway.isSubLevel(block.getLocation().x, block.getLocation().z);
        EntityHitResult entity = null;
        if (!subLevel) {
            double blockDistanceSq = block.getType() == HitResult.Type.MISS
                    ? origin.distanceToSqr(end) : origin.distanceToSqr(block.getLocation());
            Vec3 entityEnd = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
            entity = ProjectileUtil.getEntityHitResult(
                    mc.player, origin, entityEnd,
                    new AABB(origin, entityEnd).inflate(1.0),
                    candidate -> !candidate.isSpectator() && candidate.isPickable(),
                    blockDistanceSq);
        }

        HitResult pointed = entity == null ? block : entity;
        Vec3 aim = pointed.getType() == HitResult.Type.MISS
                ? origin.add(direction.scale(32.0)) : pointed.getLocation();
        double reach = entity == null
                ? mc.player.blockInteractionRange() : mc.player.entityInteractionRange();
        // A sub-level hit is already the closest clip result in sable's own space; sable's
        // own interaction mixins apply the inverse transform when the click is handled.
        boolean reachable = pointed.getType() != HitResult.Type.MISS
                && (subLevel || eye.distanceToSqr(pointed.getLocation()) <= reach * reach);

        if (reachable && !subLevel) {
            ClipContext context = HeadCutaway.selectionContext(
                    eye, pointed.getLocation(), mc.player, ClipContext.Fluid.NONE);
            BlockHitResult obstruction = mc.level.clip(context);
            reachable = obstruction.getType() == HitResult.Type.MISS
                    || (entity == null && obstruction.getBlockPos().equals(block.getBlockPos()));
        }

        mc.hitResult = reachable
                ? pointed
                : BlockHitResult.miss(aim,
                        Direction.getNearest(direction.x, direction.y, direction.z),
                        BlockPos.containing(aim));
        mc.crosshairPickEntity = reachable && entity != null ? entity.getEntity() : null;
    }

    /** Block under the cursor, used by boat / bucket placement. */
    public static BlockHitResult cursorBlockHit(ClipContext.Fluid fluids) {
        Minecraft mc = Minecraft.getInstance();
        CursorRay ray = cursorRay(1.0f);
        return mc.level.clip(HeadCutaway.selectionContext(
                ray.origin(), ray.end(), mc.player, fluids));
    }

    /**
     * Point the cursor ray actually hits (entity centre or block face), or {@code null}
     * when it points at nothing. Unlike {@link #pick(float)} this is not limited by the
     * player's interaction reach — projectiles can fly much further than a hand reaches.
     */
    public static Vec3 aimPoint() {
        Minecraft mc = Minecraft.getInstance();
        CursorRay ray = cursorRay(1.0f);
        Vec3 origin = ray.origin();
        Vec3 end = ray.end();
        BlockHitResult block = mc.level.clip(HeadCutaway.selectionContext(
                origin, end, mc.player, ClipContext.Fluid.NONE));
        Vec3 limit = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : end;
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(
                mc.player, origin, limit,
                new AABB(origin, limit).inflate(1.0),
                candidate -> !candidate.isSpectator() && candidate.isPickable(),
                origin.distanceToSqr(limit));
        if (entity != null) {
            return entity.getEntity().getBoundingBox().getCenter();
        }
        return block.getType() == HitResult.Type.BLOCK ? block.getLocation() : null;
    }

    /** Aim vector from the player's eye to whatever the cursor points at. */
    public static Vec3 direction() {
        Minecraft mc = Minecraft.getInstance();
        CursorRay ray = cursorRay(1.0f);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 axis = ray.end().subtract(ray.origin()).normalize();
        // The ray already spans the exact visible frustum; do not truncate it to 96 blocks
        // or reproject onto the eye plane — with the near plane behind the camera that would
        // aim at empty space behind the player. Use the full segment and its far end when
        // the cursor points at nothing.
        Vec3 target = aimPoint();
        if (target == null) {
            return axis;
        }
        Vec3 aim = target.subtract(eye);
        return aim.lengthSqr() > 1.0e-6 ? aim : axis;
    }

    /** Build a parallel ray through the current cursor pixel in the orthographic frustum. */
    private static CursorRay cursorRay(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        // Use the camera's actual look-at rotation, not the player's facing: the camera
        // aims at the player's head while the character faces its behaviour target.
        float yaw = camera.getYRot();
        float pitch = camera.getXRot();

        double a = Math.toRadians(yaw);
        double b = Math.toRadians(pitch);
        double sinA = Math.sin(a), cosA = Math.cos(a);
        double sinB = Math.sin(b), cosB = Math.cos(b);

        // Basis vectors of the camera: right, up, forward (matches Camera.getLookVector).
        Vector3f lookF = camera.getLookVector();
        Vec3 forward = new Vec3(lookF.x(), lookF.y(), lookF.z()).normalize();
        Vec3 right = new Vec3(-cosA, 0.0, -sinA);
        Vec3 up = new Vec3(-sinA * sinB, cosB, cosA * sinB);

        double halfHeight = ViewStateManager.span() / 2.0;
        double halfWidth = halfHeight * (double) mc.getWindow().getWidth()
                / (double) Math.max(1, mc.getWindow().getHeight());
        double screenWidth = Math.max(1, mc.getWindow().getScreenWidth());
        double screenHeight = Math.max(1, mc.getWindow().getScreenHeight());
        double screenRight = (2.0 * mc.mouseHandler.xpos() / screenWidth - 1.0) * halfWidth;
        double screenUp = (1.0 - 2.0 * mc.mouseHandler.ypos() / screenHeight) * halfHeight;

        // Match the render frustum EXACTLY. ProjectionMath pushes the frustum back by
        // `standoff` and sets near = ORTHOGRAPHIC_NEAR (a large negative), so the visible
        // depth range along the view axis is [near - standoff, far - standoff] relative to
        // the pinned camera. Starting at the camera (+0.05) instead misses everything the
        // frustum shows above/behind the eye: the cursor then hits the NEAR face of a wall
        // (placing on the player's side) and cannot reach blocks rendered behind the eye.
        // Launching from the frustum near plane makes the pick land on the same face the
        // pixel actually shows — the far face — which is the intended cross-face placement.
        float halfHeightBlocks = ViewStateManager.span() / 2.0f;
        float eyeY = mc.player != null
                ? (float) (mc.player.getY() + mc.player.getEyeHeight()) : halfHeightBlocks;
        float footY = mc.player != null ? (float) mc.player.getY() : 0.0f;
        float standoff = ViewStateManager.standoff(halfHeightBlocks, eyeY, footY);
        double far = Math.max(256.0, (float) mc.options.getEffectiveRenderDistance() * 32.0);
        double nearDepth = ProjectionMath.ORTHOGRAPHIC_NEAR - standoff;
        double farDepth = far - standoff;
        Vec3 origin = camPos
                .add(right.scale(screenRight))
                .add(up.scale(screenUp))
                .add(forward.scale(nearDepth));
        return new CursorRay(origin,
                camPos.add(right.scale(screenRight))
                        .add(up.scale(screenUp))
                        .add(forward.scale(farDepth)));
    }
}
