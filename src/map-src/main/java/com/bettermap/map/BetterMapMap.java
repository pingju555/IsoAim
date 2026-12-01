/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Entry point for the BetterMap world map + HUD minimap. Physical client only. */
@Mod(value = "bettermap_map", dist = Dist.CLIENT)
public final class BetterMapMap {
    private static final HudMinimap HUD = new HudMinimap();

    private boolean sceneReady = false;

    public BetterMapMap(IEventBus modBus) {
        MapState.init();
        WaypointStore.load();
        HudMapSettings.load();
        // Do not touch MapScene here: its static texture fields need a live
        // TextureManager, which does not exist during mod construction.
        modBus.addListener(this::registerKeys);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        NeoForge.EVENT_BUS.addListener(this::onRenderGui);
    }

    private void registerKeys(RegisterKeyMappingsEvent event) {
        MapKeys.register(event);
    }

    private void onClientTick(ClientTickEvent.Post event) {
        if (!sceneReady) {
            sceneReady = true;
            MapScene.ensureTextures();
            MapScene.applyHudSettings();
        }
        MapScene.tick();

        if (MapKeys.TOGGLE_MAP.consumeClick()) {
            HUD.toggle();
        }
        if (MapKeys.OPEN_WORLD_MAP.consumeClick()) {
            Minecraft.getInstance().setScreen(new WorldMapScreen());
        }
        if (MapKeys.ADD_WAYPOINT.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player != null && mc.level != null) {
                String name = "wp" + (WaypointStore.all().size() + 1);
                WaypointStore.add(name, mc.level.dimension(),
                        player.getX(), player.getY(), player.getZ());
            }
        }
        if (MapKeys.HUD_YAW_LEFT.consumeClick()) {
            MapScene.rotateHudYaw(-1);
        }
        if (MapKeys.HUD_YAW_RIGHT.consumeClick()) {
            MapScene.rotateHudYaw(1);
        }
        if (MapKeys.HUD_PITCH.consumeClick()) {
            MapScene.cycleHudPitch();
        }
    }

    private void onRenderGui(RenderGuiEvent.Post event) {
        HUD.render(event.getGuiGraphics());
    }
}
