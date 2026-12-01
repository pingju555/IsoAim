/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

@Mod(value = "bettermap_view", dist = Dist.CLIENT)
public final class BetterMapView {
    /** Whether we are currently managing the cursor mode ourselves. */
    private static boolean cursorManaged = false;
    /** Whether the rotate key is currently holding a captured pointer. */
    private static boolean pointerCaptured = false;

    public BetterMapView(IEventBus modBus) {
        ViewConfig.load();
        modBus.addListener(this::registerKeys);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        // Must beat TACZ's own NORMAL-priority ShootKey tick: the server reads the
        // player's rotation when the timestamp-only shoot packet is handled.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, TaczCompat::onClientTick);
        NeoForge.EVENT_BUS.addListener(PlayerFacing::onMovementInput);
        NeoForge.EVENT_BUS.addListener(FlightControl::onClientTick);
        NeoForge.EVENT_BUS.addListener(HeadCutaway::tick);
        NeoForge.EVENT_BUS.addListener(CursorStyle::render);
        NeoForge.EVENT_BUS.addListener(FlightHud::render);
    }

    private void registerKeys(RegisterKeyMappingsEvent event) {
        ViewKeys.register(event);
    }

    private void onClientTick(ClientTickEvent.Post event) {
        ViewKeys.tick();
        updateCursorMode();
    }

    /**
     * Orthographic view: free/visible pointer (same behaviour as IsometricProjection).
     * Holding the rotate key captures it; leaving the view restores vanilla mouse grab.
     */
    private static void updateCursorMode() {
        Minecraft mc = Minecraft.getInstance();
        boolean controllable = mc.screen == null && mc.getOverlay() == null
                && mc.isWindowActive() && mc.player != null && mc.player.isAlive();
        boolean orthographic = ViewStateManager.renderingOrthographic() && controllable;
        boolean rotating = orthographic && ViewKeys.rotating();
        long window = mc.getWindow().getWindow();

        if (orthographic) {
            if (rotating != pointerCaptured) {
                mc.mouseHandler.setIgnoreFirstMove();
                pointerCaptured = rotating;
            }
            // IsometricProjection hides the OS pointer and draws its own inverted reticle
            // at the cursor position. Keep the arrow when F1 hides the GUI (no reticle then).
            int freeCursorMode = mc.options.hideGui
                    ? GLFW.GLFW_CURSOR_NORMAL : GLFW.GLFW_CURSOR_HIDDEN;
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR,
                    rotating ? GLFW.GLFW_CURSOR_DISABLED : freeCursorMode);
            cursorManaged = true;
        } else if (cursorManaged && controllable) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
            mc.mouseHandler.grabMouse();
            mc.mouseHandler.setIgnoreFirstMove();
            cursorManaged = false;
            pointerCaptured = false;
        } else if (!orthographic && !controllable) {
            // GUI / focus loss: leave the cursor mode to vanilla while we are away.
            pointerCaptured = false;
        }
    }
}
