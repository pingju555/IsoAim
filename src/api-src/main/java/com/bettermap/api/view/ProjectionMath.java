/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.view;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Orthographic projection and screen/world conversion helpers. */
public final class ProjectionMath {
    public static final float DEFAULT_PITCH = 35.26439f;

    /**
     * Orthographic near plane, placed far BEHIND the camera.
     *
     * <p>The frustum is translated back by {@code standoff} along view -Z while the physical
     * camera stays at the player's eye. Anything above and behind the eye (e.g. a building's
     * roof) has a positive view-space Z. With the vanilla-style small positive near (0.05),
     * the effective near plane sits at {@code standoff - near} and slices those roofs off,
     * exposing the interior while the floor below survives — the "roof cut open" artefact.
     * A large negative near removes that plane entirely for the visible world; orthographic
     * depth is linear, so this costs no usable precision.
     */
    public static final float ORTHOGRAPHIC_NEAR = -1024.0f;

    private ProjectionMath() {
    }

    /**
     * Builds the orthographic projection matrix, blending from the vanilla perspective matrix.
     *
     * @param vanilla    the vanilla perspective projection matrix
     * @param progress   0 = perspective, 1 = full orthographic
     * @param halfWidth  half viewport width in world blocks
     * @param halfHeight half viewport height in world blocks
     * @param standoff   distance the world is pushed back along view space. The camera
     *                   itself stays at the player's eye; only the projection translates.
     *                   This puts the effective near plane behind the camera, above the
     *                   terrain, so bottom-row rays never start inside a hill.
     * @param far        far clip plane
     */
    public static Matrix4f orthographic(Matrix4f vanilla, float progress,
                                        float halfWidth, float halfHeight, float standoff,
                                        float far) {
        if (progress <= 0.0f) {
            return vanilla;
        }
        // Keep the physical camera at the player's eye and move the frustum back in view
        // space instead. The negative near plane sits far behind the camera so that neither
        // the bottom-row terrain cross-section nor the roofs of buildings above/behind the
        // eye get clipped. See ORTHOGRAPHIC_NEAR.
        float near = ORTHOGRAPHIC_NEAR;
        float distance = progress * standoff;
        Matrix4f ortho = new Matrix4f()
                .setOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight, near, far)
                .translate(0.0f, 0.0f, -distance);
        if (progress >= 1.0f) {
            return ortho;
        }
        Matrix4f perspective = new Matrix4f((Matrix4fc) vanilla).translate(0.0f, 0.0f, -distance);
        return new Matrix4f().zero()
                .lerp((Matrix4fc) perspective, 1.0f / (1.0f + distance))
                .lerp((Matrix4fc) ortho, progress);
    }

    /** Converts a screen-space drag (right/up in blocks) into a world-space horizontal offset. */
    public static Vector3f screenOffset(double yaw, double pitch, double right, double up) {
        double a = Math.toRadians(yaw);
        double b = Math.toRadians(pitch);
        return new Vector3f(
                (float) (-Math.cos(a) * right - Math.sin(a) * Math.sin(b) * up),
                (float) (Math.cos(b) * up),
                (float) (-Math.sin(a) * right + Math.cos(a) * Math.sin(b) * up)
        );
    }

    /** Converts world-space movement (forward/left in blocks) into a horizontal delta. */
    public static Vector3f worldMovement(double yaw, double forward, double left) {
        double a = Math.toRadians(yaw);
        return new Vector3f(
                (float) (-Math.sin(a) * forward + Math.cos(a) * left),
                0.0f,
                (float) (Math.cos(a) * forward + Math.sin(a) * left)
        );
    }

    /** Yaw a horizontal movement vector is facing (degrees). */
    public static float facingYaw(Vector3f movement) {
        return (float) Math.toDegrees(Math.atan2(-movement.x(), movement.z()));
    }
}
