/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * Keeps the character model facing whatever the current behaviour points at, without
 * feeding that facing back into the camera (the camera has its own independent view yaw).
 *
 * <ul>
 *   <li>While moving: WASD is reinterpreted in the camera's screen space, and the player
 *       faces the resulting world-space move direction (so W is always "up on screen").</li>
 *   <li>While standing still: the player faces the cursor target (the block/entity that
 *       break / place / attack / throw would act on). This is what stops the old behaviour
 *       of "face forward but place a block behind you".</li>
 * </ul>
 *
 * <p>Adapted from IsometricProjection's IsometricControls.movement (GPL-3.0-only).
 */
public final class PlayerFacing {
    private PlayerFacing() {
    }

    /** Runs on {@link MovementInputUpdateEvent}: remap WASD to screen space and face movement. */
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player) {
            return;
        }
        if (FlightControl.flying()) {
            // WASD mode borrows W/S for pitch. Scrub the vanilla forward impulse so that
            // those keys do NOT also accelerate / brake the elytra. This event fires after
            // Input.tick() and before LocalPlayer.serverAiStep() copies forwardImpulse to
            // zza, so clearing here removes the vanilla thrust without touching the raw
            // key state our own pitch control reads. Cursor mode and non-flying movement
            // keep the vanilla input untouched.
            if (FlightControl.mode() == FlightControl.SteerMode.WASD) {
                event.getInput().forwardImpulse = 0.0f;
            }
            return; // elytra steering owns the player facing while flying
        }
        if (!CursorPicking.controlling()) {
            return;
        }
        LocalPlayer player = mc.player;
        Input input = event.getInput();

        // Interpret the raw WASD axes in the camera's view frame.
        float forward = input.forwardImpulse;
        float left = input.leftImpulse;
        double a = Math.toRadians(ViewStateManager.yaw());
        double worldX = -Math.sin(a) * forward + Math.cos(a) * left;
        double worldZ = Math.cos(a) * forward + Math.sin(a) * left;
        float speed = (float) Math.hypot(worldX, worldZ);

        if (speed > 1.0e-5f) {
            float desiredYaw = (float) Math.toDegrees(Math.atan2(-worldX, worldZ));
            player.setYRot(desiredYaw);
            player.setYHeadRot(desiredYaw);
            player.setYBodyRot(desiredYaw);
            player.setXRot(0.0f);
        }

        // Feed vanilla a single forward impulse along the new facing so the actual
        // displacement matches the screen-space intent.
        input.leftImpulse = 0.0f;
        input.forwardImpulse = Math.min(1.0f, speed);
        input.up = input.forwardImpulse > 0.0f;
        input.down = input.forwardImpulse < 0.0f;
        input.left = false;
        input.right = false;
    }
}
