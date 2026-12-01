/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Elytra steering for the orthographic view. Two mutually exclusive input modes, switched
 * at runtime with {@link ViewKeys#FLIGHT_MODE}:
 *
 * <ul>
 *   <li><b>CURSOR</b> — the free cursor is a self-centring flight stick: horizontal offset
 *       turns, vertical offset climbs / dives. Both axes spring back to the screen centre.</li>
 *   <li><b>WASD</b> — A/D turn, W climbs, S dives. The mouse is not a flight input.</li>
 * </ul>
 *
 * <p>Both modes share the same semantics. Yaw is a turn <i>rate</i> integrated into a
 * persistent heading, so the new heading is kept when the input stops. Pitch is also a rate,
 * but with <b>automatic leveling</b>: as soon as there is no pitch input, the commanded pitch
 * walks back to zero at a constant angular rate. That makes level flight the default state
 * and gives an exact leveling time:
 *
 * <pre>
 *   LEVEL_RATE = MAX_PITCH / (LEVEL_SECONDS * 20)   [deg/tick]
 *   t_level(pitch) = |pitch| / MAX_PITCH * LEVEL_SECONDS   [seconds]
 * </pre>
 *
 * <p>All three rotations are written together, exactly like vanilla {@code Player.turn()}:
 * elytra travel builds its view vector from {@code yHeadRot}, and the character model uses
 * {@code yBodyRot}. Writing only {@code yRot} made flight stay on the old heading.
 *
 * <p>Cursor interaction is suspended while flying (see {@link CursorPicking}).
 * Runs on {@link ClientTickEvent.Post}, after the tick, so our rotation writes never land
 * inside the elytra physics step.
 */
public final class FlightControl {
    /** The two exclusive flight input schemes. */
    public enum SteerMode {
        CURSOR, WASD
    }

    /** Yaw degrees per tick at a screen edge / while one steering key is held (≈100°/s). */
    private static final float YAW_RATE = 5.0f;
    /** Pitch degrees per tick at a screen edge / while W or S is held (≈40°/s). */
    private static final float PITCH_RATE = 2.0f;
    /** Pitch limit. Positive XRot looks down in Minecraft. */
    private static final float MAX_PITCH = 60.0f;
    /** Seconds to level from a full 60° deflection with no input. */
    private static final float LEVEL_SECONDS = 2.0f;
    /** Constant leveling rate derived from LEVEL_SECONDS, in degrees per tick. */
    private static final float LEVEL_RATE = MAX_PITCH / (LEVEL_SECONDS * 20.0f);
    /** Cursor dead zone around the vertical centre that counts as "no pitch input". */
    private static final float PITCH_DEADZONE = 0.04f;
    /** Per-tick fraction by which the cursor springs back to screen centre on both axes. */
    private static final float CURSOR_RECENTER = 0.10f;
    /** Per-tick interpolation toward the requested yaw / pitch; 1.0 would be instant. */
    private static final float STEER = 0.35f;
    /** HUD gauge full scale for the remaining-turn readout. */
    private static final float MAX_YAW_ERROR = 15.0f;

    private static SteerMode mode = SteerMode.CURSOR;
    /** Heading the stick is asking for. Persists across ticks so a turn sticks. */
    private static float desiredYaw = 0.0f;
    /** Pitch the stick is asking for; walks back to zero when there is no input. */
    private static float desiredPitch = 0.0f;
    /** True when the previous tick was also a flight tick (hand-over initialisation). */
    private static boolean wasFlying = false;
    /** Signed remaining turn (desired − actual), for the HUD gauge. */
    private static float yawError = 0.0f;
    /** Whether the pitch is currently auto-leveling (no pitch input). */
    private static boolean leveling = false;
    private static int bettermap$tick = 0;

    /** Y of the first non-air block directly below the player; refreshed periodically. */
    private static int groundY = Integer.MIN_VALUE;
    /** Scan ground at most every 10 ticks; block scans are the expensive part. */
    private static final int GROUND_SCAN_INTERVAL = 10;

    private FlightControl() {
    }

    public static boolean flying() {
        Minecraft mc = Minecraft.getInstance();
        return ViewStateManager.renderingOrthographic()
                && mc.player != null && mc.player.isAlive()
                && mc.player.isFallFlying();
    }

    public static SteerMode mode() {
        return mode;
    }

    /** ASCII-only label for the flight HUD; marks active auto-leveling. */
    public static String modeLabel() {
        String base = mode == SteerMode.CURSOR ? "CURSOR YAW/PITCH" : "WASD   YAW/PITCH";
        return leveling ? base + " LVL" : base;
    }

    /** Seconds needed to level from {@code pitchDegrees} with no input. */
    public static float levelTime(float pitchDegrees) {
        return Math.abs(pitchDegrees) / MAX_PITCH * LEVEL_SECONDS;
    }

    /** Switch modes without snapping the heading or the climb angle. */
    public static void toggleMode() {
        Minecraft mc = Minecraft.getInstance();
        mode = (mode == SteerMode.CURSOR) ? SteerMode.WASD : SteerMode.CURSOR;
        LocalPlayer player = mc.player;
        if (player != null && flying()) {
            desiredYaw = player.getYRot();
            desiredPitch = player.getXRot();
            yawError = 0.0f;
        }
        if (mode == SteerMode.CURSOR) {
            // Neutral stick: the pitch command is kept and will level out from here.
            centreCursor(mc);
        }
    }

    /** Full-scale yaw error, so the HUD gauge can normalise its needle. */
    public static float maxYawOffset() {
        return MAX_YAW_ERROR;
    }

    /** Current remaining turn in degrees (±MAX_YAW_ERROR); zero once the turn completes. */
    public static float yawError() {
        return yawError;
    }

    /**
     * Altitude readout: absolute Y is straight from the player (the F3 value); ground is
     * the first non-air block below the feet, found by a throttled vertical scan. Client
     * heightmaps can be unpopulated here (return world min Y), so we sample blocks instead.
     *
     * @return {@code {absoluteY, groundY, aboveGround}}; groundY is world min Y if no block
     *         was found before the world floor
     */
    public static float[] altitude() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            return new float[] {0.0f, 0.0f, 0.0f};
        }
        float y = (float) player.getY();
        float ground = groundY == Integer.MIN_VALUE ? (float) level.dimensionType().minY() : groundY;
        return new float[] {y, ground, Math.max(0.0f, y - ground - 1.0f)};
    }

    /** Throttled downward block scan: first non-air block under the player's feet. */
    private static void scanGround(Minecraft mc, LocalPlayer player) {
        Level level = mc.level;
        if (level == null) {
            return;
        }
        int x = Mth.floor(player.getX());
        int z = Mth.floor(player.getZ());
        int bottom = level.dimensionType().minY();
        int feet = Mth.floor(player.getY()) - 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = feet; y >= bottom; y--) {
            cursor.set(x, y, z);
            if (!level.getBlockState(cursor).isAir()) {
                groundY = y;
                return;
            }
        }
        groundY = bottom;
    }

    /** Runs on {@link ClientTickEvent.Post}: steer the player from the active input mode. */
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !flying()) {
            wasFlying = false;
            return;
        }
        if (!wasFlying) {
            // Take over at the heading / pitch we already have. No snap to the camera.
            desiredYaw = player.getYRot();
            desiredPitch = player.getXRot();
            wasFlying = true;
            groundY = Integer.MIN_VALUE; // force a fresh ground sample on flight entry
            if (mode == SteerMode.CURSOR) {
                centreCursor(mc);
            }
        }
        // Ground is only needed for the HUD altimeter; keep the block scan off the hot path.
        if (groundY == Integer.MIN_VALUE || bettermap$tick % GROUND_SCAN_INTERVAL == 0) {
            scanGround(mc, player);
        }

        double screenWidth = Math.max(1, mc.getWindow().getScreenWidth());
        double screenHeight = Math.max(1, mc.getWindow().getScreenHeight());
        double nx = 0.0;
        double ny = 0.0;
        float pitchInput = 0.0f;

        if (mode == SteerMode.CURSOR) {
            nx = Mth.clamp(mc.mouseHandler.xpos() / screenWidth * 2.0 - 1.0, -1.0, 1.0);
            ny = Mth.clamp(1.0 - mc.mouseHandler.ypos() / screenHeight * 2.0, -1.0, 1.0);
            desiredYaw = Mth.wrapDegrees(desiredYaw + (float) (nx * YAW_RATE));
            // Cursor up = climb = negative XRot. Dead zone means "hands off the stick".
            if (Math.abs(ny) > PITCH_DEADZONE) {
                pitchInput = (float) (-ny * PITCH_RATE);
            }
        } else {
            // A/D turn; W climbs (XRot decreases), S dives. Vanilla's own forward impulse
            // is left alone for elytra thrust; left/right impulse barely affects flight.
            float turn = (mc.options.keyRight.isDown() ? 1.0f : 0.0f)
                    - (mc.options.keyLeft.isDown() ? 1.0f : 0.0f);
            desiredYaw = Mth.wrapDegrees(desiredYaw + turn * YAW_RATE);
            pitchInput = ((mc.options.keyDown.isDown() ? 1.0f : 0.0f)
                    - (mc.options.keyUp.isDown() ? 1.0f : 0.0f)) * PITCH_RATE;
        }

        leveling = pitchInput == 0.0f;
        if (leveling) {
            // Constant-rate auto-trim: level flight whenever no pitch input is present.
            desiredPitch = moveTowards(desiredPitch, 0.0f, LEVEL_RATE);
        } else {
            desiredPitch = Mth.clamp(desiredPitch + pitchInput, -MAX_PITCH, MAX_PITCH);
        }

        yawError = Mth.wrapDegrees(desiredYaw - player.getYRot());
        float yaw = Mth.wrapDegrees(player.getYRot() + yawError * STEER);
        // Player.turn() writes all three. Elytra reads yHeadRot via getViewVector(), and
        // the model renders yBodyRot; setting only yRot made flight stay on the old heading.
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);

        // Mth.lerp signature is (delta, start, end): the factor comes FIRST.
        float pitch = Mth.lerp(STEER, player.getXRot(), desiredPitch);
        player.setXRot(pitch);

        if (mode == SteerMode.CURSOR) {
            // Both axes spring back. Once the stick is centred there is no input, so the
            // pitch command starts its constant-rate walk back to level flight.
            double centreX = screenWidth / 2.0;
            double centreY = screenHeight / 2.0;
            double x = mc.mouseHandler.xpos();
            double y = mc.mouseHandler.ypos();
            double newX = x + (centreX - x) * CURSOR_RECENTER;
            double newY = y + (centreY - y) * CURSOR_RECENTER;
            if (Math.abs(newX - x) > 0.05 || Math.abs(newY - y) > 0.05) {
                GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), newX, newY);
            }
        }

        bettermap$tick++;
    }

    /** Park the cursor at the exact screen centre so the stick reads as neutral. */
    private static void centreCursor(Minecraft mc) {
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),
                mc.getWindow().getScreenWidth() / 2.0,
                mc.getWindow().getScreenHeight() / 2.0);
    }

    /** Linear approach with a fixed per-tick step; gives an exact leveling time. */
    private static float moveTowards(float value, float target, float maxDelta) {
        return value < target
                ? Math.min(value + maxDelta, target)
                : Math.max(value - maxDelta, target);
    }
}
