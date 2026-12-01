/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Independent map camera state. The camera is deliberately discrete: 8 yaw steps,
 * 5 pitch steps and a fixed zoom ladder. This mirrors Diorama's design and makes
 * tile baking/cache reuse practical instead of rebaking a unique image per degree.
 */
@OnlyIn(Dist.CLIENT)
public final class MapCamera {
    /** 8 horizontal directions; 360 is the same state as 0 and is normalized away. */
    public static final float[] YAW_STEPS = {
            0.0f, 45.0f, 90.0f, 135.0f, 180.0f, 225.0f, 270.0f, 315.0f
    };

    /** Fixed selectable pitches; the map never free-tilts. */
    public static final float[] PITCH_STEPS = {30.0f, 45.0f, 60.0f, 75.0f, 90.0f};

    /** Zoom ladder; index doubles as the tile cache LOD. */
    public static final float[] ZOOM_STEPS = {
            8.0f, 12.0f, 16.0f, 24.0f, 32.0f, 48.0f, 64.0f, 96.0f,
            128.0f, 192.0f, 256.0f, 384.0f, 512.0f, 640.0f
    };

    /** Vertical band encoded as the "layer" part of a tile cache key. */
    public static final int LAYER_HEIGHT = 48;

    private float yaw, pitch, zoom;
    private float yawResidual;
    private float centerX, centerY = 70.0f, centerZ;
    private boolean followPlayer = true;

    public MapCamera(float yaw, float pitch, float zoom) {
        this.yaw = snapYaw(yaw);
        this.pitch = snapPitch(pitch);
        this.zoom = snapZoom(zoom);
    }

    public void setCenter(float x, float y, float z) {
        this.centerX = x;
        this.centerY = layerCenterY(y);
        this.centerZ = z;
    }

    /** Snap a world Y to the centre of its cache layer. */
    public static float layerCenterY(float y) {
        int layer = Math.floorDiv((int) y, LAYER_HEIGHT);
        return layer * LAYER_HEIGHT + LAYER_HEIGHT * 0.5f;
    }

    public void pan(float dx, float dz) {
        this.followPlayer = false;
        this.centerX += dx;
        this.centerZ += dz;
    }

    /** Accumulate free-form drag input, then snap to the nearest 45-degree step. */
    public void rotateYaw(float dYaw) {
        yawResidual += dYaw;
        float half = 45.0f * 0.5f;
        int steps = (int) Math.floor((yawResidual + half) / 45.0f);
        if (steps == 0) return;
        yawResidual -= steps * 45.0f;
        rotateYawSteps(steps);
    }

    /** Rotate by whole 45-degree steps (positive = clockwise in screen space). */
    public void rotateYawSteps(int steps) {
        int current = yawIndex();
        int next = Math.floorMod(current + steps, YAW_STEPS.length);
        yaw = YAW_STEPS[next];
        yawResidual = 0.0f;
    }

    /** Snap directly to the closest yaw step (used by the player-following HUD). */
    public void setYaw(float degrees) {
        yawResidual = 0.0f;
        yaw = snapYaw(degrees);
    }

    /**
     * Sticky 8-step yaw follow. The HUD only changes direction once the player has turned
     * clearly past the half-step boundary, so mouse jitter at a boundary cannot ping-pong
     * between two steps and invalidate the tile cache every tick.
     */
    public boolean setYawSticky(float degrees, float deadbandDegrees) {
        int target = nearestIndex(YAW_STEPS, degrees);
        if (target == yawIndex()) return false;
        float diff = wrapDegrees(degrees - yaw);
        float threshold = 45.0f * 0.5f + Math.max(0.0f, deadbandDegrees);
        if (Math.abs(diff) < threshold) return false;
        yawResidual = 0.0f;
        yaw = YAW_STEPS[target];
        return true;
    }

    private static float wrapDegrees(float degrees) {
        float d = degrees % 360.0f;
        if (d > 180.0f) d -= 360.0f;
        if (d < -180.0f) d += 360.0f;
        return d;
    }

    /** Set a fixed pitch step directly. */
    public void setPitch(float p) {
        this.pitch = snapPitch(p);
    }

    /** Cycle to the next fixed pitch step (wrapping). Returns the new pitch. */
    public float cyclePitch() {
        int idx = pitchIndex();
        this.pitch = PITCH_STEPS[(idx + 1) % PITCH_STEPS.length];
        return this.pitch;
    }

    /** Move one rung on the zoom/lod ladder, then zoom out (factor > 1) or in (factor < 1). */
    public void zoomBy(float factor) {
        if (factor == 1.0f) return;
        int idx = zoomIndex();
        setZoomStep(idx + (factor > 1.0f ? 1 : -1));
    }

    public void setZoom(float z) {
        this.zoom = snapZoom(z);
    }

    private void setZoomStep(int idx) {
        int clamped = Math.max(0, Math.min(ZOOM_STEPS.length - 1, idx));
        this.zoom = ZOOM_STEPS[clamped];
    }

    public void setFollowPlayer(boolean follow) { this.followPlayer = follow; }
    public boolean followPlayer() { return followPlayer; }

    public float centerX() { return centerX; }
    public float centerY() { return centerY; }
    public float centerZ() { return centerZ; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public float zoom() { return zoom; }
    public int zoomIndex() { return nearestIndex(ZOOM_STEPS, zoom); }
    public int yawIndex() { return nearestIndex(YAW_STEPS, yaw); }
    public int pitchIndex() { return nearestIndex(PITCH_STEPS, pitch); }

    public static int lodFor(float zoom) {
        return nearestIndex(ZOOM_STEPS, zoom);
    }

    private static float snapYaw(float degrees) {
        return YAW_STEPS[nearestIndex(YAW_STEPS, degrees)];
    }

    private static float snapPitch(float degrees) {
        return PITCH_STEPS[nearestIndex(PITCH_STEPS, degrees)];
    }

    private static float snapZoom(float value) {
        return ZOOM_STEPS[nearestIndex(ZOOM_STEPS, value)];
    }

    private static int nearestIndex(float[] steps, float value) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < steps.length; i++) {
            double d = Math.abs(steps[i] - value);
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * Project a world point to a position inside a size×size baked image.
     * Mirrors IsoBaker's camera basis so markers line up with the baked terrain.
     */
    public ScreenPoint project(float x, float y, float z, int size) {
        float ay = (float) Math.toRadians(yaw);
        float ap = (float) Math.toRadians(pitch);
        float cyaw = (float) Math.cos(ay), syaw = (float) Math.sin(ay);
        float cpit = (float) Math.cos(ap), spit = (float) Math.sin(ap);
        float fx = -syaw * cpit, fy = -spit, fz = cyaw * cpit;
        float rx = -cyaw, ry = 0.0f, rz = -syaw;
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;
        float dx = x - centerX, dy = y - centerY, dz = z - centerZ;
        float right = dx * rx + dy * ry + dz * rz;
        float up = dx * ux + dy * uy + dz * uz;
        float scale = size / (2.0f * zoom);
        float px = size * 0.5f + right * scale;
        float py = size * 0.5f - up * scale;
        return new ScreenPoint(px, py);
    }

    public record ScreenPoint(float x, float y) {}
}
