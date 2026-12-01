/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Keybindings for the orthographic view. */
@OnlyIn(Dist.CLIENT)
public final class ViewKeys {
    public static final KeyMapping TOGGLE = new KeyMapping(
            "key.bettermap_view.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.bettermap_view");
    public static final KeyMapping PREV = new KeyMapping(
            "key.bettermap_view.prev", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, "key.categories.bettermap_view");
    public static final KeyMapping NEXT = new KeyMapping(
            "key.bettermap_view.next", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, "key.categories.bettermap_view");
    /** Hold this and move the cursor to rotate yaw / pitch, like IsometricProjection's fine rotation. */
    public static final KeyMapping ROTATE_VIEW = new KeyMapping(
            "key.bettermap_view.rotate_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, "key.categories.bettermap_view");
    public static final KeyMapping ZOOM_IN = new KeyMapping(
            "key.bettermap_view.zoom_in", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_EQUAL, "key.categories.bettermap_view");
    public static final KeyMapping ZOOM_OUT = new KeyMapping(
            "key.bettermap_view.zoom_out", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_MINUS, "key.categories.bettermap_view");
    /** Switch elytra steering between the cursor stick and WASD. */
    public static final KeyMapping FLIGHT_MODE = new KeyMapping(
            "key.bettermap_view.flight_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.bettermap_view");
    /** Adjust head cutaway layer count (, fewer / . more). */
    public static final KeyMapping CUTAWAY_LESS = new KeyMapping(
            "key.bettermap_view.cutaway_less", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA, "key.categories.bettermap_view");
    public static final KeyMapping CUTAWAY_MORE = new KeyMapping(
            "key.bettermap_view.cutaway_more", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PERIOD, "key.categories.bettermap_view");

    private ViewKeys() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE);
        event.register(PREV);
        event.register(NEXT);
        event.register(ROTATE_VIEW);
        event.register(ZOOM_IN);
        event.register(ZOOM_OUT);
        event.register(FLIGHT_MODE);
        event.register(CUTAWAY_LESS);
        event.register(CUTAWAY_MORE);
    }

    /** True while the player holds the rotate key in an active orthographic view. */
    public static boolean rotating() {
        Minecraft mc = Minecraft.getInstance();
        return ROTATE_VIEW.isDown()
                && ViewStateManager.renderingOrthographic()
                && mc.screen == null
                && mc.getOverlay() == null
                && mc.isWindowActive();
    }

    public static void tick() {
        if (TOGGLE.consumeClick()) ViewStateManager.toggle();
        if (PREV.consumeClick()) {
            int i = ViewConfig.selectedIndex() - 1;
            ViewStateManager.applyPreset((i + ViewConfig.presets().size()) % ViewConfig.presets().size());
        }
        if (NEXT.consumeClick()) {
            int i = ViewConfig.selectedIndex() + 1;
            ViewStateManager.applyPreset(i % ViewConfig.presets().size());
        }
        if (ZOOM_IN.consumeClick()) ViewStateManager.zoom(-4.0f);
        if (ZOOM_OUT.consumeClick()) ViewStateManager.zoom(4.0f);
        if (FLIGHT_MODE.consumeClick() && ViewStateManager.renderingOrthographic()) {
            FlightControl.toggleMode();
        }
        if (ViewStateManager.renderingOrthographic()) {
            if (CUTAWAY_LESS.consumeClick()) HeadCutaway.adjust(-1);
            if (CUTAWAY_MORE.consumeClick()) HeadCutaway.adjust(1);
        }
    }
}
