/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Holds the two baked map textures and their cameras. One shared per client. */
@OnlyIn(Dist.CLIENT)
public final class MapScene {
    // Full-screen world map: free camera, high-res bake.
    public static final MapCamera CAMERA = new MapCamera(45.0f, 45.0f, 128.0f);
    public static final BakedMapTexture WORLD_TEX = new BakedMapTexture("world", 256);
    static { WORLD_TEX.setMinBakeIntervalMs(100); }

    // HUD minimap: north-up by default; manual 8-step yaw is persisted.
    public static final MapCamera HUD_CAMERA = new MapCamera(0.0f, 75.0f, 48.0f);
    public static final BakedMapTexture HUD_TEX = new BakedMapTexture("hud", 160);
    static { HUD_TEX.setMinBakeIntervalMs(80); }

    private MapScene() {
    }

    /** Must be called from the first client tick, never from a mod constructor. */
    public static void ensureTextures() {
        WORLD_TEX.ensureRegistered();
        HUD_TEX.ensureRegistered();
    }

    /** Apply persisted HUD view settings after HudMapSettings.load(). */
    public static void applyHudSettings() {
        HUD_CAMERA.setYaw(MapCamera.YAW_STEPS[HudMapSettings.yawStep()]);
        HUD_CAMERA.setPitch(MapCamera.PITCH_STEPS[HudMapSettings.pitchStep()]);
    }

    /** Manually rotate the HUD through the 8 yaw steps and remember the result. */
    public static void rotateHudYaw(int steps) {
        int current = HUD_CAMERA.yawIndex();
        int next = Math.floorMod(current + steps, MapCamera.YAW_STEPS.length);
        HUD_CAMERA.rotateYawSteps(next - current);
        HudMapSettings.setYawStep(next);
    }

    /** Cycle the HUD through the 5 fixed pitch steps and remember the result. */
    public static void cycleHudPitch() {
        HUD_CAMERA.cyclePitch();
        HudMapSettings.setPitchStep(HUD_CAMERA.pitchIndex());
    }

    /** Called each client tick to keep the follow cameras centred on the player. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        float px = (float) player.getX();
        float py = (float) player.getY() + 1.0f;
        float pz = (float) player.getZ();

        if (CAMERA.followPlayer()) {
            CAMERA.setCenter(px, py, pz);
        }
        if (HUD_CAMERA.followPlayer()) {
            HUD_CAMERA.setCenter(px, py, pz);
        }
        // HUD yaw intentionally does NOT follow the player; that caused severe stutter.
    }

    /** Bake the HUD texture (callers throttle for performance). */
    public static void updateHud() {
        HUD_TEX.update(HUD_CAMERA.yaw(), HUD_CAMERA.pitch(), HUD_CAMERA.zoom(),
                HUD_CAMERA.centerX(), HUD_CAMERA.centerY(), HUD_CAMERA.centerZ(), false);
    }

    /** Bake the world-map texture. */
    public static void updateWorld() {
        WORLD_TEX.update(CAMERA.yaw(), CAMERA.pitch(), CAMERA.zoom(),
                CAMERA.centerX(), CAMERA.centerY(), CAMERA.centerZ(), false);
    }
}
