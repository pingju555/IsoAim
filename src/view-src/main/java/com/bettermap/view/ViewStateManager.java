/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import com.bettermap.api.view.ViewPreset;
import com.bettermap.api.view.ViewState;
import com.bettermap.api.view.ViewStateChangedEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * Client-side camera state. Publishes ViewStateChangedEvent on the NeoForge event bus.
 *
 * <p>The <b>view</b> yaw/pitch (where the orthographic camera looks from) is deliberately
 * separate from the <b>player</b> yaw (which way the character model faces). The camera
 * faces the player's head; the player faces whatever the current behaviour points at —
 * the movement direction while walking, or the cursor target while interacting.
 */
@OnlyIn(Dist.CLIENT)
public final class ViewStateManager {
    private static boolean active = false;
    private static float progress = 0.0f;
    private static float span = ViewPreset.ISOMETRIC.span();
    private static float standoff = ViewPreset.ISOMETRIC.standoff();
    private static final Matrix4f projection = new Matrix4f();
    private static float projectionNear = 0.05f;
    private static CameraType previousCameraType = CameraType.FIRST_PERSON;

    /** Independent camera heading/pitch, changed only by presets and Alt+mouse. */
    private static float viewYaw = ViewPreset.ISOMETRIC.yaw();
    private static float viewPitch = ViewPreset.ISOMETRIC.pitch();

    /**
     * View state restored by the O key. Without this, re-entering the orthographic view
     * always reapplied the selected preset and threw away any Alt+mouse rotation / zoom.
     */
    private static boolean hasRemembered = false;
    private static float rememberedYaw;
    private static float rememberedPitch;
    private static float rememberedSpan;

    private ViewStateManager() {
    }

    public static boolean active() {
        return active;
    }

    public static boolean renderingOrthographic() {
        return active && progress > 0.0f;
    }

    public static float progress() {
        return progress;
    }

    public static float span() {
        return span;
    }

    /**
     * Third-person style camera standoff: pull the frustum back along the view axis so the
     * orthographic near plane's lower edge stays above the player's feet. Without this, the
     * near plane cuts into the ground and exposes a horizontal cross-section ("地下剖面").
     */
    public static float standoff(float halfHeight, float eyeY, float footY) {
        // Looking up or level: backing along -look moves the camera down, so keep the
        // pull-back short here; CameraMixin's required-lift handles ground clearance.
        if (viewPitch <= 0.0f) return 16.0f;
        // Clamp the angle (not sin), otherwise the geometry no longer balances.
        float effective = Mth.clamp(viewPitch, ViewPreset.MIN_PITCH, ViewPreset.MAX_PITCH);
        double rad = Math.toRadians(effective);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double need = (halfHeight * cos - (eyeY - footY) + 2.0) / sin;
        return (float) Mth.clamp(need, 16.0f, Math.max(512.0f, halfHeight * 16.0f));
    }

    /** Independent camera yaw (not the player's facing). */
    public static float yaw() {
        return viewYaw;
    }

    /** Independent camera pitch (not the player's facing). */
    public static float rawPitch() {
        return viewPitch;
    }

    /** Clamped camera pitch, used only by the standoff math. */
    public static float pitch() {
        return Mth.clamp(viewPitch, ViewPreset.MIN_PITCH, ViewPreset.MAX_PITCH);
    }

    /** Called once per frame by GameRendererMixin before world rendering. */
    public static void advance() {
        ViewConfig.load();
        float target = active ? 1.0f : 0.0f;
        float delta = 0.08f;
        if (progress < target) {
            progress = Math.min(target, progress + delta);
        } else if (progress > target) {
            progress = Math.max(target, progress - delta);
        }
    }

    public static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        active = !active;
        if (active) {
            if (progress <= 0.0f) {
                previousCameraType = mc.options.getCameraType();
            }
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            if (hasRemembered) {
                // Re-enter with the exact yaw / pitch / span from before, not the preset.
                viewYaw = rememberedYaw;
                viewPitch = rememberedPitch;
                span = rememberedSpan;
            } else {
                applyPreset(ViewConfig.selectedIndex());
            }
        } else {
            rememberedYaw = viewYaw;
            rememberedPitch = viewPitch;
            rememberedSpan = span;
            hasRemembered = true;
            mc.options.setCameraType(previousCameraType);
        }
        publish();
    }

    public static void applyPreset(int index) {
        ViewConfig.load();
        var presets = ViewConfig.presets();
        if (index >= 0 && index < presets.size()) {
            ViewPreset p = presets.get(index);
            viewYaw = p.yaw();
            viewPitch = p.pitch();
            span = p.span();
            standoff = p.standoff();
            ViewConfig.select(index);
            publish();
        }
    }

    public static void rotate(float deltaYaw) {
        viewYaw += deltaYaw;
        wrapView();
        publish();
    }

    public static void changePitch(float delta) {
        viewPitch = Mth.clamp(viewPitch + delta, ViewPreset.MIN_PITCH, ViewPreset.MAX_PITCH);
        publish();
    }

    /**
     * Rotate from raw mouse deltas while Alt is held. Uses the vanilla pitch range: the
     * camera clip/lift (not a pitch limit) keeps it out of the ground.
     */
    public static void rotateFromMouse(double deltaX, double deltaY) {
        final float sensitivity = 0.15f;
        viewYaw += (float) (deltaX * sensitivity);
        viewPitch = Mth.clamp(viewPitch + (float) (deltaY * sensitivity), -89.0f, 89.0f);
        wrapView();
        publish();
    }

    private static void wrapView() {
        viewYaw = viewYaw % 360.0f;
        if (viewYaw < 0.0f) viewYaw += 360.0f;
    }

    public static void zoom(float delta) {
        span = Math.max(ViewPreset.MIN_SPAN, Math.min(ViewPreset.MAX_SPAN, span + delta));
        publish();
    }

    public static Matrix4f projectionSnapshot() {
        return projection;
    }

    public static void setProjection(Matrix4f matrix) {
        projection.set(matrix);
    }

    /**
     * Orthographic near plane. On the surface it is pushed BEHIND the camera so every
     * screen ray starts high above the terrain instead of inside a nearby hill (which
     * rendered as a black cross-section). Underground the camera sits in a cave, so the
     * near plane stays just in front of it and entity-like clipping keeps it in the cave.
     */
    public static float projectionNear(float standoff, boolean underground) {
        return underground ? 0.05f : -Math.max(32.0f, standoff * 1.5f);
    }

    /**
     * Client heightmaps may be unpopulated (getHeight returns world min Y), so decide
     * "underground" from actual blocks around the player's head instead.
     */
    public static boolean underground(net.minecraft.world.level.BlockGetter level,
                                      net.minecraft.world.phys.Vec3 eye) {
        if (level == null) {
            return false;
        }
        BlockPos p = BlockPos.containing(eye);
        // Solid block at/above the head means no open sky until proven otherwise.
        for (int dy = 0; dy <= 16; dy++) {
            if (level.getBlockState(p.above(dy)).isSolid()) {
                return true;
            }
        }
        return false;
    }

    public static float projectionNear() {
        return projectionNear;
    }

    public static void setProjectionNear(float near) {
        projectionNear = near;
    }

    public static void publish() {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        var dim = level != null ? level.dimension() : Level.OVERWORLD;
        var camera = mc.player != null
                ? new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ())
                : Vec3.ZERO;
        NeoForge.EVENT_BUS.post(new ViewStateChangedEvent(
                new ViewState(active, yaw(), pitch(), span,
                        camera.x, camera.y, camera.z, dim, progress, new Matrix4f(projection))));
    }
}
