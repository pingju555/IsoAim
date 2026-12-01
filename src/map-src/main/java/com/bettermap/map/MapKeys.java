/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Keybindings for the map sandbox. */
@OnlyIn(Dist.CLIENT)
public final class MapKeys {
    /** Toggle the HUD minimap. */
    public static final KeyMapping TOGGLE_MAP = new KeyMapping(
            "key.bettermap_map.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M,
            "key.categories.bettermap_map");
    /** Open the full-screen world map. */
    public static final KeyMapping OPEN_WORLD_MAP = new KeyMapping(
            "key.bettermap_map.open_map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G,
            "key.categories.bettermap_map");
    /** Add a waypoint at the player's current position. */
    public static final KeyMapping ADD_WAYPOINT = new KeyMapping(
            "key.bettermap_map.add_waypoint", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B,
            "key.categories.bettermap_map");
    /** Rotate the HUD minimap one 45-degree step counter-clockwise. */
    public static final KeyMapping HUD_YAW_LEFT = new KeyMapping(
            "key.bettermap_map.hud_yaw_left", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET,
            "key.categories.bettermap_map");
    /** Rotate the HUD minimap one 45-degree step clockwise. */
    public static final KeyMapping HUD_YAW_RIGHT = new KeyMapping(
            "key.bettermap_map.hud_yaw_right", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET,
            "key.categories.bettermap_map");
    /** Cycle the HUD minimap through the 5 fixed pitch steps. */
    public static final KeyMapping HUD_PITCH = new KeyMapping(
            "key.bettermap_map.hud_pitch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P,
            "key.categories.bettermap_map");

    private MapKeys() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_MAP);
        event.register(OPEN_WORLD_MAP);
        event.register(ADD_WAYPOINT);
        event.register(HUD_YAW_LEFT);
        event.register(HUD_YAW_RIGHT);
        event.register(HUD_PITCH);
    }
}
