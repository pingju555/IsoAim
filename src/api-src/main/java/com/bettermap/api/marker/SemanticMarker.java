/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.marker;

import com.bettermap.api.view.ViewState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * One semantic point rendered on the map sandbox. The api only defines the contract;
 * concrete sources (waystones, FTB chunks, Create rails, vehicles) live in the map mod.
 */
public interface SemanticMarker {
    /** waystone / ftb_waypoint / ftb_claim / create_rail / aeronautics_vehicle / ... */
    ResourceLocation type();

    ResourceKey<Level> dimension();

    Vec3 position();

    /** May be null. */
    String label();

    /** screenPos is in map-viewport screen coordinates; scale follows the current span. */
    void render(GuiGraphics g, ViewState view, Vector3f screenPos, float scale);
}
